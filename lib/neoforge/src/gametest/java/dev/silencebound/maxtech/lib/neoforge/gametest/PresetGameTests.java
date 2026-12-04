package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.config.BalanceData;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import dev.silencebound.maxtech.lib.neoforge.platform.ConfigTranslations;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * {@code standalone.json} gives every value of Lib's server config a default, and neither built-in preset names a value
 * no config defines. A new option without a preset entry fails here instead of at the next server start.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class PresetGameTests {
    private static final String NAME = "presets_complete";
    private static final String LANG = "config_lang_complete";
    private static final String BALANCE = "balance_datapack_overlay";
    private static final String BALANCE_RANGE = "balance_datapack_range";
    private static final String BALANCE_KEY = "sync.listUpdatesPerSecond";
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_1x1x1");
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAME, () -> PresetGameTests::complete);
        FUNCTIONS.register(LANG, () -> PresetGameTests::langComplete);
        FUNCTIONS.register(BALANCE, () -> PresetGameTests::balanceOverlay);
        FUNCTIONS.register(BALANCE_RANGE, () -> PresetGameTests::balanceRange);
    }

    private PresetGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("presets"));
        event.registerTest(MaxtechLib.id(NAME),
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
        event.registerTest(MaxtechLib.id(LANG),
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(LANG)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
        event.registerTest(MaxtechLib.id(BALANCE),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(BALANCE)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
        event.registerTest(MaxtechLib.id(BALANCE_RANGE),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(BALANCE_RANGE)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    /**
     * Datapack values the config spec rejects (out of range, wrong type) are ignored with one problem each and never go
     * live; a valid datapack value survives a save as a datapack value, so a reload without the file hands it back to
     * the preset instead of keeping it as an edit.
     */
    private static void balanceRange(GameTestHelper helper) {
        ConfigFile file = ServerConfig.configFile();
        if (file == null || !file.isLoaded()) {
            throw new GameTestAssertException("Lib's server config is not loaded");
        }
        ResourceManager manager = helper.getLevel().getServer().getResourceManager();
        Object before = file.get(BALANCE_KEY);
        Object budget = file.get("scheduler.ownerBudgetMicros");
        try {
            List<String> problems = BalanceData.reload(manager, "balance_gametest_range");
            helper.assertValueEqual(problems.size(), 3, "one problem per rejected value: " + problems);
            helper.assertValueEqual(file.get(BALANCE_KEY), before, "the out-of-range value was ignored");
            helper.assertValueEqual(file.get("scheduler.ownerBudgetMicros"), budget, "the huge value was ignored");
            file.save();
            helper.assertValueEqual(file.get(BALANCE_KEY), before, "unchanged after a save");

            BalanceData.reload(manager, "balance_gametest");
            helper.assertValueEqual(file.get(BALANCE_KEY), 9, "a valid datapack value applies");
            file.save();
            BalanceData.reload(manager, "balance_gametest_none");
            helper.assertValueEqual(file.get(BALANCE_KEY), before, "no file: back on the preset, not kept as an edit");
        } finally {
            BalanceData.reload(manager, BalanceData.FOLDER);
        }
        helper.succeed();
    }

    /**
     * Datapack balance files read from the server's packs: {@code balance_gametest/b.json} beats {@code a.json} (file
     * name order), {@code a.json}'s unknown key is reported and ignored, and a value edited in the server config
     * survives the next reload. The test folder stands in for {@code balance/}, so other tests never see it. All in one
     * tick; the finally hands the value back to the preset and reapplies the real balance files, which writes the test
     * server's config file back to what it was.
     */
    private static void balanceOverlay(GameTestHelper helper) {
        ConfigFile file = ServerConfig.configFile();
        if (file == null || !file.isLoaded()) {
            throw new GameTestAssertException("Lib's server config is not loaded");
        }
        ResourceManager manager = helper.getLevel().getServer().getResourceManager();
        Object before = file.get(BALANCE_KEY);
        try {
            List<String> problems = BalanceData.reload(manager, "balance_gametest");
            helper.assertTrue(problems.size() == 1 && problems.get(0).contains("no.such.value"),
                    "one problem for the unknown key: " + problems);
            helper.assertValueEqual(file.get(BALANCE_KEY), 9, "the later file's value");
            file.set(BALANCE_KEY, 5);
            file.save();
            BalanceData.reload(manager, "balance_gametest");
            helper.assertValueEqual(file.get(BALANCE_KEY), 5, "the hand-edited value after a reload");
        } finally {
            file.set(BALANCE_KEY, 9);
            BalanceData.reload(manager, BalanceData.FOLDER);
        }
        helper.assertValueEqual(file.get(BALANCE_KEY), before, "the value back on the preset");
        helper.succeed();
    }

    private static void complete(GameTestHelper helper) {
        helper.assertValueEqual(List.of(), ServerConfig.presetProblems(), "preset problems");
        helper.succeed();
    }

    /**
     * Every value and section of every config file (client, common and server) has a name in {@code en_us}, every value
     * a tooltip, and the tooltips match the comments, so NeoForge's config screen shows no raw keys.
     */
    private static void langComplete(GameTestHelper helper) {
        helper.assertValueEqual(List.of(), ConfigTranslations.problems(MaxtechLib.MOD_ID,
                ConfigTranslations.englishLang(ServerConfig.class, MaxtechLib.MOD_ID)), "config lang problems");
        helper.succeed();
    }
}
