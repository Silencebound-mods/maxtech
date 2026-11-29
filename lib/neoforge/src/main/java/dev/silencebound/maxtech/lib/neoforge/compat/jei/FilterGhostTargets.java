package dev.silencebound.maxtech.lib.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.client.menu.ToolkitScreen;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/**
 * JEI's items dragged onto the ghost slots of a toolkit screen's filter nodes: the item (with its components) is named
 * in the slot on the server. Only the key travels; no item moves. Other ingredients (fluids) have no targets.
 */
@SuppressWarnings("rawtypes") // JEI registers handlers by screen class; ToolkitScreen's type argument is the host
final class FilterGhostTargets implements IGhostIngredientHandler<ToolkitScreen> {
    @Override
    public <I> List<Target<I>> getTargetsTyped(ToolkitScreen gui, ITypedIngredient<I> ingredient, boolean doStart) {
        List<Target<I>> targets = new ArrayList<>();
        if (!(ingredient.getIngredient() instanceof ItemStack stack) || stack.isEmpty()) {
            return targets;
        }
        List<ToolkitScreen.FilterTarget> slots = gui.filterTargets();
        for (ToolkitScreen.FilterTarget slot : slots) {
            targets.add(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return slot.area();
                }

                @Override
                public void accept(I dropped) {
                    if (dropped instanceof ItemStack item && !item.isEmpty()) {
                        gui.dropOnFilter(slot, ItemKey.of(item));
                    }
                }
            });
        }
        return targets;
    }

    @Override
    public void onComplete() {
    }
}
