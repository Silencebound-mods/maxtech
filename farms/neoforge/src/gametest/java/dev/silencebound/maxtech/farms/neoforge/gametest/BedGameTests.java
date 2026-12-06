package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialWorldgen;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.material.MineralBedFeature;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The mineral beds (FM4 item 2): what crystals and living specimens drop, that none of their blocks ticks, that a
 * specimen holds only on its bed ore, that each bed feature sits in its own dimension's biomes after its ore, and what
 * the feature places around exposed ore.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BedGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    // Far from every test structure and from MaterialGameTests' chunk; force-loaded and emptied again afterwards.
    private static final int CHUNK_X = 3_200;
    private static final int CHUNK_Z = 3_200;
    private static final int CHUNK = 16;
    private static final int TRIES = 400;
    /** Height of the ore floor in {@link #decorates}' room. */
    private static final int FLOOR = 3;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();
    static {
        TESTS.put("bed_crystal_drops", BedGameTests::crystalDrops);
        TESTS.put("bed_specimen_drops", BedGameTests::specimenDrops);
        TESTS.put("bed_blocks_never_tick", BedGameTests::neverTick);
        TESTS.put("bed_specimen_needs_its_ore", BedGameTests::specimenNeedsOre);
        TESTS.put("worldgen_beds_per_dimension", BedGameTests::perDimension);
        TESTS.put("worldgen_bed_decorates_exposed_ore", BedGameTests::decorates);
    }

    private BedGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("beds"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /**
     * A cluster drops one crystal seed (more with fortune), a bud a seed now and then, larger buds more often; silk
     * touch drops the crystal itself. Every bed drops the same seed.
     */
    private static void crystalDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        ItemStack pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
        ItemStack silk = enchanted(level, Enchantments.SILK_TOUCH, 1);
        ItemStack fortune = enchanted(level, Enchantments.FORTUNE, 3);
        for (MineralBed bed : MineralBed.values()) {
            List<RegistryEntry<Block, AmethystClusterBlock>> crystals = BedContent.crystals(bed);
            helper.assertValueEqual(crystals.size(), 4, bed + " has four crystal sizes");
            int previous = -1;
            for (int size = 0; size < crystals.size(); size++) {
                BlockState state = crystals.get(size).get().defaultBlockState();
                boolean cluster = size == crystals.size() - 1;
                int seeds = 0;
                for (int i = 0; i < TRIES; i++) {
                    int count = seeds(helper, Block.getDrops(state, level, pos, null, null, pickaxe), state);
                    helper.assertTrue(cluster ? count == 1 : count <= 1, state + " dropped " + count + " seeds");
                    seeds += count;
                }
                if (!cluster) {
                    helper.assertTrue(seeds > 0 && seeds < TRIES / 3, state + " dropped " + seeds + " seeds");
                    helper.assertTrue(seeds > previous, state + " drops more seeds than a smaller bud");
                    previous = seeds;
                } else {
                    int lucky = 0;
                    for (int i = 0; i < TRIES; i++) {
                        lucky += seeds(helper, Block.getDrops(state, level, pos, null, null, fortune), state);
                    }
                    helper.assertTrue(lucky > seeds * 3 / 2, state + " with fortune III: " + lucky);
                    helper.assertValueEqual(
                            seeds(helper, Block.getDrops(state, level, pos, null, null, ItemStack.EMPTY), state), 1,
                            state + " by hand");
                }
                List<ItemStack> silky = Block.getDrops(state, level, pos, null, null, silk);
                helper.assertTrue(
                        silky.size() == 1 && silky.get(0).is(state.getBlock().asItem()) && silky.get(0).getCount() == 1,
                        state + " with silk touch drops itself: " + silky);
                helper.assertTrue(state.is(cluster ? Tags.Blocks.CLUSTERS : Tags.Blocks.BUDS),
                        state + " in " + (cluster ? "c:clusters" : "c:buds"));
            }
        }
        helper.succeed();
    }

    private static int seeds(GameTestHelper helper, List<ItemStack> stacks, BlockState state) {
        int count = 0;
        for (ItemStack stack : stacks) {
            helper.assertTrue(stack.is(BedContent.CRYSTAL_SEED.get()), state + " dropped " + stack);
            count += stack.getCount();
        }
        return count;
    }

    /** A living specimen drops nothing by hand or pickaxe, itself with silk touch or shears. */
    private static void specimenDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        for (MineralBed bed : MineralBed.values()) {
            BlockState state = BedContent.specimen(bed).get().defaultBlockState();
            for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_PICKAXE))) {
                helper.assertTrue(Block.getDrops(state, level, pos, null, null, tool).isEmpty(),
                        state + " drops nothing with " + tool);
            }
            for (ItemStack tool : List.of(new ItemStack(Items.SHEARS), enchanted(level, Enchantments.SILK_TOUCH, 1))) {
                List<ItemStack> drops = Block.getDrops(state, level, pos, null, null, tool);
                helper.assertTrue(drops.size() == 1 && drops.get(0).is(state.getBlock().asItem()),
                        state + " with " + tool + " drops itself: " + drops);
            }
        }
        helper.succeed();
    }

    /** No bed block takes random ticks in any state or has a block entity (so no ticker either). */
    private static void neverTick(GameTestHelper helper) {
        helper.assertValueEqual(BedContent.blocks().size(), MineralBed.values().length * 5, "bed blocks");
        for (RegistryEntry<Block, ? extends Block> entry : BedContent.blocks()) {
            Block block = entry.get();
            helper.assertFalse(block instanceof EntityBlock, block + " has no block entity");
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                helper.assertFalse(state.isRandomlyTicking(), state + " takes random ticks");
            }
        }
        helper.succeed();
    }

    /** A specimen stays only on its own bed's ore and breaks off without a drop when the ore goes. */
    private static void specimenNeedsOre(GameTestHelper helper) {
        BlockPos ore = new BlockPos(1, 1, 1);
        BlockPos above = ore.above();
        for (MineralBed bed : MineralBed.values()) {
            BlockState specimen = BedContent.specimen(bed).get().defaultBlockState();
            helper.setBlock(ore, Blocks.STONE);
            helper.assertFalse(specimen.canSurvive(helper.getLevel(), helper.absolutePos(above)),
                    specimen + " on stone");
            for (MineralBed other : MineralBed.values()) {
                helper.setBlock(ore, oreOf(other));
                helper.assertValueEqual(specimen.canSurvive(helper.getLevel(), helper.absolutePos(above)), other == bed,
                        specimen + " on " + oreOf(other));
            }
            helper.setBlock(ore, oreOf(bed));
            helper.setBlock(above, specimen);
            helper.setBlock(ore, Blocks.AIR);
            helper.assertBlockPresent(Blocks.AIR, above);
        }
        helper.assertFalse(BedContent.specimen(MineralBed.PHOSPHORITE).get().defaultBlockState()
                .canSurvive(helper.getLevel(), helper.absolutePos(above)), "nothing under it now");
        helper.setBlock(ore, MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get());
        helper.assertTrue(BedContent.specimen(MineralBed.PHOSPHORITE).get().defaultBlockState()
                .canSurvive(helper.getLevel(), helper.absolutePos(above)), "phosphor moss on deepslate phosphorite");
        helper.succeed();
    }

    private static Block oreOf(MineralBed bed) {
        return switch (bed) {
            case PHOSPHORITE -> MaterialContent.PHOSPHORITE_ORE.get();
            case CINDERITE -> MaterialContent.CINDERITE_ORE.get();
            case VOID_SALT -> MaterialContent.VOID_SALT_ORE.get();
        };
    }

    /**
     * Each bed's placed feature is in its own dimension's biomes only, in the same step as its ore and after it, so the
     * ore is there when the bed looks for it.
     */
    private static void perDimension(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        Registry<Biome> biomes = access.registryOrThrow(Registries.BIOME);
        Registry<PlacedFeature> placed = access.registryOrThrow(Registries.PLACED_FEATURE);
        List<ResourceKey<Biome>> overworld = List.of(Biomes.PLAINS, Biomes.DEEP_DARK, Biomes.DESERT);
        List<ResourceKey<Biome>> nether = List.of(Biomes.NETHER_WASTES, Biomes.BASALT_DELTAS);
        List<ResourceKey<Biome>> end = List.of(Biomes.THE_END, Biomes.END_HIGHLANDS);
        for (MineralBed bed : MineralBed.values()) {
            List<ResourceKey<Biome>> home = switch (bed) {
                case PHOSPHORITE -> overworld;
                case CINDERITE -> nether;
                case VOID_SALT -> end;
            };
            GenerationStep.Decoration step = bed == MineralBed.CINDERITE
                    ? GenerationStep.Decoration.UNDERGROUND_DECORATION
                    : GenerationStep.Decoration.UNDERGROUND_ORES;
            PlacedFeature feature = placed.getOrThrow(MaterialWorldgen.placed(bed));
            for (List<ResourceKey<Biome>> dimension : List.of(overworld, nether, end)) {
                for (ResourceKey<Biome> key : dimension) {
                    Biome biome = biomes.getOrThrow(key);
                    boolean expected = dimension.equals(home);
                    helper.assertValueEqual(biome.getGenerationSettings().hasFeature(feature), expected,
                            bed + " bed in " + key.location());
                    if (expected) {
                        HolderSet<PlacedFeature> features = biome.getGenerationSettings().features()
                                .get(List.of(GenerationStep.Decoration.values()).indexOf(step));
                        int orePlace = indexOf(features, MaterialWorldgen.placed(bed.ore()));
                        int bedPlace = indexOf(features, MaterialWorldgen.placed(bed));
                        helper.assertTrue(orePlace >= 0 && bedPlace > orePlace,
                                bed + " bed after its ore in " + key.location() + ": " + orePlace + ", " + bedPlace);
                    }
                }
            }
        }
        helper.succeed();
    }

    private static int indexOf(HolderSet<PlacedFeature> features, ResourceKey<PlacedFeature> feature) {
        for (int i = 0; i < features.size(); i++) {
            if (features.get(i).is(feature)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A stone room with a floor of phosphorite ore: with both chances at 1 every floor ore gets a specimen above it
     * unless a crystal took the spot, and some crystals sit on the room's surfaces near the ore, each on a face that
     * holds it and inside the chunk. With both chances at 0 nothing is placed.
     */
    private static void decorates(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x0 = CHUNK_X * CHUNK;
        int z0 = CHUNK_Z * CHUNK;
        int bottom = 0;
        int top = 12;
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        try {
            room(level, x0, z0, bottom, top);
            MineralBedFeature feature = MaterialWorldgen.PHOSPHORITE_BED.get();
            BlockPos origin = new BlockPos(x0, bottom, z0);
            helper.assertFalse(feature.decorate(level, RandomSource.create(7L), origin, 0.0, 0.0),
                    "nothing at chance 0");
            helper.assertTrue(feature.decorate(level, RandomSource.create(7L), origin, 1.0, 1.0), "placed something");
            Block moss = BedContent.specimen(MineralBed.PHOSPHORITE).get();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int specimens = 0;
            int crystals = 0;
            for (int y = bottom; y <= top; y++) {
                for (int x = 0; x < CHUNK; x++) {
                    for (int z = 0; z < CHUNK; z++) {
                        BlockState state = level.getBlockState(pos.set(x0 + x, y, z0 + z));
                        if (state.is(moss)) {
                            specimens++;
                            helper.assertTrue(isFloor(x, y - 1, z), "phosphor moss on the ore floor at " + pos);
                        } else if (state.getBlock() instanceof AmethystClusterBlock) {
                            crystals++;
                            helper.assertTrue(BedContent.crystals(MineralBed.PHOSPHORITE).stream()
                                    .anyMatch(entry -> state.is(entry.get())), "a phosphorite crystal: " + state);
                            helper.assertTrue(state.canSurvive(level, pos), "crystal held at " + pos);
                            helper.assertTrue(Math.abs(y - FLOOR) <= MineralBedFeature.REACH + 1,
                                    "crystal near the ore at " + pos);
                        } else if (isFloor(x, y - 1, z)) {
                            helper.fail("nothing above the floor ore at " + pos + ": " + state);
                        }
                    }
                }
            }
            helper.assertTrue(specimens > 0 && crystals > 0, "specimens " + specimens + " and crystals " + crystals);
            helper.succeed();
        } finally {
            clear(level, x0, z0, bottom, top);
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    private static boolean isFloor(int x, int y, int z) {
        return y == FLOOR && x >= 4 && x <= 11 && z >= 4 && z <= 11;
    }

    /** Stone from bottom to top, a room of air above an ore floor at {@link #FLOOR} in the middle of the chunk. */
    private static void room(ServerLevel level, int x0, int z0, int bottom, int top) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = bottom; y <= top; y++) {
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    boolean inside = x >= 4 && x <= 11 && z >= 4 && z <= 11;
                    BlockState state = inside && y > FLOOR && y <= FLOOR + 5
                            ? Blocks.AIR.defaultBlockState()
                            : isFloor(x, y, z)
                                    ? MaterialContent.PHOSPHORITE_ORE.get().defaultBlockState()
                                    : Blocks.STONE.defaultBlockState();
                    level.setBlock(pos.set(x0 + x, y, z0 + z), state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void clear(ServerLevel level, int x0, int z0, int bottom, int top) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = top + 1; y >= bottom; y--) {
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    level.setBlock(pos.set(x0 + x, y, z0 + z), Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    private static ItemStack enchanted(ServerLevel level, ResourceKey<Enchantment> key, int enchantmentLevel) {
        ItemStack stack = new ItemStack(Items.NETHERITE_PICKAXE);
        stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key), enchantmentLevel);
        return stack;
    }
}
