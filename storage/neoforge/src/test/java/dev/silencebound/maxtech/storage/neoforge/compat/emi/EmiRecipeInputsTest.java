package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * {@link EmiRecipeInputs}: what EMI's fill button sends for a recipe, over fake recipes (inside FML for the
 * registries). The pattern terminal's draft, the crafting grid's cells and the terminal's shortfall inputs all come
 * from the recipe's ingredients and outputs.
 */
class EmiRecipeInputsTest {
    private static final EmiRecipeCategory CRAFTING = new EmiRecipeCategory(
            ResourceLocation.withDefaultNamespace("crafting"), (graphics, x, y, delta) -> {
            });

    /** A recipe with the given inputs and outputs; it draws nothing. */
    private record Fake(List<EmiIngredient> inputs, List<EmiStack> outputs) implements EmiRecipe {
        @Override
        public EmiRecipeCategory getCategory() {
            return CRAFTING;
        }

        @Override
        public @Nullable ResourceLocation getId() {
            return null;
        }

        @Override
        public List<EmiIngredient> getInputs() {
            return inputs;
        }

        @Override
        public List<EmiStack> getOutputs() {
            return outputs;
        }

        @Override
        public @Nullable RecipeHolder<?> getBackingRecipe() {
            return null; // the default looks the id up in the client's level
        }

        @Override
        public int getDisplayWidth() {
            return 0;
        }

        @Override
        public int getDisplayHeight() {
            return 0;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
        }
    }

    /** Two kinds of planks as one ingredient (a tag ingredient needs a client world even to be built). */
    private static EmiIngredient planks() {
        return EmiIngredient.of(List.of(EmiStack.of(Items.OAK_PLANKS), EmiStack.of(Items.BIRCH_PLANKS)));
    }

    /** The stick recipe: two planks above each other in the middle column, shaped recipes padded to three columns. */
    private static Fake sticks() {
        EmiStack none = EmiStack.EMPTY;
        EmiIngredient planks = planks();
        return new Fake(List.of(none, planks, none, none, planks, none, none, none, none),
                List.of(EmiStack.of(Items.STICK, 4)));
    }

    @Test
    void aCraftingRecipeBecomesAProcessingDraftWithItsInputsAndOutput() {
        PatternTransfer draft = EmiRecipeInputs.pattern(7, sticks());
        assertEquals(7, draft.containerId());
        assertEquals(2, draft.inputs().size(), "the two plank slots, the empty ones left out");
        PatternTransfer.Entry input = draft.inputs().get(0);
        assertEquals(Optional.empty(), input.tag(), "a plain list of stacks names no tag");
        assertEquals(1, input.amount());
        assertTrue(input.key().key() instanceof ItemKey, "an item key");
        assertEquals(1, draft.outputs().size());
        assertEquals(ItemKey.of(Items.STICK), draft.outputs().get(0).key().key());
        assertEquals(4, draft.outputs().get(0).amount());
    }

    @Test
    void aFluidIngredientKeepsItsAmountInTheDraft() {
        Fake recipe = new Fake(List.of(EmiStack.of(Fluids.WATER, 250), EmiStack.of(Items.SAND, 2)),
                List.of(EmiStack.of(Items.CLAY_BALL, 2)));
        PatternTransfer draft = EmiRecipeInputs.pattern(1, recipe);
        assertEquals(FluidKey.of(Fluids.WATER), draft.inputs().get(0).key().key());
        assertEquals(250, draft.inputs().get(0).amount());
        assertEquals(2, draft.inputs().get(1).amount());
    }

    @Test
    void gridCellsKeepTheRecipesLayoutWithEmptyCellsEmpty() {
        List<List<ItemStack>> cells = EmiRecipeInputs.gridCells(sticks());
        assertEquals(9, cells.size());
        assertTrue(cells.get(0).isEmpty());
        assertTrue(cells.get(1).size() > 1, "every plank is acceptable in the cell");
        assertTrue(cells.get(1).get(0).is(Items.OAK_PLANKS));
        assertTrue(cells.get(4).size() > 1);
        assertTrue(cells.get(8).isEmpty());
    }

    @Test
    void shortfallInputsListEveryCandidateWithTheNeededAmount() {
        Fake recipe = new Fake(List.of(EmiStack.of(Items.IRON_INGOT, 3), planks()), List.of(EmiStack.of(Items.BUCKET)));
        var inputs = EmiRecipeInputs.shortfallInputs(recipe);
        assertEquals(2, inputs.size());
        assertEquals(List.of(StorageKeys.of(ItemKey.of(Items.IRON_INGOT))), inputs.get(0).candidates());
        assertEquals(3, inputs.get(0).need());
        assertTrue(inputs.get(1).candidates().size() > 1, "either plank satisfies the input");
        assertEquals(1, inputs.get(1).need());
    }
}
