package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Rate modes (Farms PRD 8): Boost runs twice as fast for 2.5 times the nutrient, Auto switches by the hub tank's fill
 * with a gap between its marks and keeps rolling when the tank runs low, the screen's switch sets the rate and shows
 * the boosted numbers, the rate survives a save, and a pack's locked rate hides the switch.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class RateGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("rate_boost_speed_and_cost", RateGameTests::boostSpeedAndCost),
            Map.entry("rate_auto_switches_by_fill", RateGameTests::autoSwitchesByFill),
            Map.entry("rate_switch_in_menu", RateGameTests::switchInMenu),
            Map.entry("rate_save_load", RateGameTests::saveLoad));
    private static final String LOCKED = "rate_locked_hides_switch";

    private RateGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), test::getValue);
        }
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(LOCKED), () -> (Consumer<GameTestHelper>) RateGameTests::lockedHidesSwitch);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("rates"),
                FarmsConfigEnvironment.alwaysSucceeds("rates"));
        for (String name : TESTS.keySet()) {
            register(event, environment, name);
        }
        Holder<TestEnvironmentDefinition<?>> locked = event.registerEnvironment(MaxtechFarms.id("rates_locked"),
                new FarmsConfigEnvironment("rates_locked", "rates.lockedMode", "boost"));
        register(event, locked, LOCKED);
    }

    private static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> environment,
            String name) {
        event.registerTest(MaxtechFarms.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(name)),
                        new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
    }

    /** A boosted cow rolls after half a cycle and pays 2.5 times the nutrient and the normal MU. */
    private static void boostSpeedAndCost(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.setRateMode(RateMode.BOOST);
        int boosted = RollGameTests.cycle() * 100 / FarmsServerConfig.ratesBoostSpeedPercent();
        long nutrient = FarmsServerConfig.rollsNutrientPerRoll() * FarmsServerConfig.ratesBoostNutrientPercent() / 100;
        long[] start = new long[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    start[0] = helper.getLevel().getGameTime();
                    start[1] = vat.nextRoll();
                    helper.assertTrue(vat.isBoosting(), "boosting");
                    helper.assertTrue(start[1] - start[0] <= boosted, "a boosted cycle: " + (start[1] - start[0]));
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] <= boosted + 2,
                            "rolled within a boosted cycle");
                    helper.assertValueEqual(vat.nextRoll(), start[1] + boosted, "the next boosted cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000 - nutrient, "boosted nutrient");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll(),
                            "MU as for a normal cycle");
                }).thenSucceed();
    }

    /**
     * Auto, one pass at a time: boosts above 60 %, holds the boost down to 40 %, runs normal below and holds that up to
     * 60 %; each cycle pays the rate it started with, and a nearly empty tank still rolls at the normal rate.
     */
    private static void autoSwitchesByFill(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 10_000, 100_000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.setRateMode(RateMode.AUTO);
        long normal = FarmsServerConfig.rollsNutrientPerRoll();
        long boost = normal * FarmsServerConfig.ratesBoostNutrientPercent() / 100;
        int capacity = FarmsServerConfig.hubTankCapacity();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertTrue(vat.isBoosting(), "62 % full: boosting");
                    pass(helper, hub, capacity / 2, boost, true, "50 %, after a boosted cycle");
                    pass(helper, hub, capacity * 37 / 100, boost, false, "37 %, after a boosted cycle");
                    pass(helper, hub, capacity / 2, normal, false, "50 %, after a normal cycle");
                    pass(helper, hub, capacity * 70 / 100, normal, true, "70 %, after a normal cycle");
                    pass(helper, hub, capacity * 70 / 100, boost, true, "70 %, after a boosted cycle");
                    pass(helper, hub, capacity * 30 / 100, boost, false, "30 %");
                    pass(helper, hub, normal, normal, false, "one cycle's nutrient left");
                }).thenSucceed();
    }

    /**
     * Sets the tank to {@code amount}, runs one pass with the vat due, and checks it paid {@code paid} and decided
     * {@code boosting} for the next cycle.
     */
    private static void pass(GameTestHelper helper, LabHubBlockEntity hub, long amount, long paid, boolean boosting,
            String what) {
        hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), amount);
        LabRolls rolls = RollGameTests.rolls(helper);
        long now = helper.getLevel().getGameTime();
        long before = rolls.rolled();
        rolls.setNextRolls(now);
        rolls.runNow(now);
        GelVatBlockEntity vat = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                RollGameTests.VAT, GelVatBlockEntity.class);
        helper.assertValueEqual(rolls.rolled() - before, 1L, what + ": rolled");
        helper.assertValueEqual(amount - hub.storage().tank().amount(), paid, what + ": nutrient paid");
        helper.assertValueEqual(vat.isBoosting(), boosting, what + ": boosting next");
    }

    /** The screen's switch sets the rate; the screen then shows the boosted cycle and cost. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void switchInMenu(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        VatMenu screen = VatMenu.SWITCH;
        CycleAction<RateMode> action = screen.rateSwitch;
        if (action == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no rate switch");
        }
        helper.assertValueEqual(VatMenu.current(), VatMenu.SWITCH, "the screen with the switch");
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVatBlockEntity> session = MenuTesting.open(screen.definition, player, vat)) {
            session.tick();
            int normalCycle = session.clientValues().get(screen.cycleSeconds);
            helper.assertTrue(session.pressCycleButton(action, RateMode.BOOST), "switch taken");
            helper.assertValueEqual(vat.rateMode(), RateMode.BOOST, "the vat's rate");
            session.tick();
            helper.assertValueEqual(session.clientValues().get(screen.rate), RateMode.BOOST, "client rate");
            helper.assertValueEqual(session.clientValues().get(screen.boosting), 1, "boosting line");
            helper.assertValueEqual(session.clientValues().get(screen.cycleSeconds), (normalCycle + 1) / 2,
                    "boosted cycle");
            helper.assertValueEqual((long) session.clientValues().get(screen.nutrient),
                    FarmsServerConfig.rollsNutrientPerRoll() * FarmsServerConfig.ratesBoostNutrientPercent() / 100,
                    "boosted nutrient");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A vat saved on Boost mid-cycle loads on Boost and still boosting; a vat on Boost is not pristine. */
    private static void saveLoad(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, null);
        vat.setRateMode(RateMode.AUTO);
        helper.assertFalse(vat.isPristine(), "a rate is worth keeping");
        vat.setSpecimen(RollGameTests.specimen("cow"));
        vat.updateBoost(100, 60, 40);
        CompoundTag saved = vat.saveCustomOnly(helper.getLevel().registryAccess());
        helper.setBlock(RollGameTests.VAT, Blocks.AIR);
        helper.setBlock(RollGameTests.VAT, FarmsContent.GEL_VAT.get());
        GelVatBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                RollGameTests.VAT, GelVatBlockEntity.class);
        loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertValueEqual(loaded.rateMode(), RateMode.AUTO, "rate after the load");
        helper.assertTrue(loaded.isBoosting(), "boosting after the load");
        helper.succeed();
    }

    /** With the rate locked to Boost, vats open the screen without the switch, run boosted and ignore a switch. */
    private static void lockedHidesSwitch(GameTestHelper helper) {
        helper.assertValueEqual(VatMenu.current(), VatMenu.LOCKED, "the screen without the switch");
        helper.assertTrue(VatMenu.LOCKED.rateSwitch == null, "no switch on the locked screen");
        helper.assertValueEqual(VatMenu.LOCKED.definition.problems(), List.of(), "layout problems");
        helper.assertValueEqual(VatMenu.SWITCH.definition.problems(), List.of(), "layout problems");
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.assertValueEqual(vat.rateMode(), RateMode.BOOST, "locked rate");
        vat.setRateMode(RateMode.AUTO);
        helper.assertValueEqual(vat.chosenRate(), RateMode.NORMAL, "a switch while locked is ignored");
        helper.assertValueEqual(vat.rateMode(), RateMode.BOOST, "locked rate after a switch");
        helper.succeed();
    }
}
