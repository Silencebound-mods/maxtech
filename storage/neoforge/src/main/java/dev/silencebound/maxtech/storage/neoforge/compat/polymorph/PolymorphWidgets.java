package dev.silencebound.maxtech.storage.neoforge.compat.polymorph;

import com.illusivesoulworks.polymorph.api.client.widgets.PlayerRecipesWidget;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletMenu;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jspecify.annotations.Nullable;

/** Draws Polymorph's recipe selector beside the result slot of the crafting terminal and the crafting tablet. */
final class PolymorphWidgets {
    private PolymorphWidgets() {
    }

    static void register() {
        com.illusivesoulworks.polymorph.api.client.PolymorphWidgets.getInstance()
                .registerWidget(PolymorphWidgets::create);
    }

    private static @Nullable PlayerRecipesWidget create(AbstractContainerScreen<?> screen) {
        if (screen.getMenu() instanceof TerminalMenu menu && menu.craftingPanel() != null) {
            return new PlayerRecipesWidget(screen, menu.getSlot(TerminalMenu.RESULT_SLOT));
        }
        if (screen.getMenu() instanceof CraftingTabletMenu menu) {
            return new PlayerRecipesWidget(screen, menu.getSlot(0));
        }
        return null;
    }
}
