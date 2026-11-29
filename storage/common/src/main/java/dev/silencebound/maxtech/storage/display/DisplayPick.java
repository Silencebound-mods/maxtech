package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.bulk.BulkDriveBlockEntity;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.energy.EnergyCellBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.TeamBudget;
import dev.silencebound.maxtech.storage.sensor.MachineReader;
import dev.silencebound.maxtech.storage.world.WorldActors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * Point and pick (the display copier's pick mode): works out what a display should show for the block a player clicked.
 * A drive shows the network's bytes, an energy cell its stored power, and a block with items, fluids, energy or a lit
 * state is read where it stands ({@link DisplaySettings#target()}) as the block behind a screen would be. The rest of
 * the display's settings (colour, window, text) stay. Server thread.
 */
public final class DisplayPick {
    private DisplayPick() {
    }

    /**
     * Whether {@code player} may use the block at {@code pos} as the claim and protection mods see it (the loader's
     * right-click event, as a device's use of a block is checked); always with {@code claims.enabled} off.
     */
    public static boolean mayUse(ServerLevel level, Player player, BlockPos pos) {
        if (!StorageServerConfig.CLAIMS_ENABLED.getAsBoolean() || !(player instanceof ServerPlayer actor)) {
            return true;
        }
        return WorldActors.get().mayUse(level, pos, Direction.UP, actor);
    }

    /** Whether {@code clicked} is within {@code display.pickRange} blocks of {@code display}. */
    public static boolean inRange(DisplayPanelBlockEntity display, BlockPos clicked) {
        int range = StorageServerConfig.DISPLAY_PICK_RANGE.getAsInt();
        return clicked.distSqr(display.getBlockPos()) <= (long) range * range;
    }

    /**
     * The settings {@code display} gets for {@code clicked}, or null when there is nothing to show there (air, a plain
     * block, a block the display's owner may not read).
     */
    public static @Nullable DisplaySettings resolve(ServerLevel level, DisplayPanelBlockEntity display,
            BlockPos clicked) {
        DisplaySettings base = display.settings().withTarget(null);
        BlockEntity entity = level.getBlockEntity(clicked);
        if (entity instanceof DriveBlockEntity || entity instanceof BulkDriveBlockEntity) {
            return DisplayPreset.STORAGE_USAGE.apply(base);
        }
        if (entity instanceof EnergyCellBlockEntity) {
            return DisplayPreset.POWER.apply(base);
        }
        MachineReader reader = new MachineReader(() -> {
        });
        try {
            // Read from above the block, as a device standing on it would (and as the screen will read it).
            if (!reader.refresh(level, clicked.above().asLong(), Direction.DOWN, display.ownerRecord(),
                    TeamBudget.team(level, display), level.getGameTime(), 0)) {
                return null;
            }
            AttachedBlock.Kind kind = AttachedBlock.kind(reader, level.getBlockState(clicked));
            if (kind == AttachedBlock.Kind.NONE) {
                return null;
            }
            DisplaySettings fit = AttachedBlock.settingsFor(kind);
            return base.withSource(fit.source()).withMode(fit.mode()).withTarget(clicked);
        } finally {
            reader.close();
        }
    }
}
