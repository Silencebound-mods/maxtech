package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiStack;
import dev.silencebound.maxtech.lib.neoforge.compat.emi.MachineEmiCategory;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.machine.StorageMachineRecipe;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.ClientStorageRecipes;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.StorageRecipeViews;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Storage's processing machines on EMI: one category per machine with its recipes (Lib's {@link MachineEmiCategory}
 * over Storage's own recipe class, the counterpart of {@code StorageMachineJeiCategory}), the machines as workstations,
 * the fuel generator on EMI's fuel page and the crafter on the crafting, stonecutting and smithing pages.
 */
final class EmiMachineCategories {
    private EmiMachineCategories() {
    }

    static void register(EmiRegistry registry) {
        register(registry, ClientStorageRecipes::of);
    }

    static void register(EmiRegistry registry,
            Function<MachineKind, List<RecipeHolder<StorageMachineRecipe>>> recipes) {
        for (StorageRecipeViews.Category view : StorageRecipeViews.categories()) {
            MachineKind kind = view.kind();
            List<RecipeHolder<StorageMachineRecipe>> sorted = recipes.apply(kind).stream()
                    .sorted(Comparator.comparing(holder -> holder.id())).toList();
            boolean research = false;
            for (RecipeHolder<StorageMachineRecipe> holder : sorted) {
                research |= holder.value().research().isPresent();
            }
            Item item = MachineContent.block(kind).asItem();
            EmiStack machine = EmiStack.of(item);
            MachineEmiCategory category = new MachineEmiCategory(view.id(), Component.translatable(view.titleKey()),
                    machine, StorageRecipeViews.shape(kind), research,
                    mode -> Component.translatable(kind.modeKey(mode)));
            registry.addCategory(category);
            registry.addWorkstation(category, machine);
            for (RecipeHolder<StorageMachineRecipe> holder : sorted) {
                registry.addRecipe(category.recipe(holder.id(), StorageRecipeViews.view(holder.value())));
            }
        }
        // The generator burns anything with a furnace burn time, so EMI's fuel page lists its fuels.
        registry.addWorkstation(VanillaEmiRecipeCategories.FUEL,
                EmiStack.of(MachineContent.block(MachineKind.FUEL_GENERATOR).asItem()));
        // The crafter crafts its crafting, stonecutting and smithing patterns itself.
        EmiStack crafter = EmiStack.of(CrafterContent.CRAFTER.get().asItem());
        registry.addWorkstation(VanillaEmiRecipeCategories.CRAFTING, crafter);
        registry.addWorkstation(VanillaEmiRecipeCategories.STONECUTTING, crafter);
        registry.addWorkstation(VanillaEmiRecipeCategories.SMITHING, crafter);
    }
}
