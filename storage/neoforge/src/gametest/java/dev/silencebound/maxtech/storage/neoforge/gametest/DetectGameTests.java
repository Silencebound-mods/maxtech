package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternFaces;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Recipe Book auto-detection (recipe book PR 8): the table in code finds vanilla's cooking, stonecutting, smithing and
 * brewing recipes and Storage's machine recipes, with the worker each runs on.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DetectGameTests {
    private static final String[] NAMES = {"detect_vanilla_table"};

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], DetectGameTests::vanillaTable);
    }

    private DetectGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("detect"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    static ResourceLocation mc(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    static DetectedRecipe find(GameTestHelper helper, ResourceLocation type, ResourceLocation id) {
        DetectedRecipe found = WorkerRecipeIndex.of(helper.getLevel().getServer()).type(type).byId().get(id);
        if (found == null) {
            throw new GameTestAssertException(id + " not detected for " + type);
        }
        return found;
    }

    /**
     * Each vanilla block of the table runs its types; a recipe of each is read with its inputs, outputs and worker:
     * smelting on the furnace, stonecutting and smithing on the Crafter, a brewing mix with three bottles, and a
     * lithograph recipe with its chance byproduct.
     */
    private static void vanillaTable(GameTestHelper helper) {
        helper.assertTrue(WorkerRecipeTypes.runs(mc("furnace"), mc("smelting")), "the furnace smelts");
        helper.assertTrue(!WorkerRecipeTypes.runs(mc("furnace"), mc("smoking")), "the furnace does not smoke");
        helper.assertTrue(WorkerRecipeTypes.runs(mc("soul_campfire"), mc("campfire_cooking")), "campfires cook");
        helper.assertTrue(!WorkerRecipeTypes.known(mc("stone")), "stone is no machine");

        DetectedRecipe smelt = find(helper, mc("smelting"), mc("iron_ingot_from_smelting_raw_iron"));
        helper.assertValueEqual(smelt.mode(), Recipe.Mode.PROCESSING, "smelting is processing");
        helper.assertValueEqual(smelt.picked().getFirst(), item(Items.RAW_IRON), "raw iron in");
        helper.assertValueEqual(smelt.outputs().getFirst().key(), item(Items.IRON_INGOT), "an ingot out");
        WorkerType furnace = new WorkerType.Machine(new WorkerType.Target.Block(mc("furnace")));
        helper.assertValueEqual(smelt.worker(mc("furnace")), furnace, "run by furnaces");
        Recipe book = smelt.toRecipe(furnace).orElseThrow();
        helper.assertValueEqual(book.id(), DetectedRecipe.bookId(smelt.id(), furnace), "the reference id");
        helper.assertValueEqual(book.source(), Recipe.Source.DETECTED, "source detected");

        DetectedRecipe cut = find(helper, mc("stonecutting"), mc("stone_bricks_from_stone_stonecutting"));
        helper.assertValueEqual(cut.mode(), Recipe.Mode.STONECUTTING, "stonecutting mode");
        helper.assertValueEqual(cut.worker(mc("stonecutter")), WorkerType.crafter(), "the Crafter cuts");

        DetectedRecipe smith = find(helper, mc("smithing"), mc("netherite_sword_smithing"));
        helper.assertValueEqual(smith.inputs().size(), 3, "template, base and addition");
        helper.assertValueEqual(smith.outputs().getFirst().key(), item(Items.NETHERITE_SWORD), "a netherite sword");

        DetectedRecipe brew = find(helper, PatternFaces.BREWING,
                MaxtechStorage.id("brewing/minecraft/potion/minecraft/water/minecraft/nether_wart"));
        helper.assertValueEqual(brew.picked().getFirst(), item(Items.NETHER_WART), "nether wart in");
        helper.assertValueEqual(brew.inputs().get(1).amount(), 3L, "three water bottles");
        helper.assertValueEqual(brew.outputs().getFirst().key(),
                StorageKeys.of(ItemKey.of(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD))),
                "awkward potions out");

        DetectedRecipe wafer = find(helper, MaxtechStorage.id("lithograph"),
                MaxtechStorage.id("lithograph/silicon_wafer"));
        helper.assertTrue(wafer.inputs().getFirst().ingredient() instanceof PatternIngredient.ItemTag,
                "the tag input keeps its tag");
        helper.assertValueEqual(wafer.outputs().size(), 2, "wafers and the kerf byproduct");
        helper.assertTrue(!wafer.outputs().get(1).guaranteed(), "the byproduct is a chance");
        helper.succeed();
    }
}
