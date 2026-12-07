package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Decorates one chunk's exposed bed ores: a living specimen on an ore with air above it, and crystals on cave surfaces
 * within {@link #REACH} blocks of an ore next to air. Runs after the ore features in the same step (the biome modifier
 * lists it after them) and finds the ores by scanning only the chunk sections that may hold them. Every block it places
 * stays in the chunk being generated. Chances come from {@code worldgen.<ore>.specimenChance} and
 * {@code clusterChance}.
 */
public final class MineralBedFeature extends Feature<NoneFeatureConfiguration> {
    /** How far from an exposed ore a crystal may sit, per axis. */
    public static final int REACH = 3;
    private static final int CLUSTER_TRIES = 6;
    private static final int CHUNK = 16;
    private static final Direction[] DIRECTIONS = Direction.values();

    private final MineralBed bed;
    private final Predicate<BlockState> isOre;

    public MineralBedFeature(MineralBed bed) {
        super(NoneFeatureConfiguration.CODEC);
        this.bed = bed;
        this.isOre = bed::isOre;
    }

    /** The bed this feature decorates. */
    public MineralBed bed() {
        return bed;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        return decorate(context.level(), context.random(), context.origin(),
                FarmsServerConfig.worldgenSpecimenChance(bed.ore()),
                FarmsServerConfig.worldgenClusterChance(bed.ore()));
    }

    /**
     * Decorates the bed ores of the chunk holding {@code origin} with the given chances (0 to 1); false when it placed
     * nothing. Places nothing outside the {@code full} material mode.
     */
    public boolean decorate(WorldGenLevel level, RandomSource random, BlockPos origin, double specimenChance,
            double clusterChance) {
        if (!MaterialSwitch.worldgen() || (specimenChance <= 0.0 && clusterChance <= 0.0)) {
            return false;
        }
        ChunkAccess chunk = level.getChunk(origin);
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        BlockState specimen = BedContent.specimen(bed).get().defaultBlockState();
        List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos ore = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir() || !section.maybeHas(isOre)) {
                continue;
            }
            int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int y = 0; y < CHUNK; y++) {
                for (int z = 0; z < CHUNK; z++) {
                    for (int x = 0; x < CHUNK; x++) {
                        if (!bed.isOre(section.getBlockState(x, y, z))) {
                            continue;
                        }
                        ore.set(x0 + x, y0 + y, z0 + z);
                        if (!exposed(level, ore, at)) {
                            continue;
                        }
                        at.setWithOffset(ore, Direction.UP);
                        if (specimenChance > 0.0 && level.getBlockState(at).isAir() && !level.isOutsideBuildHeight(at)
                                && random.nextDouble() < specimenChance) {
                            placed |= level.setBlock(at, specimen, Block.UPDATE_CLIENTS);
                        }
                        if (clusterChance > 0.0 && random.nextDouble() < clusterChance) {
                            placed |= crystal(level, random, ore, at, x0, z0, crystals);
                        }
                    }
                }
            }
        }
        return placed;
    }

    private static boolean exposed(WorldGenLevel level, BlockPos ore, BlockPos.MutableBlockPos at) {
        for (Direction direction : DIRECTIONS) {
            if (level.getBlockState(at.setWithOffset(ore, direction)).isAir()) {
                return true;
            }
        }
        return false;
    }

    /** One crystal of a random size on a sturdy face of an air block near {@code ore}, inside the chunk. */
    private static boolean crystal(WorldGenLevel level, RandomSource random, BlockPos ore, BlockPos.MutableBlockPos at,
            int x0, int z0, List<RegistryEntry<Block, AmethystClusterBlock>> crystals) {
        BlockPos.MutableBlockPos support = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < CLUSTER_TRIES; attempt++) {
            at.setWithOffset(ore, random.nextInt(2 * REACH + 1) - REACH, random.nextInt(2 * REACH + 1) - REACH,
                    random.nextInt(2 * REACH + 1) - REACH);
            if (at.getX() < x0 || at.getX() >= x0 + CHUNK || at.getZ() < z0 || at.getZ() >= z0 + CHUNK
                    || level.isOutsideBuildHeight(at) || !level.getBlockState(at).isAir()) {
                continue;
            }
            int first = random.nextInt(DIRECTIONS.length);
            for (int i = 0; i < DIRECTIONS.length; i++) {
                Direction facing = DIRECTIONS[(first + i) % DIRECTIONS.length];
                support.setWithOffset(at, facing.getOpposite());
                if (level.getBlockState(support).isFaceSturdy(level, support, facing)) {
                    BlockState crystal = crystals.get(random.nextInt(crystals.size())).get().defaultBlockState()
                            .setValue(AmethystClusterBlock.FACING, facing);
                    return level.setBlock(at, crystal, Block.UPDATE_CLIENTS);
                }
            }
        }
        return false;
    }
}
