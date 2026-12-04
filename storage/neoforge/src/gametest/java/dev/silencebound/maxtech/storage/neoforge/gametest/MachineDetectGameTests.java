package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Auto-detection's entries for machine-recipe mods. {@code machine_detect_absent_mods} runs always and checks that a
 * mod which is not loaded adds no detected block. Each {@code <mod>_detect_machines} runs only with its mod
 * ({@code -PwithFarmersDelight=true} and so on) and reads sample recipes of the mod's machines.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class MachineDetectGameTests {
    private static final String ABSENT = "machine_detect_absent_mods";
    /** One detected block of each compat mod, by mod id. */
    private static final Map<String, String> BLOCKS = new LinkedHashMap<>();
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(ABSENT, MachineDetectGameTests::absent);
        mod("farmersdelight", "cooking_pot", MachineDetectGameTests::farmersDelight);
        mod("industrialforegoing", "dissolution_chamber", MachineDetectGameTests::industrialForegoing);
        mod("pneumaticcraft", "pressure_chamber_interface", MachineDetectGameTests::pneumaticCraft);
        mod("enderio", "sag_mill", MachineDetectGameTests::enderIo);
        mod("oritech", "foundry_block", MachineDetectGameTests::oritech);
        mod("actuallyadditions", "crusher", MachineDetectGameTests::actuallyAdditions);
        mod("immersiveengineering", "metal_press", MachineDetectGameTests::immersiveEngineering);
        mod("mysticalagriculture", "seed_reprocessor", MachineDetectGameTests::mysticalAgriculture);
        mod("modern_industrialization", "electric_macerator", MachineDetectGameTests::modernIndustrialization);
    }

    private MachineDetectGameTests() {
    }

    /** Notes {@code block} of mod {@code mod} for the absent test, and registers {@code <mod>_detect_machines}. */
    private static void mod(String mod, String block, Consumer<GameTestHelper> test) {
        BLOCKS.put(mod, block);
        if (ModList.get().isLoaded(mod)) {
            register(mod + "_detect_machines", test);
        }
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("machine_detect"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    private static DetectedRecipe recipe(GameTestHelper helper, ResourceLocation type, ResourceLocation recipe) {
        List<DetectedRecipe> read = WorkerRecipeIndex.of(helper.getLevel().getServer()).type(type).recipes();
        for (DetectedRecipe each : read) {
            if (each.id().equals(recipe)) {
                return each;
            }
        }
        throw new GameTestAssertException("no detected recipe " + recipe + " among the " + read.size() + " of " + type);
    }

    private static boolean outputs(DetectedRecipe recipe, ResourceLocation item) {
        for (PatternOutput output : recipe.outputs()) {
            if (item(output.key()).equals(item)) {
                return true;
            }
        }
        return false;
    }

    /** The item id of {@code key}, or {@code minecraft:air} for a key of another type. */
    private static ResourceLocation item(StoredKey<?> key) {
        return BuiltInRegistries.ITEM.getKey(key.key() instanceof ItemKey item ? item.item() : Items.AIR);
    }

    private static void absent(GameTestHelper helper) {
        for (Map.Entry<String, String> entry : BLOCKS.entrySet()) {
            if (!ModList.get().isLoaded(entry.getKey())) {
                helper.assertTrue(!WorkerRecipeTypes.known(id(entry.getKey(), entry.getValue())),
                        "no entries without " + entry.getKey());
            }
        }
        helper.succeed();
    }

    private static void farmersDelight(GameTestHelper helper) {
        ResourceLocation cooking = id("farmersdelight", "cooking");
        ResourceLocation cutting = id("farmersdelight", "cutting");
        helper.assertTrue(WorkerRecipeTypes.runs(id("farmersdelight", "cooking_pot"), cooking), "the pot cooks");
        helper.assertTrue(WorkerRecipeTypes.runs(id("farmersdelight", "cutting_board"), cutting), "the board cuts");
        DetectedRecipe stew = recipe(helper, cooking, id("farmersdelight", "cooking/beef_stew"));
        helper.assertValueEqual(stew.inputs().size(), 4, "three ingredients and the bowl");
        helper.assertValueEqual(item(stew.picked().get(3)), BuiltInRegistries.ITEM.getKey(Items.BOWL), "the bowl");
        helper.assertTrue(outputs(stew, id("farmersdelight", "beef_stew")), "makes the stew");
        DetectedRecipe log = recipe(helper, cutting, id("farmersdelight", "cutting/acacia_log"));
        helper.assertValueEqual(log.inputs().size(), 1, "the log only, no axe");
        helper.assertValueEqual(log.outputs().size(), 2, "the stripped log and the bark");
        helper.assertTrue(outputs(log, id("farmersdelight", "tree_bark")), "the bark as an extra output");
        helper.succeed();
    }

    private static void industrialForegoing(GameTestHelper helper) {
        ResourceLocation chamber = id("industrialforegoing", "dissolution_chamber");
        helper.assertTrue(WorkerRecipeTypes.runs(chamber, chamber), "the chamber dissolves");
        DetectedRecipe range = recipe(helper, chamber,
                id("industrialforegoing", "dissolution_chamber/range_addon_tier_11"));
        helper.assertValueEqual(range.inputs().size(), 9, "eight items and latex");
        helper.assertTrue(range.picked().get(8).type() == ResourceTypes.FLUID, "latex as a fluid input");
        helper.assertValueEqual(range.inputs().get(8).amount(), 1000L, "a bucket of latex");
        helper.assertTrue(outputs(range, id("industrialforegoing", "range_addon_tier_11")), "makes the addon");
        helper.succeed();
    }

    private static void pneumaticCraft(GameTestHelper helper) {
        ResourceLocation chamber = id("pneumaticcraft", "pressure_chamber");
        ResourceLocation refinery = id("pneumaticcraft", "refinery");
        helper.assertTrue(WorkerRecipeTypes.runs(id("pneumaticcraft", "pressure_chamber_interface"), chamber),
                "the chamber's interface");
        helper.assertTrue(WorkerRecipeTypes.runs(refinery, refinery), "the refinery");
        DetectedRecipe ingot = recipe(helper, chamber, id("pneumaticcraft", "pressure_chamber/compressed_iron_ingot"));
        helper.assertValueEqual(ingot.inputs().size(), 1, "one iron ingot");
        helper.assertTrue(outputs(ingot, id("pneumaticcraft", "ingot_iron_compressed")), "makes compressed iron");
        DetectedRecipe oil = recipe(helper, refinery, id("pneumaticcraft", "refinery/oil_2"));
        helper.assertTrue(oil.picked().getFirst().type() == ResourceTypes.FLUID, "crude oil as a fluid");
        helper.assertValueEqual(oil.inputs().getFirst().amount(), 10L, "10 mB of oil");
        helper.assertValueEqual(oil.outputs().size(), 2, "diesel and LPG");
        helper.assertTrue(oil.outputs().get(1).key().type() == ResourceTypes.FLUID, "fluid outputs");
        recipe(helper, id("pneumaticcraft", "thermo_plant"), id("pneumaticcraft", "thermo_plant/lpg"));
        helper.succeed();
    }

    private static void enderIo(GameTestHelper helper) {
        ResourceLocation sag = id("enderio", "sag_milling");
        ResourceLocation alloying = id("enderio", "alloy_smelting");
        helper.assertTrue(WorkerRecipeTypes.runs(id("enderio", "sag_mill"), sag), "the SAG mill");
        helper.assertTrue(WorkerRecipeTypes.runs(id("enderio", "alloy_smelter"),
                ResourceLocation.withDefaultNamespace("smelting")), "the alloy smelter smelts");
        DetectedRecipe ore = recipe(helper, sag, id("enderio", "sag_milling/iron_ore"));
        helper.assertValueEqual(ore.outputs().size(), 3, "raw iron, a chance of more and of cobblestone");
        helper.assertTrue(ore.outputs().get(0).guaranteed(), "the first raw iron always");
        helper.assertTrue(Math.abs(ore.outputs().get(2).chance() - 0.15f) < 1e-4f, "cobblestone at 15%");
        DetectedRecipe steel = recipe(helper, alloying, id("enderio", "alloy_smelting/dark_steel_ingot"));
        helper.assertValueEqual(steel.inputs().size(), 3, "iron, coal dust and obsidian");
        helper.assertValueEqual(steel.outputs().getFirst().amount(), 2L, "two ingots");
        helper.succeed();
    }

    private static void oritech(GameTestHelper helper) {
        ResourceLocation refinery = id("oritech", "refinery");
        helper.assertTrue(WorkerRecipeTypes.runs(id("oritech", "refinery_block"), refinery), "the refinery");
        helper.assertTrue(WorkerRecipeTypes.runs(id("oritech", "centrifuge_block"), id("oritech", "centrifuge_fluid")),
                "the centrifuge with its fluid addon");
        DetectedRecipe crystal = recipe(helper, id("oritech", "grinder"), id("oritech", "grinder/uraniumcrystal"));
        helper.assertValueEqual(crystal.outputs().size(), 2, "raw uranium and the plutonium byproduct");
        helper.assertValueEqual(crystal.outputs().getFirst().amount(), 5L, "five raw uranium");
        DetectedRecipe biodiesel = recipe(helper, refinery, id("oritech", "refinery/biodiesel"));
        helper.assertValueEqual(biodiesel.inputs().size(), 2, "the catalyst beads and biofuel");
        helper.assertTrue(biodiesel.picked().get(1).type() == ResourceTypes.FLUID, "biofuel as a fluid");
        helper.assertValueEqual(biodiesel.outputs().getFirst().amount(), 500L, "500 mB of diesel");
        helper.assertValueEqual(biodiesel.outputs().size(), 2, "diesel and naphtha");
        helper.succeed();
    }

    private static void actuallyAdditions(GameTestHelper helper) {
        ResourceLocation crushing = id("actuallyadditions", "crushing");
        helper.assertTrue(WorkerRecipeTypes.runs(id("actuallyadditions", "crusher_double"), crushing),
                "the double crusher");
        DetectedRecipe copper = recipe(helper, crushing, id("actuallyadditions", "crushing/copper_ore"));
        helper.assertValueEqual(copper.outputs().size(), 2, "raw copper and a chance of gold");
        helper.assertTrue(Math.abs(copper.outputs().get(1).chance() - 0.05f) < 1e-4f, "gold at 5%");
        DetectedRecipe canola = recipe(helper, id("actuallyadditions", "pressing"),
                id("actuallyadditions", "pressing/canola"));
        helper.assertTrue(canola.outputs().getFirst().key().type() == ResourceTypes.FLUID, "presses oil");
        helper.assertValueEqual(canola.outputs().getFirst().amount(), 80L, "80 mB of oil");
        DetectedRecipe refined = recipe(helper, id("actuallyadditions", "fermenting"),
                id("actuallyadditions", "fermenting/refined_canola"));
        helper.assertTrue(refined.picked().getFirst().type() == ResourceTypes.FLUID, "ferments a fluid");
        helper.succeed();
    }

    private static void immersiveEngineering(GameTestHelper helper) {
        ResourceLocation press = id("immersiveengineering", "metal_press");
        ResourceLocation coke = id("immersiveengineering", "coke_oven");
        helper.assertTrue(WorkerRecipeTypes.runs(press, press), "the metal press");
        helper.assertTrue(WorkerRecipeTypes.runs(id("immersiveengineering", "alloy_smelter"),
                id("immersiveengineering", "alloy")), "the kiln alloys");
        DetectedRecipe rod = recipe(helper, press, id("immersiveengineering", "metalpress/blaze_rod"));
        helper.assertValueEqual(rod.inputs().getFirst().amount(), 5L, "five blaze powder");
        helper.assertTrue(rod.inputs().get(1).returned(), "the mold comes back");
        DetectedRecipe cokeRecipe = recipe(helper, coke, id("immersiveengineering", "cokeoven/coke"));
        helper.assertValueEqual(cokeRecipe.inputs().getFirst().amount(), 16L, "sixteen coal");
        helper.assertTrue(cokeRecipe.outputs().get(1).key().type() == ResourceTypes.FLUID, "creosote");
        helper.assertValueEqual(cokeRecipe.outputs().get(1).amount(), 500L, "500 mB of creosote");
        DetectedRecipe glow = recipe(helper, id("immersiveengineering", "crusher"),
                id("immersiveengineering", "crusher/glowstone"));
        helper.assertValueEqual(glow.outputs().getFirst().amount(), 4L, "four glowstone dust");
        helper.succeed();
    }

    private static void mysticalAgriculture(GameTestHelper helper) {
        ResourceLocation reprocessor = id("mysticalagriculture", "reprocessor");
        helper.assertTrue(WorkerRecipeTypes.runs(id("mysticalagriculture", "seed_reprocessor"), reprocessor),
                "the reprocessor");
        helper.assertTrue(WorkerRecipeTypes.runs(id("mysticalagriculture", "furnace"),
                ResourceLocation.withDefaultNamespace("smelting")), "the essence furnace smelts");
        List<DetectedRecipe> read = WorkerRecipeIndex.of(helper.getLevel().getServer()).type(reprocessor).recipes();
        helper.assertTrue(!read.isEmpty(), "reprocessor recipes are read");
        DetectedRecipe first = read.getFirst();
        helper.assertTrue(first.inputs().size() == 1 && first.outputs().size() == 1, "a seed to essence");
        helper.succeed();
    }

    private static void modernIndustrialization(GameTestHelper helper) {
        String mi = "modern_industrialization";
        ResourceLocation macerator = id(mi, "macerator");
        ResourceLocation centrifuge = id(mi, "centrifuge");
        helper.assertTrue(WorkerRecipeTypes.runs(id(mi, "bronze_macerator"), macerator), "the steam macerator");
        helper.assertTrue(
                WorkerRecipeTypes.runs(id(mi, "electric_furnace"), ResourceLocation.withDefaultNamespace("smelting")),
                "the furnace smelts");
        DetectedRecipe dust = recipe(helper, macerator, id(mi, "materials/iron/macerator/ingot"));
        helper.assertTrue(outputs(dust, id(mi, "iron_dust")), "an ingot to dust");
        DetectedRecipe solution = recipe(helper, centrifuge,
                id(mi, "materials/centrifuge/purified_platinum_sulfuric_solution"));
        helper.assertTrue(solution.picked().getFirst().type() == ResourceTypes.FLUID, "a fluid input");
        helper.assertValueEqual(solution.inputs().getFirst().amount(), 1000L, "a bucket of it");
        helper.assertValueEqual(solution.outputs().size(), 2, "the purified fluid and the iridium");
        boolean chance = false;
        for (PatternOutput output : solution.outputs()) {
            chance |= Math.abs(output.chance() - 0.05f) < 1e-4f;
        }
        helper.assertTrue(chance, "iridium at 5%");
        helper.succeed();
    }
}
