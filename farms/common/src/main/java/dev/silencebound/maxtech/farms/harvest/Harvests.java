package dev.silencebound.maxtech.farms.harvest;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The harvest service (FM5 item 2): what one cycle of a plot with a {@code CROP} or {@code SAPLING} specimen yields
 * ({@link Harvest}), by the specimen's block id. In order (owner 2026-12-09, FM5 open choices 2c, 3b, 5a): a datapack
 * harvest table ({@link HarvestTables}) wins; a sapling yields one whole tree: {@link TreeGrowth#TREES} trees, one per
 * seed, are grown once per world in scratch levels ({@link TreeGrowth}) and kept in {@link TreeCache}, each tree's
 * blocks' loot is rolled once up front, and a cycle picks one of those trees and rolls no loot; any other block yields
 * its own loot table at full growth (the greatest {@code age}, or the fruit of a stem), rolled each cycle. A plant none
 * of this finds anything for is not supported, with a reason. A harvest is made on first use and kept until the
 * datapacks or the loot tables change ({@link #generation}); a plot keeps the harvest it got while the generation
 * stays. Server thread only.
 */
public final class Harvests {
    /** How many whole trees a sapling's harvest rolls up front; a cycle yields one of them. */
    public static final int TREE_SAMPLES = TreeGrowth.TREES;
    /** How many times a crop's loot is rolled to see whether it ever drops anything by hand. */
    private static final int PROBE_ROLLS = 16;
    /** How often one of a sapling's trees is tried when its feature places nothing. */
    private static final int GROW_ATTEMPTS = 4;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, Harvest> MADE = new HashMap<>();
    private static final AtomicInteger GENERATION = new AtomicInteger();
    private static ReloadableServerRegistries.@Nullable Holder madeFor;
    private static int madeAt = -1;
    private static int growths;

    private Harvests() {
    }

    /**
     * What one cycle of {@code plant} yields; never null, {@link Harvest#supported} false when nothing is known. The
     * first call for a sapling in a world may grow its trees (a few milliseconds each); {@code at} is the plot's
     * position, a loaded one, used as the loot's origin.
     */
    // The holder is compared by identity: a reload makes a new one.
    @SuppressWarnings("ReferenceEquality")
    public static Harvest get(ServerLevel level, BlockPos at, ResourceLocation plant) {
        ReloadableServerRegistries.Holder registries = level.getServer().reloadableRegistries();
        if (madeFor != registries) {
            madeFor = registries;
            GENERATION.incrementAndGet();
        }
        int generation = GENERATION.get();
        if (madeAt != generation) {
            MADE.clear();
            madeAt = generation;
        }
        Harvest harvest = MADE.get(plant);
        if (harvest == null) {
            harvest = make(level, at, plant);
            MADE.put(plant, harvest);
        }
        return harvest;
    }

    /** Goes up whenever the made harvests are forgotten; a plot that kept a harvest asks again when it changed. */
    public static int generation() {
        return GENERATION.get();
    }

    /** Forgets the made harvests; the datapacks changed or the server stopped. Any thread. */
    public static void clear() {
        GENERATION.incrementAndGet();
    }

    /** How many trees were grown in scratch levels since the game started; for GameTests. */
    @VisibleForTesting
    public static int growths() {
        return growths;
    }

    private static Harvest make(ServerLevel level, BlockPos at, ResourceLocation plant) {
        HarvestTable table = HarvestTables.get(plant);
        if (table != null) {
            return Harvest.table(plant, table);
        }
        Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(plant);
        if (found.isEmpty() || found.get().defaultBlockState().isAir()) {
            return Harvest.unsupported(plant, Harvest.Reason.UNKNOWN_PLANT);
        }
        Block block = found.get();
        if (TreeGrowth.isSapling(block)) {
            return tree(level, at, plant, block);
        }
        return crop(level, at, plant, block);
    }

    private static Harvest crop(ServerLevel level, BlockPos at, ResourceLocation plant, Block block) {
        BlockState grown = grown(block);
        LootTable table = level.getServer().reloadableRegistries().getLootTable(grown.getBlock().getLootTable());
        if (isEmpty(table)) {
            return Harvest.unsupported(plant, Harvest.Reason.NO_DROPS);
        }
        RandomSource random = RandomSource.create(TreeGrowth.seed(plant, 0));
        for (int i = 0; i < PROBE_ROLLS; i++) {
            for (ItemStack stack : table.getRandomItems(Harvest.params(level, at, grown), random)) {
                if (!stack.isEmpty()) {
                    return Harvest.crop(plant, grown, table);
                }
            }
        }
        return Harvest.unsupported(plant, Harvest.Reason.NO_DROPS);
    }

    @SuppressWarnings("ReferenceEquality") // a missing table is the one EMPTY instance
    private static boolean isEmpty(LootTable table) {
        return table == LootTable.EMPTY;
    }

    /**
     * The state a crop is harvested in: a stem's fruit, a crop block at its greatest age, any other block at the
     * greatest value of its {@code age} property, or as it is without one.
     */
    @VisibleForTesting
    public static BlockState grown(Block block) {
        Block fruit = fruit(block);
        if (fruit != null) {
            return fruit.defaultBlockState();
        }
        if (block instanceof CropBlock crop) {
            return crop.getStateForAge(crop.getMaxAge());
        }
        BlockState state = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty age && property.getName().equals("age")) {
                int max = Integer.MIN_VALUE;
                for (int value : age.getPossibleValues()) {
                    max = Math.max(max, value);
                }
                return state.setValue(age, max);
            }
        }
        return state;
    }

    /** A stem's fruit, read from the stem's codec (vanilla keeps the field private); null for other blocks. */
    private static @Nullable Block fruit(Block block) {
        JsonElement json;
        if (block instanceof StemBlock stem) {
            json = StemBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, stem).result().orElse(null);
        } else if (block instanceof AttachedStemBlock stem) {
            json = AttachedStemBlock.CODEC.codec().encodeStart(JsonOps.INSTANCE, stem).result().orElse(null);
        } else {
            return null;
        }
        if (json == null || !json.isJsonObject() || !json.getAsJsonObject().has("fruit")) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(json.getAsJsonObject().get("fruit").getAsString());
        Block fruit = id == null ? null : BuiltInRegistries.BLOCK.get(id);
        return fruit == null || fruit.equals(Blocks.AIR) ? null : fruit;
    }

    private static Harvest tree(ServerLevel level, BlockPos at, ResourceLocation plant, Block sapling) {
        TreeGrower grower = TreeGrowth.grower(sapling);
        if (grower == null) {
            return Harvest.unsupported(plant, Harvest.Reason.NO_TREE);
        }
        Registry<ConfiguredFeature<?, ?>> features = level.registryAccess()
                .registryOrThrow(Registries.CONFIGURED_FEATURE);
        TreeCache cache = TreeCache.of(level.getServer());
        List<TreeShape> cached = cache.get(plant);
        if (cached != null && cached.size() != TreeGrowth.TREES) {
            cached = null;
        }
        List<TreeShape> trees = new ArrayList<>(TreeGrowth.TREES);
        Map<ResourceLocation, Integer> fingerprints = new HashMap<>();
        boolean changed = false;
        for (int i = 0; i < TreeGrowth.TREES; i++) {
            TreeShape tree = kept(level, features, cached == null ? null : cached.get(i), fingerprints);
            // A feature can fail by chance (a mangrove's roots), as a sapling in the world sometimes does; it tries
            // again with the next seed.
            for (int attempt = 0; attempt < GROW_ATTEMPTS && tree == null; attempt++) {
                RandomSource random = RandomSource.create(TreeGrowth.seed(plant, i * GROW_ATTEMPTS + attempt));
                ResourceKey<ConfiguredFeature<?, ?>> key = TreeGrowth.pick(grower, random);
                ConfiguredFeature<?, ?> feature = key == null ? null : features.get(key);
                if (key == null || feature == null) {
                    return Harvest.unsupported(plant, Harvest.Reason.NO_TREE);
                }
                ResourceLocation featureId = key.location();
                Integer known = fingerprints.get(featureId);
                int fingerprint = known != null ? known : TreeGrowth.fingerprint(level.registryAccess(), feature);
                fingerprints.put(featureId, fingerprint);
                growths++;
                TreeGrowth.Growth growth = TreeGrowth.grow(level, sapling, featureId, fingerprint, feature, random);
                if (growth.result() != TreeGrowth.Result.GROWN && growth.result() != TreeGrowth.Result.PLACED_NOTHING) {
                    return Harvest.unsupported(plant, Harvest.Reason.NO_TREE);
                }
                tree = growth.shape();
                changed = true;
            }
            if (tree == null) {
                return Harvest.unsupported(plant, Harvest.Reason.NO_TREE);
            }
            trees.add(tree);
        }
        if (changed) {
            cache.put(plant, trees);
            LOGGER.debug("Farms grew the trees of sapling {}: {}", plant, trees);
        }
        ItemStack[][] samples = samples(level, at, plant, trees);
        return samples.length == 0 ? Harvest.unsupported(plant, Harvest.Reason.NO_TREE) : Harvest.tree(plant, samples);
    }

    /**
     * The cached tree when its feature still exists with the same content, whichever attempt of the seeds made it (a
     * retry's tree is kept as it is, not regrown); null when it is missing or its feature changed.
     */
    @Nullable
    private static TreeShape kept(ServerLevel level, Registry<ConfiguredFeature<?, ?>> features,
            @Nullable TreeShape old, Map<ResourceLocation, Integer> fingerprints) {
        if (old == null) {
            return null;
        }
        ConfiguredFeature<?, ?> feature = features.get(old.feature());
        if (feature == null) {
            return null;
        }
        int fingerprint = fingerprints.computeIfAbsent(old.feature(),
                id -> TreeGrowth.fingerprint(level.registryAccess(), feature));
        return old.fingerprint() == fingerprint ? old : null;
    }

    /** Each tree's blocks' loot, rolled once as if broken by hand and merged by item; empty when nothing drops. */
    private static ItemStack[][] samples(ServerLevel level, BlockPos at, ResourceLocation plant,
            List<TreeShape> trees) {
        RandomSource random = RandomSource.create(TreeGrowth.seed(plant, 0) ^ 0x5DEECE66DL);
        ItemStack[][] samples = new ItemStack[trees.size()][];
        boolean any = false;
        for (int tree = 0; tree < trees.size(); tree++) {
            List<ItemStack> merged = new ArrayList<>();
            for (TreeShape.Blocks blocks : trees.get(tree).blocks()) {
                LootTable table = level.getServer().reloadableRegistries()
                        .getLootTable(blocks.state().getBlock().getLootTable());
                if (isEmpty(table)) {
                    continue;
                }
                LootParams params = Harvest.params(level, at, blocks.state());
                for (int i = 0; i < blocks.count(); i++) {
                    for (ItemStack stack : table.getRandomItems(params, random)) {
                        merge(merged, stack);
                    }
                }
            }
            any |= !merged.isEmpty();
            samples[tree] = merged.toArray(ItemStack[]::new);
        }
        return any ? samples : new ItemStack[0][];
    }

    private static void merge(List<ItemStack> merged, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        for (ItemStack kept : merged) {
            if (ItemStack.isSameItemSameComponents(kept, stack)) {
                kept.grow(stack.getCount());
                return;
            }
        }
        merged.add(stack.copy());
    }
}
