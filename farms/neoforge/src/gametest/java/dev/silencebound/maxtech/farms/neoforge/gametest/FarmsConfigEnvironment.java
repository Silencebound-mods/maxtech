package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * A batch environment that overrides Farms server config values for its batch through
 * {@link FarmsServerConfig#setTestOverrides} and drops them in teardown. The overrides sit above the loaded file, so a
 * config reload during the batch (NeoForge correcting a changed file at server start) cannot reset them. Batches run
 * one after another, so no other test sees the values.
 *
 * @param batch
 *            the batch's name; the environment registry refuses two equal values, so it tells equal settings apart
 * @param option
 *            dotted Farms config paths separated by {@code ;}, or empty for none
 * @param value
 *            one value per path, as written in the config file, separated by {@code ;}; integer paths take
 *            {@code int}s, the rest strings
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
record FarmsConfigEnvironment(String batch, String option, String value) implements TestEnvironmentDefinition<Object> {
    static final MapCodec<FarmsConfigEnvironment> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(Codec.STRING.fieldOf("batch").forGetter(FarmsConfigEnvironment::batch),
                    Codec.STRING.fieldOf("option").forGetter(FarmsConfigEnvironment::option),
                    Codec.STRING.fieldOf("value").forGetter(FarmsConfigEnvironment::value))
            .apply(instance, FarmsConfigEnvironment::new));

    /**
     * Research is off in every batch that does not set it: test vats are placed by no player, so they have no team, and
     * the tests of rolls, upgrades and classes are not about research.
     */
    private static final String RESEARCH_MODE = "research.mode";
    /** The overrides of a batch that sets nothing; a test that changes overrides mid-batch goes back to these. */
    static final Map<String, Object> BASE = Map.of(RESEARCH_MODE, "off");
    /**
     * The material switch, which lives in the common config: a batch that names it runs in that mode
     * ({@link MaterialSwitch#overrideMode}), restored in teardown.
     */
    static final String MATERIALS_MODE = "materials.mode";

    /** Config values for {@code batch} that make every cycle succeed, for tests about costs, timing and loot. */
    static FarmsConfigEnvironment alwaysSucceeds(String batch) {
        return new FarmsConfigEnvironment(batch, "success.curve;success.maxPercent", "1=100;100");
    }

    @SubscribeEvent
    static void registerType(RegisterEvent event) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_ENVIRONMENT_DEFINITION_TYPE,
                MaxtechFarms.id("farms_config"), () -> CODEC);
    }

    @Override
    public Object setup(ServerLevel level) {
        if (option.isEmpty()) {
            FarmsServerConfig.setTestOverrides(BASE);
            return Map.of();
        }
        String[] paths = option.split(";", -1);
        String[] values = value.split(";", -1);
        if (paths.length != values.length) {
            throw new IllegalArgumentException("One value per option: " + option + " = " + value);
        }
        Map<String, Object> overrides = new HashMap<>();
        for (int i = 0; i < paths.length; i++) {
            if (paths[i].equals(MATERIALS_MODE)) {
                MaterialSwitch.overrideMode(MaterialMode.valueOf(values[i].toUpperCase(Locale.ROOT)));
                continue;
            }
            Object parsed;
            try {
                parsed = Integer.parseInt(values[i]);
            } catch (NumberFormatException e) {
                parsed = values[i];
            }
            overrides.put(paths[i], parsed);
        }
        BASE.forEach(overrides::putIfAbsent);
        FarmsServerConfig.setTestOverrides(overrides);
        return overrides;
    }

    @Override
    public void teardown(ServerLevel level, Object previous) {
        FarmsServerConfig.clearTestOverrides();
        MaterialSwitch.overrideMode(null);
    }

    @Override
    public MapCodec<FarmsConfigEnvironment> codec() {
        return CODEC;
    }
}
