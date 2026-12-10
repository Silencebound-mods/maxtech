package dev.silencebound.maxtech.farms.stall;

/**
 * The stall's measures (FM6 item 3e, mockups S1 to S3, R3 and Ha), in pixels of its block unless a name says blocks:
 * the slim frame, the half gate on the open side, the roof panel, the room an animal stands in and where the hologram
 * sign stands. A stall is one block wide, {@link #LENGTH_BLOCKS} long (the front block with the gate, the back block
 * behind it) and two tall. The generated models, the collision shapes, the renderer and the tests all read these, so
 * they cannot drift apart. Pure arithmetic; any thread.
 */
public final class StallLook {
    /** The stall's length in blocks: the front block (the aisle side, with the gate) and the back block. */
    public static final int LENGTH_BLOCKS = 2;
    /** The hay floor's thickness. */
    public static final float FLOOR = 1F;
    /** The half walls' and the posts' thickness. */
    public static final float WALL = 1F;
    /** The half walls' top. */
    public static final float WALL_TOP = 8F;
    /** The gate on the open side: its panel's depth, the panel's top and the rail's top and depth. */
    public static final float GATE_DEPTH = 1.5F;
    public static final float GATE_PANEL_TOP = 8F;
    public static final float GATE_TOP = 9.5F;
    public static final float GATE_RAIL_DEPTH = 2F;
    /** The hay bedding on the floor, where the animal's feet stand. */
    public static final float BEDDING = 1F;
    /** The animal's feet, in pixels above the block's bottom. */
    public static final float FEET = FLOOR + BEDDING;
    /**
     * The roof panel of the upper half (mockup R3), from {@code ROOF_BOTTOM} to the block's top, with a frame rim
     * hanging {@code RIM_DROP} below it on the open side, {@code RIM_DEPTH} deep. The posts end under the panel.
     */
    public static final float ROOF_BOTTOM = 14F;
    public static final float RIM_DROP = 2F;
    public static final float RIM_DEPTH = 1.5F;
    /**
     * Where an animal's front stands at the nearest, in pixels from the open side: behind the gate's rail, so a head
     * never pokes out.
     */
    public static final float FRONT = 2.5F;

    /** The room of an animal, in blocks: from {@link #FRONT} to the back wall's inside. */
    public static final float MAX_LENGTH = (LENGTH_BLOCKS * 16F - WALL - FRONT) / 16F;
    /** The widest an animal may be: between the walls. */
    public static final float MAX_WIDTH = (16F - 2 * WALL) / 16F;
    /** The tallest an animal may be: from the feet to under the roof panel (the upper block's panel). */
    public static final float MAX_HEIGHT = (16F + ROOF_BOTTOM - FEET) / 16F;

    /** How far in front of the gate the hologram sign stands, in blocks, and its bottom's height above the block. */
    public static final float SIGN_FRONT = 0.08F;
    public static final float SIGN_RISE = 0.12F;
    /** The Full or Idle marker's bottom height above the block. */
    public static final float MARKER_RISE = 0.22F;
    /** The sign's width in font pixels: a stall is a block wide, a font pixel is 1/80 block. */
    public static final int SIGN_WIDTH_PIXELS = 64;

    private StallLook() {
    }

    /**
     * Where the middle of an animal's model stands along the stall, in blocks from the middle of the front block
     * towards the back (positive), for a model {@code length} blocks long at {@code scale}: the stall's middle (the
     * edge between its two blocks), moved back only as far as the head needs to stay behind the gate, and never so far
     * that the rump leaves the back wall.
     */
    public static float standZ(float scale, float length) {
        float half = scale * length / 2F;
        float middle = LENGTH_BLOCKS / 2F - 0.5F;
        float nearest = (FRONT - 8F) / 16F + half;
        float farthest = (LENGTH_BLOCKS * 16F - WALL - 8F) / 16F - half;
        return Math.max(nearest, Math.min(middle, farthest));
    }

    /**
     * The one scale every animal is drawn at, so vanilla proportions hold between animals: the largest (to two
     * decimals) at which the vanilla horse, the biggest common stall animal, fits the room, its head behind the gate
     * and nothing through the walls, the back wall or the roof ({@code StallModelFitTest} measures the horse's model).
     */
    public static final float SHARED_SCALE = 0.63F;

    /**
     * The scale of a model of {@code width} by {@code length} by {@code height} blocks (its footprint across and along
     * the stall, facing the aisle): {@link #SHARED_SCALE}, or for a model that does not fit the room even then (the
     * sniffer, the turtle) the smaller scale that makes it fit ({@link #MAX_LENGTH}, {@link #MAX_WIDTH},
     * {@link #MAX_HEIGHT}).
     */
    public static float fit(float width, float length, float height) {
        float scale = SHARED_SCALE;
        if (length * scale > MAX_LENGTH) {
            scale = MAX_LENGTH / length;
        }
        if (width * scale > MAX_WIDTH) {
            scale = MAX_WIDTH / width;
        }
        if (height * scale > MAX_HEIGHT) {
            scale = MAX_HEIGHT / height;
        }
        return scale;
    }
}
