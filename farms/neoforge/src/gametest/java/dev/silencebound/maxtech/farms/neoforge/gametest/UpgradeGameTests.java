package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Gel vat upgrades and specimen values (Farms PRD 7.1, 9): a batch upgrade rolls its kills in one cycle and pays for
 * each, a speed upgrade shortens the cycle at the same cost and starts a shorter cycle at once, Growth shortens the
 * cycle and Strength lowers the cost, a failed batch cycle pays all its kills, and the upgrade slots take only
 * upgrades, which stack by bonus and save with the vat.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class UpgradeGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("upgrade_batch_kills_and_cost", UpgradeGameTests::batchKillsAndCost),
            Map.entry("upgrade_speed_shortens_cycle", UpgradeGameTests::speedShortensCycle),
            Map.entry("upgrade_speed_starts_shorter_cycle", UpgradeGameTests::speedStartsShorterCycle),
            Map.entry("upgrade_growth_and_strength", UpgradeGameTests::growthAndStrength),
            Map.entry("upgrade_slots_take_upgrades", UpgradeGameTests::slotsTakeUpgrades),
            Map.entry("upgrade_slots_save_and_load", UpgradeGameTests::slotsSaveAndLoad));
    /** Tests whose cycles always fail. */
    private static final Map<String, Consumer<GameTestHelper>> FAILING = Map.of("upgrade_failed_batch_pays",
            UpgradeGameTests::failedBatchPays);

    private UpgradeGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : List.of(TESTS, FAILING)) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                        MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("upgrades"),
                FarmsConfigEnvironment.alwaysSucceeds("upgrades"));
        Holder<TestEnvironmentDefinition<?>> failing = event.registerEnvironment(MaxtechFarms.id("upgrades_failing"),
                new FarmsConfigEnvironment("upgrades_failing", "success.curve", "1=0"));
        for (String name : TESTS.keySet()) {
            registerTest(event, name, environment);
        }
        for (String name : FAILING.keySet()) {
            registerTest(event, name, failing);
        }
    }

    private static void registerTest(RegisterGameTestsEvent event, String name,
            Holder<TestEnvironmentDefinition<?>> environment) {
        event.registerTest(MaxtechFarms.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(name)),
                        new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
    }

    /**
     * A cow with batch upgrade III rolls eight kills in one cycle (8 to 24 beef; one kill drops at most 3) and pays
     * exactly eight times the nutrient and MU of one.
     */
    private static void batchKillsAndCost(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 2000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, upgrade(VatUpgradeItem.Kind.BATCH, 3));
        int kills = FarmsServerConfig.upgradesBatchKills(3);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(kills, 8, "kills of batch upgrade III");
                    int beef = RollGameTests.count(hub, Items.BEEF);
                    helper.assertTrue(beef >= kills && beef <= 3 * kills, "eight cows' beef, got " + beef);
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            2000 - kills * FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for eight kills");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - kills * FarmsServerConfig.rollsMuPerRoll(),
                            "MU for eight kills");
                }).thenSucceed();
    }

    /** Speed upgrade II cycles a cow at 250 %, at the cost of a normal cycle. */
    private static void speedShortensCycle(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST + 2, upgrade(VatUpgradeItem.Kind.SPEED, 2));
        int fast = RollGameTests.cycle() * 100 / FarmsServerConfig.upgradesSpeedPercent(2);
        long[] start = new long[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    start[0] = helper.getLevel().getGameTime();
                    start[1] = vat.nextRoll();
                    helper.assertValueEqual(fast, 160, "class I at speed II");
                    helper.assertTrue(start[1] - start[0] <= fast, "a fast cycle: " + (start[1] - start[0]));
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), start[1] + fast, "the next fast cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient of one cycle");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll(),
                            "MU of one cycle");
                }).thenSucceed();
    }

    /** A speed upgrade put in mid-cycle wakes the lab, which starts a shorter cycle from then, and rolls nothing. */
    private static void speedStartsShorterCycle(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        int fastest = RollGameTests.cycle() * 100 / FarmsServerConfig.upgradesSpeedPercent(5);
        long[] put = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenIdle(10).thenExecute(() -> {
                    put[0] = helper.getLevel().getGameTime();
                    helper.assertTrue(vat.nextRoll() > put[0] + fastest, "the normal cycle runs on");
                    vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, upgrade(VatUpgradeItem.Kind.SPEED, 5));
                }).thenIdle(2).thenExecute(() -> {
                    helper.assertValueEqual(fastest, 20, "class I at speed V");
                    helper.assertTrue(vat.nextRoll() <= put[0] + 1 + fastest,
                            "a shorter cycle from the change: " + (vat.nextRoll() - put[0]));
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "no roll for the change");
                }).thenSucceed();
    }

    /** Growth 10 runs a cow's cycle at 55 % of its time; Strength 10 takes 64 % of the nutrient and MU. */
    private static void growthAndStrength(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, null);
        vat.setSpecimen(SpecimenItem.of(new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace("cow"), 1,
                Specimen.MAX_VALUE, 1, Specimen.MAX_VALUE, Set.of())));
        int cycle = RollGameTests.cycle() * FarmsServerConfig.traitsGrowthPercentAt10() / 100;
        int strength = FarmsServerConfig.traitsStrengthPercentAt10();
        long[] start = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> start[0] = vat.nextRoll())
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(cycle, 220, "class I at Growth 10");
                    helper.assertValueEqual(vat.nextRoll(), start[0] + cycle, "the next cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll() * strength / 100,
                            "nutrient at Strength 10");
                    helper.assertValueEqual(hub.energy().stored(),
                            5000 - FarmsServerConfig.rollsMuPerRoll() * strength / 100, "MU at Strength 10");
                }).thenSucceed();
    }

    /** The upgrade slots take one upgrade each and nothing else; upgrades of one kind stack by bonus. */
    private static void slotsTakeUpgrades(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, null);
        int first = GelVatBlockEntity.UPGRADE_FIRST;
        helper.assertValueEqual(vat.slots().insert(first, new ItemStack(Items.DIRT), false), 0, "dirt");
        helper.assertValueEqual(vat.slots().insert(first, RollGameTests.specimen("cow"), false), 0, "a specimen");
        ItemStack two = upgrade(VatUpgradeItem.Kind.SPEED, 1).copyWithCount(2);
        helper.assertValueEqual(vat.slots().insert(first, two, false), 1, "one upgrade per slot");
        helper.assertValueEqual(vat.slots().insert(first + 1, upgrade(VatUpgradeItem.Kind.SPEED, 3), false), 1,
                "a second speed upgrade");
        helper.assertValueEqual(vat.slots().insert(first + 2, upgrade(VatUpgradeItem.Kind.BATCH, 2), false), 1,
                "a batch upgrade");
        helper.assertValueEqual(vat.slots().insert(first + 3, upgrade(VatUpgradeItem.Kind.BATCH, 1), false), 1,
                "a second batch upgrade");
        // 100 + 50 (speed I) + 400 (speed III); 4 (batch II) + 2 (batch I).
        helper.assertValueEqual(vat.speedPercent(), 550, "speed I and III stack");
        helper.assertValueEqual(vat.kills(), 6, "batch II and I stack");
        vat.slots().set(first + 1, ItemStack.EMPTY);
        helper.assertValueEqual(vat.speedPercent(), 150, "the speed upgrade left");
        vat.slots().set(first, ItemStack.EMPTY);
        vat.slots().set(first + 2, ItemStack.EMPTY);
        vat.slots().set(first + 3, ItemStack.EMPTY);
        helper.assertValueEqual(vat.speedPercent(), 100, "no speed upgrades");
        helper.assertValueEqual(vat.kills(), 1, "no batch upgrades");
        helper.succeed();
    }

    /** A cow with two batch II upgrades whose cycle fails drops nothing and still pays for all eight kills. */
    private static void failedBatchPays(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 2000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, upgrade(VatUpgradeItem.Kind.BATCH, 2));
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST + 3, upgrade(VatUpgradeItem.Kind.BATCH, 2));
        int kills = 2 * FarmsServerConfig.upgradesBatchKills(2);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "a cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(kills, 8, "kills of two batch II");
                    helper.assertValueEqual(vat.kills(), kills, "the vat's kills");
                    helper.assertValueEqual(RollGameTests.rolls(helper).succeeded(), 0L, "successes");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.LEATHER), 0, "leather");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            2000 - kills * FarmsServerConfig.rollsNutrientPerRoll(), "nutrient for every kill");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - kills * FarmsServerConfig.rollsMuPerRoll(),
                            "MU for every kill");
                }).thenSucceed();
    }

    /** A vat saved and loaded again keeps its upgrades in their slots, and their stacked numbers. */
    private static void slotsSaveAndLoad(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        int first = GelVatBlockEntity.UPGRADE_FIRST;
        vat.slots().set(first, upgrade(VatUpgradeItem.Kind.SPEED, 2));
        vat.slots().set(first + 1, upgrade(VatUpgradeItem.Kind.BATCH, 3));
        vat.slots().set(first + 3, upgrade(VatUpgradeItem.Kind.SPEED, 4));
        int speed = vat.speedPercent();
        int kills = vat.kills();
        CompoundTag saved = vat.saveCustomOnly(helper.getLevel().registryAccess());
        helper.setBlock(RollGameTests.VAT, Blocks.AIR);
        helper.setBlock(RollGameTests.VAT, FarmsContent.GEL_VAT.get());
        GelVatBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                RollGameTests.VAT, GelVatBlockEntity.class);
        helper.assertValueEqual(loaded.speedPercent(), 100, "a new vat has no upgrades");
        loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
        for (int slot = first; slot < GelVatBlockEntity.SIZE; slot++) {
            helper.assertTrue(ItemStack.matches(loaded.slots().stack(slot), vat.slots().stack(slot)),
                    "slot " + slot + " after the load");
        }
        helper.assertValueEqual(speed, 1150, "speed II and IV");
        helper.assertValueEqual(loaded.speedPercent(), speed, "speed after the load");
        helper.assertValueEqual(loaded.kills(), kills, "kills after the load");
        helper.succeed();
    }

    static ItemStack upgrade(VatUpgradeItem.Kind kind, int tier) {
        return new ItemStack(FarmsContent.vatUpgrade(kind, tier).get());
    }
}
