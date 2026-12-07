package dev.silencebound.maxtech.farms.config;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.lib.api.config.ConfigBuilder;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.ConfigType;
import dev.silencebound.maxtech.lib.api.config.Configs;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Farms' common config: switches that recipes, datapack registries and creative tabs read. It loads at startup, before
 * the datapacks, on both sides; a change needs a restart. Not in the presets, which are the per-world server config
 * (owner 2026-12-07).
 */
public final class FarmsCommonConfig {
    private static final ConfigBuilder BUILDER = Configs.builder(MaxtechFarms.MOD_ID);
    private static final Supplier<MaterialMode> MATERIALS_MODE;

    private static volatile @Nullable ConfigFile file;

    static {
        BUILDER.push("materials");
        MATERIALS_MODE = BUILDER.comment(
                "Which of Farms' materials the game uses; restart to apply. full: ores and mineral beds in the world,"
                        + " Farms' metals, minerals and alloys, every recipe. light: the same materials, but no"
                        + " world generation; crystal seeds come from a recipe. vanilla: no world generation and"
                        + " none of Farms' minerals and alloys; recipes that use them take a vanilla stand-in"
                        + " (data/<namespace>/maxtech_farms/stand_ins).")
                .defineEnum("mode", MaterialMode.FULL);
        BUILDER.pop();
    }

    private FarmsCommonConfig() {
    }

    /** Registers the file; called once during mod construction. */
    public static void register() {
        file = Configs.register(MaxtechFarms.MOD_ID, ConfigType.COMMON, BUILDER);
    }

    /** The material switch ({@code materials.mode}); {@code full} until the file loads (datagen). */
    public static MaterialMode materialsMode() {
        ConfigFile loaded = file;
        return loaded == null || !loaded.isLoaded() ? MaterialMode.FULL : MATERIALS_MODE.get();
    }
}
