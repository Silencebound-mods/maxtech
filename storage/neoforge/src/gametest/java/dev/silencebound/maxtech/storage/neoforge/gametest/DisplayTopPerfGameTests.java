package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import dev.silencebound.maxtech.storage.display.top.TopStored;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * The top items list of the icon grid and the table on a large network (PRD 8.1): 20,000 kinds stored, the list read
 * after each of a few changes. A pass is one walk over the totals with a bounded buffer, never a sort; this keeps its
 * cost in budget and checks that a read with nothing changed, or within the refresh interval, costs no pass.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayTopPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAME = "perf_display_top_items";
    /** The test device holds 100,000 items, so each kind is one item. */
    private static final int KINDS = 20_000;
    private static final int ROUNDS = 21;
    /** The median pass over 20,000 kinds; a pass is a primitive walk with one comparison per kind. */
    private static final long BUDGET_NANOS = 1_000_000;

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        FUNCTIONS.register(NAME, () -> StorageTestEnvironment.clearing(DisplayTopPerfGameTests::topItems));
    }

    private DisplayTopPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        ResourceLocation id = MaxtechStorage.id(NAME);
        event.registerTest(id,
                new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                        new TestData<>(event.registerEnvironment(id, StorageTestEnvironment.plain()),
                                StorageTests.SMALL, 600, 0, true)));
    }

    private static void topItems(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(1), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.startSequence().thenWaitUntil(() -> NetworkGameTests.state(helper, NetworkGameTests.at(2)))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(2));
                    for (int i = 0; i < KINDS; i++) {
                        NetworkGameTests.insert(network, StorageKeys.of(CellGameTests.named("perf " + i)), 1);
                    }
                    NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 30_000);
                    TopStored top = TopStored.of(network);
                    int size = top.read(network, 1000);
                    helper.assertValueEqual(size, TopItems.MAX, "items listed");
                    helper.assertValueEqual(top.count(0), 30_000L, "the largest");
                    helper.assertValueEqual(top.passes(), 1, "passes for the first read");
                    top.read(network, 1000 + TopStored.REFRESH_TICKS);
                    helper.assertValueEqual(top.passes(), 1, "a pass with nothing changed");
                    NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 1);
                    top.read(network, 1000 + 1);
                    helper.assertValueEqual(top.passes(), 1, "a pass inside the refresh interval");
                    PerfBudget.measureUnder(helper, NAME, BUDGET_NANOS, () -> {
                        long[] times = new long[ROUNDS];
                        long now = 100_000;
                        for (int round = 0; round < ROUNDS; round++) {
                            NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 1);
                            now += TopStored.REFRESH_TICKS;
                            long start = System.nanoTime();
                            top.read(network, now);
                            times[round] = System.nanoTime() - start;
                        }
                        Arrays.sort(times);
                        long median = times[ROUNDS / 2];
                        LOGGER.info("{}: {} kinds, a pass takes {} ms (median of {}, budget {} ms).", NAME, KINDS,
                                millis(median), ROUNDS, millis(BUDGET_NANOS));
                        return median;
                    }, median -> "A pass over " + KINDS + " kinds takes " + millis(median) + " ms, over the "
                            + millis(BUDGET_NANOS) + " ms budget");
                }).thenSucceed();
    }

    private static String millis(long nanos) {
        return String.format(Locale.ROOT, "%.4f", nanos / 1_000_000.0);
    }
}
