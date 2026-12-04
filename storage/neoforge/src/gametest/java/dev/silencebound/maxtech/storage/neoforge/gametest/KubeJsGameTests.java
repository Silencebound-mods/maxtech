package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Storage's and Lib's KubeJS events with the real KubeJS (-PwithKubeJs=true; the run copies the scripts in
 * {@code src/gametest/kubejs} into its game folder): {@code researchCompleted} and {@code registerRecipeMappings}. The
 * logic, crafting job and Recipe Book events are tested beside their recorder tests ({@code kubejs_*} in
 * {@link LogicActionGameTests}, {@link CraftingCpuGameTests} and {@link RecipeLibraryGameTests}). Registered only while
 * KubeJS is loaded.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class KubeJsGameTests {
    private static final List<String> NAMES = new ArrayList<>();

    static {
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded("kubejs")) {
            register("kubejs_research_completed", KubeJsGameTests::researchCompleted);
            register("kubejs_recipe_mappings", KubeJsGameTests::recipeMappings);
        }
    }

    private KubeJsGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (NAMES.isEmpty()) {
            return;
        }
        var environment = event.registerEnvironment(MaxtechStorage.id("kubejs_events"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_7x2x3"), 100);
        }
    }

    /** Granting a research entry reaches the server script once, with the tree, the entry and the team. */
    private static void researchCompleted(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "kubejs_researcher");
        ResearchState team = StorageResearch.team(owner);
        ResourceLocation entry = MaxtechStorage.id("holo_displays");
        helper.assertValueEqual(Research.grant(team, entry), Research.Result.DONE, "granted");
        Research.grant(team, entry);
        String line = "research:" + StorageResearch.TREE.id() + ":" + entry + ":" + team.team();
        helper.assertValueEqual(KubeJsProbe.lines().stream().filter(line::equals).count(), 1L, "heard once: " + line);
        helper.succeed();
    }

    /** The startup script's mapping (a smoker runs campfire cooking) is known to auto-detection. */
    private static void recipeMappings(GameTestHelper helper) {
        helper.assertTrue(WorkerRecipeTypes.runs(ResourceLocation.withDefaultNamespace("smoker"),
                ResourceLocation.withDefaultNamespace("campfire_cooking")), "the script's mapping");
        helper.succeed();
    }
}
