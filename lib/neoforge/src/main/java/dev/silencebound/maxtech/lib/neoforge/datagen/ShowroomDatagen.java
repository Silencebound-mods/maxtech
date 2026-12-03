package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.showcase.Showroom;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;

/**
 * The showroom dimension for the showcase hall: a flat world with no layers (void) in the void biome, which has no rain
 * and spawns nothing, and a dimension type fixed at noon with sky light and no monster spawning, so the hall is always
 * lit the same for screenshots.
 */
final class ShowroomDatagen {
    static final ResourceKey<DimensionType> TYPE = ResourceKey.create(Registries.DIMENSION_TYPE,
            Showroom.KEY.location());
    static final ResourceKey<LevelStem> STEM = ResourceKey.create(Registries.LEVEL_STEM, Showroom.KEY.location());
    private static final long NOON = 6000L;

    private ShowroomDatagen() {
    }

    static RegistrySetBuilder entries() {
        return new RegistrySetBuilder()
                .add(Registries.DIMENSION_TYPE, context -> context.register(TYPE,
                        new DimensionType(OptionalLong.of(NOON), true, false, false, false, 1.0, true, false, 0, 256,
                                256, BlockTags.INFINIBURN_OVERWORLD, BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0.0F,
                                new DimensionType.MonsterSettings(false, false, ConstantInt.of(0), 0))))
                .add(Registries.LEVEL_STEM, context -> {
                    HolderGetter<Biome> biomes = context.lookup(Registries.BIOME);
                    HolderGetter<DimensionType> types = context.lookup(Registries.DIMENSION_TYPE);
                    FlatLevelGeneratorSettings flat = new FlatLevelGeneratorSettings(Optional.of(HolderSet.direct()),
                            biomes.getOrThrow(Biomes.THE_VOID), List.of());
                    context.register(STEM, new LevelStem(types.getOrThrow(TYPE), new FlatLevelSource(flat)));
                });
    }
}
