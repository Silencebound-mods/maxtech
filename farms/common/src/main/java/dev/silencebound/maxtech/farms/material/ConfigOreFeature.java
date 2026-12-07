package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * One of Farms' ores: plain vanilla ore veins. The placed feature has no placement modifiers, so it runs once per chunk
 * and reads its vein count, size and heights from the server config ({@code worldgen.<ore>}) as the chunk generates.
 * Which dimension gets it is the biome modifier's choice; which host rock takes which ore block is the targets'.
 * <p>
 * An ore with a rival tag (zinc's {@code c:ores/zinc}) places nothing while that block tag holds a block of another
 * mod, so a pack with another mod's zinc ore gets one zinc ore in its world. Farms' zinc items and recipes stay.
 */
public final class ConfigOreFeature extends Feature<NoneFeatureConfiguration> {
    private static final int CHUNK = 16;

    private final FarmsOre ore;
    private final Supplier<List<OreConfiguration.TargetBlockState>> targets;
    private final @Nullable TagKey<Block> rivals;
    // Built on first use, after the ore blocks exist, and again only when the configured size changes.
    private volatile @Nullable OreConfiguration configuration;

    /**
     * The feature for {@code ore}, placing {@code targets} (read on first use); skipped while {@code rivals}, when not
     * null, holds a block of another namespace.
     */
    public ConfigOreFeature(FarmsOre ore, Supplier<List<OreConfiguration.TargetBlockState>> targets,
            @Nullable TagKey<Block> rivals) {
        super(NoneFeatureConfiguration.CODEC);
        this.ore = ore;
        this.targets = targets;
        this.rivals = rivals;
    }

    /** The ore whose config this feature reads. */
    public FarmsOre ore() {
        return ore;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        return placeVeins(context.level(), context.chunkGenerator(), context.random(), context.origin());
    }

    /** Whether another mod's ore is in the rival tag, so this one stays out of the world. */
    public boolean hasRival() {
        TagKey<Block> tag = rivals;
        if (tag == null) {
            return false;
        }
        for (Holder<Block> block : BuiltInRegistries.BLOCK.getTagOrEmpty(tag)) {
            if (block instanceof Holder.Reference<Block> reference
                    && !reference.key().location().getNamespace().equals(MaxtechFarms.MOD_ID)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The veins of one chunk whose minimum corner is {@code origin}; false when it placed nothing. Places nothing
     * outside the {@code full} material mode, also when a pack moved the feature into its own biome modifier.
     */
    public boolean placeVeins(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        if (!MaterialSwitch.worldgen()) {
            return false;
        }
        int count = FarmsServerConfig.worldgenVeins(ore);
        int bottom = Math.max(FarmsServerConfig.worldgenMinY(ore), level.getMinBuildHeight());
        int top = Math.min(FarmsServerConfig.worldgenMaxY(ore), level.getMaxBuildHeight() - 1);
        if (count <= 0 || top < bottom || hasRival()) {
            return false;
        }
        OreConfiguration current = configuration(FarmsServerConfig.worldgenVeinSize(ore));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int i = 0; i < count; i++) {
            pos.set(origin.getX() + random.nextInt(CHUNK), bottom + random.nextInt(top - bottom + 1),
                    origin.getZ() + random.nextInt(CHUNK));
            placed |= Feature.ORE.place(current, level, generator, random, pos);
        }
        return placed;
    }

    private OreConfiguration configuration(int size) {
        OreConfiguration current = configuration;
        if (current == null || current.size != size) {
            current = new OreConfiguration(targets.get(), size);
            configuration = current;
        }
        return current;
    }
}
