package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import net.minecraft.core.BlockPos;

/**
 * Where everything in the hall is, relative to the hall's origin (the hub's centre on top of the floor). The hub is one
 * pad square around the origin; rows of {@link #COLUMNS} pads run east-west, north of the hub for a mod on the north
 * side and south of it for one on the south side, row 0 nearest the hub. Every row has a walkway on its north side, at
 * the pads' fronts, and walkways along both ends. Pure maths; any thread.
 */
public final class HallLayout {
    /** Pads per row. */
    public static final int COLUMNS = 5;
    /** Distance from one pad to the next, walkway included. */
    public static final int STEP = PadTemplate.SIZE + PadTemplate.WALKWAY;
    /** Width of a row from the first pad's west edge to the last pad's east edge. */
    public static final int ROW_WIDTH = COLUMNS * PadTemplate.SIZE + (COLUMNS - 1) * PadTemplate.WALKWAY;
    /** The first pad's west edge, east of the origin. */
    public static final int ROW_X = -ROW_WIDTH / 2;
    /** Half the hub's size: the hub spans -{@code HUB} to {@code HUB} on x and z. */
    public static final int HUB = PadTemplate.SIZE / 2;
    /** The side north of the hub. */
    public static final int NORTH = -1;
    /** The side south of the hub. */
    public static final int SOUTH = 1;
    /** The menu lectern, north of the hub's centre. */
    public static final BlockPos LECTERN = new BlockPos(0, 0, -4);
    /** The centre of the 3 by 3 teleport-back pad in the hub's floor, south of the centre. */
    public static final BlockPos BACK_PAD = new BlockPos(0, -1, 4);
    /** The sign at the back pad. */
    public static final BlockPos BACK_SIGN = new BlockPos(0, 0, 6);
    /** The sign at the lectern. */
    public static final BlockPos MENU_SIGN = new BlockPos(1, 0, -4);

    private HallLayout() {
    }

    /** The pad-local origin offset of row {@code row} (from 0) on {@code side}: the z of its pads' front edge. */
    public static int rowZ(int side, int row) {
        if (side == NORTH) {
            return -HUB - PadTemplate.WALKWAY - PadTemplate.SIZE - row * STEP;
        }
        return HUB + 1 + PadTemplate.WALKWAY + row * STEP;
    }

    /** The offset from the hall origin of the pad in column {@code column} of row {@code row} on {@code side}. */
    public static BlockPos pad(int side, int row, int column) {
        return new BlockPos(ROW_X + column * STEP, 0, rowZ(side, row));
    }

    /** The offset of a row's header sign: on the walkway west of its first pad, at the pads' front. */
    public static BlockPos header(int side, int row) {
        return new BlockPos(ROW_X - 1, 0, rowZ(side, row) - 1);
    }

    /** The westmost x of the floor around the rows, walkway included. */
    public static int floorWest() {
        return ROW_X - PadTemplate.WALKWAY;
    }

    /** The eastmost x of the floor around the rows, walkway included. */
    public static int floorEast() {
        return ROW_X + ROW_WIDTH - 1 + PadTemplate.WALKWAY;
    }

    /** Whether the offset (x, z) from the hall origin lies on the hub's teleport-back pad. */
    public static boolean onBackPad(int x, int z) {
        return Math.abs(x - BACK_PAD.getX()) <= 1 && Math.abs(z - BACK_PAD.getZ()) <= 1;
    }
}
