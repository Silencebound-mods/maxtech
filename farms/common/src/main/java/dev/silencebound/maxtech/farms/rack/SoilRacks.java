package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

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

    /** How far into the rack {@link #plotBehind} looks for a tray. */
    public static final int BEHIND_REACH = 8;

    /**
     * The plot behind the rack block at {@code clicked} that a player used on face {@code face} (A4, owner 2026-12-09):
     * the tray itself for a tray; else the first tray of a formed rack found stepping from the block away from the
     * player (against {@code face}) up to {@link #BEHIND_REACH} blocks, looking at each cell and, on a sideways step,
     * the cell under it (a post stands in the room above its tray). So the side of a post opens the plot under it or
     * the next one inward, the top of a shelf the tray under it, its underside the tray above. Null when there is none.
     * Reads loaded block entities only. Server thread; also for the outline (FM5 item 3b).
     */
    public static @Nullable SoilTrayBlockEntity plotBehind(Level level, BlockPos clicked, Direction face) {
        if (level.getBlockEntity(clicked) instanceof SoilTrayBlockEntity tray) {
            return tray;
        }
        Direction step = face.getOpposite();
        BlockPos.MutableBlockPos at = clicked.mutable();
        for (int i = 0; i <= BEHIND_REACH; i++) {
            if (i > 0) {
                at.move(step);
            }
            SoilTrayBlockEntity found = formedTray(level, at);
            if (found != null) {
                return found;
            }
            if (step.getAxis().isHorizontal()) {
                found = formedTray(level, at.below());
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static @Nullable SoilTrayBlockEntity formedTray(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray
                && tray.rack() != null ? tray : null;
    }

    /**
     * A player used a rack block with an empty hand (A4): opens the rack screen on the plot behind it, or the
     * controller's on its overview when there is no plot behind it; shows the status in the action bar when the block
     * is in no formed rack. Server thread.
     */
    static void open(Level level, BlockPos clicked, Direction face, Player player) {
        if (!(player instanceof ServerPlayer server)) {
            return;
        }
        SoilTrayBlockEntity plot = plotBehind(level, clicked, face);
        SoilRackControllerBlockEntity rack = plot == null ? null : plot.rack();
        if (rack == null && level.getBlockEntity(clicked) instanceof SoilRackControllerBlockEntity controller) {
            rack = controller;
            plot = null;
        }
        if (rack != null && (plot == null || rack.isFormed())) {
            SoilRackMenu.open(server, rack, plot, clicked);
        } else if (plot != null) {
            player.displayClientMessage(plot.statusLine(), true);
        } else {
            player.displayClientMessage(Component.translatable(PlotStatus.NO_RACK.translationKey()), true);
        }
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
