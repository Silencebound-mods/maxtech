package dev.silencebound.maxtech.farms.config;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.config.ConfigBuilder;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.ConfigType;
import dev.silencebound.maxtech.lib.api.config.Configs;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

/** Farms' client config: visuals only, per player. Values are declared in the static initialiser. */
public final class FarmsClientConfig {
    private static final ConfigBuilder BUILDER = Configs.builder(MaxtechFarms.MOD_ID);
    private static final BooleanSupplier SAMPLER_SCREEN;

    private static volatile @Nullable ConfigFile file;

    static {
        BUILDER.push("sampler");
        SAMPLER_SCREEN = BUILDER.comment("Show scan information on the sampler's screen while it targets a mob.")
                .define("screenOverlay", true);
        BUILDER.pop();
    }

    private FarmsClientConfig() {
    }

    /** Registers the file; called once during mod construction. */
    public static void register() {
        file = Configs.register(MaxtechFarms.MOD_ID, ConfigType.CLIENT, BUILDER);
    }

    /** Whether the sampler draws its screen overlay ({@code sampler.screenOverlay}); on until the file loads. */
    public static boolean samplerScreen() {
        ConfigFile loaded = file;
        return loaded == null || !loaded.isLoaded() || SAMPLER_SCREEN.getAsBoolean();
    }
}
