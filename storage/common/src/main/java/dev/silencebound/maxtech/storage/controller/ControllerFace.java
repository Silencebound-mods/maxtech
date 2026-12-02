package dev.silencebound.maxtech.storage.controller;

import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import net.minecraft.core.Direction;

/**
 * The controller face's glow phase (M7R item 7), shared by the client model and the tests: how far the face's glow lags
 * behind the multiblock's centre. The frame's edges are Lib's connected textures ({@link ConnectedFaces}); the names
 * here are theirs, for Storage's tests. Pure and allocation-free; safe from chunk meshing threads.
 */
public final class ControllerFace {
    public static final int TOP = ConnectedFaces.TOP;
    public static final int RIGHT = ConnectedFaces.RIGHT;
    public static final int BOTTOM = ConnectedFaces.BOTTOM;
    public static final int LEFT = ConnectedFaces.LEFT;
    /** Every edge drawn: a face with no controller neighbours, as on a lone block. */
    public static final int ALL = ConnectedFaces.ALL;
    /** Phase offsets of the glow strips; the strips have two frames per offset. */
    public static final int PHASES = 8;
    /** Phase steps per block of distance: a wave crest moves a quarter period per block outward. */
    private static final int STEPS_PER_BLOCK = 2;
    /** The centre offset's range per axis, in half blocks. */
    private static final int MAX_HALF_BLOCKS = 127;

    private ControllerFace() {
    }

    /** {@link ConnectedFaces#bit}. */
    public static int bit(int dx, int dy, int dz) {
        return ConnectedFaces.bit(dx, dy, dz);
    }

    /** {@link ConnectedFaces#edges}. */
    public static int edges(Direction face, int occupancy) {
        return ConnectedFaces.edges(face, occupancy);
    }

    /**
     * Packs the offset from a block's centre to its multiblock's centre, in half blocks per axis (clamped to +-127),
     * for the block entity to sync; 0 is a lone block.
     */
    public static int packCentre(int dx2, int dy2, int dz2) {
        return (clamp(dx2) & 0xFF) << 16 | (clamp(dy2) & 0xFF) << 8 | (clamp(dz2) & 0xFF);
    }

    /** One axis of {@link #packCentre}: 0 x, 1 y, 2 z, in half blocks. */
    public static int centreAxis(int packed, int axis) {
        return (byte) (packed >>> (16 - 8 * axis));
    }

    /**
     * The glow phase offset (0 to {@link #PHASES} - 1) of {@code face} on a block whose multiblock centre lies at the
     * packed offset {@code centre}: its face centre's distance from the multiblock's centre, in steps of half a block.
     * Faces further out start their wave later, so crests roll outward through the machine on the one atlas clock.
     */
    public static int phase(int centre, Direction face) {
        // In half blocks: face centre (half a block along the normal) minus the multiblock centre.
        int x = face.getStepX() - centreAxis(centre, 0);
        int y = face.getStepY() - centreAxis(centre, 1);
        int z = face.getStepZ() - centreAxis(centre, 2);
        double blocks = Math.sqrt(x * x + y * y + z * z) / 2.0;
        return (int) Math.round(blocks * STEPS_PER_BLOCK) % PHASES;
    }

    private static int clamp(int halfBlocks) {
        return Math.clamp(halfBlocks, -MAX_HALF_BLOCKS, MAX_HALF_BLOCKS);
    }
}
