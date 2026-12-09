package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * The level's side of {@link RackScan}: what a cell holds, read from block states only (never a chunk load: a cell in
 * an unloaded chunk is {@link RackScan.Cell#UNLOADED}), and the event a rack block's placing or breaking sends to the
 * controllers it may concern. Racks are walked on these events only, never per tick. Server thread only.
 */
public final class SoilRacks {
    private SoilRacks() {
    }

    /**
     * Whether the chunk at {@code pos} is loaded now, without loading it: a look change written while its chunk unloads
     * would load the chunk again.
     */
    static boolean isChunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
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
            Block block = level.getBlockState(at).getBlock();
            if (block instanceof SoilTrayBlock) {
                return RackScan.Cell.TRAY;
            }
            if (block instanceof RackPostBlock) {
                return RackScan.Cell.POST;
            }
            return block instanceof SoilRackControllerBlock ? RackScan.Cell.CONTROLLER : RackScan.Cell.NONE;
        };
    }

    /**
     * A rack block was placed or broken at {@code pos}: every controller joined to the blocks beside it looks at its
     * rack again on its next use. A walk from each side is bounded one block beyond the most a formed rack can have.
     */
    static void blockChanged(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        int limit = RackScan.blockLimit(FarmsServerConfig.cropsMaxPlotsPerRack()) + 1;
        LongArrayList controllers = RackScan.controllersNear(cells(level), pos.asLong(), limit);
        for (int i = 0; i < controllers.size(); i++) {
            if (level.getBlockEntity(BlockPos.of(controllers.getLong(i))) instanceof SoilRackControllerBlockEntity c) {
                c.markRackDirty();
            }
        }
    }
}
