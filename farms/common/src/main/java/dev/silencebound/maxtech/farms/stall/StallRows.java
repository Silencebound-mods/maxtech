package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.Racks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The level's side of a stall row's {@link RackScan}: a stall's lower half is a plot cell, its roof the plot's frame
 * cell and the controller the controller cell, read from block states only (never a chunk load: a cell in an unloaded
 * chunk is {@link RackScan.Cell#UNLOADED}). The forming rule is the soil rack's, with the {@code animals.*} caps.
 * Server thread only.
 */
public final class StallRows {
    private StallRows() {
    }

    /** A view of {@code level}'s cells for one scan; reuses one mutable position, so one scan at a time. */
    static RackScan.Cells cells(Level level) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return pos -> {
            at.set(pos);
            if (level.isOutsideBuildHeight(at)) {
                return RackScan.Cell.NONE;
            }
            if (!level.isLoaded(at)) {
                return RackScan.Cell.UNLOADED;
            }
            BlockState state = level.getBlockState(at);
            if (state.getBlock() instanceof StallBlock) {
                return StallBlock.isLower(state) ? RackScan.Cell.TRAY : RackScan.Cell.FRAME;
            }
            return state.getBlock() instanceof StallRowControllerBlock ? RackScan.Cell.CONTROLLER : RackScan.Cell.NONE;
        };
    }

    /** A stall row block was placed or broken at {@code pos}: the controllers it may concern look again. */
    static void blockChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        Racks.markControllersNear(level, pos, cells(level), FarmsServerConfig.animalsMaxStallsPerRow(),
                FarmsServerConfig.animalsMaxAisleWidth(), true);
    }
}
