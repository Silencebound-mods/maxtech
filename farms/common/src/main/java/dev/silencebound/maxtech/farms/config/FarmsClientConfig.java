package dev.silencebound.maxtech.farms.config;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.config.ConfigBuilder;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.ConfigType;
import dev.silencebound.maxtech.lib.api.config.Configs;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import org.jspecify.annotations.Nullable;

/** Farms' client config: visuals only, per player. Values are declared in the static initialiser. */
public final class FarmsClientConfig {
    private static final ConfigBuilder BUILDER = Configs.builder(MaxtechFarms.MOD_ID);
    private static final BooleanSupplier SAMPLER_SCREEN;
    private static final IntSupplier ANIMAL_DISTANCE;
    private static final IntSupplier ANIMAL_CAP;

    private static volatile @Nullable ConfigFile file;

    static {
        BUILDER.push("sampler");
        SAMPLER_SCREEN = BUILDER.comment("Show scan information on the sampler's screen while it targets a mob.")
                .define("screenOverlay", true);
        BUILDER.pop();
        BUILDER.push("stalls");
        ANIMAL_DISTANCE = BUILDER.comment("How far in blocks a stall draws its live animal; further stalls show none.")
                .defineInRange("animalDistance", 24, 4, 128);
        ANIMAL_CAP = BUILDER.comment("Most live animals drawn per stall row, the nearest to the camera; 0 draws none.")
                .defineInRange("animalsPerRow", 8, 0, 64);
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

    /** How far in blocks a stall draws its live animal ({@code stalls.animalDistance}); 24 until the file loads. */
    public static int stallAnimalDistance() {
        ConfigFile loaded = file;
        return loaded == null || !loaded.isLoaded() ? 24 : ANIMAL_DISTANCE.getAsInt();
    }

    /** Most live animals drawn per stall row ({@code stalls.animalsPerRow}); 8 until the file loads. */
    public static int stallAnimalsPerRow() {
        ConfigFile loaded = file;
        return loaded == null || !loaded.isLoaded() ? 8 : ANIMAL_CAP.getAsInt();
    }
}
