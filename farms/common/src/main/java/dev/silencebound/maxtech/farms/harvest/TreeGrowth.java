package dev.silencebound.maxtech.farms.harvest;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Grows a sapling's tree once, away from the world (owner 2026-12-09, FM5 open choice 3b): the sapling's tree grower
 * names its feature ({@link TreeCapture}), the feature is placed into a fresh {@link ScratchLevel} on the ground the
 * sapling survives on, and every block it placed from the sapling's height up is counted ({@link TreeShape}). The
 * ground and what a root or dirt placer puts below it are not part of the tree. A sapling with a single tree grows that
 * one, also when its grower has a 2x2 tree (spruce, jungle); a sapling with only a 2x2 tree (dark oak) grows the 2x2
 * one. A growth that throws, places nothing, spills past the scratch box's edge or writes more than
 * {@link ScratchLevel#MAX_BLOCKS} blocks fails, and the sapling is not supported. Server thread only.
 */
final class TreeGrowth {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** How far outside the build height the capture asks the sapling to grow. */
    private static final int OUTSIDE = 256;
    /** The ground the scratch level tries, in order, until the sapling survives on one. */
    private static final Block[] GROUNDS = {net.minecraft.world.level.block.Blocks.GRASS_BLOCK,
            net.minecraft.world.level.block.Blocks.DIRT, net.minecraft.world.level.block.Blocks.MUD,
            net.minecraft.world.level.block.Blocks.MOSS_BLOCK, net.minecraft.world.level.block.Blocks.SAND,
            net.minecraft.world.level.block.Blocks.RED_SAND, net.minecraft.world.level.block.Blocks.CRIMSON_NYLIUM,
            net.minecraft.world.level.block.Blocks.WARPED_NYLIUM, net.minecraft.world.level.block.Blocks.SOUL_SOIL,
            net.minecraft.world.level.block.Blocks.NETHERRACK, net.minecraft.world.level.block.Blocks.END_STONE};

    private TreeGrowth() {
    }

    /** Whether {@code block} is a sapling whose tree this can look for. */
    static boolean isSapling(Block block) {
        return block instanceof BonemealableBlock
                && (block instanceof SaplingBlock || block.defaultBlockState().is(BlockTags.SAPLINGS));
    }

    /** The seed a sapling's growth uses, so a sapling grows the same tree in every world. */
    static long seed(ResourceLocation sapling) {
        return sapling.toString().hashCode() * 0x9E3779B97F4A7C15L;
    }

    /**
     * The feature {@code sapling} grows from one block, found by asking it to grow outside the build height above
     * {@code at}'s column; null when its growth fires no grow-feature event (it does not use a tree grower) or another
     * mod cancels it. Changes no block and loads no chunk.
     */
    static @Nullable Holder<ConfiguredFeature<?, ?>> find(ServerLevel level, BlockPos at, Block sapling,
            ResourceLocation id) {
        if (!(sapling instanceof BonemealableBlock grower)) {
            return null;
        }
        BlockState state = sapling.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.STAGE)) {
            // stage 0 only moves a sapling to stage 1; stage 1 grows
            state = state.setValue(BlockStateProperties.STAGE, 1);
        }
        BlockPos outside = outside(level, at);
        TreeCapture capture = TreeCapture.begin(level, outside);
        try {
            grower.performBonemeal(level, RandomSource.create(seed(id)), outside, state);
        } catch (RuntimeException e) {
            LOGGER.warn("Farms could not find the tree of sapling {}: {}", id, e.toString());
            return null;
        } finally {
            capture.end();
        }
        return capture.single();
    }

    /** A position in {@code at}'s column outside the build height, below it where the block position can hold it. */
    static BlockPos outside(ServerLevel level, BlockPos at) {
        int below = level.getMinBuildHeight() - OUTSIDE;
        int y = below >= -2000 ? below : level.getMaxBuildHeight() + OUTSIDE;
        return new BlockPos(at.getX(), y, at.getZ());
    }

    /**
     * Grows {@code feature} from {@code sapling} in a scratch level and counts its blocks; null when the growth fails.
     */
    static @Nullable TreeShape grow(ServerLevel level, Block sapling, ResourceLocation id,
            Holder<ConfiguredFeature<?, ?>> feature) {
        ResourceLocation featureId = feature.unwrapKey().map(ResourceKey::location).orElse(null);
        if (featureId == null) {
            LOGGER.warn("Farms does not grow sapling {}: its tree is an unnamed feature", id);
            return null;
        }
        Holder<Biome> plains = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        BlockPos origin = ScratchLevel.origin();
        RandomSource random = RandomSource.create(seed(id));
        ScratchLevel scratch = null;
        for (Block ground : GROUNDS) {
            ScratchLevel candidate = new ScratchLevel(level.registryAccess(), level.dimensionType(), plains, seed(id),
                    random, ground.defaultBlockState());
            if (sapling.defaultBlockState().canSurvive(candidate, origin)) {
                scratch = candidate;
                break;
            }
        }
        if (scratch == null) {
            scratch = new ScratchLevel(level.registryAccess(), level.dimensionType(), plains, seed(id), random,
                    net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        }
        boolean placed;
        try {
            placed = feature.value().place(scratch, level.getChunkSource().getGenerator(), random, origin);
        } catch (RuntimeException e) {
            LOGGER.warn("Farms could not grow the tree of sapling {} ({}): {}", id, featureId, e.toString());
            return null;
        }
        if (!placed || scratch.overflowed() || scratch.spilled() > 0) {
            LOGGER.warn("Farms could not grow the tree of sapling {} ({}): placed {}, spilled {}, overflowed {}", id,
                    featureId, placed, scratch.spilled(), scratch.overflowed());
            return null;
        }
        List<TreeShape.Blocks> blocks = count(scratch);
        return blocks.isEmpty() ? null : new TreeShape(featureId, blocks);
    }

    private static List<TreeShape.Blocks> count(ScratchLevel scratch) {
        Object2IntLinkedOpenHashMap<BlockState> counts = new Object2IntLinkedOpenHashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Long2ObjectMap.Entry<BlockState> entry : scratch.placed().long2ObjectEntrySet()) {
            BlockState state = entry.getValue();
            pos.set(BlockPos.getX(entry.getLongKey()), BlockPos.getY(entry.getLongKey()),
                    BlockPos.getZ(entry.getLongKey()));
            if (pos.getY() < ScratchLevel.ORIGIN_Y || state.isAir() || state.getBlock() instanceof LiquidBlock) {
                continue;
            }
            counts.addTo(state, 1);
        }
        List<TreeShape.Blocks> out = new ArrayList<>(counts.size());
        for (Object2IntMap.Entry<BlockState> entry : counts.object2IntEntrySet()) {
            out.add(new TreeShape.Blocks(entry.getKey(), entry.getIntValue()));
        }
        return out;
    }
}
