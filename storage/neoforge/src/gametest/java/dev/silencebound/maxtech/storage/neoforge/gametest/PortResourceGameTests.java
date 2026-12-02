package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Ports and storage buses with resource types other than items and fluids, through the kinds' bridges (Lib's
 * {@code ResourceBridges}). The {@code port_kind_*} tests run in every suite on {@link ResourceTestContent}'s store:
 * imports and logic's moves count exactly what the store really moved, also when it lies about its simulations or only
 * executes, and a storage bus works with a store that simulates but refuses one that only executes, since it moves
 * inside its network's transaction and cannot put the store last. The {@code mekanism_port_*} tests run only with
 * Mekanism ({@code -PwithMekanism=true}): hydrogen moves exactly between the network and a basic chemical tank through
 * an import port, logic's export and a storage bus, and into a chemical infuser. No test names a Mekanism class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PortResourceGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final int KEY = 7;
    private static final int OTHER = 8;
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        ResourceTestContent.init();
        test("port_kind_import_simulating", helper -> importStore(helper, ResourceTestContent.SIMULATING, false));
        test("port_kind_import_lying", helper -> importStore(helper, ResourceTestContent.SIMULATING, true));
        test("port_kind_import_execute_only", helper -> importStore(helper, ResourceTestContent.EXECUTE_ONLY, false));
        test("port_kind_logic_export_lying", helper -> logicExport(helper, ResourceTestContent.SIMULATING, true));
        test("port_kind_logic_export_execute_only",
                helper -> logicExport(helper, ResourceTestContent.EXECUTE_ONLY, false));
        test("port_kind_export_mode_moves_none", PortResourceGameTests::exportModeMovesNone);
        test("port_kind_filtered_import_refuses", PortResourceGameTests::filteredImportRefuses);
        test("port_kind_bus_simulating", PortResourceGameTests::busSimulating);
        test("port_kind_bus_refuses_execute_only", PortResourceGameTests::busRefusesExecuteOnly);
        test("port_kind_bus_lying", PortResourceGameTests::busLying);
        test("port_kind_bus_one_way_store", PortResourceGameTests::busOneWayStore);
        test("port_kind_bus_undo_throws", PortResourceGameTests::busUndoThrows);
        test("port_kind_bus_stranded_saved", PortResourceGameTests::busStrandedSaved);
        test("port_kind_bus_rechecks_undo_side", PortResourceGameTests::busRechecksUndoSide);
        test("port_kind_bus_rollback_marks_port", PortResourceGameTests::busRollbackMarksPort);
        test("port_kind_bus_rereads_faces", PortResourceGameTests::busRereadsFaces);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_port_import_tank", PortResourceGameTests::mekanismImport);
            test("mekanism_port_logic_export_tank", PortResourceGameTests::mekanismExport);
            test("mekanism_port_bus_tank", PortResourceGameTests::mekanismBus);
            test("mekanism_port_bus_empty_tank", PortResourceGameTests::mekanismBusEmpty);
            test("mekanism_port_bus_full_tank", PortResourceGameTests::mekanismBusFull);
            test("mekanism_port_logic_export_machine", PortResourceGameTests::mekanismMachine);
        }
    }

    private PortResourceGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("port_kind"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    // --- Test kinds -------------------------------------------------------------------------------------------------

    /**
     * An import port takes all 3,000 of the store's key into the network, exactly: what left the store is what the
     * network holds at every look, also when the store moves half of what it promised.
     */
    private static void importStore(GameTestHelper helper, ResourceType<Integer> kind, boolean lies) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, kind, 3_000, lies);
        port(helper, PortMode.IMPORT);
        StoredKey<Integer> key = new StoredKey<>(kind, KEY);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(store.amount + drive.provider.amount(key), 3_000L,
                    "nothing made or lost (store " + store.amount + ", network " + drive.provider.amount(key) + ")");
            helper.assertValueEqual(store.amount, 0, "the store is empty");
        }).thenExecute(() -> helper.assertValueEqual(drive.provider.amount(key), 3_000L, "all in the network"))
                .thenSucceed();
    }

    /**
     * Logic's export through a port moves 800 of the network's 4,000 into the store (within the port's rate), exactly
     * what the store took; a lying store took less than it promised, and the network keeps the rest.
     */
    private static void logicExport(GameTestHelper helper, ResourceType<Integer> kind, boolean lies) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, kind, 0, lies);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        StoredKey<Integer> key = new StoredKey<>(kind, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), key, 4_000),
                        4_000L, "stored"))
                .thenExecute(() -> {
                    long moved = port.worker().logicMove(key, 800, true, helper.getLevel().getGameTime());
                    helper.assertTrue(moved > 0, "something moved");
                    helper.assertValueEqual((long) store.amount, moved, "the store holds what moved");
                    helper.assertValueEqual(drive.provider.amount(key), 4_000L - moved, "the network kept the rest");
                    if (!lies) {
                        helper.assertValueEqual(moved, 800L, "all of it");
                    }
                }).thenSucceed();
    }

    /**
     * An export port without a filter entry of the kind moves none of it either way: the store keeps its 500 and the
     * network its 1,000.
     */
    private static void exportModeMovesNone(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 500, false);
        port(helper, PortMode.EXPORT);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), key, 1_000),
                        1_000L, "stored"))
                .thenIdle(40).thenExecute(() -> {
                    helper.assertValueEqual(store.executes, 0, "the store was not touched");
                    helper.assertValueEqual(store.amount, 500, "the store kept its own");
                    helper.assertValueEqual(drive.provider.amount(key), 1_000L, "the network kept it");
                }).thenSucceed();
    }

    /** An import port whose filter names an item takes none of another kind. */
    private static void filteredImportRefuses(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 1_000, false);
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.filter().setItem(0, new ItemStack(Items.DIRT));
        port.filter().setChanged();
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(store.amount, 1_000, "the store kept it");
            helper.assertValueEqual(drive.provider.amount(key), 0L, "nothing in the network");
        }).thenSucceed();
    }

    /**
     * A storage bus on a store that simulates: the network sees its 5,000, takes 1,234 and stores 567 exactly, a key
     * the store cannot hold goes to the drive, and a take rolled back puts exactly that back.
     */
    private static void busSimulating(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> other = new StoredKey<>(ResourceTestContent.SIMULATING, OTHER);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(extract(network, key, 1_234, true), 1_234L, "taken");
                    helper.assertValueEqual(store.amount, 3_766, "left in the store");
                    helper.assertValueEqual(network.contents().amount(key), 3_766L, "indexed after the take");
                    helper.assertValueEqual(NetworkGameTests.insert(network, key, 567), 567L, "stored");
                    helper.assertValueEqual(store.amount, 4_333, "in the store");
                    helper.assertValueEqual(NetworkGameTests.insert(network, other, 100), 100L, "other stored");
                    helper.assertValueEqual(drive.provider.amount(other), 100L, "the other key in the drive");
                    helper.assertValueEqual(extract(network, key, 1_000, false), 1_000L, "taken, rolled back");
                    helper.assertValueEqual(store.amount, 4_333, "back in the store");
                    helper.assertValueEqual(network.contents().amount(key), 4_333L, "indexed after the rollback");
                    helper.assertValueEqual(extract(network, key, 100, true), 100L, "taken after the rollback");
                    helper.assertValueEqual(store.amount, 4_233, "only the committed take left the store");
                }).thenSucceed();
    }

    /**
     * A storage bus on a store whose executes move half of what its simulations promise: a take is credited with the
     * 500 that really left the store, and a rolled-back take whose undo the store takes only half of leaves 250
     * stranded, which the bus settles with its network; nothing is made or lost at any point.
     */
    private static void busLying(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 4_000, true);
        PortBlockEntity bus = ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 4_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(extract(network, key, 1_000, true), 500L, "what really left the store");
                    helper.assertValueEqual(store.amount, 3_500, "left in the store");
                    helper.assertValueEqual(extract(network, key, 1_000, false), 500L, "taken, rolled back");
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 250L, "not taken back");
                    helper.assertValueEqual(store.amount + bus.worker().storage().stranded(key), 3_500L,
                            "nothing made or lost");
                }).thenWaitUntil(() -> {
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 0L, "settled");
                    helper.assertValueEqual(store.amount + drive.provider.amount(key), 3_500L,
                            "the rest in the network");
                }).thenSucceed();
    }

    /**
     * A storage bus on a store nothing can be taken out of, holding some already: no side could undo a store, so the
     * bus refuses it before moving anything and the network stores into the drive instead.
     */
    private static void busOneWayStore(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 100, false);
        store.oneWay = true;
        ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
            helper.assertValueEqual(NetworkGameTests.insert(network, key, 300), 300L, "stored");
            helper.assertValueEqual(store.amount, 100, "the store was refused");
            helper.assertValueEqual(store.executes, 0, "the store was not touched");
            helper.assertValueEqual(drive.provider.amount(key), 300L, "in the drive");
        }).thenSucceed();
    }

    /**
     * What a rolled-back take left stranded survives the port being saved, broken and placed again from its save: the
     * new port settles it with the network, and nothing is made or lost.
     */
    private static void busStrandedSaved(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        PortBlockEntity bus = ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(key, 700, transaction), 700L, "taken");
                        store.throwingInserts = 1;
                    }
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 700L, "stranded");
                    CompoundTag saved = bus.saveWithoutMetadata(helper.getLevel().registryAccess());
                    helper.setBlock(ForeignBus.PORT, Blocks.AIR);
                    PortBlockEntity placed = ForeignBus.bus(helper);
                    placed.loadWithComponents(saved, helper.getLevel().registryAccess());
                    helper.assertValueEqual(placed.worker().storage().stranded(key), 700L, "stranded after loading");
                    placed.loadWithComponents(saved, helper.getLevel().registryAccess());
                    helper.assertValueEqual(placed.worker().storage().stranded(key), 700L, "loaded twice, not doubled");
                }).thenWaitUntil(() -> {
                    PortBlockEntity placed = GameTestHelpers.getBlockEntity(helper, ForeignBus.PORT,
                            PortBlockEntity.class);
                    helper.assertValueEqual(placed.worker().storage().stranded(key), 0L, "settled");
                    helper.assertValueEqual(store.amount + drive.provider.amount(key), 5_000L, "nothing made or lost");
                }).thenSucceed();
    }

    /**
     * The bus remembers the side that takes back what it took; when that changes (the store stops taking anything), the
     * next take checks it again and is refused before anything moves.
     */
    private static void busRechecksUndoSide(GameTestHelper helper) {
        ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(extract(network, key, 1_000, true), 1_000L, "taken, side remembered");
                    store.noInserts = true;
                    int executes = store.executes;
                    helper.assertValueEqual(extract(network, key, 1_000, true), 0L, "refused");
                    helper.assertValueEqual(store.executes, executes, "nothing moved");
                    helper.assertValueEqual(store.amount, 4_000, "the store unchanged");
                }).thenSucceed();
    }

    /**
     * A store whose configured faces the bus knows (every face takes): a take is undone through them. Its configuration
     * then changes to take nothing on any face, so the rolled-back take's undo fails; the bus reads the faces again and
     * refuses the next take before anything moves, rather than trusting the faces it read first.
     */
    private static void busRereadsFaces(GameTestHelper helper) {
        ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        store.facesIn = 0b111111;
        store.facesOut = 0b111111;
        PortBlockEntity bus = ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(key, 1_000, transaction), 1_000L, "taken");
                        store.noInserts = true;
                        store.facesIn = 0;
                    }
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 1_000L, "the undo failed");
                    int executes = store.executes;
                    helper.assertValueEqual(extract(network, key, 500, true), 0L, "refused by the new faces");
                    helper.assertValueEqual(store.executes, executes, "nothing moved");
                    helper.assertValueEqual(store.amount, 4_000, "the store unchanged");
                }).thenSucceed();
    }

    /**
     * A rolled-back take that leaves something stranded marks the port for saving at once, not at its next run: its
     * chunk is unsaved right after the rollback.
     */
    private static void busRollbackMarksPort(GameTestHelper helper) {
        ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        PortBlockEntity bus = ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    LevelChunk chunk = helper.getLevel().getChunkAt(helper.absolutePos(ForeignBus.PORT));
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(key, 300, transaction), 300L, "taken");
                        store.throwingInserts = 1;
                        chunk.setUnsaved(false);
                    }
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 300L, "stranded");
                    helper.assertTrue(chunk.isUnsaved(), "the port is marked for saving");
                }).thenSucceed();
    }

    /**
     * Two takes rolled back together, the undo of the newer one throwing: the older one still goes back, and the newer
     * one's 500 stay stranded until the bus settles them; nothing is made or lost at any point.
     */
    private static void busUndoThrows(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.SIMULATING, 5_000, false);
        PortBlockEntity bus = ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(key), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(key, 1_000, transaction), 1_000L, "first take");
                        helper.assertValueEqual(network.extract(key, 500, transaction), 500L, "second take");
                        store.throwingInserts = 1;
                    }
                    helper.assertValueEqual(store.amount, 4_500, "the first take went back");
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 500L, "the second is stranded");
                }).thenWaitUntil(() -> {
                    helper.assertValueEqual(bus.worker().storage().stranded(key), 0L, "settled");
                    helper.assertValueEqual(store.amount + drive.provider.amount(key), 5_000L, "nothing made or lost");
                }).thenSucceed();
    }

    /**
     * A storage bus on a store that only executes moves nothing and shows nothing: it moves inside the network's
     * transaction, so it could not put the store last, and the store cannot say first what it would do.
     */
    private static void busRefusesExecuteOnly(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, ResourceTestContent.EXECUTE_ONLY, 5_000, false);
        ForeignBus.bus(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.EXECUTE_ONLY, KEY);
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
            helper.assertValueEqual(network.contents().amount(key), 0L, "not indexed");
            helper.assertValueEqual(extract(network, key, 1_000, true), 0L, "nothing taken");
            helper.assertValueEqual(NetworkGameTests.insert(network, key, 300), 300L, "stored");
            helper.assertValueEqual(drive.provider.amount(key), 300L, "in the drive, not the store");
            helper.assertValueEqual(store.amount, 5_000, "the store unchanged");
            helper.assertValueEqual(store.executes, 0, "the store was not touched");
        }).thenSucceed();
    }

    /** The store at the target, offered as {@code kind}'s handler, holding {@code amount} of {@link #KEY}. */
    private static ResourceTestContent.Store store(GameTestHelper helper, ResourceType<Integer> kind, int amount,
            boolean lies) {
        helper.setBlock(ForeignBus.TARGET, ResourceTestContent.STORE.get());
        ResourceTestContent.Store store = GameTestHelpers.getBlockEntity(helper, ForeignBus.TARGET,
                ResourceTestContent.StoreEntity.class).store;
        store.executeOnly = kind == ResourceTestContent.EXECUTE_ONLY;
        store.key = KEY;
        store.amount = amount;
        store.lies = lies;
        return store;
    }

    private static PortBlockEntity port(GameTestHelper helper, PortMode mode) {
        helper.setBlock(ForeignBus.PORT, PortContent.PORT.get().defaultBlockState()
                .setValue(PortBlock.FACING, Direction.EAST).setValue(PortBlock.MODE, mode));
        return GameTestHelpers.getBlockEntity(helper, ForeignBus.PORT, PortBlockEntity.class);
    }

    private static long extract(NetworkState network, StoredKey<?> key, long amount, boolean commit) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.extract(key, amount, transaction);
            if (commit) {
                transaction.commit();
            }
            return moved;
        }
    }

    // --- Mekanism ---------------------------------------------------------------------------------------------------

    /**
     * An import port on a basic chemical tank's front (its only output face) takes all of its 4,000 mB of hydrogen; the
     * tank and the network hold 4,000 together at every look.
     */
    private static void mekanismImport(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        tank(helper, Direction.WEST);
        helper.assertValueEqual(fill(helper, hydrogen, Direction.NORTH, 4_000), 4_000L, "the tank filled");
        port(helper, PortMode.IMPORT);
        helper.startSequence().thenWaitUntil(() -> {
            long inTank = held(helper, hydrogen, Direction.WEST);
            helper.assertValueEqual(inTank + drive.provider.amount(hydrogen), 4_000L, "nothing made or lost");
            helper.assertValueEqual(inTank, 0L, "the tank is empty");
        }).thenSucceed();
    }

    /** Logic's export through a port fills a tank's input face with exactly 800 mB of the network's hydrogen. */
    private static void mekanismExport(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        tank(helper, Direction.NORTH);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), hydrogen, 4_000),
                        4_000L, "stored"))
                .thenExecute(() -> {
                    long moved = port.worker().logicMove(hydrogen, 800, true, helper.getLevel().getGameTime());
                    helper.assertValueEqual(moved, 800L, "moved");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 800L, "in the tank");
                    helper.assertValueEqual(drive.provider.amount(hydrogen), 3_200L, "left in the network");
                }).thenSucceed();
    }

    /**
     * A storage bus on a tank's front (its only output face): the network sees its hydrogen and takes 1,234 mB exactly,
     * a take rolled back puts it back into the tank, and 567 mB stored go to the drive, since the front takes nothing
     * in.
     */
    private static void mekanismBus(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        tank(helper, Direction.WEST);
        helper.assertValueEqual(fill(helper, hydrogen, Direction.NORTH, 5_000), 5_000L, "the tank filled");
        ForeignBus.bus(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(hydrogen), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(extract(network, hydrogen, 1_234, true), 1_234L, "taken");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 3_766L, "left in the tank");
                    helper.assertValueEqual(network.contents().amount(hydrogen), 3_766L, "indexed after the take");
                    helper.assertValueEqual(extract(network, hydrogen, 1_000, false), 1_000L, "taken, rolled back");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 3_766L, "back in the tank");
                    helper.assertValueEqual(extract(network, hydrogen, 100, true), 100L, "taken after the rollback");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 3_666L, "only that left the tank");
                    helper.assertValueEqual(NetworkGameTests.insert(network, hydrogen, 567), 567L, "stored");
                    helper.assertValueEqual(drive.provider.amount(hydrogen), 567L, "in the drive");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 3_666L, "the tank unchanged");
                }).thenSucceed();
    }

    /**
     * A storage bus on a side (an input) of an empty tank: the tank's side configuration says its front gives, so the
     * bus stores 1,000 mB though the tank holds none to show a side that gives; a store rolled back comes out through
     * the front again, exactly.
     */
    private static void mekanismBusEmpty(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        tank(helper, Direction.NORTH);
        ForeignBus.bus(helper);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
            try (Transaction transaction = Transaction.openRoot()) {
                helper.assertValueEqual(network.insert(hydrogen, 500, transaction), 500L, "stored, rolled back");
                helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 500L, "in the tank meanwhile");
            }
            helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 0L, "out again");
            helper.assertValueEqual(NetworkGameTests.insert(network, hydrogen, 1_000), 1_000L, "stored");
            helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), 1_000L, "in the tank");
            helper.assertValueEqual(drive.provider.amount(hydrogen), 0L, "none in the drive");
        }).thenSucceed();
    }

    /**
     * A storage bus on the front of a full tank: its side configuration says its other sides take, so the bus takes
     * 1,000 mB though the full tank shows no side with room; a take rolled back goes back in through a side, exactly.
     */
    private static void mekanismBusFull(GameTestHelper helper) {
        ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        tank(helper, Direction.WEST);
        long full = fill(helper, hydrogen, Direction.NORTH, 1L << 40);
        helper.assertTrue(full > 1_000, "the tank filled");
        helper.assertValueEqual(simulateInsert(helper, hydrogen, Direction.NORTH, 1), 0L, "no room on any side");
        ForeignBus.bus(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(hydrogen), full,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(extract(network, hydrogen, 1_000, false), 1_000L, "taken, rolled back");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), full, "full again");
                    helper.assertValueEqual(extract(network, hydrogen, 1_000, true), 1_000L, "taken");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), full - 1_000, "left in the tank");
                }).thenSucceed();
    }

    /**
     * Logic's export through a port into a chemical infuser's side: exactly what the machine takes of the network's
     * hydrogen (an input of its recipes) moves, and the network keeps the rest.
     */
    private static void mekanismMachine(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        Block infuser = block("mekanism:chemical_infuser");
        place(helper, infuser, Direction.NORTH);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), hydrogen, 4_000),
                        4_000L, "stored"))
                .thenExecute(() -> {
                    long room = simulateInsert(helper, hydrogen, Direction.WEST, 800);
                    if (room <= 0) {
                        throw new GameTestAssertException("the infuser's west face takes no hydrogen");
                    }
                    long moved = port.worker().logicMove(hydrogen, 800, true, helper.getLevel().getGameTime());
                    helper.assertValueEqual(moved, Math.min(room, 800L), "moved what the machine takes");
                    helper.assertValueEqual(drive.provider.amount(hydrogen), 4_000L - moved, "left in the network");
                    helper.assertValueEqual(held(helper, hydrogen, Direction.WEST), moved, "in the machine");
                }).thenSucceed();
    }

    private static Block block(String id) {
        ResourceLocation location = ResourceLocation.parse(id);
        if (!BuiltInRegistries.BLOCK.containsKey(location)) {
            throw new GameTestAssertException("no block " + id);
        }
        return BuiltInRegistries.BLOCK.get(location);
    }

    /** A basic chemical tank at the target with its front (Mekanism's only output face by default) to {@code front}. */
    static void tank(GameTestHelper helper, Direction front) {
        place(helper, block("mekanism:basic_chemical_tank"), front);
    }

    /**
     * Places {@code block} facing {@code front} as a player would: a Mekanism block's side configuration comes from its
     * item's data components, so one set by {@code setBlock} alone offers no handler.
     */
    private static void place(GameTestHelper helper, Block block, Direction front) {
        BlockState state = block.defaultBlockState();
        Property<?> facing = state.getBlock().getStateDefinition().getProperty("facing");
        if (facing instanceof DirectionProperty direction && direction.getPossibleValues().contains(front)) {
            state = state.setValue(direction, front);
        }
        helper.setBlock(ForeignBus.TARGET, state);
        Objects.requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(ForeignBus.TARGET)),
                "no block entity").applyComponentsFromItemStack(new ItemStack(block));
    }

    static StoredKey<?> chemical(GameTestHelper helper, String id) {
        CompoundTag tag = new CompoundTag();
        tag.putString(StoredKey.TYPE_FIELD, ChemicalCellContent.KIND.toString());
        tag.putString("id", id);
        StoredKey<?> key = StoredKey.CODEC.parse(CellGameTests.ops(helper), tag).getOrThrow();
        helper.assertFalse(key.isUnknown(), id + " loads as a chemical");
        return key;
    }

    /** The target's handler of {@code key}'s kind on {@code side}; fails when there is none. */
    @SuppressWarnings("unchecked") // the key is of the kind the handler is looked up for
    private static <K> TypeHandler<K> handler(GameTestHelper helper, StoredKey<?> key, Direction side) {
        ResourceType<K> kind = (ResourceType<K>) key.type();
        return ResourceBridges.get(kind).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(ForeignBus.TARGET), side, () -> true, () -> {
                }).handler().orElseThrow(() -> new GameTestAssertException("no " + kind.id() + " handler on " + side));
    }

    @SuppressWarnings("unchecked") // as above
    private static <K> long fill(GameTestHelper helper, StoredKey<?> key, Direction side, long amount) {
        TypeHandler<K> handler = handler(helper, key, side);
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = handler.insert((K) key.key(), amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    @SuppressWarnings("unchecked") // as above
    private static <K> long simulateInsert(GameTestHelper helper, StoredKey<?> key, Direction side, long amount) {
        TypeHandler<K> handler = handler(helper, key, side);
        try (Transaction transaction = Transaction.openRoot()) {
            return handler.simulateInsert((K) key.key(), amount, transaction);
        }
    }

    /** What the target holds of {@code key}, read through its handler on {@code side}. */
    static <K> long held(GameTestHelper helper, StoredKey<?> key, Direction side) {
        TypeHandler<K> handler = handler(helper, key, side);
        long total = 0;
        for (int i = 0; i < handler.size(); i++) {
            if (handler.resourceAt(i).filter(key.key()::equals).isPresent()) {
                total += handler.amountAt(i);
            }
        }
        return total;
    }
}
