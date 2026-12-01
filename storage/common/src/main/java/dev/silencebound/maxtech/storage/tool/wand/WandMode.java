package dev.silencebound.maxtech.storage.tool.wand;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/**
 * What a use of the network builder's wand does. The shape modes and {@link #REPLACE} take two corners; {@link #EXTEND}
 * acts on the clicked face. Saved by name.
 */
public enum WandMode implements StringRepresentable {
    /** A straight line from the first corner to the second. */
    LINE("line"),
    /** An upright wall: the line between the corners on the ground, raised to the second corner's height. */
    WALL("wall"),
    /** A flat rectangle at the first corner's height. */
    FLOOR("floor"),
    /** The full box between the corners. */
    BOX("box"),
    /** One more layer on the clicked surface, in the surface's own block. */
    EXTEND("extend"),
    /** Every block in the box between the corners swapped for the picked block. */
    REPLACE("replace");

    public static final Codec<WandMode> CODEC = StringRepresentable.fromEnum(WandMode::values);
    private static final IntFunction<WandMode> BY_ID = ByIdMap.continuous(WandMode::ordinal, values(),
            ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<ByteBuf, WandMode> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, WandMode::ordinal);

    private final String name;

    WandMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** Whether this mode takes two corners. */
    public boolean twoCorners() {
        return this != EXTEND;
    }

    /** The mode after this one, wrapping round. */
    public WandMode next() {
        return switch (this) {
            case LINE -> WALL;
            case WALL -> FLOOR;
            case FLOOR -> BOX;
            case BOX -> EXTEND;
            case EXTEND -> REPLACE;
            case REPLACE -> LINE;
        };
    }
}
