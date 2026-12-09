package dev.silencebound.maxtech.farms.harvest;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Grows a sapling's trees away from the world (owner 2026-12-09, FM5 open choice 3b). Nothing here runs on the real
 * level: the sapling's {@link TreeGrower} (a {@link SaplingBlock}'s, read through its codec, or the azalea's) names its
 * features, which {@link #pick} chooses between as vanilla's grower does, and the chosen feature is placed into a fresh
 * {@link ScratchLevel} on the ground the sapling survives on. Every block it placed from the sapling's height up is
 * counted ({@link TreeShape}); the ground and what a root or dirt placer puts below it are not part of the tree. Each
 * sapling grows {@link #TREES} trees, one per seed, so the grower's variants (oak's fancy oak) turn up as often as they
 * would in the world. One sapling grows the single tree when the grower has one (spruce, jungle) and the 2x2 tree only
 * when it has nothing else (dark oak). Server thread only.
 * <p>
 * Vanilla keeps a grower's feature keys private, so {@link #pick} reads them by reflection (Mojang's names, which
 * NeoForge 1.21.1 runs with); if that fails every sapling is not supported, and nothing else breaks.
 */
public final class TreeGrowth {
    /** Trees grown per sapling, each from its own seed; a cycle yields one of them. */
    public static final int TREES = 16;

    private static final Logger LOGGER = LogUtils.getLogger();
    /** The ground the scratch level tries, in order, until the sapling survives on one. */
    private static final Block[] GROUNDS = {Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.MUD, Blocks.MOSS_BLOCK, Blocks.SAND,
            Blocks.RED_SAND, Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM, Blocks.SOUL_SOIL, Blocks.NETHERRACK,
            Blocks.END_STONE};
    private static final @Nullable GrowerFields FIELDS = GrowerFields.find();

    /** How one growth ended. */
    public enum Result {
        /** The tree grew and has blocks. */
        GROWN,
        /** The feature threw, or recursed past the stack (a feature that needs the real world throws). */
        THREW,
        /** The feature placed nothing or said it could not grow. */
        PLACED_NOTHING,
        /** The feature wrote outside the scratch box. */
        SPILLED,
        /** The feature wrote more than {@link ScratchLevel#MAX_BLOCKS} blocks. */
        OVERFLOWED,
        /** The feature read or wrote more often than the scratch level allows (a loop). */
        TOO_MANY_STEPS
    }

    /** A growth's result and, when {@link Result#GROWN}, the tree. */
    public record Growth(Result result, @Nullable TreeShape shape) {
    }

    private TreeGrowth() {
    }

    /** Whether {@code block} is a sapling: a {@link SaplingBlock} or a block in {@code #minecraft:saplings}. */
    static boolean isSapling(Block block) {
        return block instanceof SaplingBlock || block.defaultBlockState().is(net.minecraft.tags.BlockTags.SAPLINGS);
    }

    /**
     * The tree grower of {@code block}: a {@link SaplingBlock}'s, read from its codec, or the azalea's; null for any
     * other block, whose growth this never runs.
     */
    @VisibleForTesting
    public static @Nullable TreeGrower grower(Block block) {
        if (block instanceof AzaleaBlock) {
            return TreeGrower.AZALEA;
        }
        if (!(block instanceof SaplingBlock sapling)) {
            return null;
        }
        JsonElement json = SaplingBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, sapling).result().orElse(null);
        if (json == null || !json.isJsonObject() || !json.getAsJsonObject().has("tree")) {
            return null;
        }
        return TreeGrower.CODEC.parse(JsonOps.INSTANCE, json.getAsJsonObject().get("tree")).result().orElse(null);
    }

    /**
     * The seed of a sapling's tree {@code index}, so a sapling grows the same trees in every world; mixed, because a
     * legacy random's first float is nearly the same for neighbouring seeds.
     */
    static long seed(ResourceLocation sapling, int index) {
        return HashCommon.mix(sapling.toString().hashCode() * 0x9E3779B97F4A7C15L + index);
    }

    /**
     * The feature {@code grower} grows from one sapling, as vanilla picks it with {@code random} (a secondary tree at
     * the grower's chance), without the bee variants; the 2x2 tree only when there is no single one. Null when the
     * grower names neither, or its fields cannot be read.
     */
    static @Nullable ResourceKey<ConfiguredFeature<?, ?>> pick(TreeGrower grower, RandomSource random) {
        GrowerFields fields = FIELDS;
        if (fields == null) {
            return null;
        }
        try {
            float chance = fields.secondaryChance.getFloat(grower);
            ResourceKey<ConfiguredFeature<?, ?>> tree = key(fields.tree, grower);
            if (tree != null) {
                ResourceKey<ConfiguredFeature<?, ?>> secondary = key(fields.secondaryTree, grower);
                return secondary != null && random.nextFloat() < chance ? secondary : tree;
            }
            ResourceKey<ConfiguredFeature<?, ?>> mega = key(fields.megaTree, grower);
            ResourceKey<ConfiguredFeature<?, ?>> secondaryMega = key(fields.secondaryMegaTree, grower);
            return secondaryMega != null && random.nextFloat() < chance ? secondaryMega : mega;
        } catch (IllegalAccessException | RuntimeException e) {
            LOGGER.warn("Farms cannot read a tree grower's trees: {}", e.toString());
            return null;
        }
    }

    @SuppressWarnings("unchecked") // the field's declared type
    private static @Nullable ResourceKey<ConfiguredFeature<?, ?>> key(Field field, TreeGrower grower)
            throws IllegalAccessException {
        Object value = field.get(grower);
        return value instanceof Optional<?> optional && optional.isPresent()
                ? (ResourceKey<ConfiguredFeature<?, ?>>) optional.get()
                : null;
    }

    /**
     * A hash of {@code feature}'s encoded configuration, so a cached tree grows again when a pack changes the feature
     * under the same id; 0 when it does not encode.
     */
    static int fingerprint(RegistryAccess registries, ConfiguredFeature<?, ?> feature) {
        try {
            return ConfiguredFeature.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, registries), feature)
                    .result().map(json -> json.toString().hashCode()).orElse(0);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * Grows {@code feature} (id {@code featureId}, {@link #fingerprint} {@code fingerprint}) from {@code sapling} in a
     * scratch level with {@code random} and counts its blocks. Never throws; a growth that fails says how.
     */
    @VisibleForTesting
    public static Growth grow(ServerLevel level, Block sapling, ResourceLocation featureId, int fingerprint,
            ConfiguredFeature<?, ?> feature, RandomSource random) {
        Holder<Biome> plains = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        BlockPos origin = ScratchLevel.origin();
        long seed = random.nextLong();
        ScratchLevel scratch = null;
        for (Block ground : GROUNDS) {
            ScratchLevel candidate = new ScratchLevel(level.registryAccess(), level.dimensionType(), plains, seed,
                    random, ground.defaultBlockState());
            try {
                if (sapling.defaultBlockState().canSurvive(candidate, origin)) {
                    scratch = candidate;
                    break;
                }
            } catch (RuntimeException e) {
                break;
            }
        }
        if (scratch == null) {
            scratch = new ScratchLevel(level.registryAccess(), level.dimensionType(), plains, seed, random,
                    Blocks.DIRT.defaultBlockState());
        }
        boolean placed;
        try {
            placed = feature.place(scratch, level.getChunkSource().getGenerator(), random, origin);
        } catch (ScratchLevel.Exhausted e) {
            return failed(sapling, featureId, Result.TOO_MANY_STEPS, e.toString());
        } catch (RuntimeException | StackOverflowError e) {
            return failed(sapling, featureId, Result.THREW, e.toString());
        }
        if (scratch.overflowed()) {
            return failed(sapling, featureId, Result.OVERFLOWED, "");
        }
        if (scratch.spilled() > 0) {
            return failed(sapling, featureId, Result.SPILLED, scratch.spilled() + " blocks");
        }
        List<TreeShape.Blocks> blocks = placed ? count(scratch) : List.of();
        if (blocks.isEmpty()) {
            return failed(sapling, featureId, Result.PLACED_NOTHING, "");
        }
        return new Growth(Result.GROWN, new TreeShape(featureId, fingerprint, blocks));
    }

    private static Growth failed(Block sapling, ResourceLocation featureId, Result result, String detail) {
        LOGGER.warn("Farms could not grow {} of {}: {} {}", featureId, sapling, result, detail);
        return new Growth(result, null);
    }

    private static List<TreeShape.Blocks> count(ScratchLevel scratch) {
        Object2IntLinkedOpenHashMap<BlockState> counts = new Object2IntLinkedOpenHashMap<>();
        for (Long2ObjectMap.Entry<BlockState> entry : scratch.placed().long2ObjectEntrySet()) {
            BlockState state = entry.getValue();
            if (BlockPos.getY(entry.getLongKey()) < ScratchLevel.ORIGIN_Y || state.isAir()
                    || state.getBlock() instanceof LiquidBlock) {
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

    /** {@link TreeGrower}'s private fields, opened once; null when vanilla's names are not there. */
    private record GrowerFields(Field secondaryChance, Field megaTree, Field secondaryMegaTree, Field tree,
            Field secondaryTree) {
        static @Nullable GrowerFields find() {
            try {
                return new GrowerFields(open("secondaryChance"), open("megaTree"), open("secondaryMegaTree"),
                        open("tree"), open("secondaryTree"));
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("Farms cannot read tree growers; saplings will not be supported: {}", e.toString());
                return null;
            }
        }

        private static Field open(String name) throws NoSuchFieldException {
            Field field = TreeGrower.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
    }
}
