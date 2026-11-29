package dev.silencebound.maxtech.lib.client.tooltip;

import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What a hovered tooltip compares with: the stack the player holds, set before each gathering. The held stack's tooltip
 * is built only when a hovered layout asks for it, and kept until the held stack's item or components change, so
 * holding a cell over a grid of cells builds its tooltip once. Render thread.
 */
public final class HeldComparison implements RichTooltips.Comparing {
    private final Function<ItemStack, List<Component>> tooltipLines;
    private ItemStack hovered = ItemStack.EMPTY;
    private ItemStack held = ItemStack.EMPTY;
    private ItemStack built = ItemStack.EMPTY;
    private @Nullable TooltipLayout layout;
    private Component name = Component.empty();

    /** {@code tooltipLines} gives a stack's tooltip lines, as the client builds them for a hovered stack. */
    public HeldComparison(Function<ItemStack, List<Component>> tooltipLines) {
        this.tooltipLines = tooltipLines;
    }

    /** The next gathering is for {@code hovered} while the player holds {@code held} (empty for nothing). */
    public void set(ItemStack hovered, ItemStack held) {
        this.hovered = hovered;
        this.held = held;
    }

    // Identity on purpose: hovering the held stack itself compares with nothing.
    @SuppressWarnings("ReferenceEquality")
    @Override
    public @Nullable TooltipLayout other() {
        if (held.isEmpty() || held == hovered) {
            return null;
        }
        if (built.isEmpty() || !ItemStack.isSameItemSameComponents(built, held)) {
            built = held.copy();
            name = held.getHoverName();
            layout = layoutIn(tooltipLines.apply(held));
        }
        return layout;
    }

    @Override
    public Component otherName() {
        return name;
    }

    /** The first layout whose lines start among {@code lines}; null for none. */
    static @Nullable TooltipLayout layoutIn(List<Component> lines) {
        for (Component line : lines) {
            TooltipLayout found = RichTooltips.find(line);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
