package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkContent;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Auto-detection's compat entries (recipe book PR 9), each run only with its mod: {@code mekanism_detect_machines}
 * ({@code -PwithMekanism=true}) reads item and chemical recipes of Mekanism's machines and factories, chemicals as
 * Storage's chemical type and per-tick chemicals at the machines' base time; {@code create_detect_machines}
 * ({@code -PwithCreate=true}) reads the basin, millstone and crushing wheels with fluids and chance outputs, and leaves
 * the deployer out.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DetectCompatGameTests {
    private static final String MEKANISM = "mekanism_detect_machines";
    private static final String CREATE = "create_detect_machines";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            register(MEKANISM, DetectCompatGameTests::mekanism);
        }
        if (ModList.get().isLoaded(StockLinkContent.CREATE)) {
            register(CREATE, DetectCompatGameTests::create);
        }
    }

    private DetectCompatGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        boolean mekanism = ModList.get().isLoaded(ChemicalCellContent.MEKANISM);
        boolean create = ModList.get().isLoaded(StockLinkContent.CREATE);
        if (!mekanism && !create) {
            return;
        }
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("detect_compat"),
                StorageTestEnvironment.plain());
        if (mekanism) {
            StorageTests.test(event, environment, MEKANISM, MaxtechStorage.id("empty_16x12x16"), 100);
        }
        if (create) {
            StorageTests.test(event, environment, CREATE, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    private static List<DetectedRecipe> recipes(GameTestHelper helper, ResourceLocation type) {
        List<DetectedRecipe> recipes = WorkerRecipeIndex.of(helper.getLevel().getServer()).type(type).recipes();
        helper.assertTrue(!recipes.isEmpty(), "recipes of " + type);
        return recipes;
    }

    private static void mekanism(GameTestHelper helper) {
        ResourceLocation purifying = id("mekanism", "purifying");
        helper.assertTrue(WorkerRecipeTypes.runs(id("mekanism", "purification_chamber"), purifying), "the chamber");
        helper.assertTrue(WorkerRecipeTypes.runs(id("mekanism", "elite_purifying_factory"), purifying),
                "and its factories");
        helper.assertTrue(WorkerRecipeTypes.runs(id("mekanism", "energized_smelter"),
                ResourceLocation.withDefaultNamespace("smelting")), "the smelter smelts");
        DetectedRecipe enrich = recipes(helper, id("mekanism", "enriching")).getFirst();
        helper.assertTrue(enrich.blocked() == null && enrich.inputs().size() == 1, "an item recipe: " + enrich.id());
        for (DetectedRecipe purify : recipes(helper, purifying)) {
            helper.assertTrue(purify.blocked() == null, "runnable with the chemical type: " + purify.id());
            PatternInput gas = purify.inputs().get(1);
            helper.assertValueEqual(purify.picked().get(1).typeId(), ChemicalCellContent.KIND, "a chemical input");
            helper.assertTrue(gas.amount() >= 200, "per-tick oxygen at the base time: " + gas.amount());
        }
        boolean chemicalOut = false;
        for (DetectedRecipe infuse : recipes(helper, id("mekanism", "chemical_infusing"))) {
            PatternOutput out = infuse.outputs().getFirst();
            chemicalOut |= out.key().typeId().equals(ChemicalCellContent.KIND);
        }
        helper.assertTrue(chemicalOut, "chemical infusing makes chemicals");
        helper.assertTrue(ResourceTypes.byId(ChemicalCellContent.KIND).isPresent(), "the chemical type is installed");
        helper.succeed();
    }

    private static void create(GameTestHelper helper) {
        helper.assertTrue(WorkerRecipeTypes.runs(id("create", "basin"), id("create", "mixing")), "the basin mixes");
        helper.assertTrue(WorkerRecipeTypes.runs(id("create", "basin"), id("create", "compacting")), "and compacts");
        helper.assertTrue(!WorkerRecipeTypes.known(id("create", "deployer")), "no deployer");
        boolean chance = false;
        for (DetectedRecipe mill : recipes(helper, id("create", "milling"))) {
            for (PatternOutput output : mill.outputs()) {
                chance |= !output.guaranteed();
            }
        }
        helper.assertTrue(chance, "milling keeps chance outputs");
        boolean fluid = false;
        for (DetectedRecipe mix : recipes(helper, id("create", "mixing"))) {
            for (int i = 0; i < mix.picked().size(); i++) {
                fluid |= mix.picked().get(i).type() == ResourceTypes.FLUID;
            }
        }
        helper.assertTrue(fluid, "mixing reads fluid inputs");
        recipes(helper, id("create", "crushing"));
        helper.succeed();
    }
}
