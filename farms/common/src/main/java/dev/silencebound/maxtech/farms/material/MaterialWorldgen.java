package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

/**
 * The ore features and the keys of their configured and placed features. Farms' datagen writes one biome modifier per
 * dimension: zinc, phosphorite and vitrium into the Overworld's underground ores, cinderite into the Nether's
 * underground decoration (vanilla's nether ores' step) and void salt into the End's underground ores. Each modifier
 * then lists its dimension's mineral bed feature, so the bed runs after its ore has been placed.
 */
public final class MaterialWorldgen {
    private static final Registrar<Feature<?>> FEATURES = Registrars.create(MaxtechFarms.MOD_ID, Registries.FEATURE);
    private static final RuleTest STONE = new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES);
    private static final RuleTest DEEPSLATE = new TagMatchTest(BlockTags.DEEPSLATE_ORE_REPLACEABLES);

    public static final RegistryEntry<Feature<?>, ConfigOreFeature> ZINC_ORE = FEATURES.register("zinc_ore",
            () -> new ConfigOreFeature(FarmsOre.ZINC,
                    () -> List.of(target(STONE, MaterialContent.ZINC_ORE.get()),
                            target(DEEPSLATE, MaterialContent.DEEPSLATE_ZINC_ORE.get())),
                    MaterialTags.block("ores", FarmsOre.ZINC)));
    public static final RegistryEntry<Feature<?>, ConfigOreFeature> PHOSPHORITE_ORE = FEATURES.register(
            "phosphorite_ore",
            () -> new ConfigOreFeature(FarmsOre.PHOSPHORITE,
                    () -> List.of(target(STONE, MaterialContent.PHOSPHORITE_ORE.get()),
                            target(DEEPSLATE, MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get())),
                    null));
    public static final RegistryEntry<Feature<?>, ConfigOreFeature> VITRIUM_ORE = FEATURES.register("vitrium_ore",
            () -> new ConfigOreFeature(FarmsOre.VITRIUM,
                    () -> List.of(target(DEEPSLATE, MaterialContent.DEEPSLATE_VITRIUM_ORE.get())), null));
    public static final RegistryEntry<Feature<?>, ConfigOreFeature> CINDERITE_ORE = FEATURES.register("cinderite_ore",
            () -> new ConfigOreFeature(FarmsOre.CINDERITE,
                    () -> List.of(target(new BlockMatchTest(Blocks.NETHERRACK), MaterialContent.CINDERITE_ORE.get())),
                    null));
    public static final RegistryEntry<Feature<?>, ConfigOreFeature> VOID_SALT_ORE = FEATURES.register("void_salt_ore",
            () -> new ConfigOreFeature(FarmsOre.VOID_SALT,
                    () -> List.of(target(new BlockMatchTest(Blocks.END_STONE), MaterialContent.VOID_SALT_ORE.get())),
                    null));

    public static final RegistryEntry<Feature<?>, MineralBedFeature> PHOSPHORITE_BED = bed(MineralBed.PHOSPHORITE);
    public static final RegistryEntry<Feature<?>, MineralBedFeature> CINDERITE_BED = bed(MineralBed.CINDERITE);
    public static final RegistryEntry<Feature<?>, MineralBedFeature> VOID_SALT_BED = bed(MineralBed.VOID_SALT);

    private MaterialWorldgen() {
    }

    /** Loads the class so the features are queued before registration; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }

    /** The features in {@link FarmsOre} order. */
    public static List<RegistryEntry<Feature<?>, ConfigOreFeature>> features() {
        return List.of(ZINC_ORE, PHOSPHORITE_ORE, VITRIUM_ORE, CINDERITE_ORE, VOID_SALT_ORE);
    }

    /** The mineral bed features in {@link MineralBed} order. */
    public static List<RegistryEntry<Feature<?>, MineralBedFeature>> beds() {
        return List.of(PHOSPHORITE_BED, CINDERITE_BED, VOID_SALT_BED);
    }

    /** The configured feature key of {@code bed} ({@code maxtech_farms:phosphorite_bed}). */
    public static ResourceKey<ConfiguredFeature<?, ?>> configured(MineralBed bed) {
        return ResourceKey.create(Registries.CONFIGURED_FEATURE, MaxtechFarms.id(bed.ore().id() + "_bed"));
    }

    /**
     * The placed feature key of {@code bed} ({@code maxtech_farms:phosphorite_bed}); its dimension's biome modifier
     * lists it after the ores.
     */
    public static ResourceKey<PlacedFeature> placed(MineralBed bed) {
        return ResourceKey.create(Registries.PLACED_FEATURE, MaxtechFarms.id(bed.ore().id() + "_bed"));
    }

    private static RegistryEntry<Feature<?>, MineralBedFeature> bed(MineralBed bed) {
        return FEATURES.register(bed.ore().id() + "_bed", () -> new MineralBedFeature(bed));
    }

    /** The configured feature key of {@code ore}, named like the ore ({@code maxtech_farms:zinc_ore}). */
    public static ResourceKey<ConfiguredFeature<?, ?>> configured(FarmsOre ore) {
        return ResourceKey.create(Registries.CONFIGURED_FEATURE, MaxtechFarms.id(ore.id() + "_ore"));
    }

    /** The placed feature key of {@code ore} ({@code maxtech_farms:zinc_ore}). */
    public static ResourceKey<PlacedFeature> placed(FarmsOre ore) {
        return ResourceKey.create(Registries.PLACED_FEATURE, MaxtechFarms.id(ore.id() + "_ore"));
    }

    private static OreConfiguration.TargetBlockState target(RuleTest host, Block ore) {
        return OreConfiguration.target(host, ore.defaultBlockState());
    }
}
