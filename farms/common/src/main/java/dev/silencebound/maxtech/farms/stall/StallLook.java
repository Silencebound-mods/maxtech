package dev.silencebound.maxtech.farms.stall;

/**
 * The stall's measures (FM6 item 3e, mockups S1 to S3, R3 and Ha), in pixels of its block unless a name says blocks:
 * the slim frame, the half gate on the open side, the roof panel, where an animal stands and where the hologram sign
 * stands. A stall is one block wide and {@link StallSize#length} long and tall (the front block has the gate). The
 * generated models, the collision shapes, the renderer and the tests all read these, so they cannot drift apart. Pure
 * arithmetic; any thread.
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
    /**
     * Where an animal's front stands at the nearest, in pixels from the open side: behind the gate's rail, so a head
     * never pokes out.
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
     * Where the middle of an animal's model stands along a stall of {@code size}, in blocks from the middle of the
     * front block towards the back (positive), for a model {@code length} blocks long: the stall's middle, moved back
     * only as far as the head needs to stay behind the gate, and never so far that the rump passes the back wall's
     * outer face.
     */
    public static float standZ(StallSize size, float length) {
        float half = length / 2F;
        float middle = size.length() / 2F - 0.5F;
        float nearest = (FRONT - 8F) / 16F + half;
        float farthest = (size.length() * 16F - 8F) / 16F - half;
        return Math.max(nearest, Math.min(middle, farthest));
    }

    /**
     * Where the stall's own block's pose stands across the stall, in blocks from the middle of that block towards the
     * stall's other column (the unturned stall's -x): a wide stall's middle is the seam between its columns.
     */
    public static float originX(StallSize size) {
        return -0.5F * (size.width() - 1);
    }

    /**
     * Where a model whose measured bounds run from {@code minZ} to {@code maxZ} (blocks, its front at the larger z, as
     * the renderer draws it, layers and all) ends up along a stall of {@code size}: its front and its back edge, in
     * blocks from the stall's front edge. The renderer centres the bounds at {@link #standZ}.
     */
    public static float[] alongStall(StallSize size, float minZ, float maxZ) {
        float length = maxZ - minZ;
        float centre = standZ(size, length) + 0.5F;
        return new float[]{centre - length / 2F, centre + length / 2F};
    }

    /**
     * Where a model whose measured bounds run from {@code minX} to {@code maxX} ends up across a stall of {@code size}:
     * the near and the far edge, in blocks from one side of the stall. The renderer centres the bounds across the
     * stall.
     */
    public static float[] acrossStall(StallSize size, float minX, float maxX) {
        float half = (maxX - minX) / 2F;
        return new float[]{size.width() / 2F - half, size.width() / 2F + half};
    }
}
