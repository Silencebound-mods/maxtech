package dev.silencebound.maxtech.storage.tool.setup;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.part.PartTypes;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.registry.ModContent;
import io.netty.buffer.ByteBuf;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A blueprint as a text players copy and paste between worlds (Discord, notes): {@code mtblueprint1:} followed by the
 * blueprint's saved data ({@link SetupBlueprint#CODEC}) as binary NBT, compressed with zlib (whose checksum catches a
 * damaged text) and base64url-encoded. Holds block states, settings and parts only, never contents or owners.
 *
 * <p>
 * {@link #read} takes untrusted text and is bounded at every step: at most {@link #MAX_LENGTH} characters and
 * {@link #MAX_BYTES} UTF-8 bytes, at most {@link #MAX_DATA} bytes after decompression, the NBT reader's quota and
 * depth, the codec's size and weight checks, every block a blueprint may hold ({@link SetupCopy#allowed}), every part
 * type known, and the synced size ({@link SetupBlueprint#MAX_BYTES}). Problems come back as lang keys, never as
 * exceptions. The import packet carries the text to the server, which reads it there and puts the blueprint on the
 * blueprint item in the player's main hand, at most once a second per player. Reading and writing: any thread; the
 * import handler: server thread.
 */
public final class BlueprintText {
    /** What every text starts with, before the format version and a colon. */
    public static final String PREFIX = "mtblueprint";
    /** The text format this code writes and reads. */
    public static final int VERSION = 1;
    /** The most characters written or read. */
    public static final int MAX_LENGTH = 30_000;
    /**
     * The most UTF-8 bytes of a text sent to the server; below the 32767 bytes a client-to-server payload may hold
     * (vanilla kicks the player for more), with room for the string's length prefix. A character takes up to three
     * bytes, so a text within {@link #MAX_LENGTH} characters can still be over this.
     */
    public static final int MAX_BYTES = 32_000;
    /** The most characters the import packet decodes, so an over-long text reaches {@link #read} to be refused. */
    private static final int PACKET_CHARS = 32_767;
    /** Most bytes the decompressed data may hold. */
    public static final int MAX_DATA = 1 << 20;
    /** Ticks between two imports of one player. */
    public static final int IMPORT_INTERVAL = 20;
    private static final int MAX_DEPTH = 32;
    private static final String KEY = "message." + MaxtechStorage.MOD_ID + ".blueprint_text.";

    public static final String TOO_LONG_KEY = KEY + "too_long";
    public static final String TOO_MANY_BYTES_KEY = KEY + "too_many_bytes";
    public static final String EMPTY_KEY = KEY + "empty";
    public static final String BAD_PREFIX_KEY = KEY + "bad_prefix";
    public static final String NEWER_KEY = KEY + "newer";
    public static final String CORRUPT_KEY = KEY + "corrupt";
    public static final String UNREADABLE_KEY = KEY + "unreadable";
    public static final String NOT_ALLOWED_KEY = KEY + "not_allowed";
    public static final String IMPORTED_KEY = KEY + "imported";
    public static final String EXPORTED_KEY = KEY + "exported";
    public static final String NOTHING_KEY = KEY + "nothing";
    public static final String NOT_HELD_KEY = KEY + "not_held";
    public static final String TOO_SOON_KEY = KEY + "too_soon";

    static {
        ModContent.CONTENT.translation(TOO_LONG_KEY, "The text is too long: %s characters, at most %s");
        ModContent.CONTENT.translation(TOO_MANY_BYTES_KEY,
                "The text is too long to send: %s bytes, at most %s (some characters take several bytes)");
        ModContent.CONTENT.translation(EMPTY_KEY, "The clipboard holds no text");
        ModContent.CONTENT.translation(BAD_PREFIX_KEY, "This is not a blueprint: the text should start with " + PREFIX);
        ModContent.CONTENT.translation(NEWER_KEY, "This blueprint comes from a newer version (format %s)");
        ModContent.CONTENT.translation(CORRUPT_KEY, "The text is damaged or cut off; copy it again");
        ModContent.CONTENT.translation(UNREADABLE_KEY,
                "The blueprint could not be read; it may name a block from a mod this game does not have");
        ModContent.CONTENT.translation(NOT_ALLOWED_KEY, "The blueprint holds %s blocks a blueprint may not hold here");
        ModContent.CONTENT.translation(IMPORTED_KEY, "Blueprint loaded: %s blocks");
        ModContent.CONTENT.translation(EXPORTED_KEY, "Blueprint copied to the clipboard (%s characters)");
        ModContent.CONTENT.translation(NOTHING_KEY, "Hold a blueprint that holds a group");
        ModContent.CONTENT.translation(NOT_HELD_KEY, "Hold a blueprint in your main hand to load the text onto it");
        ModContent.CONTENT.translation(TOO_SOON_KEY, "Wait a moment before loading another blueprint");
    }

    /**
     * What {@link #read} found: the blueprint, or the lang key of the problem with its arguments.
     *
     * @param blueprint
     *            empty when {@code error} says why not
     * @param error
     *            the problem's lang key; empty when the blueprint was read
     * @param args
     *            the problem's arguments
     */
    public record Read(Optional<SetupBlueprint> blueprint, String error, List<Object> args) {
        static Read failed(String error, Object... args) {
            return new Read(Optional.empty(), error, List.of(args));
        }

        /** The problem as a message, or empty when the blueprint was read. */
        public Component message() {
            return Component.translatable(error, args.toArray());
        }
    }

    /** Client to server: load {@code text} onto the blueprint in the main hand. */
    public record Import(String text) implements CustomPacketPayload {
        public static final Type<Import> TYPE = new Type<>(MaxtechStorage.id("blueprint_import"));
        public static final StreamCodec<ByteBuf, Import> STREAM_CODEC = StreamCodec
                .composite(ByteBufCodecs.stringUtf8(PACKET_CHARS), Import::text, Import::new);

        @Override
        public Type<Import> type() {
            return TYPE;
        }
    }

    /** When each player last imported, by overworld game time. */
    private static final Map<UUID, Long> LAST_IMPORT = new HashMap<>();

    private BlueprintText() {
    }

    /** Registers the import payload; from {@link SetupContent}. */
    static void register() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Import.TYPE, Import.STREAM_CODEC,
                BlueprintText::received);
    }

    private static void received(Import payload, Player player) {
        if (player instanceof ServerPlayer server) {
            SetupGhosts.message(player, load(server, payload.text()));
        }
    }

    /**
     * Reads {@code text} and puts the blueprint on the blueprint item in {@code player}'s main hand, clearing a started
     * selection and turn; returns what to tell the player. Refused, changing nothing, without a blueprint item in the
     * main hand, within {@link #IMPORT_INTERVAL} of the last import, or when {@link #read} refuses the text.
     */
    public static Component load(ServerPlayer player, String text) {
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!held.is(SetupContent.ITEM.get())) {
            return Component.translatable(NOT_HELD_KEY);
        }
        long now = player.serverLevel().getServer().overworld().getGameTime();
        Long last = LAST_IMPORT.get(player.getUUID());
        if (last != null && now >= last && now - last < IMPORT_INTERVAL) {
            return Component.translatable(TOO_SOON_KEY);
        }
        LAST_IMPORT.put(player.getUUID(), now);
        Read read = read(text, player.registryAccess());
        if (read.blueprint().isEmpty()) {
            return read.message();
        }
        SetupBlueprint blueprint = read.blueprint().get();
        held.remove(SetupContent.CORNER.get());
        held.remove(SetupContent.ROTATION.get());
        held.set(SetupContent.BLUEPRINT.get(), blueprint);
        return Component.translatable(IMPORTED_KEY, blueprint.entries().size());
    }

    /** Forgets {@code player}'s last import; on logout, so the map holds only online players. */
    public static void forget(UUID player) {
        LAST_IMPORT.remove(player);
    }

    /** {@code blueprint} as a text; empty when it cannot be encoded or the text would pass {@link #MAX_LENGTH}. */
    public static Optional<String> write(SetupBlueprint blueprint, RegistryAccess registries) {
        Optional<Tag> encoded = SetupBlueprint.CODEC
                .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), blueprint).result();
        if (encoded.isEmpty() || !(encoded.get() instanceof CompoundTag root)) {
            return Optional.empty();
        }
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            NbtIo.write(root, out);
        } catch (IOException e) {
            return Optional.empty();
        }
        String text = PREFIX + VERSION + ":"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(deflate(raw.toByteArray()));
        return text.length() > MAX_LENGTH ? Optional.empty() : Optional.of(text);
    }

    /** Reads a text written by {@link #write}; whitespace anywhere is ignored. See the class comment for the checks. */
    public static Read read(String text, RegistryAccess registries) {
        if (text.length() > MAX_LENGTH) {
            return Read.failed(TOO_LONG_KEY, text.length(), MAX_LENGTH);
        }
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) {
            return Read.failed(TOO_MANY_BYTES_KEY, bytes, MAX_BYTES);
        }
        String compact = withoutWhitespace(text);
        if (compact.isEmpty()) {
            return Read.failed(EMPTY_KEY);
        }
        int colon = compact.indexOf(':');
        if (!compact.startsWith(PREFIX) || colon <= PREFIX.length() || colon > PREFIX.length() + 4) {
            return Read.failed(BAD_PREFIX_KEY);
        }
        int version = 0;
        for (int i = PREFIX.length(); i < colon; i++) {
            char c = compact.charAt(i);
            if (c < '0' || c > '9') {
                return Read.failed(BAD_PREFIX_KEY);
            }
            version = version * 10 + (c - '0');
        }
        if (version < 1) {
            return Read.failed(BAD_PREFIX_KEY);
        }
        if (version > VERSION) {
            return Read.failed(NEWER_KEY, version);
        }
        Optional<CompoundTag> root = data(compact.substring(colon + 1));
        if (root.isEmpty()) {
            return Read.failed(CORRUPT_KEY);
        }
        Optional<SetupBlueprint> parsed;
        try {
            parsed = SetupBlueprint.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), root.get())
                    .result();
        } catch (RuntimeException e) {
            // A codec's constructor may throw on bad input instead of returning an error (storage-facts.md).
            parsed = Optional.empty();
        }
        if (parsed.isEmpty()) {
            return Read.failed(UNREADABLE_KEY);
        }
        SetupBlueprint blueprint = parsed.get();
        int refused = 0;
        for (SetupBlueprint.Entry entry : blueprint.entries()) {
            if (!SetupCopy.allowed(entry.state())) {
                refused++;
            }
            for (SetupBlueprint.Part part : entry.parts()) {
                if (PartTypes.byId(part.type()) == null) {
                    return Read.failed(UNREADABLE_KEY);
                }
            }
        }
        if (refused > 0) {
            return Read.failed(NOT_ALLOWED_KEY, refused);
        }
        if (blueprint.encodedSize(registries) > SetupBlueprint.MAX_BYTES) {
            return Read.failed(SetupContent.TOO_BIG_KEY, SetupBlueprint.MAX_BYTES / 1024);
        }
        return new Read(Optional.of(blueprint), "", List.of());
    }

    private static String withoutWhitespace(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c)) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The compound in the encoded part; empty when it is not valid base64url, zlib or NBT, or too large. */
    private static Optional<CompoundTag> data(String encoded) {
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        Optional<byte[]> raw = inflate(compressed);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw.get()))) {
            return Optional.of(NbtIo.read(in, new NbtAccounter(4L * MAX_DATA, MAX_DEPTH)));
        } catch (IOException | RuntimeException e) {
            // NbtIo throws IOException for a bad root, NbtAccounterException or ReportedNbtException for the rest.
            return Optional.empty();
        }
    }

    private static byte[] deflate(byte[] raw) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 2 + 16);
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                int n = deflater.deflate(buffer);
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** Decompresses zlib data, refusing more than {@link #MAX_DATA} bytes, cut-off data and a bad checksum. */
    private static Optional<byte[]> inflate(byte[] compressed) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.length * 4);
            byte[] buffer = new byte[4096];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    return Optional.empty();
                }
                if (out.size() + n > MAX_DATA) {
                    return Optional.empty();
                }
                out.write(buffer, 0, n);
            }
            return Optional.of(out.toByteArray());
        } catch (DataFormatException e) {
            return Optional.empty();
        } finally {
            inflater.end();
        }
    }
}
