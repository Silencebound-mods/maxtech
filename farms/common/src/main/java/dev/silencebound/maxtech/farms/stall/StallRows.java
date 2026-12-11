package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.breeding.BridgeCells;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.Racks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The level's side of a stall row's {@link RackScan}: a stall's lower front block is a plot cell, the block above it
 * the plot's frame cell, a wide stall's second front column filler cells, its back blocks no cell at all, a Gene Bridge
 * cell's halves a bridge and a filler cell ({@link BridgeCells}), and the controller the controller cell, read from
 * block states only (never a chunk load: a cell in an unloaded chunk is {@link RackScan.Cell#UNLOADED}). The forming
 * rule is the soil rack's, with the {@code animals.*} caps. Server thread only.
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
                if (!StallBlock.isFront(state)) {
                    return RackScan.Cell.NONE;
                }
                int height = StallBlock.level(state);
                if (StallBlock.side(state) > 0) {
                    // The second column of a wide stall links the row across it but is no plot.
                    return height <= 1 ? RackScan.Cell.FILLER : RackScan.Cell.NONE;
                }
                return height == 0 ? RackScan.Cell.TRAY : height == 1 ? RackScan.Cell.FRAME : RackScan.Cell.NONE;
            }
            if (state.getBlock() instanceof GeneBridgeBlock) {
                return BridgeCells.cellOf(state);
            }
            return state.getBlock() instanceof StallRowControllerBlock ? RackScan.Cell.CONTROLLER : RackScan.Cell.NONE;
        };
    }

    /** A stall row block was placed or broken at {@code pos}: the controllers it may concern look again. */
    public static void blockChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        Racks.markControllersNear(level, pos, cells(level), FarmsServerConfig.animalsMaxStallsPerRow(),
                FarmsServerConfig.animalsMaxAisleWidth(), true);
    }

    /** How far into the row {@link #stallBehind} looks for a stall. */
    public static final int BEHIND_REACH = 8;

    /**
     * The stall behind the row block at {@code clicked} that a player used on face {@code face} (A4, as the soil rack):
     * the stall itself for either half; else the first stall of a formed row found stepping from the block away from
     * the player (against {@code face}) up to {@link #BEHIND_REACH} blocks, so the controller's side opens the stall
     * beside it, ignoring the stalls of other rows. Null when there is none. Reads loaded block entities only. Server
     * thread.
     */
    public static @Nullable StallBlockEntity stallBehind(Level level, BlockPos clicked, Direction face) {
        if (level.getBlockEntity(
                StallBlock.stallPos(level.getBlockState(clicked), clicked)) instanceof StallBlockEntity stall) {
            return stall;
        }
        StallRowControllerBlockEntity own = level.getBlockEntity(clicked) instanceof StallRowControllerBlockEntity c
                ? c
                : null;
        BlockPos.MutableBlockPos at = clicked.mutable();
        for (int i = 1; i <= BEHIND_REACH; i++) {
            at.move(face.getOpposite());
            if (level.isLoaded(at) && level.getBlockEntity(at) instanceof StallBlockEntity stall && stall.rack() != null
                    && (own == null || stall.rack() == own)) {
                return stall;
            }
        }
        return null;
    }

    /**
     * A player used a row block with an empty hand: opens the row's screen on the stall behind it, or the controller's
     * on its overview when there is none behind it; shows the status in the action bar when the block is in no formed
     * row. Server thread.
     */
    static void open(Level level, BlockPos clicked, Direction face, Player player) {
        if (!(player instanceof ServerPlayer server)) {
            return;
        }
        StallBlockEntity stall = stallBehind(level, clicked, face);
        StallRowControllerBlockEntity row = stall == null ? null : stall.rack();
        if (row == null && level.getBlockEntity(clicked) instanceof StallRowControllerBlockEntity controller) {
            row = controller;
            stall = null;
        }
        if (row != null && (stall == null || row.isFormed())) {
            StallRowMenu.open(server, row, stall, clicked);
        } else if (stall != null) {
            player.displayClientMessage(stall.statusLine(), true);
        } else {
            player.displayClientMessage(Component.translatable(StallStatus.NO_ROW.translationKey()), true);
        }
    }
}
