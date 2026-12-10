package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The level-side helpers every rack kind ({@link RackController}) shares: whether a chunk is loaded without loading it,
 * and the event a rack block's placing or breaking sends to the controllers it may concern. Server thread only.
 */
public final class Racks {
    private Racks() {
    }

    /**
     * Whether the chunk at {@code pos} is loaded now, without loading it: a look change written while its chunk unloads
     * would load the chunk again.
     */
    public static boolean isChunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /**
     * A rack block was placed or broken at {@code pos}: every controller linked to the cells a rack block there links
     * to (through {@code cells}, with aisles of up to {@code aisle}) looks at its rack again on its next use. A walk
     * from each linked cell is bounded one block beyond the most a formed rack of {@code maxPlots} plots can have.
     */
    public static void markControllersNear(Level level, BlockPos pos, RackScan.Cells cells, int maxPlots, int aisle) {
        markControllersNear(level, pos, cells, maxPlots, aisle, false);
    }

    /** As {@link #markControllersNear(Level, BlockPos, RackScan.Cells, int, int)}, with diagonal controllers. */
    public static void markControllersNear(Level level, BlockPos pos, RackScan.Cells cells, int maxPlots, int aisle,
            boolean diagonal) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        int limit = RackScan.blockLimit(maxPlots) + 1;
        LongArrayList controllers = RackScan.controllersNear(cells, pos.asLong(), limit, aisle, diagonal);
        for (int i = 0; i < controllers.size(); i++) {
            if (level.getBlockEntity(BlockPos.of(controllers.getLong(i))) instanceof RackController<?> c) {
                c.markRackDirty();
            }
        }
    }
}
