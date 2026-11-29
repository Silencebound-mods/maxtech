package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * A screen's settings in its item, the same for the panel block and the part: {@code maxtech_storage:display_settings},
 * written only when they differ from a new panel's so fresh panels stack.
 */
public final class DisplayItems {
    private DisplayItems() {
    }

    /** The settings {@code components} carry, or null for a fresh item. */
    static @Nullable DisplaySettings read(DataComponentHolder components) {
        return components.get(ModDataComponents.DISPLAY_SETTINGS.get());
    }

    /** Puts {@code settings} on {@code stack}, or nothing for the defaults. */
    static void write(ItemStack stack, DisplaySettings settings) {
        if (!settings.equals(DisplaySettings.DEFAULT)) {
            stack.set(ModDataComponents.DISPLAY_SETTINGS.get(), settings);
        }
    }

    /** The tooltip summary: the mode and source the screen shows. */
    public static void appendTooltip(ItemStack stack, Consumer<Component> lines) {
        DisplaySettings settings = read(stack);
        if (settings == null) {
            return;
        }
        lines.accept(Component
                .translatable(DisplayContent.SHOWS_KEY, Component.translatable(settings.source().translationKey()),
                        Component.translatable(settings.mode().translationKey()))
                .withStyle(ChatFormatting.GRAY));
    }

    /** The panel block's item, with the settings summary in its tooltip. */
    public static class PanelItem extends BlockItem {
        public PanelItem(Block block, Item.Properties properties) {
            super(block, properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> portLines,
                TooltipFlag flag) {
            Consumer<Component> lines = portLines::add;
            super.appendHoverText(stack, context, portLines, flag);
            appendTooltip(stack, lines);
        }
    }

    /**
     * The full-block display's item. Crafting it back into a panel (a shapeless recipe) leaves the casing it was made
     * with in the grid.
     */
    public static final class FullItem extends PanelItem {
        public FullItem(Block block, Item.Properties properties) {
            super(block, properties);
        }

        @Override
        public boolean hasCraftingRemainingItem(net.minecraft.world.item.ItemStack stack) {
            return true;
        }

        @Override
        public net.minecraft.world.item.ItemStack getCraftingRemainingItem(net.minecraft.world.item.ItemStack stack) {
            return new net.minecraft.world.item.ItemStack(CellContent.SMALL_CELL_CASING.get());
        }
    }
}
