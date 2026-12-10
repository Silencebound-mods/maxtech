package dev.silencebound.maxtech.farms.stall;

import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * The two sizes of stall (FM6 item 3e): the normal stall, one block wide, two long and two tall, and the big one, two
 * wide, three long and three tall, for the animals whose vanilla model does not fit the normal one. Every animal is
 * drawn at its own size, so a stall holds an animal when its model fits the room: {@link #maxLength}, {@link #maxWidth}
 * and {@link #maxHeight} (the models are measured by the neoforge module's {@code StallModelFitTest}, which keeps the
 * tags {@link StallContent#BIG_ANIMALS} and {@link StallContent#NO_STALL_ANIMALS} true). Immutable; any thread.
 */
public enum StallSize {
    /** One wide, two long, two tall. */
    NORMAL(1, 2, 2),
    /** Two wide, three long, three tall. */
    BIG(2, 3, 3);

    /** The room an animal may overlap the half walls by, in pixels, on each side. */
    private static final float WALL_SLACK = 0.25F;

    private final int width;
    private final int length;
    private final int height;

    StallSize(int width, int length, int height) {
        this.width = width;
        this.length = length;
        this.height = height;
    }

    /** The stall's width in blocks: the positions it takes in a row. */
    public int width() {
        return width;
    }

    /** The stall's length in blocks: its front block with the gate, and the blocks behind it. */
    public int length() {
        return length;
    }

    /** The stall's height in blocks: the animal's room, and the roof in the top block. */
    public int height() {
        return height;
    }

    /** The longest an animal may be, in blocks: from behind the gate's rail to the back wall's outer face. */
    public float maxLength() {
        return (length * 16F - StallLook.FRONT) / 16F;
    }

    /** The widest an animal may be, in blocks. */
    public float maxWidth() {
        return (width * 16F - 2 * WALL_SLACK) / 16F;
    }

    /** The tallest an animal may be, in blocks: from the feet to under the roof panel. */
    public float maxHeight() {
        return (16F * (height - 1) + StallLook.ROOF_BOTTOM - StallLook.FEET) / 16F;
    }

    /** Whether a model of {@code width} by {@code length} by {@code height} blocks fits this stall at its own size. */
    public boolean fits(float width, float length, float height) {
        float slack = 1e-3F;
        return width <= maxWidth() + slack && length <= maxLength() + slack && height <= maxHeight() + slack;
    }

    /** The smallest stall a model fits, or null when it fits none. */
    public static @Nullable StallSize smallestFor(float width, float length, float height) {
        for (StallSize size : values()) {
            if (size.fits(width, length, height)) {
                return size;
            }
        }
        return null;
    }

    /**
     * Whether a stall of this size takes {@code animal}: not an animal tagged as fitting no stall, and a big one only
     * in the big stall.
     */
    public boolean accepts(EntityType<?> animal) {
        if (animal.is(StallContent.NO_STALL_ANIMALS)) {
            return false;
        }
        return this == BIG || !animal.is(StallContent.BIG_ANIMALS);
    }
}
