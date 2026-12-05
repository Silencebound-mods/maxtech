package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.research.CultureCredit;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Every server config value of Farms has a value in every built-in preset, and neither built-in preset names a value no
 * config defines. A new option without a preset entry fails here instead of at the next server start.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class PresetGameTests {
    private static final String NAME = "presets_complete";
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private PresetGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(NAME), () -> (Consumer<GameTestHelper>) PresetGameTests::complete);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("presets"));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    private static void complete(GameTestHelper helper) {
        helper.assertValueEqual(List.of(), FarmsServerConfig.presetProblems(), "preset problems");
        // The research keys' defaults, which this server's config was made from.
        helper.assertValueEqual(FarmsServerConfig.researchMode(), ResearchSetting.TREE, "research.mode");
        helper.assertValueEqual(FarmsServerConfig.researchCostMultiplier(), 1.0, "research.costMultiplier");
        // The first-culture bonus is what one class I specimen of a fresh sample earns in an hour at Normal.
        int cycle = CycleNumbers.cycleTicks(DangerClass.I, false, 100, Specimen.MIN_VALUE);
        int chance = CycleNumbers.chance(Specimen.MIN_VALUE, DangerClass.I);
        long hour = 72_000L / cycle * chance / SuccessCurve.CERTAIN
                * CultureCredit.points(FarmsServerConfig.researchPointsPerCycle(), DangerClass.I, false, 0);
        helper.assertValueEqual(FarmsServerConfig.researchFirstCultureBonus(), hour, "research.firstCultureBonus");
        helper.succeed();
    }
}
