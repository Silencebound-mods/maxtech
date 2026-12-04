package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatReadings;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.SensorReading;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's sensor reading through Lib's logic api ({@link VatReadings}), read the way a sensor host reads it: it
 * is registered under Farms' namespace, applies to vats only, reads 0 without a cycle and follows the cycle to 100.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class VatReadingGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.of("vat_reading_progress_follows_the_cycle",
            VatReadingGameTests::progressFollowsTheCycle);

    private VatReadingGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("vat_reading"),
                FarmsConfigEnvironment.alwaysSucceeds("vat_reading"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 2 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * The registry hands out Farms' reading by its namespaced id; it applies to a vat but not to the hub; a vat without
     * a cycle reads 0, half a cycle in reads about 50, and near the cycle's end nearly 100.
     */
    private static void progressFollowsTheCycle(GameTestHelper helper) {
        SensorReading reading = LogicRegistry.reading(MaxtechFarms.id("vat_progress")).orElseThrow();
        helper.assertTrue(reading.equals(VatReadings.PROGRESS), "the registry holds Farms' reading");
        helper.assertTrue(RollGameTests.lab(helper, 1000, 5000) != null, "a lab");
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.assertTrue(reading.appliesTo(helper.getBlockState(RollGameTests.VAT)), "applies to a vat");
        helper.assertFalse(reading.appliesTo(helper.getBlockState(RollGameTests.HUB)), "not to the hub");
        int cycle = RollGameTests.cycle();
        long[] start = new long[1];
        RollGameTests.vatAt(helper, RollGameTests.VAT_2, null);
        // Just placed, before any tick: the lab has not started the vat's first cycle.
        helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle yet");
        helper.assertValueEqual(read(helper, reading, RollGameTests.VAT), 0L, "reads 0 before the first cycle");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> start[0] = vat.nextRoll() - cycle).thenExecuteAfter(cycle / 2, () -> {
                    long expected = 100 - (vat.nextRoll() - helper.getLevel().getGameTime()) * 100 / cycle;
                    long value = read(helper, reading, RollGameTests.VAT);
                    helper.assertValueEqual(read(helper, reading, RollGameTests.VAT_2), 0L, "an empty vat");
                    helper.assertValueEqual(value, expected, "progress half a cycle in");
                    helper.assertTrue(value >= 40 && value <= 60, "about half, got " + value);
                }).thenExecuteAfter(cycle - cycle / 2 - 8, () -> {
                    helper.assertValueEqual(vat.nextRoll(), start[0] + cycle, "still the first cycle");
                    long value = read(helper, reading, RollGameTests.VAT);
                    helper.assertTrue(value >= 95 && value < 100, "nearly done, got " + value);
                }).thenSucceed();
    }

    private static long read(GameTestHelper helper, SensorReading reading, BlockPos relative) {
        BlockPos pos = helper.absolutePos(relative);
        BlockEntity entity = helper.getLevel().getBlockEntity(pos);
        return reading.read(helper.getLevel(), pos, helper.getLevel().getBlockState(pos), entity);
    }
}
