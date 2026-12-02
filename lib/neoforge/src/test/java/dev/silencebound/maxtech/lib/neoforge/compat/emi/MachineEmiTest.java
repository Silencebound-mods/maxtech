package dev.silencebound.maxtech.lib.neoforge.compat.emi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceOutput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.lib.viewer.MachineRecipeView;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/**
 * Lib's EMI pages over a machine recipe type: {@link LibEmiPlugin} makes a category with a workstation for every
 * registered type, and {@link MachineEmiCategory#recipe} reads a recipe's items and fluids. Runs inside FML for the
 * registries; EMI's registry is a recording stand-in.
 */
class MachineEmiTest {
    private static final MachineRecipeType TYPE = MachineRecipeType.define("maxtech_lib", "emi_test",
            MachineRecipeShape.items(2, 1).withCatalysts(1).withTanks(1, 1));

    private static MachineRecipe recipe() {
        return new MachineRecipe(TYPE, Optional.empty(),
                List.of(new ItemInput(Ingredient.of(Items.IRON_INGOT), 3),
                        new ItemInput(Ingredient.of(Items.STICK), 1, false)),
                List.of(ResourceInput.of(new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER)), 250)),
                List.of(new ItemOutput(new ItemStackTemplate(Items.GOLD_INGOT, 2), 5000)),
                List.of(new ResourceOutput(new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.LAVA)), 100)), 20,
                40);
    }

    private static MachineEmiCategory category() {
        return new MachineEmiCategory(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "emi_test"),
                Component.literal("Test"), EmiStack.of(Items.FURNACE), TYPE.shape(), false, Component::literal);
    }

    @Test
    void aRecipeShowsItsInputsCatalystsAndOutputs() {
        EmiRecipe page = category().recipe(ResourceLocation.fromNamespaceAndPath("maxtech_lib", "r"),
                MachineRecipeView.of(recipe()));
        List<EmiIngredient> inputs = page.getInputs();
        assertEquals(2, inputs.size(), "the consumed item and the water; the catalyst is separate");
        assertEquals(Items.IRON_INGOT, inputs.get(0).getEmiStacks().get(0).getItemStack().getItem());
        assertEquals(3, inputs.get(0).getAmount());
        assertEquals(Fluids.WATER, inputs.get(1).getEmiStacks().get(0).getKey());
        assertEquals(250, inputs.get(1).getAmount());
        assertEquals(1, page.getCatalysts().size());
        assertEquals(Items.STICK, page.getCatalysts().get(0).getEmiStacks().get(0).getItemStack().getItem());
        List<EmiStack> outputs = page.getOutputs();
        assertEquals(2, outputs.size());
        assertEquals(Items.GOLD_INGOT, outputs.get(0).getItemStack().getItem());
        assertEquals(2, outputs.get(0).getItemStack().getCount());
        assertEquals(0.5f, outputs.get(0).getChance(), 1e-6);
        assertEquals(Fluids.LAVA, outputs.get(1).getKey());
        assertEquals(100, outputs.get(1).getAmount());
        assertTrue(page.getDisplayWidth() > 0 && page.getDisplayHeight() > 0);
    }

    @Test
    void everyRegisteredTypeGetsACategoryWithItsMachineAndRecipes() {
        List<Object> added = new ArrayList<>();
        EmiRegistry registry = (EmiRegistry) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{EmiRegistry.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("add")) {
                        added.add(method.getName() + ":" + args[0].getClass().getSimpleName());
                        if (method.getName().equals("addCategory")) {
                            assertEquals(TYPE.id(), ((EmiRecipeCategory) args[0]).getId());
                        }
                    }
                    return null;
                });
        List<MachineRecipeViews.Entry> entries = List
                .of(new MachineRecipeViews.Entry(TYPE, () -> Items.FURNACE, recipe -> recipe));
        RecipeHolder<MachineRecipe> holder = new RecipeHolder<>(
                ResourceLocation.fromNamespaceAndPath("maxtech_lib", "r"), recipe());
        LibEmiPlugin.register(registry, entries, type -> List.of(holder));
        assertEquals(List.of("addCategory:MachineEmiCategory", "addWorkstation:MachineEmiCategory",
                "addRecipe:MachineEmiRecipe"), added);
    }
}
