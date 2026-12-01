package dev.silencebound.maxtech.lib.neoforge.gametest.perf;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.multiblock.LevelMultiblocks;
import dev.silencebound.maxtech.lib.multiblock.MultiblockIndex;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.neoforge.gametest.MultiblockGameTests;
import dev.silencebound.maxtech.lib.neoforge.gametest.MultiblockGameTests.CoreEntity;
import dev.silencebound.maxtech.lib.neoforge.gametest.MultiblockGameTests.Items;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Multiblocks at the default ceiling of 4096 members, built of the test member blocks in a level: a full refill (the
 * coalesced tick after a break), a merge of two halves by one placed block, and a core loading its saved multiblock.
 * Each runs in its own batch and reports the median of {@value #ROUNDS} rounds.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MultiblockPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_42x4x27");
    private static final String FILL = "perf_multiblock_fill";
    private static final String MERGE = "perf_multiblock_merge";
    private static final String LOAD = "perf_multiblock_load";
    private static final int MEMBERS = MultiblockType.DEFAULT_CEILING;
    private static final int ROUNDS = 5;
    /** Median refill of a 4096-member multiblock: 6 neighbour reads per member and the member sets rebuilt. */
    private static final long FILL_BUDGET_NANOS = 4_000_000;
    /** Median placement of the block that merges two multiblocks of 2047 and 2048 members (O(smaller)). */
    private static final long MERGE_BUDGET_NANOS = 500_000;
    /** Median load of a core's saved 4096-member multiblock: decode, one block read per member, index inserts. */
    private static final long LOAD_BUDGET_NANOS = 3_000_000;

    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        PerfEnvironment.init();
        FUNCTIONS.register(FILL, () -> MultiblockPerfGameTests::fill);
        FUNCTIONS.register(MERGE, () -> MultiblockPerfGameTests::merge);
        FUNCTIONS.register(LOAD, () -> MultiblockPerfGameTests::load);
    }

    private MultiblockPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (String name : new String[]{FILL, MERGE, LOAD}) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id, new FunctionGameTestInstance(
                    ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                    new TestData<>(event.registerEnvironment(id, new PerfEnvironment()), STRUCTURE, 100, 0, true)));
        }
    }

    /** The structure's cells, x slab by x slab, so any prefix of the list touches face to face. */
    private static BlockPos[] cells(GameTestHelper helper, int fromX, int toX, int count) {
        BlockPos[] cells = new BlockPos[count];
        int n = 0;
        for (int x = fromX; x <= toX && n < count; x++) {
            for (int y = 0; y < 4 && n < count; y++) {
                for (int z = 0; z < 27 && n < count; z++) {
                    cells[n++] = helper.absolutePos(new BlockPos(x, y, z));
                }
            }
        }
        if (n < count) {
            throw new GameTestAssertException("Only " + n + " cells for " + count);
        }
        return cells;
    }

    /** Sets {@code cells} to members (the place hooks run) and clears them when the batch ends. */
    private static void build(ServerLevel level, BlockPos... cells) {
        BlockState member = MultiblockGameTests.MEMBER.get().defaultBlockState();
        for (BlockPos cell : cells) {
            level.setBlock(cell, member, Block.UPDATE_CLIENTS);
        }
        PerfEnvironment.onTeardown(() -> {
            for (BlockPos cell : cells) {
                level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        });
    }

    private static Multiblock<Items> find(ServerLevel level, BlockPos pos) {
        return Multiblocks.find(MultiblockGameTests.ELECTED, level, pos)
                .orElseThrow(() -> new GameTestAssertException("No multiblock at " + pos));
    }

    private static long median(long[] rounds) {
        long[] sorted = rounds.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static void fill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos[] cells = cells(helper, 0, 41, MEMBERS);
        build(level, cells);
        long core = cells[0].asLong();
        MultiblockIndex<Items> index = LevelMultiblocks.of(level).index(MultiblockGameTests.ELECTED);
        helper.assertValueEqual(find(level, cells[MEMBERS - 1]).size(), MEMBERS, "members before");
        PerfBudget.measureUnder(helper, FILL, FILL_BUDGET_NANOS, () -> {
            long[] rounds = new long[ROUNDS];
            for (int i = 0; i < ROUNDS; i++) {
                long start = System.nanoTime();
                index.refill(core, level.getGameTime());
                rounds[i] = System.nanoTime() - start;
            }
            Multiblock<Items> multiblock = find(level, cells[MEMBERS - 1]);
            helper.assertValueEqual(multiblock.size(), MEMBERS, "members after the refill");
            helper.assertValueEqual(multiblock.core(), core, "core");
            long median = median(rounds);
            LOGGER.info("{}: refill of {} members, median {} ms (budget {} ms)", FILL, MEMBERS, millis(median),
                    millis(FILL_BUDGET_NANOS));
            return median;
        }, median -> "A refill of " + MEMBERS + " members takes " + millis(median) + " ms, over the "
                + millis(FILL_BUDGET_NANOS) + " ms budget");
        helper.succeed();
    }

    private static void merge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // Two halves joined through 19..20 at y 0, z 0: 2046 cells, the bridge end at 19, the bridge at 20, 2048.
        BlockPos[] left = cells(helper, 0, 18, 2046);
        BlockPos leftEnd = helper.absolutePos(new BlockPos(19, 0, 0));
        BlockPos bridge = helper.absolutePos(new BlockPos(20, 0, 0));
        BlockPos[] right = cells(helper, 21, 41, 2048);
        build(level, left);
        build(level, leftEnd);
        MultiblockIndex<Items> index = LevelMultiblocks.of(level).index(MultiblockGameTests.ELECTED);
        BlockState member = MultiblockGameTests.MEMBER.get().defaultBlockState();
        // The right half a tick later, so the left one is the older without a tie on position.
        helper.startSequence().thenExecuteAfter(1, () -> {
            build(level, right);
            build(level, bridge);
        }).thenExecuteAfter(1, () -> PerfBudget.measureUnder(helper, MERGE, MERGE_BUDGET_NANOS, () -> {
            long[] rounds = new long[ROUNDS];
            for (int i = 0; i < ROUNDS; i++) {
                // Untimed: take the bridge out and split at once rather than on the next tick.
                level.setBlock(bridge, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                index.refill(left[0].asLong(), level.getGameTime());
                helper.assertValueEqual(find(level, right[0]).size(), 2048, "right half apart");
                long start = System.nanoTime();
                level.setBlock(bridge, member, Block.UPDATE_CLIENTS);
                rounds[i] = System.nanoTime() - start;
                Multiblock<Items> merged = find(level, right[0]);
                helper.assertValueEqual(merged.size(), MEMBERS, "merged members");
                helper.assertValueEqual(merged.core(), left[0].asLong(), "the older core survives");
            }
            long median = median(rounds);
            LOGGER.info("{}: merge of 2047 and 2048 members, median {} ms (budget {} ms)", MERGE, millis(median),
                    millis(MERGE_BUDGET_NANOS));
            return median;
        }, median -> "A merge of two 2048-member multiblocks takes " + millis(median) + " ms, over the "
                + millis(MERGE_BUDGET_NANOS) + " ms budget")).thenSucceed();
    }

    private static void load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos[] cells = cells(helper, 0, 41, MEMBERS);
        build(level, cells);
        BlockPos corePos = cells[0];
        helper.startSequence().thenExecuteAfter(1, () -> {
            if (!(level.getBlockEntity(corePos) instanceof CoreEntity entity)) {
                throw new GameTestAssertException("No core block entity");
            }
            CompoundTag saved = entity.saveWithFullMetadata(level.registryAccess());
            AtomicReference<MultiblockCore<Items>> loaded = new AtomicReference<>(entity.core);
            MultiblockIndex<Items> index = LevelMultiblocks.of(level).index(MultiblockGameTests.ELECTED);
            PerfBudget.measureUnder(helper, LOAD, LOAD_BUDGET_NANOS, () -> {
                long[] rounds = new long[ROUNDS];
                for (int i = 0; i < ROUNDS; i++) {
                    // Untimed: the core unloads and its multiblock leaves the index.
                    loaded.get().onChunkUnloaded();
                    helper.assertTrue(Multiblocks.find(MultiblockGameTests.ELECTED, level, cells[1]).isEmpty(),
                            "unloaded");
                    long start = System.nanoTime();
                    MultiblockCore<Items> core = Multiblocks.newCore(MultiblockGameTests.ELECTED);
                    core.load(SaveViews
                            .input(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved)));
                    core.onLoad(level, corePos);
                    rounds[i] = System.nanoTime() - start;
                    loaded.set(core);
                    helper.assertValueEqual(find(level, cells[MEMBERS - 1]).size(), MEMBERS, "loaded members");
                    helper.assertFalse(index.dirty(corePos.asLong()), "loaded without a refill");
                }
                long median = median(rounds);
                LOGGER.info("{}: load of {} members, median {} ms (budget {} ms)", LOAD, MEMBERS, millis(median),
                        millis(LOAD_BUDGET_NANOS));
                return median;
            }, median -> "Loading a core with " + MEMBERS + " members takes " + millis(median) + " ms, over the "
                    + millis(LOAD_BUDGET_NANOS) + " ms budget");
        }).thenSucceed();
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
