package dev.silencebound.maxtech.lib.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.client.menu.ToolkitScreen;
import dev.silencebound.maxtech.lib.neoforge.client.ScreenSettingsClient;
import dev.silencebound.maxtech.lib.neoforge.compat.viewer.ClientMachineRecipes;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.lib.viewer.RecipeViewText;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Lib's JEI plugin: one category for every type registered with {@link MachineRecipeViews}, with the type's machine as
 * icon and catalyst, so a mod defines a machine recipe type and gets its JEI page without JEI code of its own. It also
 * takes items dragged onto the ghost slots of toolkit filter nodes ({@link FilterGhostTargets}). JEI finds it by its
 * annotation and loads it only when JEI is installed.
 */
@JeiPlugin
public final class LibJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = MaxtechLib.id("jei_plugin");

    private List<Entry> entries = List.of();

    private record Entry(MachineRecipeType type, RecipeType<RecipeHolder<MachineRecipe>> holderType, Item machine,
            List<RecipeHolder<MachineRecipe>> recipes) {
    }

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        List<Entry> built = new ArrayList<>();
        for (MachineRecipeViews.Entry view : MachineRecipeViews.entries()) {
            MachineRecipeType type = view.type();
            Item machine = view.machine().get().asItem();
            RecipeType<RecipeHolder<MachineRecipe>> holderType = RecipeType.createRecipeHolderType(type.id());
            List<RecipeHolder<MachineRecipe>> recipes = new ArrayList<>(ClientMachineRecipes.of(type));
            recipes.sort(Comparator.comparing(holder -> holder.id()));
            registration.addRecipeCategories(new MachineJeiCategory<MachineRecipe>(holderType,
                    Component.translatable(RecipeViewText.titleKey(type.id())),
                    registration.getJeiHelpers().getGuiHelper().createDrawableItemLike(machine), type.shape(), false,
                    recipe -> MachineRecipeView.of(view.adjuster().apply(recipe)), mode -> modeName(type, mode)));
            built.add(new Entry(type, holderType, machine, List.copyOf(recipes)));
        }
        entries = List.copyOf(built);
    }

    /** {@code recipe_category.<ns>.<path>.mode.<mode>}, or the mode id itself without a lang entry. */
    private static Component modeName(MachineRecipeType type, String mode) {
        return Component.translatableWithFallback(RecipeViewText.titleKey(type.id()) + ".mode." + mode, mode);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (Entry entry : entries) {
            registration.addRecipes(entry.holderType, entry.recipes);
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (Entry entry : entries) {
            registration.addRecipeCatalysts(entry.holderType, entry.machine);
        }
    }

    /**
     * Items dragged from JEI onto a toolkit screen's filter slots name themselves there; JEI's lists keep clear of the
     * side tab column and open flyout of every MaxTech container screen (JEI matches a handler's class with
     * {@code isInstance}, so one handler covers them all).
     */
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGenericGuiContainerHandler(AbstractContainerScreen.class,
                new IGuiContainerHandler<AbstractContainerScreen<?>>() {
                    @Override
                    public List<Rect2i> getGuiExtraAreas(AbstractContainerScreen<?> screen) {
                        return ScreenSettingsClient.tabAreasOf(screen);
                    }
                });
        registration.addGhostIngredientHandler(ToolkitScreen.class, new FilterGhostTargets());
    }
}
