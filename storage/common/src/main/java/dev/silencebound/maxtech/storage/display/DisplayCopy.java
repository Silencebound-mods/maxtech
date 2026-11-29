package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Copying a display's settings with the display copier ({@code tool.copier}) and pasting them on a whole wall. The
 * settings are kept in the tool's item like a panel item's ({@code display_settings}), so a copied display survives
 * logging out and can be pasted anywhere. The server checks full access on every panel it reads or changes.
 */
public final class DisplayCopy {
    private DisplayCopy() {
    }

    /**
     * What {@link #paste} did.
     *
     * @param changed
     *            panels whose settings differed and were set
     * @param denied
     *            panels left alone for lack of full access
     */
    public record Result(int changed, int denied) {
    }

    /** The settings {@code tool} holds, or null for none. */
    public static @Nullable DisplaySettings stored(ItemStack tool) {
        return DisplayItems.read(tool);
    }

    /** Stores {@code panel}'s settings in {@code tool}; false without full access to the panel. */
    public static boolean copy(Player player, DisplayPanelBlockEntity panel, ItemStack tool) {
        if (!NetworkAccess.canConfigure(player, panel)) {
            return false;
        }
        tool.set(ModDataComponents.DISPLAY_SETTINGS.get(), panel.settings());
        return true;
    }

    /**
     * Gives every panel of the wall {@code target} belongs to the settings {@code tool} holds, except the panels the
     * player has no full access to. Server thread.
     */
    public static Result paste(Player player, ServerLevel level, DisplayPanelBlockEntity target, ItemStack tool) {
        DisplaySettings settings = stored(tool);
        if (settings == null) {
            return new Result(0, 0);
        }
        List<DisplayPanelBlockEntity> panels = DisplayWalls.connected(level, target);
        int changed = 0;
        int denied = 0;
        for (DisplayPanelBlockEntity panel : panels) {
            if (!NetworkAccess.canConfigure(player, panel)) {
                denied++;
            } else {
                if (!panel.settings().equals(settings)) {
                    changed++;
                }
                panel.setSettings(settings);
            }
        }
        return new Result(changed, denied);
    }
}
