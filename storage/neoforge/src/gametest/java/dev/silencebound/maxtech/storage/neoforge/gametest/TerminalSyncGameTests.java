package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.lib.sync.ServerSyncedList;
import dev.silencebound.maxtech.lib.sync.SyncedListUpdate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Terminal list sync with many open menus: each menu sends its merged changes on its own phase of the
 * {@code sync.listUpdatesPerSecond} interval, so no tick sends to more than ceil(menus / interval) of them, and every
 * client still ends with exactly the network's contents; a player's own extract reaches that player on the next tick
 * whatever the phase; and the sync of 32 menus on a busy network stays within a per-tick budget. Menus run with
 * recording sinks instead of connections, on {@link TerminalGameTests#network}'s layout.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class TerminalSyncGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final String SPREAD = "terminal_sync_spread";
    private static final String OWN = "terminal_sync_own_extract";
    private static final String PERF = "perf_terminal_sync_menus";
    private static final int MENUS = 32;
    private static final int BURST_TICKS = 40;
    private static final int BURST_KEYS = 48;
    private static final int PERF_KEYS = 1000;
    private static final int PERF_CHANGES_PER_TICK = 150;
    private static final int WARMUP_TICKS = 300;
    private static final int MEASURED_TICKS = 200;
    /**
     * The 95th percentile of one tick's {@code broadcastChanges} over 32 open menus while 150 of 1,000 keys change
     * every tick: vanilla's slot and data slot checks for every menu plus the deltas of the menus whose tick it is.
     * About 70 us on an M3 Pro (2026-12-05); with every menu sending on the same tick it was about 170 us.
     */
    private static final long BUDGET_NANOS = 120_000;
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        FUNCTIONS.register(SPREAD, () -> StorageTestEnvironment.clearing(TerminalSyncGameTests::spread));
        FUNCTIONS.register(OWN, () -> StorageTestEnvironment.clearing(TerminalSyncGameTests::ownExtract));
        FUNCTIONS.register(PERF, () -> StorageTestEnvironment.clearing(TerminalSyncGameTests::perf));
    }

    private TerminalSyncGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("terminal_sync"),
                StorageTestEnvironment.plain());
        for (String name : new String[]{SPREAD, OWN}) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 600, 0, true)));
        }
        // Its own batch, so no other test's work lands in the measured ticks.
        event.registerTest(MaxtechStorage.id(PERF),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(PERF)),
                        new TestData<>(
                                event.registerEnvironment(MaxtechStorage.id(PERF), StorageTestEnvironment.plain()),
                                STRUCTURE, WARMUP_TICKS + 2 * (MEASURED_TICKS + 1) + 200, 0, true)));
    }

    private static int interval() {
        return ServerSyncedList.intervalTicks(ServerConfig.LIST_UPDATES_PER_SECOND.getAsInt());
    }

    /** The first {@code count} items of the registry but air, as stored keys. */
    private static List<StoredKey<ItemKey>> keys(int count) {
        List<StoredKey<ItemKey>> keys = new ArrayList<>(count);
        for (Item item : BuiltInRegistries.ITEM) {
            if (!Items.AIR.equals(item) && keys.size() < count) {
                keys.add(StorageKeys.of(ItemKey.of(item)));
            }
        }
        return keys;
    }

    /** One open terminal menu with its fake player and what it sent. */
    private record Viewer(ServerPlayer player, TerminalMenu menu, List<SyncedListUpdate<StoredKey<?>>> sent) {
    }

    /** {@code count} players with the terminal open, each having asked for and got its dump. */
    private static List<Viewer> open(GameTestHelper helper, TerminalBlockEntity terminal, String name, int count) {
        List<Viewer> viewers = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ServerPlayer player = TerminalGameTests.player(helper, name + i);
            List<SyncedListUpdate<StoredKey<?>>> sent = new ArrayList<>();
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, sent::add);
            player.containerMenu = menu;
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.REFRESH, -1), "refresh");
            menu.broadcastChanges();
            helper.assertValueEqual(sent.size(), 1, "the dump");
            viewers.add(new Viewer(player, menu, sent));
        }
        return viewers;
    }

    /** Fails unless the client list built from {@code viewer}'s batches holds exactly the network's contents. */
    private static void assertSameView(GameTestHelper helper, Viewer viewer, NetworkState network, String what) {
        ClientSyncedList<StoredKey<?>> client = TerminalGameTests.replay(helper, viewer.sent());
        Int2LongMap totals = network.contents().snapshot().totals();
        int stored = 0;
        for (Int2LongMap.Entry entry : Int2LongMaps.fastIterable(totals)) {
            if (entry.getLongValue() > 0) {
                stored++;
                helper.assertValueEqual(client.entry(entry.getIntKey()),
                        network.contents().storedKey(entry.getIntKey()).orElse(null),
                        what + ": key of id " + entry.getIntKey());
                helper.assertValueEqual(client.count(entry.getIntKey()), entry.getLongValue(),
                        what + ": count of id " + entry.getIntKey());
            }
        }
        helper.assertValueEqual(client.size(), stored, what + ": keys on the client");
    }

    /**
     * 32 menus open together on one network, then a burst of changes for 40 ticks: keys appear, change every tick and,
     * on the last tick, some are removed. While the burst runs no tick sends to more than ceil(32 / interval) menus,
     * and once it has settled every menu's client view equals the network's contents.
     */
    private static void spread(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        List<StoredKey<ItemKey>> all = keys(BURST_KEYS + 1);
        List<StoredKey<ItemKey>> keys = all.subList(0, BURST_KEYS);
        StoredKey<ItemKey> extra = all.get(BURST_KEYS);
        int[] freed = new int[]{-1};
        List<Viewer> viewers = new ArrayList<>();
        int[] tick = new int[1];
        int[] busiest = new int[1];
        int[] sizes = new int[MENUS];
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            TestStorage.TestDevice drive = drive(helper);
            for (int i = 0; i < BURST_KEYS / 2; i++) {
                drive.provider.setDirect(keys.get(i), 10 + i);
            }
            viewers.addAll(open(helper, terminal, "sync_viewer_", MENUS));
            helper.onEachTick(() -> {
                int t = tick[0]++;
                if (t < BURST_TICKS) {
                    for (int j = 0; j < 6; j++) {
                        drive.provider.setDirect(keys.get((t * 7 + j * 5) % BURST_KEYS), 1 + (t * 31 + j * 17) % 50);
                    }
                    if (t == BURST_TICKS - 1) {
                        for (int j = 0; j < 4; j++) {
                            drive.provider.setDirect(keys.get(j * 3), 0);
                        }
                    }
                }
                int sending = 0;
                for (int i = 0; i < viewers.size(); i++) {
                    Viewer viewer = viewers.get(i);
                    sizes[i] = viewer.sent().size();
                    viewer.menu().broadcastChanges();
                    if (viewer.sent().size() > sizes[i]) {
                        sending++;
                    }
                }
                // The removals' tick is left out: a key release on it flushes every menu that still owes the 0.
                if (t < BURST_TICKS - 1) {
                    busiest[0] = Math.max(busiest[0], sending);
                }
            });
        }).thenWaitUntil(() -> helper.assertTrue(tick[0] >= BURST_TICKS + 2 * interval(), "settling"))
                .thenExecute(() -> {
                    int bound = (MENUS + interval() - 1) / interval();
                    helper.assertTrue(busiest[0] <= bound,
                            busiest[0] + " menus sent on one tick, at most " + bound + " may");
                    NetworkState network = TerminalGameTests.net(terminal);
                    helper.assertValueEqual(network.contents().amount(keys.get(0)), 0L, "a removed key");
                    for (int i = 0; i < viewers.size(); i++) {
                        assertSameView(helper, viewers.get(i), network, "menu " + i);
                    }
                    freed[0] = network.contents().keyId(keys.get(10));
                    helper.assertTrue(freed[0] >= 0, "a key to free");
                })
                // A key goes to 0 right before the network's release tick, so its menus still owe the 0 when the id
                // is released; another key then takes the id. Menus owing the 0 must send it before the id changes
                // meaning, or their clients keep the old key's definition for the new key.
                .thenWaitUntil(() -> helper.assertTrue(Math
                        .floorMod(helper.getLevel().getGameTime() + TerminalGameTests.net(terminal).id(), 200) >= 197,
                        "just before the release tick"))
                .thenExecute(() -> drive(helper).provider.setDirect(keys.get(10), 0))
                .thenWaitUntil(() -> helper.assertTrue(
                        TerminalGameTests.net(terminal).contents().storedKey(freed[0]).isEmpty(), "the id is released"))
                .thenExecute(() -> {
                    drive(helper).provider.setDirect(extra, 77);
                    helper.assertValueEqual(TerminalGameTests.net(terminal).contents().keyId(extra), freed[0],
                            "the freed id is reused");
                }).thenIdle(2 * interval() + 1).thenExecute(() -> {
                    NetworkState network = TerminalGameTests.net(terminal);
                    for (int i = 0; i < viewers.size(); i++) {
                        assertSameView(helper, viewers.get(i), network, "after the id was reused, menu " + i);
                    }
                }).thenSucceed();
    }

    /**
     * Two players have the terminal open. Right after the first one's tick, that player takes a stack: the next tick
     * sends the change to them although their phase is four ticks away, while the other player's menu waits for its own
     * phase and then shows the same count.
     */
    private static void ownExtract(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        List<Viewer> viewers = new ArrayList<>();
        int[] before = new int[2];
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkGameTests.insert(TerminalGameTests.net(terminal), COBBLE, 100);
            viewers.addAll(open(helper, terminal, "sync_taker_", 2));
        }).thenWaitUntil(() -> helper.assertValueEqual(
                Math.floorMod(helper.getLevel().getGameTime() + viewers.get(0).menu().syncPhase(), interval()), 0,
                "the taker's phase")).thenExecute(() -> {
                    Viewer taker = viewers.get(0);
                    before[0] = taker.sent().size();
                    before[1] = viewers.get(1).sent().size();
                    int cobble = TerminalGameTests.net(terminal).contents().keyId(COBBLE);
                    helper.assertTrue(TerminalGameTests.click(taker.menu(), taker.player(),
                            TerminalAction.Kind.TAKE_STACK, cobble), "take a stack");
                }).thenExecuteAfter(1, () -> {
                    long now = helper.getLevel().getGameTime();
                    for (Viewer viewer : viewers) {
                        helper.assertTrue(Math.floorMod(now + viewer.menu().syncPhase(), interval()) != 0,
                                "the test needs a tick that is no menu's phase");
                        viewer.menu().broadcastChanges();
                    }
                    Viewer taker = viewers.get(0);
                    helper.assertValueEqual(taker.sent().size(), before[0] + 1, "the taker's delta on the next tick");
                    helper.assertValueEqual(viewers.get(1).sent().size(), before[1], "the other viewer waits");
                    NetworkState network = TerminalGameTests.net(terminal);
                    helper.assertValueEqual(
                            TerminalGameTests.replay(helper, taker.sent()).count(network.contents().keyId(COBBLE)), 36L,
                            "cobblestone the taker sees");
                    helper.onEachTick(() -> viewers.get(1).menu().broadcastChanges());
                }).thenIdle(interval() + 1).thenExecute(() -> {
                    assertSameView(helper, viewers.get(1), TerminalGameTests.net(terminal), "the other viewer");
                    viewers.get(0).menu().setCarried(ItemStack.EMPTY);
                }).thenSucceed();
    }

    /** 32 menus' sync per tick on a network of 1,000 keys with 150 changing each tick; see {@link #BUDGET_NANOS}. */
    private static void perf(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        List<StoredKey<ItemKey>> keys = keys(PERF_KEYS);
        List<Viewer> viewers = new ArrayList<>();
        long[] times = new long[MEASURED_TICKS];
        int[] timed = new int[1];
        int[] round = new int[1];
        boolean[] timing = new boolean[1];
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            TestStorage.TestDevice drive = drive(helper);
            for (int i = 0; i < keys.size(); i++) {
                drive.provider.setDirect(keys.get(i), 1 + i % 60);
            }
            viewers.addAll(open(helper, terminal, "perf_viewer_", MENUS));
            helper.onEachTick(() -> {
                int r = round[0]++;
                for (int j = 0; j < PERF_CHANGES_PER_TICK; j++) {
                    drive.provider.setDirect(keys.get((r * PERF_CHANGES_PER_TICK + j * 41) % keys.size()),
                            1 + (r + j) % 60);
                }
                if (!timing[0]) {
                    // Warm-up and between attempts: the menus sync every tick as their players' ticks would.
                    for (int i = 0; i < viewers.size(); i++) {
                        viewers.get(i).menu().broadcastChanges();
                    }
                }
            });
        }).thenIdle(WARMUP_TICKS).thenWaitUntil(PerfBudget.measureTicks(helper, PERF, MEASURED_TICKS, BUDGET_NANOS,
                PerfBudget.TickMeasurement.of(() -> {
                    timing[0] = true;
                    timed[0] = 0;
                }, () -> {
                    long start = System.nanoTime();
                    for (int i = 0; i < viewers.size(); i++) {
                        viewers.get(i).menu().broadcastChanges();
                    }
                    long took = System.nanoTime() - start;
                    if (timed[0] < MEASURED_TICKS) {
                        times[timed[0]++] = took;
                    }
                }, () -> {
                    timing[0] = false;
                    int count = timed[0];
                    helper.assertTrue(count >= MEASURED_TICKS / 2, "only " + count + " ticks timed");
                    long[] sorted = Arrays.copyOf(times, count);
                    Arrays.sort(sorted);
                    return sorted[count * 95 / 100];
                }), p95 -> "32 menus' sync took " + p95 / 1000 + " us per tick at p95")).thenSucceed();
    }

    private static TestStorage.TestDevice drive(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(2), TestStorage.TestDevice.class);
    }
}
