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
    /** The beam of the roof half along the row, on the open side: from {@code BEAM_BOTTOM} to {@code BEAM_TOP}. */
    public static final float BEAM_BOTTOM = 13F;
    public static final float BEAM_TOP = 15F;
    public static final float BEAM_DEPTH = 4F;

    /** The longest an animal's length may be, in blocks: a little over the cell, its head over the gate. */
    public static final float MAX_LENGTH = 1.15F;
    /** The widest an animal may be, in blocks: the cell between the walls. */
    public static final float MAX_WIDTH = 0.9F;
    /** The tallest an animal may be, in blocks: from the floor to under the beam. */
    public static final float MAX_HEIGHT = 1.6F;
    /** Where an animal's middle stands, in pixels from the open side: a little towards the front. */
    public static final float SPOT = 7F;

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
     * The scale that fits a model of {@code width} by {@code length} by {@code height} blocks (its footprint across and
     * along the stall, facing the aisle) into the stall: its length in {@link #MAX_LENGTH}, its width in
     * {@link #MAX_WIDTH} and its height in {@link #MAX_HEIGHT}; never bigger than life. Small and medium animals stay
     * near full size, a cow comes to about three quarters.
     */
    public static float fit(float width, float length, float height) {
        float scale = 1F;
        if (length > MAX_LENGTH) {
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
