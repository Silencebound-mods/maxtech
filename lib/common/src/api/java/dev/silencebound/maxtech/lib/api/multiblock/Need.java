package dev.silencebound.maxtech.lib.api.multiblock;

import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.ApiStatus;

/**
 * One line of what a multiblock lacks or wastes ("room for 12 more blocks", "over its size limit"), shown in the action
 * bar of the multiblock preview and wherever a mod lists them. Immutable; any thread.
 *
 * @param key
 *            the lang key of the line
 * @param tone
 *            how it reads at a glance
 * @param args
 *            the key's arguments, at most {@link #MAX_ARGS}
 */
@ApiStatus.Experimental
public record Need(String key, BlockInfoSink.Tone tone, List<Component> args) {
    /** Most arguments one line carries. */
    public static final int MAX_ARGS = 8;
    private static final int MAX_KEY = 256;
    /** The line on the wire. */
    public static final StreamCodec<RegistryFriendlyByteBuf, Need> STREAM_CODEC = StreamCodec.of(Need::write,
            Need::read);

    /** Checks the line; {@code args} is copied. */
    public Need {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(tone, "tone");
        if (args.size() > MAX_ARGS) {
            throw new IllegalArgumentException("More than " + MAX_ARGS + " arguments: " + args.size());
        }
        args = List.copyOf(args);
    }

    /**
     * A line whose arguments are numbers (written with {@link InfoFormat#number}) or components; anything else becomes
     * its {@code toString}.
     */
    public static Need of(String key, BlockInfoSink.Tone tone, Object... args) {
        List<Component> list = new ArrayList<>(args.length);
        for (Object arg : args) {
            list.add(switch (arg) {
                case Component component -> component;
                case Integer number -> Component.literal(InfoFormat.number(number));
                case Long number -> Component.literal(InfoFormat.number(number));
                default -> Component.literal(String.valueOf(arg));
            });
        }
        return new Need(key, tone, list);
    }

    /** The line as text. */
    public Component text() {
        return Component.translatable(key, args.toArray());
    }

    private static void write(RegistryFriendlyByteBuf buf, Need need) {
        buf.writeUtf(need.key, MAX_KEY);
        buf.writeEnum(need.tone);
        buf.writeVarInt(need.args.size());
        for (Component arg : need.args) {
            ComponentSerialization.STREAM_CODEC.encode(buf, arg);
        }
    }

    private static Need read(RegistryFriendlyByteBuf buf) {
        String key = buf.readUtf(MAX_KEY);
        BlockInfoSink.Tone tone = buf.readEnum(BlockInfoSink.Tone.class);
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ARGS) {
            throw new DecoderException("Too many arguments: " + count);
        }
        List<Component> args = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            args.add(ComponentSerialization.STREAM_CODEC.decode(buf));
        }
        return new Need(key, tone, args);
    }
}
