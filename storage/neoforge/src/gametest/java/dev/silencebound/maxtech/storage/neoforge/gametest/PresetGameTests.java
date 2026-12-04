package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.config.BalanceData;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.neoforge.platform.ConfigTranslations;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * {@code standalone.json} gives every server config value of Storage a default, and neither built-in preset names a
 * value no config defines. A new option without a preset entry fails here instead of at the next server start.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PresetGameTests {
    private static final String NAME = "presets_complete";
    private static final String LANG = "config_lang_complete";
    private static final String BALANCE = "balance_datapack_storage_key";
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAME, () -> PresetGameTests::complete);
        FUNCTIONS.register(LANG, () -> PresetGameTests::langComplete);
        FUNCTIONS.register(BALANCE, () -> PresetGameTests::balanceStorageKey);
    }

    private PresetGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("presets"));
        event.registerTest(MaxtechStorage.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
        event.registerTest(MaxtechStorage.id(LANG),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(LANG)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
        event.registerTest(MaxtechStorage.id(BALANCE),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(BALANCE)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    /**
     * A Storage key in a datapack balance file ({@code balance_gametest/a.json} stands in for {@code balance/}) takes
     * effect through the usual config supplier, and the real balance files are reapplied afterwards.
     */
    private static void balanceStorageKey(GameTestHelper helper) {
        int before = StorageServerConfig.CABLE_CHANNELS_TIER_1.getAsInt();
        ResourceManager manager = helper.getLevel().getServer().getResourceManager();
        try {
            BalanceData.reload(manager, "balance_gametest");
            helper.assertValueEqual(StorageServerConfig.CABLE_CHANNELS_TIER_1.getAsInt(), 77,
                    "the datapack's tier-1 channels");
        } finally {
            BalanceData.reload(manager, BalanceData.FOLDER);
        }
        helper.assertValueEqual(StorageServerConfig.CABLE_CHANNELS_TIER_1.getAsInt(), before, "back on the preset");
        helper.succeed();
    }

    private static void complete(GameTestHelper helper) {
        helper.assertValueEqual(List.of(), StorageServerConfig.presetProblems(), "preset problems");
        helper.succeed();
    }

    /**
     * Every value and section of every config file (client, common and server) has a name in {@code en_us}, every value
     * a tooltip, and the tooltips match the comments, so NeoForge's config screen shows no raw keys.
     */
    private static void langComplete(GameTestHelper helper) {
        helper.assertValueEqual(List.of(),
                ConfigTranslations.problems(MaxtechStorage.MOD_ID,
                        ConfigTranslations.englishLang(StorageServerConfig.class, MaxtechStorage.MOD_ID)),
                "config lang problems");
        helper.succeed();
    }
}
