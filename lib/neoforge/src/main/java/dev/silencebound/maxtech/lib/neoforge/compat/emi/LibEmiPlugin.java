package dev.silencebound.maxtech.lib.neoforge.compat.emi;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.neoforge.client.ScreenSettingsClient;
import dev.silencebound.maxtech.lib.neoforge.compat.viewer.ClientMachineRecipes;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.lib.viewer.RecipeViewText;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Lib's EMI plugin: one category for every type registered with {@link MachineRecipeViews}, with the type's machine as
 * icon and workstation, so a mod defines a machine recipe type and gets its EMI page without EMI code of its own (the
 * counterpart of {@code LibJeiPlugin}). It also keeps EMI's lists clear of the side tabs of MaxTech screens. EMI finds
 * it by its annotation and loads it only when EMI is installed.
 */
@EmiEntrypoint
public final class LibEmiPlugin implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        register(registry, MachineRecipeViews.entries(), ClientMachineRecipes::of);
        // Keeps EMI's lists clear of a MaxTech screen's side tab column and open flyout.
        registry.addGenericExclusionArea((screen, add) -> {
            for (Rect2i area : ScreenSettingsClient.tabAreasOf(screen)) {
                add.accept(new Bounds(area.getX(), area.getY(), area.getWidth(), area.getHeight()));
            }
        });
    }

    /** The registration over the given types and their recipes, so a test can drive it without a client. */
    static void register(EmiRegistry registry, List<MachineRecipeViews.Entry> entries,
            Function<MachineRecipeType, List<RecipeHolder<MachineRecipe>>> recipes) {
        for (MachineRecipeViews.Entry entry : entries) {
            MachineRecipeType type = entry.type();
            EmiStack machine = EmiStack.of(entry.machine().get().asItem());
            MachineEmiCategory category = new MachineEmiCategory(type.id(),
                    Component.translatable(RecipeViewText.titleKey(type.id())), machine, type.shape(), false,
                    mode -> modeName(type, mode));
            registry.addCategory(category);
            registry.addWorkstation(category, machine);
            List<RecipeHolder<MachineRecipe>> sorted = recipes.apply(type).stream()
                    .sorted(Comparator.comparing(holder -> holder.id())).toList();
            for (RecipeHolder<MachineRecipe> holder : sorted) {
                registry.addRecipe(
                        category.recipe(holder.id(), MachineRecipeView.of(entry.adjuster().apply(holder.value()))));
            }
        }
    }

    /** {@code recipe_category.<ns>.<path>.mode.<mode>}, or the mode id itself without a lang entry. */
    private static Component modeName(MachineRecipeType type, String mode) {
        return Component.translatableWithFallback(RecipeViewText.titleKey(type.id()) + ".mode." + mode, mode);
    }
}
