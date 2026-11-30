package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.platform.KindStorage;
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
public final class KindTerminalGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final KindKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final KindKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_terminal_lists_and_searches", KindTerminalGameTests::listsAndSearches);
            test("mekanism_terminal_fills_and_empties_tank", KindTerminalGameTests::fillsAndEmpties);
        }
    }

    private KindTerminalGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (NAMES.isEmpty()) {
            return;
        }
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
        KindKey<?> hydrogen = PortKindGameTests.chemical(helper, "mekanism:hydrogen");
        KindKey<?> oxygen = PortKindGameTests.chemical(helper, "mekanism:oxygen");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            NetworkGameTests.insert(network, COBBLE, 5);
            NetworkGameTests.insert(network, WATER, 1_000);
            NetworkGameTests.insert(network, hydrogen, 100_000);
            NetworkGameTests.insert(network, oxygen, 2_000);
            NetworkGameTests.insert(network, new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE), 50);
            List<SyncedListUpdate<KindKey<?>>> sent = new ArrayList<>();
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, sent::add);
            player.containerMenu = menu;
            TerminalGameTests.click(menu, player, TerminalAction.Kind.REFRESH, -1);
            menu.broadcastChanges();
            ClientSyncedList<KindKey<?>> client = TerminalGameTests.replay(helper, sent);
            int hydrogenId = network.contents().keyId(hydrogen);
            helper.assertValueEqual(client.entry(hydrogenId), hydrogen, "hydrogen on the client");
            helper.assertValueEqual(client.count(hydrogenId), 100_000L, "hydrogen's amount");

            SyncedListIndex<KindKey<?>> index = new SyncedListIndex<>(client, KeyDescriber.INSTANCE);
            index.setFilter(TerminalView.ALL.filter());
            helper.assertValueEqual(listed(client, index), Set.of(COBBLE, WATER, hydrogen, oxygen), "everything");
            index.setFilter(TerminalView.ITEMS.filter());
            helper.assertValueEqual(listed(client, index), Set.<KindKey<?>>of(COBBLE), "the items view");
            index.setFilter(TerminalView.FLUIDS.filter());
            helper.assertValueEqual(listed(client, index), Set.of(WATER, hydrogen, oxygen), "the fluids view");
            index.setFilter(TerminalView.ALL.filter());
            index.setSearch("@mekanism");
            helper.assertValueEqual(listed(client, index), Set.of(hydrogen, oxygen), "@mekanism");
            index.setSearch("#mekanism:gaseous");
            helper.assertValueEqual(listed(client, index), Set.of(hydrogen, oxygen), "#mekanism:gaseous");
            index.setSearch("hydrogen");
            helper.assertValueEqual(listed(client, index), Set.<KindKey<?>>of(hydrogen), "by name");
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
        KindKey<?> hydrogen = PortKindGameTests.chemical(helper, "mekanism:hydrogen");
        helper.startSequence().thenWaitUntil(() -> TerminalGameTests.net(terminal)).thenExecute(() -> {
            NetworkState network = TerminalGameTests.net(terminal);
            NetworkGameTests.insert(network, hydrogen, 100_000);
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
            });
            player.containerMenu = menu;
            ItemStack tank = new ItemStack(BuiltInRegistries.ITEM
                    .get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank")));
            helper.assertFalse(tank.isEmpty(), "Mekanism's basic chemical tank");
            menu.setCarried(tank);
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

    private static Set<KindKey<?>> listed(ClientSyncedList<KindKey<?>> client, SyncedListIndex<KindKey<?>> index) {
        Set<KindKey<?>> keys = new HashSet<>();
        IntList view = index.view();
        for (int i = 0; i < view.size(); i++) {
            keys.add(Objects.requireNonNull(client.entry(view.getInt(i))));
        }
        return keys;
    }

    /** How much of {@code key} the container item {@code stack} holds, through the kind's bridge. */
    private static long held(ItemStack stack, KindKey<?> key) {
        return heldOf(stack, key.kind(), key.key());
    }

    private static <K> long heldOf(ItemStack stack, ResourceKind<K> kind, Object key) {
        KindStorage<K> storage = Platform.get().transfer().kind(kind).flatMap(lookup -> lookup.item(stack))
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
