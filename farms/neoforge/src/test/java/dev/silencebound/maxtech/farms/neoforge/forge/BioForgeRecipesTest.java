package dev.silencebound.maxtech.farms.neoforge.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeRecipes;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeInput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipePlan;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The bio-forge's recipes match their metals by {@code c:} tag, whatever mod's item is in the tag, in either input
 * slot, and nothing outside the tag. Runs inside FML (ModDevGradle's unit tests), where the tags are bound by hand:
 * gold stands in for another mod's copper and netherite for another mod's cinderite.
 */
class BioForgeRecipesTest {
    private static Map<ResourceLocation, MachineRecipe> recipes = Map.of();

    @BeforeAll
    static void bindTags() {
        BuiltInRegistries.ITEM.bindTags(Map.of(tag("ingots/copper"), refs(Items.COPPER_INGOT, Items.GOLD_INGOT),
                tag("ingots/iron"), refs(Items.IRON_INGOT), tag("ingots/cinderite"),
                refs(MaterialContent.CINDERITE_INGOT.get(), Items.NETHERITE_INGOT), tag("ingots/vitrium"),
                refs(MaterialContent.VITRIUM_INGOT.get()), tag("gems/void_salt"),
                refs(MaterialContent.VOID_SALT.get())));
        recipes = BioForgeRecipes.builtIn(BuiltInRegistries.ITEM.asLookup());
    }

    @AfterAll
    static void resetTags() {
        BuiltInRegistries.ITEM.resetTags();
    }

    @Test
    void bioBronzeTakesAnyCopperOfTheTag() {
        MachineRecipe bronze = recipe("bio_bronze_ingot");
        assertTrue(matches(bronze, Items.COPPER_INGOT, Items.BONE_MEAL), "copper and bone meal");
        assertTrue(matches(bronze, Items.GOLD_INGOT, Items.BONE_MEAL), "another mod's copper (gold in the tag)");
        assertTrue(matches(bronze, Items.BONE_MEAL, Items.COPPER_INGOT), "inputs the other way round");
        assertFalse(matches(bronze, Items.IRON_INGOT, Items.BONE_MEAL), "iron is no copper");
        assertFalse(matches(bronze, Items.COPPER_INGOT, Items.AIR), "copper without bone meal");
    }

    @Test
    void alloysTakeTheirMetalsByTag() {
        Item biomass = BioForgeContent.BIOMASS.get();
        assertTrue(matches(recipe("verdant_steel_ingot"), Items.IRON_INGOT, biomass), "iron and biomass");
        assertFalse(matches(recipe("verdant_steel_ingot"), Items.COPPER_INGOT, biomass), "copper and biomass");
        assertTrue(matches(recipe("ember_alloy_ingot"), Items.NETHERITE_INGOT, biomass),
                "another mod's cinderite (netherite in the tag)");
        assertFalse(matches(recipe("ember_alloy_ingot"), MaterialContent.RAW_CINDERITE.get(), biomass),
                "raw cinderite is no ingot");
        assertTrue(matches(recipe("void_alloy_ingot"), MaterialContent.VITRIUM_INGOT.get(),
                MaterialContent.VOID_SALT.get()), "vitrium and void salt");
        assertFalse(matches(recipe("void_alloy_ingot"), MaterialContent.VITRIUM_INGOT.get(), biomass),
                "vitrium and biomass");
    }

    @Test
    void cinderiteGivesItsIngotAndNitrate() {
        MachineRecipe cinderite = recipe("cinderite_ingot_and_nitrate");
        assertTrue(matches(cinderite, MaterialContent.RAW_CINDERITE.get(), Items.AIR), "raw cinderite alone");
        assertFalse(matches(cinderite, MaterialContent.CINDERITE_INGOT.get(), Items.AIR), "an ingot smelts no more");
        assertEquals(2, cinderite.outputs().size(), "ingot and byproduct");
        assertTrue(cinderite.outputs().get(1).item().create().is(BioForgeContent.NITRATE_DUST.get()), "nitrate");
    }

    private static MachineRecipe recipe(String name) {
        MachineRecipe recipe = recipes.get(MaxtechFarms.id("bio_forge/" + name));
        if (recipe == null) {
            throw new AssertionError("no recipe " + name);
        }
        return recipe;
    }

    @SuppressWarnings("NullAway") // matching reads only the input; a unit test has no level
    private static boolean matches(MachineRecipe recipe, Item first, Item second) {
        return recipe.matches(new Input(new ItemStack(first), new ItemStack(second)), (Level) null);
    }

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    private static List<Holder<Item>> refs(Item... items) {
        return List.of(items).stream().<Holder<Item>>map(Item::builtInRegistryHolder).toList();
    }

    /** Two input slots, no tanks. */
    private record Input(ItemStack first, ItemStack second, MachineRecipePlan plan) implements MachineRecipeInput {
        Input(ItemStack first, ItemStack second) {
            this(first, second, new MachineRecipePlan(2, 0));
        }

        @Override
        public String mode() {
            return "";
        }

        @Override
        public int inputSlots() {
            return 2;
        }

        @Override
        public int catalystSlots() {
            return 0;
        }

        @Override
        public ItemStack getItem(int index) {
            return index == 0 ? first : second;
        }

        @Override
        public int inputTanks() {
            return 0;
        }

        @Override
        public Optional<StoredKey<?>> tankResource(int tank) {
            return Optional.empty();
        }

        @Override
        public long tankAmount(int tank) {
            return 0;
        }
    }
}
