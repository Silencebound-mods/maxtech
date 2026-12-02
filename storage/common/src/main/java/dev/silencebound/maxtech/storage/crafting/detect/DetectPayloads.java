package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book's detected-recipes list over the network, for the book's terminal tab: the client asks for a page
 * ({@link Ask}) and gets it ({@link Page}); it enables or disables a row ({@link Toggle}) and gets what happened
 * ({@link Toggled}) followed by the same page again. Every payload names the terminal menu's container id; the server
 * answers only for the sender's open, valid terminal menu on a network the player may view, and toggles only with craft
 * access. One request per player per tick.
 */
public final class DetectPayloads {
    private static final StreamCodec<RegistryFriendlyByteBuf, PatternInput> INPUT = ByteBufCodecs
            .fromCodecWithRegistries(PatternCodecs.INPUT);
    private static final StreamCodec<RegistryFriendlyByteBuf, PatternOutput> OUTPUT = ByteBufCodecs
            .fromCodecWithRegistries(PatternCodecs.OUTPUT);
    private static final StreamCodec<RegistryFriendlyByteBuf, WorkerType> WORKER = ByteBufCodecs
            .fromCodecWithRegistries(RecipeCodecs.WORKER_TYPE);
    private static final StreamCodec<ByteBuf, String> QUERY = ByteBufCodecs.stringUtf8(DetectedRecipes.MAX_QUERY);

    /** The last page and toggle result the client got; client side only, null before the first. */
    private static volatile @Nullable Page received;
    private static volatile @Nullable Toggled toggled;
    /** Game tick of each player's last request; only players who used the list, cleared when the server stops. */
    private static final Object2LongOpenHashMap<UUID> LAST_REQUEST = new Object2LongOpenHashMap<>();

    static {
        LAST_REQUEST.defaultReturnValue(Long.MIN_VALUE);
    }

    private DetectPayloads() {
    }

    /**
     * One row as the client shows it.
     *
     * @param bookId
     *            the id to toggle it by
     * @param recipe
     *            the game recipe's id
     * @param recipeType
     *            its recipe type
     * @param worker
     *            the Crafter, or the machine block it was detected on
     * @param inputs
     *            inputs per craft
     * @param outputs
     *            outputs per craft, main first
     * @param enabled
     *            in the book and switched on
     * @param reason
     *            why it cannot run; empty when it can (greyed only while not enabled)
     * @param canEnable
     *            whether the enable button works for it
     */
    public record Entry(UUID bookId, ResourceLocation recipe, ResourceLocation recipeType, WorkerType worker,
            List<PatternInput> inputs, List<PatternOutput> outputs, boolean enabled, Optional<DetectReason> reason,
            boolean canEnable) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.of((buffer, entry) -> {
            UUIDUtil.STREAM_CODEC.encode(buffer, entry.bookId());
            ResourceLocation.STREAM_CODEC.encode(buffer, entry.recipe());
            ResourceLocation.STREAM_CODEC.encode(buffer, entry.recipeType());
            WORKER.encode(buffer, entry.worker());
            INPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_INPUTS)).encode(buffer, entry.inputs());
            OUTPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_OUTPUTS)).encode(buffer, entry.outputs());
            buffer.writeBoolean(entry.enabled());
            buffer.writeVarInt(entry.reason().map(reason -> reason.id() + 1).orElse(0));
            buffer.writeBoolean(entry.canEnable());
        }, buffer -> {
            UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
            ResourceLocation recipe = ResourceLocation.STREAM_CODEC.decode(buffer);
            ResourceLocation type = ResourceLocation.STREAM_CODEC.decode(buffer);
            WorkerType worker = WORKER.decode(buffer);
            List<PatternInput> inputs = INPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_INPUTS)).decode(buffer);
            List<PatternOutput> outputs = OUTPUT.apply(ByteBufCodecs.list(PatternCodecs.MAX_OUTPUTS)).decode(buffer);
            boolean enabled = buffer.readBoolean();
            int reason = buffer.readVarInt();
            return new Entry(id, recipe, type, worker, inputs, outputs, enabled,
                    reason == 0 ? Optional.empty() : Optional.of(DetectReason.byId(reason - 1)), buffer.readBoolean());
        });

        public Entry {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
        }

        /** The row as sent. */
        public static Entry of(DetectedRecipes.Row row) {
            return new Entry(row.bookId(), row.recipe(), row.recipeType(), row.worker(), row.inputs(), row.outputs(),
                    row.enabled(), Optional.ofNullable(row.reason()), row.canEnable());
        }
    }

    /** Client to server: send page {@code page} (from 0) of the list, filtered by {@code query} (blank for all). */
    public record Ask(int containerId, int page, String query) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(MaxtechStorage.id("detected_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::containerId, ByteBufCodecs.VAR_INT, Ask::page, QUERY, Ask::query, Ask::new);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** Server to client: one page of the list; {@code page} is the page shown, clamped to the last. */
    public record Page(int containerId, int page, int pages, int total, String query,
            List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(MaxtechStorage.id("detected_page"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Page::containerId, ByteBufCodecs.VAR_INT, Page::page, ByteBufCodecs.VAR_INT,
                Page::pages, ByteBufCodecs.VAR_INT, Page::total, QUERY, Page::query,
                Entry.CODEC.apply(ByteBufCodecs.list(DetectedRecipes.PAGE_SIZE)), Page::entries, Page::new);

        public Page {
            entries = List.copyOf(entries);
        }

        @Override
        public Type<Page> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: enable ({@code enable}) or disable the row {@code bookId}; the answer is a {@link Toggled} and
     * then page {@code page} of {@code query} again.
     */
    public record Toggle(int containerId, UUID bookId, boolean enable, int page,
            String query) implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = new Type<>(MaxtechStorage.id("detected_toggle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Toggle::containerId, UUIDUtil.STREAM_CODEC, Toggle::bookId, ByteBufCodecs.BOOL,
                Toggle::enable, ByteBufCodecs.VAR_INT, Toggle::page, QUERY, Toggle::query, Toggle::new);

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    /** Server to client: what a toggle of {@code bookId} did. */
    public record Toggled(int containerId, UUID bookId, DetectedRecipes.Toggle result) implements CustomPacketPayload {
        public static final Type<Toggled> TYPE = new Type<>(MaxtechStorage.id("detected_toggled"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Toggled> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Toggled::containerId, UUIDUtil.STREAM_CODEC, Toggled::bookId,
                ByteBufCodecs.idMapper(DetectedRecipes.Toggle::byId, DetectedRecipes.Toggle::id), Toggled::result,
                Toggled::new);

        @Override
        public Type<Toggled> type() {
            return TYPE;
        }
    }

    /** Registers the payloads; called once during mod construction. */
    static void init() {
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Ask.TYPE, Ask.CODEC, (payload, player) -> {
            CraftingSession session = RequestContent.session(player, payload.containerId());
            if (session != null && allowed(player)) {
                answer(session, payload.page(), payload.query());
            }
        });
        Platform.get().network().registerToServer(MaxtechStorage.MOD_ID, Toggle.TYPE, Toggle.CODEC,
                (payload, player) -> {
                    CraftingSession session = RequestContent.session(player, payload.containerId());
                    if (session != null && allowed(player)) {
                        toggle(session, payload);
                    }
                });
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Page.TYPE, Page.CODEC,
                (payload, player) -> received = payload);
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Toggled.TYPE, Toggled.CODEC,
                (payload, player) -> toggled = payload);
        Platform.get().lifecycle().onServerStopped(server -> LAST_REQUEST.clear());
    }

    /** The last page the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Page received(int containerId) {
        Page last = received;
        return last != null && last.containerId() == containerId ? last : null;
    }

    /** The last toggle answer the client received for menu {@code containerId}; null when none came for it. */
    public static @Nullable Toggled toggled(int containerId) {
        Toggled last = toggled;
        return last != null && last.containerId() == containerId ? last : null;
    }

    private static boolean allowed(Player player) {
        long tick = player.level().getGameTime();
        long last = LAST_REQUEST.put(player.getUUID(), tick);
        return last != tick;
    }

    /** Sends page {@code page} of {@code query}; null (nothing sent) without a network or without view access. */
    public static @Nullable Page answer(CraftingSession session, int page, String query) {
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.VIEW)) {
            return null;
        }
        DetectedRecipes.Page found = DetectedRecipes.page(network, page, query);
        List<Entry> entries = new ArrayList<>(found.rows().size());
        for (DetectedRecipes.Row row : found.rows()) {
            entries.add(Entry.of(row));
        }
        Page answer = new Page(session.containerId(), found.page(), found.pages(), found.total(), query, entries);
        session.send(answer);
        return answer;
    }

    /** Toggles as asked when the player has craft access, answers, and sends the page again. */
    public static DetectedRecipes.@Nullable Toggle toggle(CraftingSession session, Toggle payload) {
        NetworkState network = session.network();
        if (network == null || !network.accessLevel(session.player()).atLeast(AccessLevel.CRAFT)) {
            return null;
        }
        DetectedRecipes.Toggle result = DetectedRecipes.toggle(network, payload.bookId(), payload.enable());
        session.send(new Toggled(session.containerId(), payload.bookId(), result));
        answer(session, payload.page(), payload.query());
        return result;
    }
}
