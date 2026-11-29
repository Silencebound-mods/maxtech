package dev.silencebound.maxtech.storage.neoforge.compat.jei;

import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.neoforge.compat.jei.MachineJeiCategory;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import dev.silencebound.maxtech.storage.machine.StorageMachineRecipe;
import dev.silencebound.maxtech.storage.neoforge.compat.viewer.StorageRecipeViews;
import dev.silencebound.maxtech.storage.research.ResearchNode;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * One processing machine's JEI category: Lib's {@link MachineJeiCategory} over Storage's own recipe class, with the
 * mask marked as not consumed, outputs with their chance, the mode, and a line for the research a recipe needs.
 *
 * @param category
 *            Lib's page for the machine's recipes
 * @param machineItem
 *            the machine, the category's icon and catalyst
 */
record StorageMachineJeiCategory(MachineJeiCategory<StorageMachineRecipe> category, Item machineItem) {
    /**
     * The category of {@code view}'s machine; {@code research} says whether any of its recipes needs research, so the
     * page makes room for the line.
     */
    static StorageMachineJeiCategory of(StorageRecipeViews.Category view, boolean research, IGuiHelper guiHelper) {
        MachineKind kind = view.kind();
        Item machine = MachineContent.block(kind).asItem();
        MachineRecipeShape shape = new MachineRecipeShape(kind.inputs(), kind.catalysts(), kind.outputs(), 0, 0,
                kind.modes());
        return new StorageMachineJeiCategory(
                new MachineJeiCategory<>(RecipeType.createRecipeHolderType(view.id()),
                        Component.translatable(view.titleKey()), guiHelper.createDrawableItemLike(machine), shape,
                        research, StorageMachineJeiCategory::view, mode -> Component.translatable(kind.modeKey(mode))),
                machine);
    }

    RecipeType<RecipeHolder<StorageMachineRecipe>> holderType() {
        return category.holderType();
    }

    private static MachineRecipeView view(StorageMachineRecipe recipe) {
        return new MachineRecipeView(recipe.inputs(), List.of(), recipe.outputs(), List.of(), recipe.energyPerTick(),
                recipe.duration(), recipe.mode(), recipe.research().map(StorageMachineJeiCategory::researchNote));
    }

    private static Component researchNote(ResourceLocation research) {
        return Component.translatable(StorageRecipeViews.RESEARCH_KEY,
                Component.translatable(ResearchNode.unlockKey(research)));
    }
}
