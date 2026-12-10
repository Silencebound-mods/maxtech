package dev.silencebound.maxtech.farms.stall;

/**
 * The stall's measures (FM6 item 3e, mockups S1 to S3 and Ha), in pixels of its block unless a name says blocks: the
 * slim frame, the half gate on the open side, the beam, the room an animal is scaled to and where the hologram sign
 * stands. The generated models, the collision shapes, the renderer and the tests all read these, so they cannot drift
 * apart. Pure arithmetic; any thread.
 */
public final class StallLook {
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

    /** The widest an animal may be, in blocks: the cell between the walls. */
    public static final float MAX_WIDTH = 0.9F;
    /** The tallest an animal may be, in blocks: from the floor to under the beam. */
    public static final float MAX_HEIGHT = 1.6F;
    /**
     * Where an animal's front stands, in pixels from the open side: behind the gate's rail, so a head never pokes out.
     */
    public static final float FRONT = 2.5F;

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
     * Where the middle of an animal's model stands along the stall, in blocks from the cell's middle towards the back
     * (positive), for a model {@code length} blocks long at {@code scale}: its front is {@link #FRONT} pixels from the
     * open side.
     */
    public static float standZ(float scale, float length) {
        return (FRONT - 8F) / 16F + scale * length / 2F;
    }

    /** Models up to this long (blocks) are small animals (chicken, rabbit) and are drawn at {@link #SMALL_SCALE}. */
    public static final float SMALL_LENGTH = 0.85F;
    public static final float SMALL_SCALE = 0.72F;
    /** From {@code SMALL_LENGTH} to this length the drawn length grows to {@code MEDIUM_DRAWN} (pig, goat). */
    public static final float MEDIUM_LENGTH = 1.25F;
    public static final float MEDIUM_DRAWN = 0.95F;
    /**
     * Beyond {@code MEDIUM_LENGTH} each block of life size adds this much drawn length: big animals (cow, horse) are
     * shrunk to the cell but keep their order, a horse reads bigger than a cow. A horse's rump may stand past the back
     * wall; its head stays behind the gate.
     */
    public static final float LARGE_SLOPE = 0.45F;

    /**
     * The length a model of {@code length} blocks is drawn at: small animals at {@link #SMALL_SCALE} of life, a rising
     * line through the medium ones, then {@link #LARGE_SLOPE}. Strictly increasing, so a bigger animal always draws
     * longer than a smaller one.
     */
    public static float drawnLength(float length) {
        if (length <= SMALL_LENGTH) {
            return length * SMALL_SCALE;
        }
        float smallDrawn = SMALL_LENGTH * SMALL_SCALE;
        if (length <= MEDIUM_LENGTH) {
            return smallDrawn + (MEDIUM_DRAWN - smallDrawn) * (length - SMALL_LENGTH) / (MEDIUM_LENGTH - SMALL_LENGTH);
        }
        return MEDIUM_DRAWN + LARGE_SLOPE * (length - MEDIUM_LENGTH);
    }

    /**
     * The scale that fits a model of {@code width} by {@code length} by {@code height} blocks (its footprint across and
     * along the stall, facing the aisle) into the stall: its length by {@link #drawnLength}, then its width in
     * {@link #MAX_WIDTH} and its height in {@link #MAX_HEIGHT}; never bigger than life. A chicken comes to about 0.72,
     * a pig to 0.76, a cow to 0.7 and a horse to 0.63, drawn longer than the cow.
     */
    public static float fit(float width, float length, float height) {
        float scale = 1F;
        if (length > 0F) {
            scale = Math.min(1F, drawnLength(length) / length);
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
