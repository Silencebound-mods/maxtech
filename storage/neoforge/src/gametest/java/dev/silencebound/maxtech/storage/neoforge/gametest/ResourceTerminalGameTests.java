package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.lib.sync.SyncedListIndex;
import dev.silencebound.maxtech.lib.sync.SyncedListUpdate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.terminal.KeyDescriber;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalView;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Terminals over kinds other than items and fluids (Mekanism PR 3): the list sends every stored kind but energy, views
 * and search ({@code @mod}, {@code #tag}, names) cover them with no per-kind code, and a container item of the kind
 * fills from an entry and empties back with nothing made or lost. Runs only with Mekanism
 * ({@code -PwithMekanism=true}); no test names a Mekanism class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ResourceTerminalGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("kind_terminal_container_short_fill", ResourceTerminalGameTests::shortFill);
        test("kind_terminal_container_lying_fill", ResourceTerminalGameTests::lyingFill);
        test("kind_terminal_container_lying_empty", ResourceTerminalGameTests::lyingEmpty);
        test("kind_terminal_container_stack_refused", ResourceTerminalGameTests::stackRefused);
        test("kind_terminal_container_stack_transactional_refused",
                ResourceTerminalGameTests::stackTransactionalRefused);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_terminal_lists_and_searches", ResourceTerminalGameTests::listsAndSearches);
            test("mekanism_terminal_fills_and_empties_tank", ResourceTerminalGameTests::fillsAndEmpties);
            test("mekanism_terminal_tank_other_chemical", ResourceTerminalGameTests::otherChemical);
        }
    }

    private ResourceTerminalGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("kind_terminal"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /**
     * A network holding cobblestone, water, hydrogen and oxygen: the dump sends all four (never energy), the chemicals
     * decode as themselves with their amounts, the items view lists only cobblestone, the fluids view the other three,
     * and {@code @mekanism}, {@code #mekanism:gaseous} and a name find the chemicals.
     */
    private static void listsAndSearches(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        ServerPlayer player = TerminalGameTests.player(helper, "kind_terminal_viewer");
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            NetworkGameTests.insert(network, COBBLE, 5);
            NetworkGameTests.insert(network, WATER, 1_000);
            NetworkGameTests.insert(network, hydrogen, 100_000);
            NetworkGameTests.insert(network, oxygen, 2_000);
            NetworkGameTests.insert(network, new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE), 50);
            List<SyncedListUpdate<StoredKey<?>>> sent = new ArrayList<>();
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, sent::add);
            player.containerMenu = menu;
            TerminalGameTests.click(menu, player, TerminalAction.Kind.REFRESH, -1);
            menu.broadcastChanges();
            ClientSyncedList<StoredKey<?>> client = TerminalGameTests.replay(helper, sent);
            int hydrogenId = network.contents().keyId(hydrogen);
            helper.assertValueEqual(client.entry(hydrogenId), hydrogen, "hydrogen on the client");
            helper.assertValueEqual(client.count(hydrogenId), 100_000L, "hydrogen's amount");

            SyncedListIndex<StoredKey<?>> index = new SyncedListIndex<>(client, KeyDescriber.INSTANCE);
            index.setFilter(TerminalView.ALL.filter());
            helper.assertValueEqual(listed(client, index), Set.of(COBBLE, WATER, hydrogen, oxygen), "everything");
            index.setFilter(TerminalView.ITEMS.filter());
            helper.assertValueEqual(listed(client, index), Set.<StoredKey<?>>of(COBBLE), "the items view");
            index.setFilter(TerminalView.FLUIDS.filter());
            helper.assertValueEqual(listed(client, index), Set.of(WATER, hydrogen, oxygen), "the fluids view");
            index.setFilter(TerminalView.ALL.filter());
            index.setSearch("@mekanism");
            helper.assertValueEqual(listed(client, index), Set.of(hydrogen, oxygen), "@mekanism");
            index.setSearch("#mekanism:gaseous");
            helper.assertValueEqual(listed(client, index), Set.of(hydrogen, oxygen), "#mekanism:gaseous");
            index.setSearch("hydrogen");
            helper.assertValueEqual(listed(client, index), Set.<StoredKey<?>>of(hydrogen), "by name");
            index.setSearch("@minecraft");
            helper.assertValueEqual(listed(client, index), Set.of(COBBLE, WATER), "@minecraft, unchanged");
        }).thenSucceed();
    }

    /**
     * An empty basic chemical tank on the cursor fills from the hydrogen entry; what the tank holds left the network
     * exactly. A right click empties it back, and the tank itself is never stored.
     */
    private static void fillsAndEmpties(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        ServerPlayer player = TerminalGameTests.player(helper, "kind_terminal_user");
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            NetworkGameTests.insert(network, hydrogen, 100_000);
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
            });
            player.containerMenu = menu;
            menu.setCarried(tank(helper, 1));
            int id = network.contents().keyId(hydrogen);
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER, id), "fill");
            long inTank = held(menu.getCarried(), hydrogen);
            helper.assertTrue(inTank > 0, "hydrogen in the tank");
            helper.assertValueEqual(network.contents().amount(hydrogen) + inTank, 100_000L, "nothing made or lost");
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.DEPOSIT_ONE, -1), "empty");
            helper.assertValueEqual(held(menu.getCarried(), hydrogen), 0L, "the tank emptied");
            helper.assertValueEqual(network.contents().amount(hydrogen), 100_000L, "the hydrogen back");
            helper.assertValueEqual(menu.getCarried().getCount(), 1, "the tank still on the cursor");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(menu.getCarried()))), 0L,
                    "the tank not stored");
        }).thenSucceed();
    }

    /** The test kind's key the container tests move. */
    private static final StoredKey<Integer> TEST_KEY = new StoredKey<>(ResourceTestContent.SIMULATING, 7);

    /** Runs {@code body} with a network holding {@code stored} of the test key and a menu for a player at it. */
    private static void withMenu(GameTestHelper helper, String player, long stored, MenuTest body) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        ServerPlayer viewer = TerminalGameTests.player(helper, player);
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            helper.assertValueEqual(NetworkGameTests.insert(network, TEST_KEY, stored), stored, "stored");
            TerminalMenu menu = TerminalMenu.server(1, viewer.getInventory(), terminal, update -> {
            });
            viewer.containerMenu = menu;
            body.run(network, menu, viewer, network.contents().keyId(TEST_KEY));
        }).thenSucceed();
    }

    @FunctionalInterface
    private interface MenuTest {
        void run(NetworkState network, TerminalMenu menu, ServerPlayer player, int id);
    }

    /** A container with less room than the network holds fills to the brim; the rest stays stored. */
    private static void shortFill(GameTestHelper helper) {
        withMenu(helper, "kind_short_fill", 25_000, (network, menu, player, id) -> {
            ItemStack container = new ItemStack(ResourceTestContent.CONTAINER.get());
            menu.setCarried(container);
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER, id), "fill");
            helper.assertValueEqual(ResourceTestContent.store(container).amount, ResourceTestContent.CAPACITY,
                    "brim full");
            helper.assertValueEqual(network.contents().amount(TEST_KEY), 15_000L, "the rest stored");
            helper.assertFalse(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER, id),
                    "a full container takes nothing");
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.DEPOSIT_ONE, -1), "empty");
            helper.assertValueEqual(ResourceTestContent.store(container).amount, 0, "emptied");
            helper.assertValueEqual(network.contents().amount(TEST_KEY), 25_000L, "all back");
        });
    }

    /**
     * A container that takes half of what it promised: the network gives exactly that half (payTaken), nothing is made.
     */
    private static void lyingFill(GameTestHelper helper) {
        withMenu(helper, "kind_lying_fill", 25_000, (network, menu, player, id) -> {
            ItemStack container = new ItemStack(ResourceTestContent.CONTAINER.get());
            ResourceTestContent.store(container).lies = true;
            menu.setCarried(container);
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER, id), "fill");
            int held = ResourceTestContent.store(container).amount;
            helper.assertValueEqual(held, ResourceTestContent.CAPACITY / 2, "half went in");
            helper.assertValueEqual(network.contents().amount(TEST_KEY) + held, 25_000L, "nothing made or lost");
        });
    }

    /** A container that gives half of what it promised: the network keeps exactly that half (keepGiven). */
    private static void lyingEmpty(GameTestHelper helper) {
        withMenu(helper, "kind_lying_empty", 1_000, (network, menu, player, id) -> {
            ItemStack container = new ItemStack(ResourceTestContent.CONTAINER.get());
            ResourceTestContent.Store store = ResourceTestContent.store(container);
            store.key = 7;
            store.amount = 6_000;
            store.lies = true;
            menu.setCarried(container);
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.DEPOSIT_ONE, -1), "empty");
            helper.assertValueEqual(store.amount, 3_000, "half came out");
            helper.assertValueEqual(network.contents().amount(TEST_KEY), 4_000L, "exactly that half stored");
            helper.assertValueEqual(menu.getCarried().getCount(), 1, "the container still on the cursor");
        });
    }

    /** A stack of two containers is never filled or emptied: the item side would change both. */
    private static void stackRefused(GameTestHelper helper) {
        withMenu(helper, "kind_stack_refused", 25_000, (network, menu, player, id) -> {
            ItemStack containers = new ItemStack(ResourceTestContent.CONTAINER.get(), 2);
            ResourceTestContent.Store store = ResourceTestContent.store(containers);
            menu.setCarried(containers);
            helper.assertFalse(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER, id), "fill");
            helper.assertValueEqual(store.executes, 0, "the container untouched");
            helper.assertValueEqual(network.contents().amount(TEST_KEY), 25_000L, "nothing taken");
            store.key = 7;
            store.amount = 500;
            TerminalGameTests.click(menu, player, TerminalAction.Kind.DEPOSIT_ONE, -1);
            helper.assertValueEqual(store.executes, 0, "not emptied");
            helper.assertValueEqual(network.contents().amount(TEST_KEY), 25_000L, "nothing stored from it");
        });
    }

    /**
     * A stack of two transactional containers is refused too, though it could roll back: its item side would change
     * both containers as one, filling two for the price of one or emptying one as two.
     */
    private static void stackTransactionalRefused(GameTestHelper helper) {
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.TRANSACTIONAL, 7);
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        ServerPlayer player = TerminalGameTests.player(helper, "kind_stack_tx_refused");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            helper.assertValueEqual(NetworkGameTests.insert(network, key, 25_000), 25_000L, "stored");
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
            });
            player.containerMenu = menu;
            ItemStack containers = new ItemStack(ResourceTestContent.TX_CONTAINER.get(), 2);
            ResourceTestContent.TxStore store = ResourceTestContent.txStore(containers);
            menu.setCarried(containers);
            helper.assertFalse(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER,
                    network.contents().keyId(key)), "fill");
            helper.assertValueEqual(store.executes, 0, "the containers untouched");
            helper.assertValueEqual(network.contents().amount(key), 25_000L, "nothing taken");
            store.key = 7;
            store.amount = 500;
            TerminalGameTests.click(menu, player, TerminalAction.Kind.DEPOSIT_ONE, -1);
            helper.assertValueEqual(store.executes, 0, "not emptied");
            helper.assertValueEqual(store.amount, 500, "the containers keep theirs");
            helper.assertValueEqual(network.contents().amount(key), 25_000L, "nothing stored from them");
        }).thenSucceed();
    }

    /** A tank holding oxygen does not fill from hydrogen; both stay as they were. */
    private static void otherChemical(GameTestHelper helper) {
        TerminalBlockEntity terminal = TerminalGameTests.network(helper);
        ServerPlayer player = TerminalGameTests.player(helper, "kind_other_chemical");
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            NetworkGameTests.insert(network, hydrogen, 10_000);
            NetworkGameTests.insert(network, oxygen, 1_000);
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
            });
            player.containerMenu = menu;
            menu.setCarried(tank(helper, 1));
            helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER,
                    network.contents().keyId(oxygen)), "fill with oxygen");
            helper.assertValueEqual(held(menu.getCarried(), oxygen), 1_000L, "oxygen in the tank");
            helper.assertFalse(TerminalGameTests.click(menu, player, TerminalAction.Kind.FILL_CONTAINER,
                    network.contents().keyId(hydrogen)), "hydrogen into an oxygen tank");
            helper.assertValueEqual(held(menu.getCarried(), oxygen), 1_000L, "the oxygen unchanged");
            helper.assertValueEqual(held(menu.getCarried(), hydrogen), 0L, "no hydrogen in the tank");
            helper.assertValueEqual(network.contents().amount(hydrogen), 10_000L, "the hydrogen stays stored");
        }).thenSucceed();
    }

    private static ItemStack tank(GameTestHelper helper, int count) {
        ItemStack tank = new ItemStack(
                BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank")),
                count);
        helper.assertFalse(tank.isEmpty(), "Mekanism's basic chemical tank");
        return tank;
    }

    private static Set<StoredKey<?>> listed(ClientSyncedList<StoredKey<?>> client,
            SyncedListIndex<StoredKey<?>> index) {
        Set<StoredKey<?>> keys = new HashSet<>();
        IntList view = index.view();
        for (int i = 0; i < view.size(); i++) {
            keys.add(Objects.requireNonNull(client.entry(view.getInt(i))));
        }
        return keys;
    }

    /** How much of {@code key} the container item {@code stack} holds, through the kind's bridge. */
    private static long held(ItemStack stack, StoredKey<?> key) {
        return heldOf(stack, key.type(), key.key());
    }

    private static <K> long heldOf(ItemStack stack, ResourceType<K> kind, Object key) {
        ResourceStorage<K> storage = Platform.get().transfer().kind(kind).flatMap(lookup -> lookup.item(stack))
                .orElse(null);
        long amount = 0;
        if (storage != null) {
            for (int i = 0; i < storage.size(); i++) {
                if (key.equals(storage.resourceAt(i))) {
                    amount += storage.amountAt(i);
                }
            }
        }
        return amount;
    }
}
