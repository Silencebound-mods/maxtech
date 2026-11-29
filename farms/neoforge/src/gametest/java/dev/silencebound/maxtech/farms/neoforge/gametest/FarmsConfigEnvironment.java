package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * A batch environment that sets Farms server config values for its batch in memory (no save, so nothing is written or
 * reloaded) and puts them back in teardown. Batches run one after another, so no other test sees the values.
 *
 * @param batch
 *            the batch's name; the environment registry refuses two equal values, so it tells equal settings apart
 * @param option
 *            dotted Farms config paths separated by {@code ;}, or empty for none
 * @param value
 *            one value per path, as written in the config file, separated by {@code ;}
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
record FarmsConfigEnvironment(String batch, String option, String value) implements TestEnvironmentDefinition<Object> {
    static final MapCodec<FarmsConfigEnvironment> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(Codec.STRING.fieldOf("batch").forGetter(FarmsConfigEnvironment::batch),
                    Codec.STRING.fieldOf("option").forGetter(FarmsConfigEnvironment::option),
                    Codec.STRING.fieldOf("value").forGetter(FarmsConfigEnvironment::value))
            .apply(instance, FarmsConfigEnvironment::new));

    /** Config values for {@code batch} that make every cycle succeed, for tests about costs, timing and loot. */
    static FarmsConfigEnvironment alwaysSucceeds(String batch) {
        return new FarmsConfigEnvironment(batch, "success.curve;success.maxPercent", "1=100;100");
    }

    @SubscribeEvent
    static void registerType(RegisterEvent event) {
        event.register(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, MaxtechFarms.id("farms_config"), () -> CODEC);
    }

    private static ConfigFile config() {
        ConfigFile file = FarmsServerConfig.configFile();
        if (file == null || !file.isLoaded()) {
            throw new IllegalStateException("Farms' server config is not loaded");
        }
        return file;
    }

    @Override
    public Object setup(ServerLevel level) {
        if (option.isEmpty()) {
            return List.of();
        }
        String[] paths = option.split(";", -1);
        String[] values = value.split(";", -1);
        if (paths.length != values.length) {
            throw new IllegalArgumentException("One value per option: " + option + " = " + value);
        }
        ConfigFile file = config();
        List<Object> previous = new ArrayList<>(paths.length);
        for (int i = 0; i < paths.length; i++) {
            Object before = file.get(paths[i]);
            Object parsed = switch (before) {
                case Integer _ -> Integer.parseInt(values[i]);
                case Long _ -> Long.parseLong(values[i]);
                case Boolean _ -> Boolean.parseBoolean(values[i]);
                case String _ -> values[i];
                default -> throw new IllegalArgumentException("Unsupported option type for " + paths[i]);
            };
            previous.add(before);
            file.set(paths[i], parsed);
        }
        return previous;
    }

    @Override
    public void teardown(ServerLevel level, Object previous) {
        if (!option.isEmpty() && previous instanceof List<?> values) {
            String[] paths = option.split(";", -1);
            ConfigFile file = config();
            for (int i = paths.length - 1; i >= 0; i--) {
                Object before = values.get(i);
                if (before != null) {
                    file.set(paths[i], before);
                }
            }
        }
    }

    @Override
    public MapCodec<FarmsConfigEnvironment> codec() {
        return CODEC;
    }
}
