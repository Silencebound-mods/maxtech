package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.harvest.Harvest;
import dev.silencebound.maxtech.farms.harvest.HarvestDrop;
import dev.silencebound.maxtech.farms.harvest.HarvestTable;
import dev.silencebound.maxtech.farms.harvest.HarvestTables;
import dev.silencebound.maxtech.farms.harvest.Harvests;
import dev.silencebound.maxtech.farms.harvest.TreeCache;
import dev.silencebound.maxtech.farms.harvest.TreeGrowth;
import dev.silencebound.maxtech.farms.harvest.TreeShape;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The harvest service (FM5 item 2): vanilla crops roll their grown loot, saplings yield one grown tree, the shipped
 * no-age tables, unsupported plants with their line, a datapack table winning over loot and trees, the tree cache
 * through a save and load, and a tree growth leaving the real level alone.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class HarvestGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos PLOT = new BlockPos(3, 1, 1);
    private static final int ROLLS = 64;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("harvest_vanilla_crops", HarvestGameTests::vanillaCrops),
            Map.entry("harvest_vanilla_saplings", HarvestGameTests::vanillaSaplings),
            Map.entry("harvest_no_age_tables", HarvestGameTests::noAgeTables),
            Map.entry("harvest_unsupported", HarvestGameTests::unsupported),
            Map.entry("harvest_datapack_override", HarvestGameTests::datapackOverride),
            Map.entry("harvest_tree_cache_reload", HarvestGameTests::treeCacheReload),
            Map.entry("harvest_tree_leaves_level_alone", HarvestGameTests::leavesLevelAlone),
            Map.entry("harvest_tree_variants", HarvestGameTests::treeVariants),
            Map.entry("harvest_tree_regrows_changed_feature", HarvestGameTests::regrowsChangedFeature),
            Map.entry("harvest_tree_retry_kept", HarvestGameTests::retryKept),
            Map.entry("harvest_scratch_guards", HarvestGameTests::scratchGuards),
            Map.entry("harvest_only_tree_growers", HarvestGameTests::onlyTreeGrowers),
            Map.entry("harvest_stacks_fit", HarvestGameTests::stacksFit));

    private HarvestGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("harvest"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /**
     * Each vanilla crop rolls its own loot at full growth: wheat, carrots, potatoes, beetroot and nether wart give
     * their crop (wart 2 to 4 a cycle), a melon or pumpkin stem its fruit's drops and never its seeds.
     */
    private static void vanillaCrops(GameTestHelper helper) {
        crop(helper, Blocks.WHEAT, Items.WHEAT, 1);
        crop(helper, Blocks.CARROTS, Items.CARROT, 1);
        crop(helper, Blocks.POTATOES, Items.POTATO, 1);
        crop(helper, Blocks.BEETROOTS, Items.BEETROOT, 1);
        crop(helper, Blocks.NETHER_WART, Items.NETHER_WART, 2);
        crop(helper, Blocks.MELON_STEM, Items.MELON_SLICE, 3);
        crop(helper, Blocks.PUMPKIN_STEM, Items.PUMPKIN, 1);
        Map<Item, Integer> melon = rolls(helper, harvest(helper, Blocks.MELON_STEM));
        helper.assertFalse(melon.containsKey(Items.MELON_SEEDS), "a melon stem yields melons, not seeds");
        helper.assertValueEqual(Harvests.grown(Blocks.WHEAT),
                Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7),
                "wheat is rolled fully grown");
        helper.succeed();
    }

    /** {@code plant} rolls its loot and gives at least {@code least} of {@code item} in every cycle. */
    private static void crop(GameTestHelper helper, Block plant, Item item, int least) {
        Harvest harvest = harvest(helper, plant);
        helper.assertValueEqual(harvest.source(), Harvest.Source.CROP_LOOT, "source of " + plant);
        RandomSource random = RandomSource.create(1);
        for (int i = 0; i < ROLLS; i++) {
            Map<Item, Integer> cycle = new HashMap<>();
            harvest.roll(helper.getLevel(), helper.absolutePos(PLOT), random,
                    stack -> cycle.merge(stack.getItem(), stack.getCount(), Integer::sum));
            helper.assertTrue(cycle.getOrDefault(item, 0) >= least,
                    plant + " gives at least " + least + " " + item + " a cycle, got " + cycle);
        }
    }

    /**
     * Every vanilla sapling yields a whole tree of its own logs in every cycle, the 2x2-only dark oak a 2x2 trunk, and
     * leaves' saplings, sticks or apples turn up over the pre-rolled trees.
     */
    private static void vanillaSaplings(GameTestHelper helper) {
        tree(helper, Blocks.OAK_SAPLING, Items.OAK_LOG, Blocks.OAK_LOG);
        tree(helper, Blocks.SPRUCE_SAPLING, Items.SPRUCE_LOG, Blocks.SPRUCE_LOG);
        tree(helper, Blocks.BIRCH_SAPLING, Items.BIRCH_LOG, Blocks.BIRCH_LOG);
        tree(helper, Blocks.JUNGLE_SAPLING, Items.JUNGLE_LOG, Blocks.JUNGLE_LOG);
        tree(helper, Blocks.ACACIA_SAPLING, Items.ACACIA_LOG, Blocks.ACACIA_LOG);
        tree(helper, Blocks.DARK_OAK_SAPLING, Items.DARK_OAK_LOG, Blocks.DARK_OAK_LOG);
        tree(helper, Blocks.MANGROVE_PROPAGULE, Items.MANGROVE_LOG, Blocks.MANGROVE_LOG);
        tree(helper, Blocks.CHERRY_SAPLING, Items.CHERRY_LOG, Blocks.CHERRY_LOG);
        tree(helper, Blocks.AZALEA, Items.OAK_LOG, Blocks.OAK_LOG);
        tree(helper, Blocks.FLOWERING_AZALEA, Items.OAK_LOG, Blocks.OAK_LOG);
        for (TreeShape darkOak : trees(helper, Blocks.DARK_OAK_SAPLING)) {
            helper.assertTrue(darkOak.count(Blocks.DARK_OAK_LOG) >= 4 * 6, "a dark oak grows a 2x2 trunk");
        }
        // over sixteen oaks the leaves give a sapling now and then
        int saplings = 0;
        for (List<ItemStack> sample : harvest(helper, Blocks.OAK_SAPLING).treeSamples()) {
            saplings += count(sample, Items.OAK_SAPLING);
        }
        helper.assertTrue(saplings > 0, "oak leaves drop saplings");
        helper.succeed();
    }

    private static void tree(GameTestHelper helper, Block sapling, Item log, Block logBlock) {
        Harvest harvest = harvest(helper, sapling);
        helper.assertValueEqual(harvest.source(), Harvest.Source.TREE, "source of " + sapling);
        List<TreeShape> trees = trees(helper, sapling);
        helper.assertValueEqual(trees.size(), TreeGrowth.TREES, "trees kept of " + sapling);
        List<List<ItemStack>> samples = harvest.treeSamples();
        helper.assertValueEqual(samples.size(), Harvests.TREE_SAMPLES, "pre-rolled trees of " + sapling);
        List<Integer> logCounts = new ArrayList<>();
        for (int i = 0; i < trees.size(); i++) {
            int logs = trees.get(i).count(logBlock);
            helper.assertTrue(logs >= 3, sapling + " grows at least three logs, got " + logs);
            helper.assertValueEqual(count(samples.get(i), log), logs,
                    "every tree of " + sapling + " gives all its logs");
            logCounts.add(logs);
        }
        List<ItemStack> cycle = new ArrayList<>();
        harvest.roll(helper.getLevel(), helper.absolutePos(PLOT), RandomSource.create(2), cycle::add);
        helper.assertTrue(logCounts.contains(count(cycle, log)), "a cycle of " + sapling + " is one whole tree");
    }

    /** The trees the server's cache keeps for {@code sapling}; fails when there are none. */
    private static List<TreeShape> trees(GameTestHelper helper, Block sapling) {
        List<TreeShape> trees = TreeCache.of(helper.getLevel().getServer())
                .get(BuiltInRegistries.BLOCK.getKey(sapling));
        if (trees == null) {
            throw new GameTestAssertException("no trees kept for " + sapling);
        }
        return trees;
    }

    /** Each shipped no-age plant has its table; sugar cane gives two canes a cycle. */
    private static void noAgeTables(GameTestHelper helper) {
        for (Block plant : new Block[]{Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.BAMBOO, Blocks.KELP,
                Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM, Blocks.SWEET_BERRY_BUSH, Blocks.COCOA}) {
            helper.assertValueEqual(harvest(helper, plant).source(), Harvest.Source.TABLE, "table of " + plant);
        }
        Map<Item, Integer> cane = new HashMap<>();
        harvest(helper, Blocks.SUGAR_CANE).roll(helper.getLevel(), helper.absolutePos(PLOT), RandomSource.create(3),
                stack -> cane.merge(stack.getItem(), stack.getCount(), Integer::sum));
        helper.assertValueEqual(cane, Map.of(Items.SUGAR_CANE, 2), "a sugar cane cycle");
        helper.succeed();
    }

    /** An unknown id and a block that drops nothing are not supported, each with its line; they roll nothing. */
    private static void unsupported(GameTestHelper helper) {
        Harvest unknown = Harvests.get(helper.getLevel(), helper.absolutePos(PLOT), MaxtechFarms.id("no_such_plant"));
        helper.assertFalse(unknown.supported(), "an unknown plant");
        helper.assertValueEqual(unknown.reason().orElse(null), Harvest.Reason.UNKNOWN_PLANT, "unknown reason");
        Harvest fire = harvest(helper, Blocks.FIRE);
        helper.assertValueEqual(fire.source(), Harvest.Source.UNSUPPORTED, "a block without loot");
        helper.assertValueEqual(fire.reason().orElse(null), Harvest.Reason.NO_DROPS, "no drops reason");
        helper.assertValueEqual(
                fire.line().map(line -> ((TranslatableContents) line.getContents()).getKey()).orElse("none"),
                "harvest.maxtech_farms.unsupported.no_drops", "the line");
        helper.assertTrue(harvest(helper, Blocks.WHEAT).line().isEmpty(), "a supported plant has no line");
        List<ItemStack> nothing = new ArrayList<>();
        fire.roll(helper.getLevel(), helper.absolutePos(PLOT), RandomSource.create(4), nothing::add);
        helper.assertTrue(nothing.isEmpty(), "nothing rolls");
        helper.succeed();
    }

    /** A datapack table wins over a crop's loot and over a sapling's tree, which is then not grown. */
    private static void datapackOverride(GameTestHelper helper) {
        Map<ResourceLocation, HarvestTable> original = HarvestTables.all();
        Map<ResourceLocation, HarvestTable> with = new HashMap<>(original);
        ResourceLocation wheat = BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT);
        ResourceLocation birch = BuiltInRegistries.BLOCK.getKey(Blocks.BIRCH_SAPLING);
        with.put(wheat, new HarvestTable(wheat,
                List.of(new HarvestDrop(BuiltInRegistries.ITEM.getKey(Items.DIAMOND), 5, 5, SuccessCurve.CERTAIN))));
        with.put(birch, new HarvestTable(birch,
                List.of(new HarvestDrop(BuiltInRegistries.ITEM.getKey(Items.EMERALD), 2, 2, SuccessCurve.CERTAIN))));
        HarvestTables.set(with);
        try {
            int growths = Harvests.growths();
            helper.assertValueEqual(rolls(helper, harvest(helper, Blocks.WHEAT)), Map.of(Items.DIAMOND, 5),
                    "the table's wheat");
            Harvest tree = harvest(helper, Blocks.BIRCH_SAPLING);
            helper.assertValueEqual(tree.source(), Harvest.Source.TABLE, "the table's birch");
            helper.assertValueEqual(rolls(helper, tree), Map.of(Items.EMERALD, 2), "the table's birch drops");
            helper.assertValueEqual(Harvests.growths(), growths, "no tree grown under a table");
        } finally {
            HarvestTables.set(original);
        }
        helper.assertValueEqual(harvest(helper, Blocks.WHEAT).source(), Harvest.Source.CROP_LOOT,
                "the loot again without the table");
        helper.succeed();
    }

    /**
     * A grown tree is kept in the world's saved data: saved and loaded, the cache still has it and the sapling is not
     * grown again; the first growth marked the data for saving.
     */
    private static void treeCacheReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation acacia = BuiltInRegistries.BLOCK.getKey(Blocks.ACACIA_SAPLING);
        TreeCache fresh = new TreeCache();
        SavedDataType.set(level.getServer().overworld().getDataStorage(), TreeCache.TYPE, fresh);
        fresh.setDirty(false);
        Harvests.clear();
        int before = Harvests.growths();
        harvest(helper, Blocks.ACACIA_SAPLING);
        helper.assertValueEqual(Harvests.growths(), before + TreeGrowth.TREES, "the first culture grows the trees");
        helper.assertTrue(fresh.isDirty(), "a growth marks the cache for saving");
        helper.assertTrue(fresh.get(acacia) != null, "the trees are kept");

        DynamicOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag saved = TreeCache.CODEC.encodeStart(ops, fresh).getOrThrow();
        TreeCache loaded = TreeCache.CODEC.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(loaded.all(), fresh.all(), "the loaded cache");
        SavedDataType.set(level.getServer().overworld().getDataStorage(), TreeCache.TYPE, loaded);
        Harvests.clear();
        Harvest again = harvest(helper, Blocks.ACACIA_SAPLING);
        helper.assertValueEqual(Harvests.growths(), before + TreeGrowth.TREES, "not grown again after the load");
        helper.assertValueEqual(again.source(), Harvest.Source.TREE, "the loaded tree");
        helper.assertTrue(TreeCache.of(level.getServer()) == loaded, "the loaded cache is the server's");
        helper.succeed();
    }

    /**
     * Growing every vanilla tree loads no chunk and places no block in the real level: the loaded chunk count, the
     * test's area and the real world where the scratch box lies (the column at 0, 0, which the scratch coordinates
     * would write to) stay as they were.
     */
    private static void leavesLevelAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SavedDataType.set(level.getServer().overworld().getDataStorage(), TreeCache.TYPE, new TreeCache());
        Harvests.clear();
        List<BlockState> area = area(helper);
        List<BlockState> scratchColumn = scratchColumn(level);
        int chunks = level.getChunkSource().getLoadedChunksCount();
        int before = Harvests.growths();
        for (Block sapling : new Block[]{Blocks.OAK_SAPLING, Blocks.SPRUCE_SAPLING, Blocks.BIRCH_SAPLING,
                Blocks.JUNGLE_SAPLING, Blocks.ACACIA_SAPLING, Blocks.DARK_OAK_SAPLING, Blocks.MANGROVE_PROPAGULE,
                Blocks.CHERRY_SAPLING, Blocks.AZALEA, Blocks.FLOWERING_AZALEA}) {
            helper.assertTrue(harvest(helper, sapling).supported(), sapling + " grows");
        }
        helper.assertTrue(Harvests.growths() >= before + 10 * TreeGrowth.TREES, "every tree grown (and retries)");
        helper.assertValueEqual(level.getChunkSource().getLoadedChunksCount(), chunks, "no chunk loaded");
        helper.assertValueEqual(area(helper), area, "no block placed in the test's area");
        helper.assertValueEqual(scratchColumn(level), scratchColumn, "the real world at the scratch box unchanged");
        helper.succeed();
    }

    /**
     * The real world's blocks in the column at 0, 0 from y 60 to 140, where the scratch box's coordinates lie. Loads
     * chunk 0, 0 so the comparison can fail; call it before counting the loaded chunks.
     */
    private static List<BlockState> scratchColumn(ServerLevel level) {
        List<BlockState> out = new ArrayList<>();
        level.getChunk(0, 0);
        for (int y = 60; y < 140; y++) {
            for (int x = -2; x <= 2; x++) {
                out.add(level.getBlockState(new BlockPos(x, y, 0)));
            }
        }
        return out;
    }

    /** A mangrove's roots fail by chance and retry with another seed; the retried tree is kept, not regrown. */
    private static void retryKept(GameTestHelper helper) {
        TreeCache fresh = new TreeCache();
        SavedDataType.set(helper.getLevel().getServer().overworld().getDataStorage(), TreeCache.TYPE, fresh);
        Harvests.clear();
        int before = Harvests.growths();
        harvest(helper, Blocks.MANGROVE_PROPAGULE);
        int grown = Harvests.growths() - before;
        helper.assertTrue(grown > TreeGrowth.TREES, "some mangrove tree needed a retry, grew " + grown);
        Harvests.clear();
        harvest(helper, Blocks.MANGROVE_PROPAGULE);
        helper.assertValueEqual(Harvests.growths(), before + grown, "kept trees are not grown again");
        helper.succeed();
    }

    /** Oak's sixteen trees are not all alike (the fancy oak among them), and cycles spread over them. */
    private static void treeVariants(GameTestHelper helper) {
        Harvest oak = harvest(helper, Blocks.OAK_SAPLING);
        Set<Integer> grown = new HashSet<>();
        for (TreeShape tree : trees(helper, Blocks.OAK_SAPLING)) {
            grown.add(tree.count(Blocks.OAK_LOG));
        }
        helper.assertTrue(grown.size() > 1, "oaks of different sizes, got " + grown);
        Set<ResourceLocation> features = new HashSet<>();
        for (TreeShape tree : trees(helper, Blocks.OAK_SAPLING)) {
            features.add(tree.feature());
        }
        helper.assertTrue(features.contains(ResourceLocation.withDefaultNamespace("oak")), "plain oaks among them");
        Set<Integer> cycles = new HashSet<>();
        RandomSource random = RandomSource.create(6);
        for (int i = 0; i < 200; i++) {
            List<ItemStack> cycle = new ArrayList<>();
            oak.roll(helper.getLevel(), helper.absolutePos(PLOT), random, cycle::add);
            cycles.add(count(cycle, Items.OAK_LOG));
        }
        helper.assertTrue(cycles.size() > 1, "cycles yield different trees, got " + cycles);
        helper.succeed();
    }

    /** A kept tree whose feature changed (another fingerprint, as after a pack update) is grown again. */
    private static void regrowsChangedFeature(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceLocation birch = BuiltInRegistries.BLOCK.getKey(Blocks.BIRCH_SAPLING);
        harvest(helper, Blocks.BIRCH_SAPLING);
        TreeCache cache = TreeCache.of(level.getServer());
        List<TreeShape> kept = trees(helper, Blocks.BIRCH_SAPLING);
        int before = Harvests.growths();
        Harvests.clear();
        harvest(helper, Blocks.BIRCH_SAPLING);
        helper.assertValueEqual(Harvests.growths(), before, "unchanged trees are not grown again");
        List<TreeShape> stale = new ArrayList<>();
        for (TreeShape tree : kept) {
            stale.add(new TreeShape(tree.feature(), tree.fingerprint() + 1, tree.blocks()));
        }
        cache.put(birch, stale);
        Harvests.clear();
        harvest(helper, Blocks.BIRCH_SAPLING);
        helper.assertValueEqual(Harvests.growths(), before + TreeGrowth.TREES, "changed trees grow again");
        helper.assertValueEqual(trees(helper, Blocks.BIRCH_SAPLING), kept, "the same trees as before");
        helper.succeed();
    }

    /**
     * The scratch level contains what a feature does: one that asks for the server level, the chunk source or a chunk
     * fails, as do one that writes outside the box, one that writes too many blocks, one that recurses past the stack
     * and one that loops; none of them reaches the real world, and a feature that behaves grows.
     */
    private static void scratchGuards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<BlockState> scratchColumn = scratchColumn(level);
        int chunks = level.getChunkSource().getLoadedChunksCount();
        BlockState log = Blocks.OAK_LOG.defaultBlockState();
        guard(helper, "server level", TreeGrowth.Result.THREW,
                scratch -> scratch.getLevel().setBlock(new BlockPos(0, 64, 0), log, 3));
        guard(helper, "chunk source", TreeGrowth.Result.THREW, scratch -> scratch.getChunkSource() != null);
        guard(helper, "chunk", TreeGrowth.Result.THREW, scratch -> scratch.getChunk(new BlockPos(0, 64, 0))
                .setBlockState(new BlockPos(0, 64, 0), log, false) != null);
        guard(helper, "spill", TreeGrowth.Result.SPILLED, scratch -> {
            scratch.setBlock(new BlockPos(0, 64, 0), log, 3);
            scratch.setBlock(new BlockPos(1000, 64, 0), log, 3);
            return true;
        });
        guard(helper, "overflow", TreeGrowth.Result.OVERFLOWED, scratch -> {
            for (int y = 64; y < 80; y++) {
                for (int x = -48; x <= 48; x++) {
                    for (int z = -48; z <= 48; z++) {
                        scratch.setBlock(new BlockPos(x, y, z), log, 3);
                    }
                }
            }
            return true;
        });
        guard(helper, "recursion", TreeGrowth.Result.THREW, HarvestGameTests::recurse);
        guard(helper, "loop", TreeGrowth.Result.TOO_MANY_STEPS, scratch -> {
            BlockPos pos = new BlockPos(0, 64, 0);
            while (scratch.getBlockState(pos).isAir()) {
                // a feature that waits for a block that never comes
            }
            return true;
        });
        guard(helper, "a log", TreeGrowth.Result.GROWN, scratch -> scratch.setBlock(new BlockPos(0, 64, 0), log, 3));
        helper.assertValueEqual(level.getChunkSource().getLoadedChunksCount(), chunks, "no chunk loaded");
        helper.assertValueEqual(scratchColumn(level), scratchColumn, "the real world at the scratch box unchanged");
        helper.succeed();
    }

    /** Recurses until the stack ends, unless the block at the origin is a log (it never is). */
    private static boolean recurse(WorldGenLevel scratch) {
        if (scratch.getBlockState(BlockPos.ZERO.above(64)).is(Blocks.OAK_LOG)) {
            return true;
        }
        return recurse(scratch);
    }

    private static void guard(GameTestHelper helper, String name, TreeGrowth.Result expected,
            Predicate<WorldGenLevel> body) {
        ConfiguredFeature<?, ?> feature = new ConfiguredFeature<>(
                new Feature<NoneFeatureConfiguration>(NoneFeatureConfiguration.CODEC) {
                    @Override
                    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
                        return body.test(context.level());
                    }
                }, NoneFeatureConfiguration.INSTANCE);
        TreeGrowth.Growth growth = TreeGrowth.grow(helper.getLevel(), Blocks.OAK_SAPLING,
                MaxtechFarms.id(name.replace(' ', '_')), 0, feature, RandomSource.create(7));
        helper.assertValueEqual(growth.result(), expected, "a feature doing " + name);
        helper.assertValueEqual(growth.shape() != null, expected == TreeGrowth.Result.GROWN, "a tree for " + name);
    }

    /**
     * Only a sapling block's or the azalea's tree grower is grown: another bonemealable block in
     * {@code #minecraft:saplings} (glow lichen, by the test pack) is not supported, and nothing of it runs.
     */
    private static void onlyTreeGrowers(GameTestHelper helper) {
        helper.assertTrue(Blocks.GLOW_LICHEN.defaultBlockState().is(BlockTags.SAPLINGS), "glow lichen is tagged");
        helper.assertTrue(TreeGrowth.grower(Blocks.GLOW_LICHEN) == null, "no tree grower for glow lichen");
        helper.assertTrue(TreeGrowth.grower(Blocks.OAK_SAPLING) == TreeGrower.OAK, "the oak sapling's grower");
        helper.assertTrue(TreeGrowth.grower(Blocks.FLOWERING_AZALEA) == TreeGrower.AZALEA, "the azalea's grower");
        int before = Harvests.growths();
        Harvest lichen = harvest(helper, Blocks.GLOW_LICHEN);
        helper.assertValueEqual(lichen.reason().orElse(null), Harvest.Reason.NO_TREE, "glow lichen grows no tree");
        helper.assertValueEqual(Harvests.growths(), before, "nothing grown");
        helper.succeed();
    }

    /** A cycle's stacks never pass their item's max stack size: a table's 100 sticks come as 64 and 36. */
    private static void stacksFit(GameTestHelper helper) {
        Map<ResourceLocation, HarvestTable> original = HarvestTables.all();
        Map<ResourceLocation, HarvestTable> with = new HashMap<>(original);
        ResourceLocation carrots = BuiltInRegistries.BLOCK.getKey(Blocks.CARROTS);
        with.put(carrots, new HarvestTable(carrots,
                List.of(new HarvestDrop(BuiltInRegistries.ITEM.getKey(Items.STICK), 100, 100, SuccessCurve.CERTAIN))));
        HarvestTables.set(with);
        List<ItemStack> sticks = new ArrayList<>();
        try {
            harvest(helper, Blocks.CARROTS).roll(helper.getLevel(), helper.absolutePos(PLOT), RandomSource.create(8),
                    sticks::add);
        } finally {
            HarvestTables.set(original);
        }
        helper.assertValueEqual(sticks.size(), 2, "two stacks");
        helper.assertValueEqual(count(sticks, Items.STICK), 100, "all the sticks");
        for (Block sapling : new Block[]{Blocks.DARK_OAK_SAPLING, Blocks.MANGROVE_PROPAGULE, Blocks.JUNGLE_SAPLING}) {
            Harvest tree = harvest(helper, sapling);
            RandomSource random = RandomSource.create(9);
            for (int i = 0; i < 32; i++) {
                List<ItemStack> cycle = new ArrayList<>();
                tree.roll(helper.getLevel(), helper.absolutePos(PLOT), random, cycle::add);
                for (ItemStack stack : cycle) {
                    helper.assertTrue(stack.getCount() <= stack.getMaxStackSize(), "a fitting stack " + stack);
                }
            }
        }
        helper.succeed();
    }

    /** The test area's blocks, the plot's column up to the tallest tree's height. */
    private static List<BlockState> area(GameTestHelper helper) {
        List<BlockState> out = new ArrayList<>();
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = 0; y < 40; y++) {
                    out.add(helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(x, y, z))));
                }
            }
        }
        return out;
    }

    private static Harvest harvest(GameTestHelper helper, Block plant) {
        return Harvests.get(helper.getLevel(), helper.absolutePos(PLOT), BuiltInRegistries.BLOCK.getKey(plant));
    }

    private static Map<Item, Integer> rolls(GameTestHelper helper, Harvest harvest) {
        Map<Item, Integer> out = new HashMap<>();
        harvest.roll(helper.getLevel(), helper.absolutePos(PLOT), RandomSource.create(5),
                stack -> out.merge(stack.getItem(), stack.getCount(), Integer::sum));
        return out;
    }

    private static int count(List<ItemStack> stacks, Item item) {
        int count = 0;
        for (ItemStack stack : stacks) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
