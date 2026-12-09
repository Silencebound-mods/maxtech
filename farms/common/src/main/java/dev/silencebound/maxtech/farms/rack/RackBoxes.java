package dev.silencebound.maxtech.farms.rack;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Boxes of the rack blocks in pixels: the shapes the blocks use and the bounds the generated models must stay inside
 * (the boxes are plain numbers, so a JUnit test can read them without a game).
 */
public final class RackBoxes {
    /** A box in pixels. */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1) {
        /** The box as a shape. */
        public VoxelShape shape() {
            return Block.box(x0, y0, z0, x1, y1, z1);
        }
    }

    /** The soil tray: a base and its rim, six pixels high. */
    public static final Box TRAY = new Box(0, 0, 0, 16, 6, 16);
    /** How far a lamp strip stands out of the tray's or the controller's side, in pixels. */
    public static final double LAMP_RELIEF = 0.25;
    /**
     * One of the frame's four corner legs, at the north-west corner (the others mirror it), in the upper half's block:
     * from its foot up to the shelf. The tray's half carries the leg's lower part, from the rim up.
     */
    public static final Box LEG = new Box(0, 0, 0, 2, 14, 2);
    /** The top shelf at the top of the upper half; the next unit stands on it. */
    public static final Box SHELF = new Box(0, 14, 0, 16, 16, 16);
    /** The frame's beams over the aisle cell east of a unit, at the shelf's height; the other sides rotate it. */
    public static final Box BEAM_EAST = new Box(16, 14, 0, 32, 16, 16);
    /** The grow light under the shelf, at the top of the plant's room. */
    public static final Box LIGHT = new Box(2, 13.75, 2, 14, 14, 14);
    /** The catwalk's plate. */
    public static final Box PLATE = new Box(0, 0, 0, 16, 3, 16);
    /** The catwalk's railing on its north side, as the outline; the collision is taller. */
    public static final Box RAIL = new Box(0, 3, 0, 16, 14, 2);
    /** How high a catwalk's railing stops a player, in pixels. */
    public static final double RAIL_COLLISION_TOP = 24;
    /** The ladder facing north: a slab against its south edge. */
    public static final Box LADDER = new Box(0, 0, 13, 16, 16, 16);

    private RackBoxes() {
    }
}
