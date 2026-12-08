package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandlerUtil;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.iface.InterfaceMenu;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMenu;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The redstone mode of ports and interfaces (B09 item 9; the IO port's are in {@link IoPortGameTests}): with signal,
 * without signal and pulse on import and export ports, a storage bus that withdraws its view while inactive and shows
 * it again without dupes, an interface that neither stocks nor takes inserts while inactive, and the mode in the menu,
 * the item, a save and the settings card. The signal comes from a redstone block above the device. Layout as in
 * {@link PortGameTests}: the controller at x 1 with a test drive behind it (z 2), a tier-1 cable at x 2, the device at
 * x 3 facing east into the chest at x 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class RedstoneModeGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final BlockPos CONTROLLER = new BlockPos(1, 1, 1);
    private static final BlockPos DRIVE = new BlockPos(1, 1, 2);
    private static final BlockPos DEVICE = new BlockPos(3, 1, 1);
    private static final BlockPos INVENTORY = new BlockPos(4, 1, 1);
    private static final BlockPos LEVER = DEVICE.above();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));
    private static final long POWER = 100_000;

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> TESTS = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("redstone_port_import_with_signal", RedstoneModeGameTests::importWithSignal);
        register("redstone_port_export_without_signal", RedstoneModeGameTests::exportWithoutSignal);
        register("redstone_port_pulse", RedstoneModeGameTests::pulse);
        register("redstone_storage_bus_withdraws", RedstoneModeGameTests::storageBusWithdraws);
        register("redstone_interface_with_signal", RedstoneModeGameTests::interfaceWithSignal);
        register("redstone_settings_kept", RedstoneModeGameTests::settingsKept);
        register("redstone_port_pulse_drop", RedstoneModeGameTests::pulseDrop);
        register("redstone_port_pulse_queue", RedstoneModeGameTests::pulseQueue);
        register("redstone_port_pulse_queue_saved", RedstoneModeGameTests::pulseQueueSaved);
        register("redstone_old_saves_load", RedstoneModeGameTests::oldSavesLoad);
    }

    private RedstoneModeGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        TESTS.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("redstone_mode"),
                StorageTestEnvironment.plain());
        for (String name : TESTS) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /**
     * An import port "with signal" moves nothing and is off without a signal, imports with one, and stops again when
     * the signal goes.
     */
    private static void importWithSignal(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        long[] stopped = new long[1];
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(drive.provider.amount(COBBLE), 0L, "imported without a signal");
            helper.assertTrue(port.deviceLink().redstoneOff(), "the link is not off");
            helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertTrue(drive.provider.amount(COBBLE) > 0, "nothing imported with a signal"))
                .thenExecute(() -> helper.setBlock(LEVER, Blocks.AIR)).thenIdle(2)
                .thenExecute(() -> stopped[0] = drive.provider.amount(COBBLE)).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(drive.provider.amount(COBBLE), stopped[0], "imported after the signal");
                    helper.assertTrue(stopped[0] < 64, "the whole chest moved before the signal went");
                    helper.assertValueEqual(count(chest) + drive.provider.amount(COBBLE), 64L, "items");
                }).thenSucceed();
    }

    /**
     * An export port set to "without signal" while it has one stays off (the signal came while it ignored redstone);
     * once the signal goes it exports.
     */
    private static void exportWithoutSignal(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        drive.provider.setDirect(COBBLE, 50);
        ChestBlockEntity chest = chest(helper);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            // The signal arrives while the started port ignores redstone, which skips reading it: the mode change
            // reads it.
            helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
            port.redstone().setMode(RedstoneMode.WITHOUT_SIGNAL);
            port.filter().setItem(0, new ItemStack(Items.COBBLESTONE));
        }).thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(count(chest), 0L, "exported with a signal");
            helper.setBlock(LEVER, Blocks.AIR);
        }).thenWaitUntil(() -> helper.assertValueEqual(count(chest), 50L, "exported without a signal")).thenSucceed();
    }

    /**
     * Pulse: nothing moves without an edge; each rising edge moves exactly one step of the port's rate (16 at tier 1,
     * below one batch), with a full second between edges so the rate's credit is back; a held signal moves no more.
     */
    private static void pulse(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.PULSE);
        long step = 16;
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(drive.provider.amount(COBBLE), 0L, "imported without a pulse");
            helper.assertTrue(!port.deviceLink().redstoneOff(), "a pulse port is off");
            helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertValueEqual(drive.provider.amount(COBBLE), step, "after one edge"))
                .thenIdle(30).thenExecute(() -> {
                    // The signal is still on: no new edge, no new operation.
                    helper.assertValueEqual(drive.provider.amount(COBBLE), step, "one edge moved more than a step");
                    helper.setBlock(LEVER, Blocks.AIR);
                }).thenIdle(2).thenExecute(() -> helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(
                        () -> helper.assertValueEqual(drive.provider.amount(COBBLE), 2 * step, "after two edges"))
                .thenIdle(30).thenExecute(() -> {
                    helper.assertValueEqual(drive.provider.amount(COBBLE), 2 * step, "two edges moved more");
                    helper.assertValueEqual(count(chest) + drive.provider.amount(COBBLE), 64L, "items");
                }).thenSucceed();
    }

    /**
     * A storage bus set to "with signal" without one withdraws the chest from the network: its contents leave the
     * index, a take gets nothing and a store goes to the drive. With the signal its contents show again exactly once,
     * and a take comes out of the chest. Pulse counts as ignore in storage mode.
     */
    private static void storageBusWithdraws(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.STORAGE);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 64L, "indexed"))
                .thenExecute(() -> port.redstone().setMode(RedstoneMode.WITH_SIGNAL))
                .thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 0L, "withdrawn"))
                .thenExecute(() -> {
                    NetworkState network = state(helper);
                    helper.assertValueEqual(extract(network, COBBLE, 10), 0L, "taken while withdrawn");
                    helper.assertValueEqual(NetworkGameTests.insert(network, DIRT, 5), 5L, "stored while withdrawn");
                    helper.assertValueEqual(drive.provider.amount(DIRT), 5L, "dirt in the drive");
                    helper.assertValueEqual(count(chest), 64L, "the chest while withdrawn");
                    helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
                })
                .thenWaitUntil(
                        () -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 64L, "shown again"))
                .thenIdle(20).thenExecute(() -> {
                    NetworkState network = state(helper);
                    helper.assertValueEqual(network.contents().amount(COBBLE), 64L, "shown once");
                    helper.assertValueEqual(extract(network, COBBLE, 10), 10L, "taken again");
                    helper.assertValueEqual(count(chest), 54L, "the chest after the take");
                    helper.assertValueEqual(network.contents().amount(COBBLE), 54L, "indexed after the take");
                    helper.setBlock(LEVER, Blocks.AIR);
                    port.redstone().setMode(RedstoneMode.PULSE);
                    helper.assertTrue(!port.deviceLink().redstoneOff(), "pulse in storage mode is off");
                }).thenIdle(20).thenExecute(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 54L,
                        "shown in pulse mode"))
                .thenSucceed();
    }

    /**
     * An interface "with signal" neither stocks nor takes an insert without one; with the signal it stocks its target.
     */
    private static void interfaceWithSignal(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        drive.provider.setDirect(COBBLE, 100);
        helper.setBlock(DEVICE, InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, DEVICE, InterfaceBlockEntity.class);
        iface.worker().redstone().setMode(RedstoneMode.WITH_SIGNAL);
        iface.worker().config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(iface.worker().itemStock().getAmountAsLong(0), 0L, "stocked without a signal");
            ResourceHandler<ItemResource> items = helper.getLevel().getCapability(Capabilities.Item.BLOCK,
                    helper.absolutePos(DEVICE), Direction.UP);
            if (items == null) {
                throw new GameTestAssertException("no item handler");
            }
            try (Transaction transaction = Transaction.openRoot()) {
                helper.assertValueEqual(
                        ResourceHandlerUtil.insertStacking(items, ItemResource.of(Items.DIRT), 4, transaction), 0,
                        "inserted without a signal");
            }
            helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertValueEqual(iface.worker().itemStock().getAmountAsLong(0), 16L,
                "stocked with a signal"))
                .thenExecute(
                        () -> helper.assertValueEqual(drive.provider.amount(COBBLE), 84L, "cobblestone in the drive"))
                .thenSucceed();
    }

    /**
     * The menu steps the mode forward and back (pulse only on the port); the mode goes into the item and back into a
     * placed port, survives a save and load, and the settings card copies it between ports and between interfaces.
     */
    private static void settingsKept(GameTestHelper helper) {
        network(helper);
        chest(helper);
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(DEVICE.getCenter()));
        PortMenu menu = PortMenu.forPort(1, player.getInventory(), port);
        helper.assertTrue(menu.clickMenuButton(player, PortMenu.CYCLE_REDSTONE), "redstone button");
        helper.assertValueEqual(port.redstone().mode(), RedstoneMode.WITH_SIGNAL, "after one click");
        menu.clickMenuButton(player, PortMenu.REDSTONE_BACK);
        menu.clickMenuButton(player, PortMenu.REDSTONE_BACK);
        helper.assertValueEqual(port.redstone().mode(), RedstoneMode.PULSE, "back from ignore");
        helper.assertValueEqual(menu.redstone().mode(), RedstoneMode.PULSE, "synced to the menu");
        menu.clickMenuButton(player, PortMenu.CYCLE_OVERFLOW);
        helper.assertValueEqual(port.redstone().overflow(), PulseOverflow.QUEUE, "overflow after one click");
        helper.assertValueEqual(menu.redstone().overflow(), PulseOverflow.QUEUE, "overflow synced to the menu");
        // The item.
        DataComponentMap components = port.collectComponents();
        helper.assertValueEqual(components.getOrDefault(ModDataComponents.REDSTONE_MODE.get(), RedstoneMode.IGNORE),
                RedstoneMode.PULSE, "mode in the item");
        helper.assertValueEqual(components.getOrDefault(ModDataComponents.REDSTONE_OVERFLOW.get(), PulseOverflow.DROP),
                PulseOverflow.QUEUE, "overflow in the item");
        ItemStack item = new ItemStack(PortContent.PORT.item().get());
        item.applyComponents(components);
        BlockPos other = new BlockPos(3, 1, 6);
        BlockPos target = helper.absolutePos(other);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        helper.assertTrue(
                item.useOn(new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, item,
                        new BlockHitResult(target.getCenter(), Direction.UP, target, false))).consumesAction(),
                "placing");
        PortBlockEntity placed = GameTestHelpers.getBlockEntity(helper, other, PortBlockEntity.class);
        helper.assertValueEqual(placed.redstone().mode(), RedstoneMode.PULSE, "placed mode");
        helper.assertValueEqual(placed.redstone().overflow(), PulseOverflow.QUEUE, "placed overflow");
        // A save and load.
        port.redstone().setMode(RedstoneMode.WITHOUT_SIGNAL);
        CompoundTag saved = port.saveWithFullMetadata(helper.getLevel().registryAccess());
        BlockPos abs = helper.absolutePos(DEVICE);
        BlockEntity loaded = BlockEntity.loadStatic(abs, helper.getLevel().getBlockState(abs), saved,
                helper.getLevel().registryAccess());
        helper.assertTrue(
                loaded instanceof PortBlockEntity copy && copy.redstone().mode() == RedstoneMode.WITHOUT_SIGNAL,
                "the mode did not survive a save");
        // The settings card, port to port.
        placed.copyableSettings().paste().accept(() -> port.copyableSettings().copy().get());
        helper.assertValueEqual(placed.redstone().mode(), RedstoneMode.WITHOUT_SIGNAL, "pasted onto the port");
        // Interfaces: no pulse; the card copies the mode.
        BlockPos firstPos = new BlockPos(6, 1, 6);
        BlockPos secondPos = new BlockPos(8, 1, 6);
        helper.setBlock(firstPos, InterfaceContent.INTERFACE.get());
        helper.setBlock(secondPos, InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity first = GameTestHelpers.getBlockEntity(helper, firstPos, InterfaceBlockEntity.class);
        InterfaceBlockEntity second = GameTestHelpers.getBlockEntity(helper, secondPos, InterfaceBlockEntity.class);
        InterfaceMenu ifaceMenu = InterfaceMenu.forDevice(2, player.getInventory(), first);
        helper.assertTrue(ifaceMenu.clickMenuButton(player, InterfaceMenu.REDSTONE_BACK), "interface button");
        helper.assertValueEqual(first.redstone().mode(), RedstoneMode.WITHOUT_SIGNAL, "interface back from ignore");
        first.redstone().setMode(RedstoneMode.PULSE);
        helper.assertValueEqual(first.redstone().mode(), RedstoneMode.IGNORE, "an interface has no pulse");
        first.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        helper.assertValueEqual(
                first.collectComponents().getOrDefault(ModDataComponents.REDSTONE_MODE.get(), RedstoneMode.IGNORE),
                RedstoneMode.WITH_SIGNAL, "interface mode in the item");
        second.copyableSettings().paste().accept(() -> first.copyableSettings().copy().get());
        helper.assertValueEqual(second.redstone().mode(), RedstoneMode.WITH_SIGNAL, "pasted onto the interface");
        helper.succeed();
    }

    /** Gives the block above the device {@code edges} rising edges within one tick, ending without a signal. */
    private static void edges(GameTestHelper helper, int edges) {
        for (int i = 0; i < edges; i++) {
            helper.setBlock(LEVER, Blocks.REDSTONE_BLOCK);
            helper.setBlock(LEVER, Blocks.AIR);
        }
    }

    /** Pulse with Drop (the default): three edges in one tick move one step; the extra two are ignored. */
    private static void pulseDrop(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.PULSE);
        long step = 16;
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(port.redstone().overflow(), PulseOverflow.DROP, "the default overflow");
            edges(helper, 3);
            helper.assertValueEqual(port.redstone().control().pendingPulses(), 1, "edges kept under Drop");
        }).thenWaitUntil(() -> helper.assertValueEqual(drive.provider.amount(COBBLE), step, "after three edges"))
                .thenIdle(80).thenExecute(() -> {
                    helper.assertValueEqual(drive.provider.amount(COBBLE), step, "Drop ran an extra edge");
                    helper.assertValueEqual(count(chest) + drive.provider.amount(COBBLE), 64L, "items");
                }).thenSucceed();
    }

    /**
     * Pulse with Queue: three edges in one tick move three steps, each once the rate's credit holds it; the queue keeps
     * at most 64 edges.
     */
    private static void pulseQueue(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.PULSE);
        helper.assertTrue(port.redstone().setOverflow(PulseOverflow.QUEUE), "set Queue");
        long step = 16;
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            edges(helper, 3);
            helper.assertValueEqual(port.redstone().control().pendingPulses(), 3, "edges kept under Queue");
        }).thenWaitUntil(() -> helper.assertValueEqual(drive.provider.amount(COBBLE), 3 * step, "after three edges"))
                .thenIdle(40).thenExecute(() -> {
                    helper.assertValueEqual(drive.provider.amount(COBBLE), 3 * step, "Queue ran more than three");
                    helper.assertValueEqual(count(chest) + drive.provider.amount(COBBLE), 64L, "items");
                    edges(helper, 70);
                    helper.assertValueEqual(port.redstone().control().pendingPulses(), RedstoneControl.MAX_QUEUED,
                            "the queue's cap");
                }).thenSucceed();
    }

    /**
     * Queued edges are saved: a port holding three waiting edges reloads with them, in Queue and Pulse, and runs them.
     */
    private static void pulseQueueSaved(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ChestBlockEntity chest = chest(helper, new ItemStack(Items.COBBLESTONE, 64));
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.PULSE);
        helper.assertTrue(port.redstone().setOverflow(PulseOverflow.QUEUE), "set Queue");
        BlockPos abs = helper.absolutePos(DEVICE);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            edges(helper, 3);
            helper.assertValueEqual(port.redstone().control().pendingPulses(), 3, "edges kept under Queue");
            CompoundTag saved = port.saveWithFullMetadata(helper.getLevel().registryAccess());
            BlockEntity loaded = BlockEntity.loadStatic(abs, helper.getLevel().getBlockState(abs), saved,
                    helper.getLevel().registryAccess());
            if (!(loaded instanceof PortBlockEntity copy)) {
                throw new GameTestAssertException("the port did not load");
            }
            helper.assertValueEqual(copy.redstone().mode(), RedstoneMode.PULSE, "mode after load");
            helper.assertValueEqual(copy.redstone().overflow(), PulseOverflow.QUEUE, "overflow after load");
            helper.assertValueEqual(copy.redstone().control().pendingPulses(), 3, "queued edges after load");
        }).thenWaitUntil(() -> helper.assertValueEqual(drive.provider.amount(COBBLE), 3 * 16L, "after three edges"))
                .thenExecute(() -> helper.assertValueEqual(count(chest) + drive.provider.amount(COBBLE), 64L, "items"))
                .thenSucceed();
    }

    /**
     * Storage 0.15 and earlier saved the redstone mode as an int id and the reading beside it: each id loads as its
     * mode on a port (pulse with Drop), and pulse loads as ignore on an interface.
     */
    private static void oldSavesLoad(GameTestHelper helper) {
        network(helper);
        chest(helper);
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        BlockPos abs = helper.absolutePos(DEVICE);
        RedstoneMode[] expected = {RedstoneMode.IGNORE, RedstoneMode.WITH_SIGNAL, RedstoneMode.WITHOUT_SIGNAL,
                RedstoneMode.PULSE};
        for (int id = 0; id < expected.length; id++) {
            CompoundTag saved = port.saveWithFullMetadata(helper.getLevel().registryAccess());
            helper.assertTrue(toLegacy(saved, id), "no redstone in the port's save");
            BlockEntity loaded = BlockEntity.loadStatic(abs, helper.getLevel().getBlockState(abs), saved,
                    helper.getLevel().registryAccess());
            if (!(loaded instanceof PortBlockEntity copy)) {
                throw new GameTestAssertException("the port did not load");
            }
            helper.assertValueEqual(copy.redstone().mode(), expected[id], "port mode of old id " + id);
            helper.assertValueEqual(copy.redstone().overflow(), PulseOverflow.DROP, "overflow of old id " + id);
            helper.assertTrue(copy.redstone().powered(), "the old reading of id " + id);
        }
        BlockPos ifacePos = new BlockPos(6, 1, 6);
        helper.setBlock(ifacePos, InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, ifacePos, InterfaceBlockEntity.class);
        iface.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        BlockPos ifaceAbs = helper.absolutePos(ifacePos);
        for (int id = 0; id < expected.length; id++) {
            CompoundTag saved = iface.saveWithFullMetadata(helper.getLevel().registryAccess());
            helper.assertTrue(toLegacy(saved, id), "no redstone in the interface's save");
            BlockEntity loaded = BlockEntity.loadStatic(ifaceAbs, helper.getLevel().getBlockState(ifaceAbs), saved,
                    helper.getLevel().registryAccess());
            if (!(loaded instanceof InterfaceBlockEntity copy)) {
                throw new GameTestAssertException("the interface did not load");
            }
            RedstoneMode mode = expected[id] == RedstoneMode.PULSE ? RedstoneMode.IGNORE : expected[id];
            helper.assertValueEqual(copy.redstone().mode(), mode, "interface mode of old id " + id);
        }
        helper.succeed();
    }

    /**
     * Rewrites the compound in {@code tag} that holds {@code redstone_control} into Storage 0.15's keys: the mode's id
     * {@code id} and a signal. Returns whether it found one.
     */
    private static boolean toLegacy(CompoundTag tag, int id) {
        if (tag.contains("redstone_control")) {
            tag.remove("redstone_control");
            tag.putInt("redstone", id);
            tag.putBoolean("redstone_powered", true);
            return true;
        }
        for (String key : tag.getAllKeys()) {
            if (tag.get(key) instanceof CompoundTag child && toLegacy(child, id)) {
                return true;
            }
        }
        return false;
    }

    // --- Helpers ---------------------------------------------------------------------------------------------------

    private static NetworkState state(GameTestHelper helper) {
        return NetworkGameTests.state(helper, CONTROLLER);
    }

    private static long extract(NetworkState network, StoredKey<?> key, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.extract(key, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /** A powered controller with a test drive behind it and the cable towards the device. */
    private static TestStorage.TestDevice network(GameTestHelper helper) {
        NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, CONTROLLER, POWER);
        TestStorage.TestDevice drive = NetworkGameTests.device(helper, DRIVE);
        NetworkGameTests.cables(helper, 2, 2, CableContent.STORAGE_CABLE_TIER_1.type().get());
        return drive;
    }

    private static PortBlockEntity port(GameTestHelper helper, PortMode mode) {
        helper.setBlock(DEVICE, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST)
                .setValue(PortBlock.MODE, mode));
        return GameTestHelpers.getBlockEntity(helper, DEVICE, PortBlockEntity.class);
    }

    private static ChestBlockEntity chest(GameTestHelper helper, ItemStack... stacks) {
        helper.setBlock(INVENTORY, Blocks.CHEST);
        ChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, INVENTORY, ChestBlockEntity.class);
        for (int i = 0; i < stacks.length; i++) {
            chest.setItem(i, stacks[i]);
        }
        return chest;
    }

    private static long count(ChestBlockEntity chest) {
        long total = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack stack = chest.getItem(i);
            if (stack.is(Items.COBBLESTONE)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
