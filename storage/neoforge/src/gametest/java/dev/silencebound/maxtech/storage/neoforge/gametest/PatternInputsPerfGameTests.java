package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Pushing one batch of an 81-input processing recipe into a barrel through an interface: the input assignment and 81
 * inserts in one transaction. Median over rounds, the barrel emptied between them. Own batch.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PatternInputsPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAME = "perf_storage_wide_pattern_push";
    private static final int ROUNDS = 41;
    private static final int WARMUP_ROUNDS = 20;
    /** Median time of one dispatch of an 81-input batch, assignment and transaction included. */
    private static final long BUDGET_NANOS = 500_000;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(NAME, StorageTestEnvironment.clearing(PatternInputsPerfGameTests::push));
    }

    private PatternInputsPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(NAME), StorageTestEnvironment.plain()),
                NAME, MaxtechStorage.id("empty_16x12x16"), 200);
    }

    private static void push(GameTestHelper helper) {
        CraftingPattern pattern = PatternInputsGameTests.wide(PatternInputsGameTests.DEFAULT_CAP, 27);
        Object2LongOpenHashMap<StoredKey<?>> needs = PatternInputsGameTests.needs(pattern, 1);
        helper.setBlock(NetworkGameTests.at(4), Blocks.BARREL);
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 100_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        InterfaceBlockEntity iface = BookCrafting.iface(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> BookCrafting.network(iface, Direction.EAST)).thenExecute(() -> {
            NetworkState network = BookCrafting.network(iface, Direction.EAST);
            helper.assertTrue(network != null, "networked");
            BarrelBlockEntity barrel = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                    BarrelBlockEntity.class);
            for (int i = 0; i < WARMUP_ROUNDS; i++) {
                once(helper, network, pattern, needs, barrel);
            }
            PerfBudget.measureUnder(helper, NAME, BUDGET_NANOS, () -> {
                long[] times = new long[ROUNDS];
                for (int i = 0; i < ROUNDS; i++) {
                    times[i] = once(helper, network, pattern, needs, barrel);
                }
                Arrays.sort(times);
                long median = times[ROUNDS / 2];
                LOGGER.info("{}: median {} ms per 81-input push over {} rounds (budget {} ms).", NAME, median / 1e6,
                        ROUNDS, BUDGET_NANOS / 1e6);
                return median;
            }, median -> "an 81-input push takes " + median / 1e6 + " ms, over the " + BUDGET_NANOS / 1e6
                    + " ms budget");
        }).thenSucceed();
    }

    /** One timed dispatch; checks the batch went in whole and empties the barrel again. */
    private static long once(GameTestHelper helper, NetworkState network, CraftingPattern pattern,
            Object2LongOpenHashMap<StoredKey<?>> needs, BarrelBlockEntity barrel) {
        // The dispatch takes what it handed over out of the map.
        Object2LongOpenHashMap<StoredKey<?>> held = new Object2LongOpenHashMap<>(needs);
        Recipe recipe = BookCrafting.machineRecipe(pattern, Blocks.BARREL);
        CraftingPattern runs = RecipePatterns.of(recipe);
        long start = System.nanoTime();
        int pushed = WorkerDispatch.dispatch(network, recipe, runs, 1, held);
        long took = System.nanoTime() - start;
        helper.assertValueEqual(pushed, 1, "the batch pushed");
        int filled = 0;
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
            filled += barrel.getItem(slot).getCount();
        }
        helper.assertValueEqual(filled, PatternInputsGameTests.DEFAULT_CAP, "every input in the barrel");
        barrel.clearContent();
        return took;
    }
}
