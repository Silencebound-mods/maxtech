package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The research cells of the FM7 unlocks (item 7, owner 2026-12-11): the Gene Bridge in Sampling II of every tab,
 * catalysts II and III in Output II and III of every tab, climate cards in Containment II (Sampling II in Animals).
 * Each cell opens its unlock for a team that did not have it, in every tab.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class Fm7ResearchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final String NAME = "research_fm7_cells_in_every_tab";
    private static final List<String> TABS = List.of(ResearchEntries.MOBS, ResearchEntries.MINERALS,
            ResearchEntries.CROPS, ResearchEntries.ANIMALS);

    private Fm7ResearchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME), () -> Fm7ResearchGameTests::cells);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(NAME),
                new FarmsConfigEnvironment(NAME, "research.mode", "tree"));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 100, 0, true)));
    }

    /** In every tab each FM7 cell opens its unlock for a fresh team,. */
    private static void cells(GameTestHelper helper) {
        for (String tab : TABS) {
            String climateColumn = tab.equals(ResearchEntries.ANIMALS) ? "sampling" : "containment";
            check(helper, tab + "/sampling_2", FarmsGates.GENE_BRIDGE);
            check(helper, tab + "/output_2", Objects.requireNonNull(FarmsGates.ofCatalyst(2)));
            check(helper, tab + "/output_3", Objects.requireNonNull(FarmsGates.ofCatalyst(3)));
            check(helper, tab + "/" + climateColumn + "_2", FarmsGates.CLIMATE_CARD);
        }
        helper.succeed();
    }

    private static void check(GameTestHelper helper, String cell, FarmsGate gate) {
        UUID team = UUID.randomUUID();
        var owner = GelVat.ownedBy(team);
        var level = helper.getLevel();
        helper.assertFalse(gate.test(level, owner), cell + ": locked before");
        helper.assertValueEqual(
                Research.grant(Research.team(level.getServer(), FarmsResearch.TREE, team), MaxtechFarms.id(cell)),
                Research.Result.DONE, "granting " + cell);
        helper.assertTrue(gate.test(level, owner), cell + ": open after");
    }
}
