package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.material.ConfigOreFeature;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.MaterialWorldgen;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Farms' metals and bed ores (FM4 item 1): what each ore drops with a plain pickaxe, silk touch and fortune; every
 * material's {@code c:} tag and a way to get it (an ore drop or a recipe); smelting; one biome modifier per dimension
 * putting each ore into its dimension's biomes only; veins within the configured heights and hosts; zinc staying out of
 * the world while another mod's zinc ore is in {@code c:ores/zinc}.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MaterialGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    // Far from every test structure; the chunk is force-loaded for the test and emptied again afterwards.
    private static final int CHUNK_X = 3_100;
    private static final int CHUNK_Z = 3_100;
    private static final int CHUNK = 16;
    private static final int MARGIN = 32;
    private static final int FORTUNE_TRIES = 200;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();
    static {
        TESTS.put("material_ore_drops", MaterialGameTests::oreDrops);
        TESTS.put("material_tags_and_routes", MaterialGameTests::tagsAndRoutes);
        TESTS.put("material_smelting", MaterialGameTests::smelting);
        TESTS.put("worldgen_ores_per_dimension", MaterialGameTests::perDimension);
        TESTS.put("worldgen_zinc_within_config", MaterialGameTests::zincWithinConfig);
        TESTS.put("worldgen_zinc_skipped_with_rival", MaterialGameTests::zincRival);
    }

    private MaterialGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("materials"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** Each ore and what a plain pickaxe gets from it: a range of one item. */
    private record Drop(Block ore, Item item, int min, int max) {
    }

    private static List<Drop> drops() {
        return List.of(new Drop(MaterialContent.ZINC_ORE.get(), MaterialContent.RAW_ZINC.get(), 1, 1),
                new Drop(MaterialContent.DEEPSLATE_ZINC_ORE.get(), MaterialContent.RAW_ZINC.get(), 1, 1),
                new Drop(MaterialContent.DEEPSLATE_VITRIUM_ORE.get(), MaterialContent.RAW_VITRIUM.get(), 1, 1),
                new Drop(MaterialContent.CINDERITE_ORE.get(), MaterialContent.RAW_CINDERITE.get(), 1, 1),
                new Drop(MaterialContent.PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get(), 1, 2),
                new Drop(MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get(), 1, 2),
                new Drop(MaterialContent.VOID_SALT_ORE.get(), MaterialContent.VOID_SALT.get(), 1, 2));
    }

    private static void oreDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.assertValueEqual(drops().size(), MaterialContent.ores().size(), "every ore has a drop check");
        for (Drop drop : drops()) {
            BlockState state = drop.ore().defaultBlockState();
            ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
            helper.assertTrue(pickaxe.isCorrectToolForDrops(state), drop.ore() + " needs a pickaxe");
            helper.assertFalse(new ItemStack(Items.WOODEN_PICKAXE).isCorrectToolForDrops(state),
                    drop.ore() + " needs more than a wooden pickaxe");
            int plain = 0;
            for (int i = 0; i < FORTUNE_TRIES; i++) {
                int count = count(Block.getDrops(state, level, pos, null, null, pickaxe), drop.item(), helper,
                        drop.ore());
                helper.assertTrue(count >= drop.min() && count <= drop.max(),
                        drop.ore() + " dropped " + count + " " + drop.item());
                plain += count;
            }
            List<ItemStack> silk = Block.getDrops(state, level, pos, null, null,
                    enchanted(level, Enchantments.SILK_TOUCH, 1));
            helper.assertTrue(silk.size() == 1 && silk.get(0).is(drop.ore().asItem()) && silk.get(0).getCount() == 1,
                    drop.ore() + " with silk touch drops itself: " + silk);
            ItemStack fortune = enchanted(level, Enchantments.FORTUNE, 3);
            int lucky = 0;
            for (int i = 0; i < FORTUNE_TRIES; i++) {
                lucky += count(Block.getDrops(state, level, pos, null, null, fortune), drop.item(), helper, drop.ore());
            }
            // Fortune III's ore bonus doubles the average (2.2x); far above any plain run.
            helper.assertTrue(lucky > plain * 3 / 2, drop.ore() + " with fortune III: " + lucky + " vs " + plain);
        }
        helper.succeed();
    }

    private static int count(List<ItemStack> stacks, Item item, GameTestHelper helper, Block ore) {
        int count = 0;
        for (ItemStack stack : stacks) {
            helper.assertTrue(stack.is(item), ore + " dropped " + stack);
            count += stack.getCount();
        }
        return count;
    }

    private static ItemStack enchanted(ServerLevel level, ResourceKey<Enchantment> key, int enchantmentLevel) {
        ItemStack stack = new ItemStack(Items.NETHERITE_PICKAXE);
        stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key), enchantmentLevel);
        return stack;
    }

    /**
     * Every material item carries a {@code c:} tag and has a way in: dropped by an ore (with or without silk touch) or
     * made by a recipe. The metals' tags are checked by name.
     */
    private static void tagsAndRoutes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Set<Item> obtainable = new HashSet<>();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        for (RegistryEntry<Block, ? extends Block> ore : MaterialContent.ores()) {
            BlockState state = ore.get().defaultBlockState();
            for (ItemStack tool : List.of(new ItemStack(Items.NETHERITE_PICKAXE),
                    enchanted(level, Enchantments.SILK_TOUCH, 1))) {
                for (ItemStack stack : Block.getDrops(state, level, pos, null, null, tool)) {
                    obtainable.add(stack.getItem());
                }
            }
        }
        for (RecipeHolder<?> recipe : level.getRecipeManager().getRecipes()) {
            obtainable.add(recipe.value().getResultItem(level.registryAccess()).getItem());
        }
        for (RegistryEntry<Item, ? extends Item> entry : MaterialContent.items()) {
            Item item = entry.get();
            helper.assertTrue(
                    item.builtInRegistryHolder().tags().anyMatch(tag -> tag.location().getNamespace().equals("c")),
                    item + " has a c: tag");
            helper.assertTrue(obtainable.contains(item), item + " has an ore drop or a recipe");
        }
        for (FarmsOre metal : List.of(FarmsOre.ZINC, FarmsOre.VITRIUM, FarmsOre.CINDERITE)) {
            assertTagged(helper, ingot(metal), MaterialTags.item("ingots", metal), Tags.Items.INGOTS);
            assertTagged(helper, raw(metal), MaterialTags.item("raw_materials", metal), Tags.Items.RAW_MATERIALS);
        }
        assertTagged(helper, MaterialContent.ZINC_NUGGET.get(), MaterialTags.item("nuggets", FarmsOre.ZINC),
                Tags.Items.NUGGETS);
        assertTagged(helper, MaterialContent.ZINC_BLOCK.get(), MaterialTags.item("storage_blocks", FarmsOre.ZINC),
                Tags.Items.STORAGE_BLOCKS);
        assertTagged(helper, MaterialContent.PHOSPHORITE.get(), MaterialTags.item("gems", FarmsOre.PHOSPHORITE),
                Tags.Items.GEMS);
        assertTagged(helper, MaterialContent.VOID_SALT.get(), MaterialTags.item("gems", FarmsOre.VOID_SALT),
                Tags.Items.GEMS);
        for (RegistryEntry<Block, ? extends Block> ore : MaterialContent.ores()) {
            BlockState state = ore.get().defaultBlockState();
            helper.assertTrue(state.is(Tags.Blocks.ORES) && state.is(BlockTags.MINEABLE_WITH_PICKAXE),
                    ore.get() + " in c:ores and mineable with a pickaxe");
            helper.assertTrue(ore.get().asItem().builtInRegistryHolder().is(Tags.Items.ORES),
                    ore.get() + " item in c:ores");
        }
        helper.assertTrue(MaterialContent.DEEPSLATE_ZINC_ORE.get().defaultBlockState()
                .is(MaterialTags.block("ores", FarmsOre.ZINC)), "deepslate zinc ore in c:ores/zinc");
        helper.succeed();
    }

    private static void assertTagged(GameTestHelper helper, ItemLike item, TagKey<Item> tag, TagKey<Item> parent) {
        Holder<Item> holder = item.asItem().builtInRegistryHolder();
        helper.assertTrue(holder.is(tag) && holder.is(parent),
                item + " in " + tag.location() + " and " + parent.location());
    }

    private static Item ingot(FarmsOre metal) {
        return switch (metal) {
            case ZINC -> MaterialContent.ZINC_INGOT.get();
            case VITRIUM -> MaterialContent.VITRIUM_INGOT.get();
            default -> MaterialContent.CINDERITE_INGOT.get();
        };
    }

    private static Item raw(FarmsOre metal) {
        return switch (metal) {
            case ZINC -> MaterialContent.RAW_ZINC.get();
            case VITRIUM -> MaterialContent.RAW_VITRIUM.get();
            default -> MaterialContent.RAW_CINDERITE.get();
        };
    }

    /**
     * Raw metal and ores smelt and blast into their ingot or mineral; plain cinderite smelting gives only its ingot.
     */
    private static void smelting(GameTestHelper helper) {
        Map<ItemLike, Item> cooked = new LinkedHashMap<>();
        for (FarmsOre metal : List.of(FarmsOre.ZINC, FarmsOre.VITRIUM, FarmsOre.CINDERITE)) {
            cooked.put(raw(metal), ingot(metal));
        }
        cooked.put(MaterialContent.ZINC_ORE.get(), MaterialContent.ZINC_INGOT.get());
        cooked.put(MaterialContent.DEEPSLATE_VITRIUM_ORE.get(), MaterialContent.VITRIUM_INGOT.get());
        cooked.put(MaterialContent.CINDERITE_ORE.get(), MaterialContent.CINDERITE_INGOT.get());
        cooked.put(MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get(), MaterialContent.PHOSPHORITE.get());
        cooked.put(MaterialContent.VOID_SALT_ORE.get(), MaterialContent.VOID_SALT.get());
        ServerLevel level = helper.getLevel();
        for (Map.Entry<ItemLike, Item> entry : cooked.entrySet()) {
            SingleRecipeInput input = new SingleRecipeInput(new ItemStack(entry.getKey()));
            for (ItemStack result : List.of(cook(level, RecipeType.SMELTING, input),
                    cook(level, RecipeType.BLASTING, input))) {
                helper.assertTrue(result.is(entry.getValue()) && result.getCount() == 1,
                        entry.getKey() + " cooks into " + entry.getValue() + ", got " + result);
            }
        }
        helper.succeed();
    }

    private static <T extends AbstractCookingRecipe> ItemStack cook(ServerLevel level, RecipeType<T> type,
            SingleRecipeInput input) {
        return level.getRecipeManager().getRecipeFor(type, input, level)
                .map(holder -> holder.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    /** Each ore's placed feature is in its own dimension's biomes and in no other dimension's. */
    private static void perDimension(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        for (String modifier : List.of("overworld_ores", "nether_ores", "end_ores")) {
            helper.assertTrue(access.registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS)
                    .containsKey(MaxtechFarms.id(modifier)), "biome modifier " + modifier);
        }
        List<ResourceKey<Biome>> overworld = List.of(Biomes.PLAINS, Biomes.DEEP_DARK, Biomes.DESERT);
        List<ResourceKey<Biome>> nether = List.of(Biomes.NETHER_WASTES, Biomes.BASALT_DELTAS);
        List<ResourceKey<Biome>> end = List.of(Biomes.THE_END, Biomes.END_HIGHLANDS);
        for (FarmsOre ore : FarmsOre.values()) {
            List<ResourceKey<Biome>> home = switch (ore) {
                case ZINC, PHOSPHORITE, VITRIUM -> overworld;
                case CINDERITE -> nether;
                case VOID_SALT -> end;
            };
            for (List<ResourceKey<Biome>> biomes : List.of(overworld, nether, end)) {
                for (ResourceKey<Biome> biome : biomes) {
                    helper.assertValueEqual(has(helper, biome, ore), biomes.equals(home),
                            ore.id() + " ore in " + biome.location());
                }
            }
        }
        helper.succeed();
    }

    private static boolean has(GameTestHelper helper, ResourceKey<Biome> biome, FarmsOre ore) {
        var access = helper.getLevel().registryAccess();
        Registry<Biome> biomes = access.registryOrThrow(Registries.BIOME);
        PlacedFeature feature = access.registryOrThrow(Registries.PLACED_FEATURE)
                .getOrThrow(MaterialWorldgen.placed(ore));
        return biomes.getOrThrow(biome).getGenerationSettings().hasFeature(feature);
    }

    /**
     * Fills one chunk with stone above y 0 and deepslate below, well beyond zinc's configured heights, runs the feature
     * once and checks every ore it placed: within the heights (plus a vein's reach) and the right ore for its host.
     */
    private static void zincWithinConfig(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int minY = FarmsServerConfig.worldgenMinY(FarmsOre.ZINC);
        int maxY = FarmsServerConfig.worldgenMaxY(FarmsOre.ZINC);
        // A vanilla ore blob of size n stays well within n / 2 + 3 blocks of its centre (OreFeature).
        int reach = FarmsServerConfig.worldgenVeinSize(FarmsOre.ZINC) / 2 + 3;
        int bottom = Math.max(level.getMinBuildHeight(), minY - MARGIN);
        int top = Math.min(level.getMaxBuildHeight() - 1, maxY + MARGIN);
        int x0 = CHUNK_X * CHUNK;
        int z0 = CHUNK_Z * CHUNK;
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        try {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            fill(level, x0, z0, bottom, top, false);
            boolean placed = MaterialWorldgen.ZINC_ORE.get().placeVeins(level, level.getChunkSource().getGenerator(),
                    RandomSource.create(42L), new BlockPos(x0, bottom, z0));
            Block stoneOre = MaterialContent.ZINC_ORE.get();
            Block deepslateOre = MaterialContent.DEEPSLATE_ZINC_ORE.get();
            int ores = 0;
            for (int y = bottom; y <= top; y++) {
                for (int x = 0; x < CHUNK; x++) {
                    for (int z = 0; z < CHUNK; z++) {
                        BlockState state = level.getBlockState(pos.set(x0 + x, y, z0 + z));
                        if (state.is(stoneOre) || state.is(deepslateOre)) {
                            ores++;
                            helper.assertTrue(y >= minY - reach && y <= maxY + reach,
                                    "zinc at y " + y + " outside " + minY + ".." + maxY);
                            helper.assertTrue(state.is(y < 0 ? deepslateOre : stoneOre),
                                    "zinc at y " + y + " matches its host");
                        }
                    }
                }
            }
            helper.assertTrue(placed && ores > 0, "the feature placed zinc");
            helper.succeed();
        } finally {
            fill(level, x0, z0, bottom, top, true);
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    /**
     * Farms' zinc has no rival in a test server (only Farms' ores are in {@code c:ores/zinc}); the same feature with a
     * rival tag holding vanilla's iron ores, standing in for another mod's zinc, places nothing.
     */
    private static void zincRival(GameTestHelper helper) {
        helper.assertFalse(MaterialWorldgen.ZINC_ORE.get().hasRival(), "no other zinc ore in c:ores/zinc");
        ConfigOreFeature rivalled = new ConfigOreFeature(FarmsOre.ZINC,
                () -> List.of(OreConfiguration.target(new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES),
                        MaterialContent.ZINC_ORE.get().defaultBlockState())),
                Tags.Blocks.ORES_IRON);
        helper.assertTrue(rivalled.hasRival(), "vanilla iron ore counts as a rival");
        ServerLevel level = helper.getLevel();
        int x0 = CHUNK_X * CHUNK;
        int z0 = CHUNK_Z * CHUNK;
        int bottom = FarmsServerConfig.worldgenMinY(FarmsOre.ZINC);
        int top = FarmsServerConfig.worldgenMaxY(FarmsOre.ZINC);
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        try {
            fill(level, x0, z0, bottom, top, false);
            helper.assertFalse(rivalled.placeVeins(level, level.getChunkSource().getGenerator(),
                    RandomSource.create(42L), new BlockPos(x0, bottom, z0)), "no zinc with a rival");
            helper.succeed();
        } finally {
            fill(level, x0, z0, bottom, top, true);
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    private static void fill(ServerLevel level, int x0, int z0, int bottom, int top, boolean clear) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = bottom; y <= top; y++) {
            BlockState state = clear
                    ? Blocks.AIR.defaultBlockState()
                    : y < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    level.setBlock(pos.set(x0 + x, y, z0 + z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }
}
