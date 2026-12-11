package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.rack.RackController;
import dev.silencebound.maxtech.farms.rack.RackPlot;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Gene Bridge cells in soil racks and stall rows (FM7 item 4, owner 2026-12-11, M2 and open choice 7a): a bridge placed
 * beside a plot's floor block becomes a two-block cell ({@link BridgeHalf}). The rack walk takes the cell as part of
 * the rack but not as a plot ({@link RackScan.Cell#BRIDGE}, the upper half a filler), so it counts for no plot limit
 * and no zone. The cell breeds the two plots on its opposite faces along the row on its layer: two trays, or the floor
 * blocks of two stalls' fronts (either column of a big stall), both of the cell's own formed rack. Reads present chunks
 * only. Server thread only.
 */
public final class BridgeCells {
    /** The pairs of opposite faces a cell looks at, in order: along x, then along z. */
    static final Direction[][] ROW_AXES = {{Direction.WEST, Direction.EAST}, {Direction.NORTH, Direction.SOUTH}};

    private BridgeCells() {
    }

    /** What a bridge block in {@code state} is for a rack walk: a cell's lower half, its upper half, or nothing. */
    public static RackScan.Cell cellOf(BlockState state) {
        BridgeHalf half = state.getValue(GeneBridgeBlock.HALF);
        return half == BridgeHalf.LOWER
                ? RackScan.Cell.BRIDGE
                : half == BridgeHalf.UPPER ? RackScan.Cell.FILLER : RackScan.Cell.NONE;
    }

    /**
     * Whether {@code state}, one step {@code side} from a bridge, is a plot's floor block a cell there breeds from: a
     * tray, or the floor block of a stall's front whose row runs along {@code side}'s axis.
     */
    static boolean isPlotFloor(BlockState state, Direction side) {
        if (state.getBlock() instanceof SoilTrayBlock) {
            return SoilTrayBlock.isLower(state);
        }
        return state.getBlock() instanceof StallBlock && StallBlock.isLower(state) && StallBlock.isFront(state)
                && StallBlock.sideStep(state.getValue(StallBlock.FACING)).getAxis() == side.getAxis();
    }

    /** Whether a bridge placed at {@code pos} stands beside a plot's floor block, so it is placed as a cell. */
    static boolean besidePlot(Level level, BlockPos pos) {
        for (Direction[] pair : ROW_AXES) {
            for (Direction side : pair) {
                if (isPlotFloor(level.getBlockState(pos.relative(side)), side)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The plot whose floor block is one step {@code side} from the cell at {@code cell}, or null. */
    static @Nullable RackPlot<?> plotBeside(Level level, BlockPos cell, Direction side) {
        BlockPos pos = cell.relative(side);
        if (!Conduits.isChunkPresent(level, pos.getX(), pos.getZ())) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        if (!isPlotFloor(state, side)) {
            return null;
        }
        BlockPos plot = state.getBlock() instanceof StallBlock ? StallBlock.stallPos(state, pos) : pos;
        return level.getBlockEntity(plot) instanceof RackPlot<?> found && !found.isRemoved() ? found : null;
    }

    /**
     * The rack controllers of the plots beside a cell at {@code cell} look at their racks again: a cell that loads
     * after them joins their rack and its lab.
     */
    static void cellLoaded(Level level, BlockPos cell) {
        for (Direction[] pair : ROW_AXES) {
            for (Direction side : pair) {
                RackPlot<?> plot = plotBeside(level, cell, side);
                RackController<?> rack = plot == null ? null : plot.rack();
                if (rack != null) {
                    rack.markRackDirty();
                }
            }
        }
    }
}
