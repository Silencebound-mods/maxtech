package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.logic.nodes.ActionHost;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.bulk.BulkDriveBlockEntity;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.condition.ConditionContent;
import dev.silencebound.maxtech.storage.condition.ConditionSettings;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlockEntity;
import dev.silencebound.maxtech.storage.condition.ConditionType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.stock.BackgroundCrafting;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.iface.InterfaceWorker;
import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicSettingKind;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.logic.LogicContext;
import dev.silencebound.maxtech.storage.logic.nodes.CraftLookup;
import dev.silencebound.maxtech.lib.logic.GraphError;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.RunTrace;
import dev.silencebound.maxtech.lib.logic.ScriptNodeSpec;
import dev.silencebound.maxtech.lib.logic.ScriptNodes;
import dev.silencebound.maxtech.storage.logic.controller.ControllerTexts;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicEvents;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicNoticePayload;
import dev.silencebound.maxtech.storage.logic.controller.LogicWorker;
import dev.silencebound.maxtech.storage.logic.controller.LogicAction;
import dev.silencebound.maxtech.storage.logic.controller.NoticeDelivery;
import dev.silencebound.maxtech.storage.logic.controller.TeamBudget;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkInfo;
import dev.silencebound.maxtech.storage.network.NetworkNotices;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import dev.silencebound.maxtech.storage.network.SwitchSource;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.storagechest.StorageChestBlockEntity;
import dev.silencebound.maxtech.storage.storagechest.StorageChestContent;
import dev.silencebound.maxtech.storage.terminal.NetworkLogPayloads;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Logic actions and the extra triggers (M7L area E), each end to end from a graph on a Logic Controller: on/off pauses
 * a port and resumes it, survives saving and the dropped item, and storage refuses it; priority; redstone through a
 * condition switch in logic mode; craft requests queued in the background and deduplicated, refusals logged; item moves
 * through a labelled port with exact counts, the port's rate as the cap, partial and full targets, never a dupe;
 * notices in the network's log, as team toasts and chat lines, and in the terminal's log tab; and the triggers redstone
 * into a labelled device, labelled devices added or removed, a cell, bulk drive or storage chest turning full and link
 * overload, each firing once on its event and not otherwise.
 *
 * <p>
 * Set-up as {@link LogicControllerGameTests#setUp}: a powered controller at x 1, a test drive at x 2, the logic
 * controller at x 3. Most graphs start from "redstone into the controller changes", toggled with a redstone block on
 * top of it ({@link #pulse}).
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicActionGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final BlockPos PORT = NetworkGameTests.at(4);
    private static final BlockPos CHEST = NetworkGameTests.at(5);
    /** Runs with KubeJS only (-PwithKubeJs=true): the scripts in {@code src/gametest/kubejs}. */
    private static final String KUBEJS = "kubejs_logic_script_node_and_events";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        // Script node types register before Lib freezes its logic registry, as KubeJS's startup scripts do.
        Relay.init();
        Doubler.init();
        Marker.init();
        register("logic_action_switch_pauses_port", LogicActionGameTests::switchPausesPort);
        register("logic_action_switch_saved_and_dropped", LogicActionGameTests::switchSaved);
        register("logic_action_storage_refuses_off", LogicActionGameTests::storageRefusesOff);
        register("logic_action_priority", LogicActionGameTests::priority);
        register("logic_action_redstone_through_switch", LogicActionGameTests::redstone);
        register("logic_action_craft_background_dedup", LogicActionGameTests::craft);
        ResourceTestContent.init();
        register("logic_action_move_items_exact", LogicActionGameTests::moveExact);
        register("logic_action_move_kind", LogicActionGameTests::moveKind);
        register("logic_action_craft_kind", LogicActionGameTests::craftKind);
        register("logic_action_move_items_partial_and_full", LogicActionGameTests::movePartialAndFull);
        register("logic_action_move_interface", LogicActionGameTests::moveInterface);
        register("logic_action_move_interface_refused", LogicActionGameTests::moveInterfaceRefused);
        register("logic_action_interface_off", LogicActionGameTests::interfaceOff);
        register("logic_action_notify_log", LogicActionGameTests::notifyLog);
        register("logic_action_notify_team_toast", helper -> notifyTeam(helper, "toast"));
        register("logic_action_notify_team_chat", helper -> notifyTeam(helper, "chat"));
        register("logic_action_alert_team_in_range_once_per_cooldown", LogicActionGameTests::alertTeam);
        register("logic_item_arrives_and_leaves", LogicActionGameTests::itemArrives);
        register("logic_alarm_raised_and_cleared", LogicActionGameTests::alarmChanges);
        register("logic_alarm_node_hears_a_controller_placed_later", LogicActionGameTests::alarmControllerLater);
        register("logic_alarm_node_hears_a_replaced_controller", LogicActionGameTests::alarmControllerReplaced);
        register("logic_alarm_node_hears_a_controller_replaced_offline",
                LogicActionGameTests::alarmControllerReplacedOffline);
        register("logic_action_team_source_shares_notices_and_budget", LogicActionGameTests::teamSource);
        register("logic_action_team_source_cached", LogicActionGameTests::teamSourceCached);
        register("logic_script_node_runs_then_pauses", LogicActionGameTests::scriptNode);
        register("logic_behaviour_addon_node_runs_with_storage_nodes", LogicActionGameTests::addonBehaviourNode);
        register("logic_behaviour_addon_action_runs_after_the_run", helper -> addonAction(helper, "real"));
        register("logic_behaviour_addon_action_not_simulated", helper -> addonAction(helper, "simulated"));
        register("logic_behaviour_addon_action_not_after_failed_run", helper -> addonAction(helper, "failed"));
        register("logic_behaviour_addon_action_needs_logic_access", helper -> addonAction(helper, "denied"));
        register("logic_behaviour_addon_action_runs_with_logic_access", helper -> addonAction(helper, "allowed"));
        register("logic_action_terminal_log", LogicActionGameTests::terminalLog);
        register("logic_trigger_bulk_drive_full", LogicActionGameTests::bulkDriveFull);
        register("logic_trigger_storage_chest_full", LogicActionGameTests::storageChestFull);
        register("logic_trigger_redstone_into_label", LogicActionGameTests::redstoneIntoLabel);
        register("logic_trigger_label_devices", LogicActionGameTests::labelDevices);
        register("logic_trigger_cell_full", LogicActionGameTests::cellFull);
        register("logic_trigger_link_overloaded", LogicActionGameTests::linkOverloaded);
        if (ModList.get().isLoaded("kubejs")) {
            StorageTests.function(KUBEJS, StorageTestEnvironment.clearing(LogicActionGameTests::kubeJsScriptNode));
        }
    }

    private LogicActionGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("logic_action"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
        if (ModList.get().isLoaded("kubejs")) {
            // Its own batch: KubeJS's logic listener must not be replaced by another test's while it runs.
            StorageTests.test(event,
                    event.registerEnvironment(MaxtechStorage.id(KUBEJS), StorageTestEnvironment.plain()), KUBEJS,
                    STRUCTURE, 400);
        }
    }

    // ---- helpers

    private static LogicControllerBlockEntity setUp(GameTestHelper helper, String owner) {
        return LogicControllerGameTests.setUp(helper, owner);
    }

    private static NetworkState network(GameTestHelper helper, LogicControllerBlockEntity entity) {
        return LogicControllerGameTests.network(helper, entity);
    }

    /** Toggles a redstone block on top of the logic controller: "redstone changes" fires once. */
    private static void pulse(GameTestHelper helper) {
        BlockPos top = NetworkGameTests.at(3).above();
        helper.setBlock(top, helper.getBlockState(top).is(Blocks.REDSTONE_BLOCK) ? Blocks.AIR : Blocks.REDSTONE_BLOCK);
    }

    /** "Redstone into the controller changes" does {@code action} (node 2), configured by {@code settings}. */
    private static LogicGraph<LogicKey> onPulse(NodeType action, UnaryOperator<NodeSettings<LogicKey>> settings) {
        return new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, action, settings).wire(1, "changed", 2, "do").build();
    }

    private static LogicEvaluator<LogicKey> evaluator(LogicControllerBlockEntity entity) {
        if (entity.worker().size() == 0) {
            // An earlier step failed before the graph was set: fail the test, don't crash the server.
            throw new GameTestAssertException("no graph yet");
        }
        return entity.worker().evaluator(0).orElseThrow(() -> new GameTestAssertException("graph 0 is paused"));
    }

    private static void ran(GameTestHelper helper, LogicControllerBlockEntity entity) {
        helper.assertTrue(evaluator(entity).runs() > 0, "graph 0 has not run yet");
    }

    /** The why reason the last run gave for node {@code node}; empty for none. */
    private static String why(LogicControllerBlockEntity entity, int node) {
        RunTrace trace = evaluator(entity).trace();
        int i = trace.find(node);
        return i < 0 ? "" : trace.reason(i);
    }

    /** A port at x 4 facing a chest at x 5, labelled {@code label}. */
    private static PortBlockEntity port(GameTestHelper helper, PortMode mode, String label) {
        helper.setBlock(PORT, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST)
                .setValue(PortBlock.MODE, mode));
        PortBlockEntity port = GameTestHelpers.getBlockEntity(helper, PORT, PortBlockEntity.class);
        port.setLabel(DeviceLabel.of(label, null));
        return port;
    }

    private static ChestBlockEntity chest(GameTestHelper helper) {
        helper.setBlock(CHEST, Blocks.CHEST);
        return GameTestHelpers.getBlockEntity(helper, CHEST, ChestBlockEntity.class);
    }

    private static int count(ChestBlockEntity chest, Item item) {
        int total = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack stack = chest.getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static long stored(GameTestHelper helper, LogicControllerBlockEntity entity) {
        return network(helper, entity).contents().amount(COBBLE);
    }

    // ---- actions

    /**
     * Redstone into the controller turns the import port "intake" off: cobblestone put in the chest stays there, the
     * port says "Turned off by logic" and {@code device_state} reads off. Without redstone it is on again and imports
     * everything.
     */
    private static void switchPausesPort(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_switch");
        PortBlockEntity port = port(helper, PortMode.IMPORT, "intake");
        ChestBlockEntity chest = chest(helper);
        // On while there is no redstone: compare above 0, not, switch; device_state mirrors it in node 5.
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, NodeTypes.COMPARE, s -> s).node(3, NodeTypes.NOT, s -> s)
                .node(4, StorageActions.DEVICE_SWITCH, s -> s.withText("label", "intake"))
                .node(5, StorageNodes.DEVICE_STATE, s -> s.withText("label", "intake")).wire(1, "strength", 2, "value")
                .wire(2, "result", 3, "value").wire(3, "result", 4, "on").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Intake", graph))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertTrue(port.switchedOff(), "the port is still on")).thenExecute(() -> {
                    helper.assertValueEqual(port.switchedOffBy(),
                            Optional.of(new SwitchSource(entity.getBlockPos(), 0, "Intake")), "turned off by");
                    List<String> keys = NetworkGameTests.keys(helper, PORT, BlockInfoRequest.Detail.FULL);
                    helper.assertTrue(keys.contains(NetworkInfo.SWITCHED_OFF_KEY), "no Jade line");
                    helper.assertTrue(keys.contains(NetworkInfo.SWITCHED_OFF_BY_KEY), "no Jade line for the graph");
                    chest.setItem(0, new ItemStack(Items.COBBLESTONE, 20));
                    chest.setChanged();
                })
                .thenWaitUntil(() -> helper.assertValueEqual(
                        evaluator(entity).value(evaluator(entity).graph().slot(5, "on")), 0L, "device_state while off"))
                .thenIdle(40).thenExecute(() -> {
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE), 20, "the paused port took items");
                    helper.assertValueEqual(stored(helper, entity), 0L, "stored while paused");
                    pulse(helper);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(!port.switchedOff(), "the port is still off");
                    helper.assertTrue(port.switchedOffBy().isEmpty(), "the source stayed after it was turned on");
                    helper.assertValueEqual(stored(helper, entity), 20L, "imported after it was turned on");
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE), 0, "left in the chest");
                }).thenSucceed();
    }

    /** A port turned off stays off through a save and load and through its dropped item. */
    private static void switchSaved(GameTestHelper helper) {
        setUp(helper, "la_saved");
        PortBlockEntity port = port(helper, PortMode.IMPORT, "intake");
        SwitchSource source = new SwitchSource(new BlockPos(1, 2, 3), 2, "Night");
        port.setSwitchedOff(true, source);
        CompoundTag saved = port.saveWithoutMetadata(helper.getLevel().registryAccess());
        List<ItemStack> drops = Block.getDrops(helper.getBlockState(PORT), helper.getLevel(), helper.absolutePos(PORT),
                port);
        helper.assertTrue(drops.getFirst().getOrDefault(ModDataComponents.SWITCHED_OFF.get(), false),
                "off in the dropped item");
        helper.setBlock(PORT, Blocks.AIR);
        PortBlockEntity loaded = port(helper, PortMode.IMPORT, "intake");
        loaded.loadCustomOnly(saved, helper.getLevel().registryAccess());
        helper.assertTrue(loaded.switchedOff(), "off after a load");
        helper.assertValueEqual(loaded.switchedOffBy(), Optional.of(source), "source after a load");
        BlockPos other = NetworkGameTests.at(7);
        helper.setBlock(other, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST));
        PortBlockEntity placed = GameTestHelpers.getBlockEntity(helper, other, PortBlockEntity.class);
        placed.applyComponentsFromItemStack(drops.getFirst());
        helper.assertTrue(placed.switchedOff(), "off when placed from the item");
        loaded.setSwitchedOff(false);
        helper.assertTrue(!loaded.saveWithoutMetadata(helper.getLevel().registryAccess()).contains("switched_off"),
                "on is not saved");
        helper.succeed();
    }

    /** Turning off the test drive (storage) leaves it on and the why line says storage can't be turned off. */
    private static void storageRefusesOff(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_storage");
        TestStorage.TestDevice drive = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(2),
                TestStorage.TestDevice.class);
        drive.setLabel(DeviceLabel.of("bank", null));
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, NodeTypes.CONSTANT, s -> s.withText("kind", "yes_no").withFlag("yes", false))
                .node(2, StorageActions.DEVICE_SWITCH, s -> s.withText("label", "bank")).wire(1, "value", 2, "on")
                .build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Bank", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> {
                    helper.assertTrue(!drive.switchedOff(), "storage was turned off");
                    helper.assertValueEqual(why(entity, 2), LogicLang.CANT_SWITCH, "why");
                }).thenSucceed();
    }

    /** A pulse sets the labelled drive's priority to 42 through the shared priority setting; 5000 is clamped. */
    private static void priority(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_priority");
        DriveBlockEntity drive = CellGameTests.drive(helper, PORT);
        drive.setLabel(DeviceLabel.of("bank", null));
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Priority",
                        onPulse(StorageActions.SET_PRIORITY,
                                s -> s.withText("label", "bank").withNumber("priority", 42))))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> {
                    helper.assertValueEqual(drive.priority(), 0, "priority before the pulse");
                    pulse(helper);
                }).thenWaitUntil(() -> helper.assertValueEqual(drive.priority(), 42, "priority"))
                .thenExecute(() -> entity.worker().setGraph(0, "Priority",
                        onPulse(StorageActions.SET_PRIORITY,
                                s -> s.withText("label", "bank").withNumber("priority", 5000))))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(drive.priority(), 5000, "priority beyond the old range"))
                .thenSucceed();
    }

    /**
     * A constant 7 drives "redstone out" to the label "lamp": the condition switch in logic mode gives 7, the one in
     * item-count mode with the same label gives nothing, and the lamp on the first lights.
     */
    private static void redstone(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_redstone");
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "la_redstone_owner");
        // Logic changes only devices its owner may configure: the switches' owner owns the controller too.
        entity.setOwner(OwnerRecord.of(owner));
        ResearchState team = StorageResearch.team(owner);
        Research.addPoints(team, 1000);
        Research.spendPoints(team, MaxtechStorage.id("condition_switch"));
        ConditionSwitchBlockEntity logic = switchAt(helper, PORT, owner, ConditionType.LOGIC);
        ConditionSwitchBlockEntity counting = switchAt(helper, NetworkGameTests.at(5), owner, ConditionType.ITEM_COUNT);
        helper.setBlock(PORT.above(), Blocks.REDSTONE_LAMP);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, NodeTypes.CONSTANT, s -> s.withNumber("value", 7))
                .node(2, NodeTypes.REDSTONE_OUT, s -> s.withText("label", "lamp")).wire(1, "value", 2, "strength")
                .build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Lamp", graph))
                .thenWaitUntil(() -> helper.assertValueEqual(logic.worker().strength(), 7, "logic switch strength"))
                .thenExecute(() -> {
                    BlockPos lamp = helper.absolutePos(PORT.above());
                    helper.assertValueEqual(helper.getLevel().getBlockState(helper.absolutePos(PORT)).getSignal(
                            helper.getLevel(), helper.absolutePos(PORT), Direction.DOWN), 7, "signal the block gives");
                    helper.assertTrue(helper.getLevel().getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "lamp");
                    helper.assertValueEqual(counting.worker().logicStrength(), 0, "switch not in logic mode");
                    helper.assertValueEqual(counting.worker().strength(), 0, "its output");
                }).thenSucceed();
    }

    private static ConditionSwitchBlockEntity switchAt(GameTestHelper helper, BlockPos pos, ServerPlayer owner,
            ConditionType type) {
        helper.setBlock(pos, ConditionContent.SWITCH.get());
        ConditionSwitchBlockEntity entity = GameTestHelpers.getBlockEntity(helper, pos,
                ConditionSwitchBlockEntity.class);
        entity.setOwner(OwnerRecord.of(owner));
        entity.worker().setSettings(ConditionSettings.DEFAULT.withType(type));
        entity.setLabel(DeviceLabel.of("lamp", null));
        return entity;
    }

    /**
     * A pulse requests 5 cobblestone as a background craft of the controller's owner; pulses while it runs ask for
     * nothing more (the why line says one runs); once it ends the next pulse asks again. Refused, the request goes to
     * the why line and the network's log.
     */
    private static void craft(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_craft");
        StockKeepingGameTests.FakeQueue queue = StockKeepingGameTests.QUEUE;
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Craft",
                        onPulse(StorageActions.REQUEST_CRAFT,
                                s -> s.withItem("item", LogicKey.of(COBBLE)).withNumber("amount", 5))))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(queue.calls(network(helper, entity)).size(), 1, "calls"))
                .thenExecute(() -> {
                    BackgroundCrafting.Request request = queue.calls(network(helper, entity)).getFirst().request();
                    helper.assertValueEqual(request.key(), COBBLE, "key");
                    helper.assertValueEqual(request.amount(), 5L, "amount");
                    helper.assertValueEqual(request.owner(), entity.ownerRecord(), "requested as the owner");
                    pulse(helper);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(queue.calls(network(helper, entity)).size(), 1, "calls while it runs");
                    helper.assertValueEqual(why(entity, 2), LogicLang.WHY_CRAFT_RUNNING, "why");
                    queue.calls(network(helper, entity)).getFirst().done().accept(BackgroundCrafting.Outcome.DONE);
                    pulse(helper);
                }).thenWaitUntil(() -> helper.assertValueEqual(queue.calls(network(helper, entity)).size(), 2,
                        "calls after it ended"))
                .thenExecute(() -> {
                    queue.calls(network(helper, entity)).get(1).done().accept(BackgroundCrafting.Outcome.FAILED);
                    queue.refuse(network(helper, entity), true);
                    pulse(helper);
                }).thenIdle(5).thenExecute(() -> {
                    queue.refuse(network(helper, entity), false);
                    helper.assertValueEqual(why(entity, 2), LogicLang.WHY_NOT_CRAFTABLE, "why when refused");
                    List<String> keys = new ArrayList<>();
                    for (NetworkNotices.Notice notice : network(helper, entity).notices().lines()) {
                        keys.add(notice.key());
                    }
                    helper.assertValueEqual(keys, List.of(LogicLang.LOG_CRAFT_FAILED, LogicLang.LOG_CRAFT_REFUSED),
                            "log");
                }).thenSucceed();
    }

    /**
     * A craft request for a key of another stored kind goes to the background queue as that key, and counts as running
     * for the graph until it ends (a second pulse is refused while it runs).
     */
    private static void craftKind(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_craft_kind");
        StockKeepingGameTests.FakeQueue queue = StockKeepingGameTests.QUEUE;
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, 7);
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Craft",
                        onPulse(StorageActions.REQUEST_CRAFT,
                                s -> s.withItem("item", LogicKey.of(key)).withNumber("amount", 500))))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(queue.calls(network(helper, entity)).size(), 1, "calls"))
                .thenExecute(() -> {
                    BackgroundCrafting.Request request = queue.calls(network(helper, entity)).getFirst().request();
                    helper.assertValueEqual(request.key(), key, "key");
                    helper.assertValueEqual(request.amount(), 500L, "amount");
                    helper.assertTrue(entity.worker().craftRunning(LogicKey.of(key)), "running for the graph");
                    pulse(helper);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(queue.calls(network(helper, entity)).size(), 1, "calls while it runs");
                    helper.assertValueEqual(why(entity, 2), LogicLang.WHY_CRAFT_RUNNING, "why");
                    queue.calls(network(helper, entity)).getFirst().done().accept(BackgroundCrafting.Outcome.DONE);
                }).thenIdle(5).thenExecute(() -> helper.assertFalse(entity.worker().craftRunning(LogicKey.of(key)),
                        "not running once it ended"))
                .thenSucceed();
    }

    /**
     * Through the export port "box" (empty filter, so it moves nothing itself): a pulse moves 10 cobblestone from the
     * network into the chest, the next asks for 64 and moves at most the port's credit (16 a second), and one from
     * "box" moves 5 back. Items in the chest and the network always add up to 100.
     */
    private static void moveExact(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_move");
        port(helper, PortMode.EXPORT, "box");
        ChestBlockEntity chest = chest(helper);
        long[] before = new long[1];
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper, entity), COBBLE, 100);
            entity.worker().setGraph(0, "Move", onPulse(StorageActions.MOVE_ITEMS,
                    s -> s.withItem("item", LogicKey.of(COBBLE)).withText("to", "box").withNumber("amount", 10)));
        }).thenWaitUntil(() -> ran(helper, entity)).thenIdle(20).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(count(chest, Items.COBBLESTONE), 10, "in the chest"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(stored(helper, entity), 90L, "stored");
                    helper.assertValueEqual(entity.worker().lastMoved(), 10L, "moved");
                    entity.worker().setGraph(0, "Move", onPulse(StorageActions.MOVE_ITEMS, s -> s
                            .withItem("item", LogicKey.of(COBBLE)).withText("to", "box").withNumber("amount", 64)));
                }).thenIdle(25).thenExecute(() -> pulse(helper)).thenIdle(5).thenExecute(() -> {
                    long moved = entity.worker().lastMoved();
                    helper.assertTrue(moved > 0 && moved <= 16, moved + " moved at 16 a second");
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE) + stored(helper, entity), 100L, "total");
                    helper.assertValueEqual(why(entity, 2), LogicLang.WHY_MOVED, "why for a short move");
                    before[0] = count(chest, Items.COBBLESTONE);
                    entity.worker().setGraph(0, "Back", onPulse(StorageActions.MOVE_ITEMS, s -> s
                            .withItem("item", LogicKey.of(COBBLE)).withText("from", "box").withNumber("amount", 5)));
                }).thenIdle(25).thenExecute(() -> pulse(helper)).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual((long) count(chest, Items.COBBLESTONE), before[0] - 5, "taken back");
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE) + stored(helper, entity), 100L, "total");
                }).thenSucceed();
    }

    /**
     * Logic's move takes another stored kind through the same port: 10 of the test kind go from the network into a
     * store behind the export port "box", exactly, and network and store hold the 100 between them.
     */
    private static void moveKind(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_move_kind");
        port(helper, PortMode.EXPORT, "box");
        helper.setBlock(CHEST, ResourceTestContent.STORE.get());
        ResourceTestContent.Store store = GameTestHelpers.getBlockEntity(helper, CHEST,
                ResourceTestContent.StoreEntity.class).store;
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, 7);
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper, entity), key, 100);
            entity.worker().setGraph(0, "Move", onPulse(StorageActions.MOVE_ITEMS,
                    s -> s.withItem("item", LogicKey.of(key)).withText("to", "box").withNumber("amount", 10)));
        }).thenWaitUntil(() -> ran(helper, entity)).thenIdle(20).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(store.amount, 10, "in the store")).thenIdle(5)
                .thenExecute(() -> {
                    helper.assertValueEqual(network(helper, entity).contents().amount(key), 90L, "stored");
                    helper.assertValueEqual(entity.worker().lastMoved(), 10L, "moved");
                }).thenSucceed();
    }

    /**
     * A chest full of dirt but one slot of 60 cobblestone takes 4 of 10 (the why line says so), then, full, none; the
     * network keeps the rest and nothing is lost or made.
     */
    private static void movePartialAndFull(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_partial");
        port(helper, PortMode.EXPORT, "box");
        ChestBlockEntity chest = chest(helper);
        for (int slot = 1; slot < chest.getContainerSize(); slot++) {
            chest.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        chest.setItem(0, new ItemStack(Items.COBBLESTONE, 60));
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper, entity), COBBLE, 100);
            entity.worker().setGraph(0, "Move", onPulse(StorageActions.MOVE_ITEMS,
                    s -> s.withItem("item", LogicKey.of(COBBLE)).withText("to", "box").withNumber("amount", 10)));
        }).thenWaitUntil(() -> ran(helper, entity)).thenIdle(20).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(count(chest, Items.COBBLESTONE), 64, "filled up"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(stored(helper, entity), 96L, "stored after a partial move");
                    helper.assertValueEqual(entity.worker().lastMoved(), 4L, "moved");
                    helper.assertValueEqual(why(entity, 2), LogicLang.WHY_MOVED, "why");
                }).thenIdle(20).thenExecute(() -> pulse(helper)).thenIdle(10).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().lastMoved(), 0L, "moved into a full chest");
                    helper.assertValueEqual(stored(helper, entity), 96L, "stored");
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE), 64, "in the chest");
                }).thenSucceed();
    }

    /**
     * Moves through an interface's stock (slot 0 set to 16 cobblestone): into it takes 16 of 20 asked (the target is
     * the room), then nothing while full; dirt, which no slot names, does not go in; out of it returns 5. A graph's
     * move from the label "stock" takes 3 more. Cobblestone in the stock and the network always adds up to 100.
     */
    private static void moveInterface(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_iface");
        helper.setBlock(PORT, InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, PORT, InterfaceBlockEntity.class);
        iface.setLabel(DeviceLabel.of("stock", null));
        InterfaceWorker worker = iface.worker();
        StoredKey<ItemKey> dirt = StorageKeys.of(ItemKey.of(Items.DIRT));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(iface.network() == network(helper, entity),
                "the interface is not in the network")).thenExecute(() -> {
                    NetworkState network = network(helper, entity);
                    NetworkGameTests.insert(network, COBBLE, 100);
                    NetworkGameTests.insert(network, dirt, 10);
                    worker.config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
                    long time = helper.getLevel().getGameTime();
                    // In the same tick, before the stock task fills the slot itself.
                    helper.assertValueEqual(iface.logicMove(COBBLE, 20, true, time), 16L, "moved in, up to the target");
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0), 16L, "stock");
                    helper.assertValueEqual(stored(helper, entity), 84L, "stored");
                    helper.assertValueEqual(iface.logicMove(COBBLE, 20, true, time), 0L, "moved into a full slot");
                    helper.assertValueEqual(iface.logicMove(dirt, 5, true, time), 0L, "moved dirt in");
                    helper.assertValueEqual(network.contents().amount(dirt), 10L, "dirt stored");
                    helper.assertValueEqual(iface.logicMove(COBBLE, 5, false, time), 5L, "moved out");
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0), 11L, "stock after moving out");
                    helper.assertValueEqual(stored(helper, entity), 89L, "stored after moving out");
                    helper.assertValueEqual(iface.logicMove(dirt, 5, false, time), 0L, "moved dirt out");
                    entity.worker().setGraph(0, "Out", onPulse(StorageActions.MOVE_ITEMS, s -> s
                            .withItem("item", LogicKey.of(COBBLE)).withText("from", "stock").withNumber("amount", 3)));
                }).thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().lastMoved(), 3L, "the graph's move"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0) + stored(helper, entity), 100L,
                            "cobblestone in the stock and the network");
                    // The stock task keeps its target: what logic took out is topped up again.
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0), 16L, "refilled");
                }).thenSucceed();
    }

    /**
     * Without power every move is refused, both ways, and nothing is lost or made: the stock keeps its 10 and the drive
     * its 100. With power the same move out moves exactly 5.
     */
    private static void moveInterfaceRefused(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        TestStorage.TestDevice drive = NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                InterfaceBlockEntity.class);
        InterfaceWorker worker = iface.worker();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(iface.network() != null, "no network"))
                .thenExecute(() -> {
                    drive.provider.setDirect(COBBLE, 100);
                    worker.config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
                    try (Transaction transaction = Transaction.openRoot()) {
                        worker.itemStock().insert(0, ItemResource.of(Items.COBBLESTONE), 10, transaction);
                        transaction.commit();
                    }
                    long time = helper.getLevel().getGameTime();
                    helper.assertValueEqual(iface.logicMove(COBBLE, 5, false, time), 0L, "moved out unpowered");
                    helper.assertValueEqual(iface.logicMove(COBBLE, 5, true, time), 0L, "moved in unpowered");
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0), 10L, "stock");
                    helper.assertValueEqual(drive.provider.amount(COBBLE), 100L, "drive");
                    NetworkGameTests.power(helper, core, 1_000_000);
                }).thenIdle(2).thenExecute(() -> {
                    long before = worker.itemStock().getAmountAsLong(0) + drive.provider.amount(COBBLE);
                    long stock = worker.itemStock().getAmountAsLong(0);
                    long moved = iface.logicMove(COBBLE, 5, false, helper.getLevel().getGameTime());
                    helper.assertTrue(stock >= 5, "stock before the move: " + stock);
                    helper.assertValueEqual(moved, 5L, "moved out with power");
                    helper.assertValueEqual(worker.itemStock().getAmountAsLong(0) + drive.provider.amount(COBBLE),
                            before, "nothing lost or made");
                }).thenSucceed();
    }

    /**
     * An interface turned off by logic refuses a neighbour's insert and extract and logic's moves; turned on, the same
     * insert goes into the network.
     */
    private static void interfaceOff(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_iface_off");
        helper.setBlock(PORT, InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, PORT, InterfaceBlockEntity.class);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(iface.network() == network(helper, entity),
                "the interface is not in the network")).thenExecute(() -> {
                    NetworkGameTests.insert(network(helper, entity), COBBLE, 50);
                    iface.setSwitchedOff(true);
                    ResourceHandler<ItemResource> items = iface.worker().itemHandler();
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(items.insert(InterfaceWorker.ITEM_SLOTS,
                                ItemResource.of(Items.COBBLESTONE), 10, transaction), 0, "inserted while off");
                        helper.assertValueEqual(items.extract(0, ItemResource.of(Items.COBBLESTONE), 10, transaction),
                                0, "extracted while off");
                        transaction.commit();
                    }
                    helper.assertValueEqual(iface.logicMove(COBBLE, 5, false, helper.getLevel().getGameTime()), 0L,
                            "logic move while off");
                    helper.assertValueEqual(stored(helper, entity), 50L, "stored while off");
                    iface.setSwitchedOff(false);
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(items.insert(InterfaceWorker.ITEM_SLOTS,
                                ItemResource.of(Items.COBBLESTONE), 10, transaction), 10, "inserted when on");
                        transaction.commit();
                    }
                    helper.assertValueEqual(stored(helper, entity), 60L, "stored when on");
                }).thenSucceed();
    }

    /** A notice with the log channel lands in the network's log once per pulse; one without it does not. */
    private static void notifyLog(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_notify");
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "logged").withFlag("chat", true))
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "toast only").withFlag("log", false))
                .wire(1, "changed", 2, "do").wire(1, "changed", 3, "do").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Notify", graph))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(network(helper, entity).notices().posted(), 1L, "posted"))
                .thenIdle(5).thenExecute(() -> {
                    List<NetworkNotices.Notice> lines = network(helper, entity).notices().lines();
                    helper.assertValueEqual(lines.size(), 1, "lines");
                    helper.assertValueEqual(lines.getFirst().text(), "logged", "text");
                    helper.assertValueEqual(lines.getFirst().line().getString(), "logged", "shown");
                }).thenSucceed();
    }

    /** What the notice sender would have sent, per player: {@code toast:<text>} or {@code chat:<lang key>:<text>}. */
    private static final Map<UUID, List<String>> RECEIVED = new ConcurrentHashMap<>();
    private static final NoticeDelivery.Sender RECORDER = new NoticeDelivery.Sender() {
        @Override
        public void toast(ServerPlayer player, LogicNoticePayload payload) {
            received(player).add((payload.alert() ? "alert toast:" : "toast:") + payload.text());
        }

        @Override
        public void sound(ServerPlayer player) {
            received(player).add("sound");
        }

        @Override
        public void chat(ServerPlayer player, Component line) {
            String entry = line.getContents() instanceof TranslatableContents contents && contents.getArgs().length == 1
                    ? contents.getKey() + ":" + contents.getArgs()[0]
                    : line.getString();
            received(player).add("chat:" + entry);
        }
    };

    private static List<String> received(ServerPlayer player) {
        return RECEIVED.computeIfAbsent(player.getUUID(), uuid -> new CopyOnWriteArrayList<>());
    }

    /**
     * A notice on the team toast or team chat channel reaches the online controller owner once per pulse and not an
     * online player outside the owner's team; the other channel sends nothing. Mock players are on the server's player
     * list but cannot take Storage's payloads, so the test swaps the sender (registered for the whole run; it records
     * only, and copies of these tests run side by side).
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel is the way to put a player on the player list
    private static void notifyTeam(GameTestHelper helper, String channel) {
        NoticeDelivery.setSender(RECORDER);
        ServerPlayer member = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ServerPlayer outsider = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        LogicControllerBlockEntity entity = setUp(helper, "la_team_" + channel);
        entity.setOwner(OwnerRecord.of(member));
        boolean toast = channel.equals("toast");
        String text = "door open";
        String expected = toast ? "toast:" + text : "chat:" + ControllerTexts.CHAT + ":" + text;
        LogicGraph<LogicKey> graph = onPulse(StorageActions.NOTIFY,
                s -> s.withText("text", text).withFlag("log", false).withFlag("toast", toast).withFlag("chat", !toast));
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Team", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(received(member), List.of(expected), "the owner got"))
                .thenIdle(10).thenExecute(() -> {
                    helper.assertValueEqual(received(member), List.of(expected), "the owner got, once");
                    helper.assertValueEqual(received(outsider), List.of(), "the outsider got");
                    helper.assertValueEqual(network(helper, entity).notices().posted(), 0L, "log lines");
                    helper.getLevel().getServer().getPlayerList().remove(member);
                    helper.getLevel().getServer().getPlayerList().remove(outsider);
                }).thenSucceed();
    }

    /**
     * An alert reaches its owner's team: a teammate near the controller hears it, gets its toast and its chat line; a
     * teammate far away gets the chat line only; a player outside the team near the controller gets nothing. A second
     * pulse within the cooldown alerts no one.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel is the way to put a player on the player list
    private static void alertTeam(GameTestHelper helper) {
        NoticeDelivery.setSender(RECORDER);
        ServerPlayer owner = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ServerPlayer far = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ServerPlayer outsider = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        UUID team = UUID.randomUUID();
        FakeTeams.join(owner.getUUID(), team);
        FakeTeams.join(far.getUUID(), team);
        LogicControllerBlockEntity entity = setUp(helper, "la_alert");
        entity.setOwner(OwnerRecord.of(owner));
        BlockPos at = entity.getBlockPos();
        owner.setPos(at.getX() + 2, at.getY(), at.getZ());
        outsider.setPos(at.getX() - 2, at.getY(), at.getZ());
        far.setPos(at.getX() + 200, at.getY(), at.getZ());
        String text = "lava low";
        String chat = "chat:" + ControllerTexts.ALERT_CHAT + ":" + text;
        LogicGraph<LogicKey> graph = onPulse(StorageActions.ALERT,
                s -> s.withText("text", text).withNumber("radius", 16));
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Alert", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(received(far), List.of(chat), "the far teammate got"))
                .thenExecute(() -> pulse(helper)).thenIdle(10).thenExecute(() -> {
                    helper.assertValueEqual(received(owner), List.of("sound", "alert toast:" + text, chat),
                            "the near teammate got, once");
                    helper.assertValueEqual(received(far), List.of(chat), "the far teammate got, once");
                    helper.assertValueEqual(received(outsider), List.of(), "the outsider got");
                    FakeTeams.leave(owner.getUUID());
                    FakeTeams.leave(far.getUUID());
                    helper.getLevel().getServer().getPlayerList().remove(owner);
                    helper.getLevel().getServer().getPlayerList().remove(far);
                    helper.getLevel().getServer().getPlayerList().remove(outsider);
                }).thenSucceed();
    }

    /**
     * Item arrives or leaves on a real network: the first cobblestone in notifies "came", more of it nothing, taking
     * the last out notifies "went". The watch is the item count's; nothing polls.
     */
    private static void itemArrives(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_arrives");
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ITEM_ARRIVES, s -> s.withItem("item", LogicKey.of(COBBLE)))
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "came").withFlag("toast", false))
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "went").withFlag("toast", false))
                .wire(1, "arrived", 2, "do").wire(1, "gone", 3, "do").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Arrives", graph))
                .thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> NetworkGameTests.insert(network(helper, entity), COBBLE, 3))
                .thenWaitUntil(() -> helper.assertValueEqual(texts(entity), List.of("came"), "after the first"))
                .thenExecute(() -> NetworkGameTests.insert(network(helper, entity), COBBLE, 5)).thenIdle(5)
                .thenExecute(() -> {
                    helper.assertValueEqual(texts(entity), List.of("came"), "more of it");
                    try (Transaction transaction = Transaction.openRoot()) {
                        network(helper, entity).extract(COBBLE, 8, transaction);
                        transaction.commit();
                    }
                }).thenWaitUntil(() -> helper.assertValueEqual(texts(entity), List.of("came", "went"), "the last went"))
                .thenSucceed();
    }

    /** The texts of the controller's notices so far. */
    private static List<String> texts(LogicControllerBlockEntity entity) {
        return entity.worker().actions().stream().map(LogicAction::text).toList();
    }

    /**
     * Alarm raised or cleared, on the network controller's rule-paused alarm: a rule whose script node fails pauses and
     * raises it, and the alarm node of another rule notifies "raised".
     */
    private static void alarmChanges(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_alarm");
        LogicGraph<LogicKey> watcher = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ALARM_CHANGES, s -> s.withText("alarm_kind", "rule_error"))
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "raised").withFlag("toast", false))
                .wire(1, "raised", 2, "do").build();
        LogicGraph<LogicKey> failing = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, Relay.TYPE, s -> s).wire(1, "changed", 2, "in").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Alarms", watcher))
                .thenExecute(() -> entity.worker().setGraph(1, "Fails", failing))
                .thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(texts(entity), List.of(), "no alarm yet");
                    pulse(helper);
                }).thenIdle(5).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().status(1), LogicWorker.Status.PAUSED,
                        "the failing rule paused"))
                .thenWaitUntil(() -> helper.assertValueEqual(texts(entity), List.of("raised"), "the alarm node"))
                .thenSucceed();
    }

    /** A rule whose alarm node notifies "raised" and "cleared" for the low power alarm. */
    private static LogicGraph<LogicKey> lowPowerWatcher() {
        return new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ALARM_CHANGES, s -> s.withText("alarm_kind", "low_power"))
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "raised").withFlag("toast", false))
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "cleared").withFlag("toast", false))
                .wire(1, "raised", 2, "do").wire(1, "cleared", 3, "do").build();
    }

    /** Devices at 4 to 6, so this network is the larger one and outlives a controller joining or being swapped. */
    private static void bulk(GameTestHelper helper) {
        for (int x = 4; x <= 6; x++) {
            NetworkGameTests.device(helper, NetworkGameTests.at(x));
        }
    }

    private static long raisedNotices(LogicControllerBlockEntity entity) {
        return texts(entity).stream().filter("raised"::equals).count();
    }

    private static void drain(GameTestHelper helper) {
        NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).buffer().load(0);
    }

    /**
     * The rule was loaded before the network had a Storage Controller: the controller placed afterwards still tells the
     * alarm node when its power runs out.
     */
    private static void alarmControllerLater(GameTestHelper helper) {
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        bulk(helper);
        helper.setBlock(NetworkGameTests.at(3), LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity entity = LogicControllerGameTests.entity(helper, NetworkGameTests.at(3));
        entity.setOwner(OwnerRecord.of(NetworkGameTests.player(helper.getLevel(), "la_alarm_late")));
        entity.worker().setGraph(0, "Alarms", lowPowerWatcher());
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenIdle(5).thenExecute(() -> {
            NetworkGameTests.power(helper, NetworkGameTests.controller(helper, 1), 1_000_000);
        }).thenWaitUntil(() -> ran(helper, entity)).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(raisedNotices(entity), 0L, "no alarm yet");
            drain(helper);
        }).thenWaitUntil(() -> helper.assertValueEqual(raisedNotices(entity), 1L, "the alarm node heard it"))
                .thenSucceed();
    }

    /**
     * The Storage Controller is replaced after the alarm node heard the first one: the new controller's alarms are
     * heard too.
     */
    private static void alarmControllerReplaced(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_alarm_swap");
        bulk(helper);
        entity.worker().setGraph(0, "Alarms", lowPowerWatcher());
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenWaitUntil(() -> ran(helper, entity))
                .thenIdle(10).thenExecute(() -> drain(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(raisedNotices(entity), 1L, "heard the first"))
                .thenExecute(() -> {
                    helper.setBlock(NetworkGameTests.at(1), Blocks.AIR);
                    NetworkGameTests.power(helper, NetworkGameTests.controller(helper, 1), 1_000_000);
                }).thenIdle(20).thenExecute(() -> drain(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(raisedNotices(entity), 2L, "heard the new controller"))
                .thenSucceed();
    }

    /**
     * The Storage Controller is replaced while the network is quarantined (so the rule's worker is offline): once the
     * quarantine is lifted, the new controller's alarms still reach the alarm node.
     */
    private static void alarmControllerReplacedOffline(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_alarm_offline");
        bulk(helper);
        entity.worker().setGraph(0, "Alarms", lowPowerWatcher());
        helper.startSequence().thenWaitUntil(() -> network(helper, entity)).thenWaitUntil(() -> ran(helper, entity))
                .thenIdle(10).thenExecute(() -> drain(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(raisedNotices(entity), 1L, "heard the first"))
                .thenExecute(() -> network(helper, entity).setQuarantined(true)).thenIdle(5).thenExecute(() -> {
                    helper.setBlock(NetworkGameTests.at(1), Blocks.AIR);
                    NetworkGameTests.power(helper, NetworkGameTests.controller(helper, 1), 1_000_000);
                }).thenIdle(10).thenExecute(() -> network(helper, entity).setQuarantined(false)).thenIdle(20)
                .thenExecute(() -> drain(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(raisedNotices(entity), 2L, "heard the new controller"))
                .thenSucceed();
    }

    /** A script node type as KubeJS would register it: passes a trigger on, and fails on its second one. */
    private static final class Relay {
        static final NodeType TYPE = ScriptNodes.register(ScriptNodeSpec.of("gametest:relay").name("Relay").memory(1)
                .cost(3).input("in", "event").output("out", "event").evaluate(ctx -> {
                    if (!ctx.fired("in")) {
                        return;
                    }
                    ctx.setMemory(0, ctx.memory(0) + 1);
                    if (ctx.memory(0) >= 2) {
                        throw new IllegalStateException("second trigger");
                    }
                    ctx.fire("out");
                }));

        /** Loads the class, which registers the type; called during mod construction. */
        static void init() {
        }
    }

    /**
     * Another mod's node, as an addon registers it through Lib's logic api: a namespaced id and a behaviour, no Storage
     * code. It doubles the number wired in.
     */
    private static final class Doubler {
        static final LogicNodeType TYPE = LogicRegistry
                .register(LogicNodeType.builder("gametest", "gametest:doubler").category(LogicCategory.CHECK)
                        .requiredInput("value", LogicPortType.NUMBER).output("twice", LogicPortType.NUMBER)
                        .behaviour(context -> context.setNumber("twice", context.number("value") * 2)).build());

        /** Loads the class, which registers the type; called during mod construction. */
        static void init() {
        }
    }

    /**
     * Another mod's action node, as an addon registers it through Lib's logic api: a namespaced id, action points and a
     * behaviour that asks for its action; the action counts itself per tag. And a node that fails when it runs.
     */
    private static final class Marker {
        static final Map<String, Integer> DONE = new ConcurrentHashMap<>();

        /**
         * The addon's action: counts one for its tag, and one for {@code tag + LEAK} when the host's services hand out
         * more than the action service.
         */
        record Mark(String tag) implements NodeAction {
            @Override
            public void perform(LogicServices host) {
                DONE.merge(tag, 1, Integer::sum);
                if (host.service(LogicWorker.class).isPresent() || host.service(Object.class).isPresent()
                        || host.service(ActionHost.class).orElse(null) instanceof LogicWorker) {
                    DONE.merge(tag + LEAK, 1, Integer::sum);
                }
            }
        }

        static final String LEAK = "/leak";
        /** Counted when the node, while the rule evaluates, gets something that could act around the host's checks. */
        static final String NODE_LEAK = "/node-leak";

        /** Whether a node's services hand out the action service, or the worker under any type the node tries. */
        static boolean leaks(NodeContext context) {
            if (context.service(ActionHost.class).isPresent() || context.service(LogicWorker.class).isPresent()) {
                return true;
            }
            for (Class<?> type : List.of(Object.class, CraftLookup.class, LogicContext.class)) {
                if (context.service(type).orElse(null) instanceof LogicWorker) {
                    return true;
                }
            }
            return false;
        }

        static final LogicNodeType TYPE = LogicRegistry
                .register(LogicNodeType.builder("gametest", "gametest:marker").category(LogicCategory.ACT)
                        .actionPoints(5).requiredInput("in", LogicPortType.EVENT).setting(new LogicSetting("tag",
                                LogicSettingKind.TEXT, 0, 0, 0, List.of(), false, "gui.gametest.logic.setting.tag"))
                        .behaviour(context -> {
                            if (context.fired("in")) {
                                if (leaks(context)) {
                                    DONE.merge(context.text("tag") + NODE_LEAK, 1, Integer::sum);
                                }
                                context.act(new Mark(context.text("tag")));
                            }
                        }).build());
        static final LogicNodeType BREAKS = LogicRegistry.register(LogicNodeType.builder("gametest", "gametest:breaks")
                .category(LogicCategory.CHECK).requiredInput("in", LogicPortType.EVENT).behaviour(context -> {
                    if (context.fired("in")) {
                        throw new IllegalStateException("broken on purpose");
                    }
                }).build());

        /** Loads the class, which registers the types; called during mod construction. */
        static void init() {
        }
    }

    /** The kinds of the actions the controller recorded, with {@code would } before a simulated one. */
    private static List<String> recorded(LogicControllerBlockEntity entity) {
        List<String> kinds = new ArrayList<>();
        for (LogicAction action : entity.worker().actions()) {
            kinds.add((action.simulated() ? "would " : "") + action.kind().name().toLowerCase(Locale.ROOT));
        }
        return kinds;
    }

    /**
     * An addon's action node goes through the controller's checks: it is carried out after a run without error, charged
     * its action points, recorded like Storage's actions and handed only the controller's action service
     * ({@code real}); a simulating rule records it and only says so on the node ({@code simulated}); a run in which
     * another node fails does nothing it asked for ({@code failed}). On a secured network it runs only when the rule's
     * owner has the logic level there ({@code allowed}); with less the node says why, while Storage's own notice in the
     * same run still goes out ({@code denied}).
     */
    private static void addonAction(GameTestHelper helper, String mode) {
        String tag = mode + "@" + helper.absolutePos(BlockPos.ZERO).toShortString();
        Marker.DONE.remove(tag);
        Marker.DONE.remove(tag + Marker.LEAK);
        Marker.DONE.remove(tag + Marker.NODE_LEAK);
        LogicControllerBlockEntity entity = setUp(helper, "la_addon_" + mode);
        boolean secured = mode.equals("denied") || mode.equals("allowed");
        if (secured) {
            // A test player has a new id each time: the rule names the controller's owner itself.
            ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "lao_" + mode);
            entity.setOwner(OwnerRecord.of(owner));
            BlockPos core = NetworkGameTests.at(1);
            // The network is another player's: an unowned network's rules let anyone edit.
            NetworkGameTests.controllerEntity(helper, core)
                    .setOwner(OwnerRecord.of(NetworkGameTests.player(helper.getLevel(), "lan_" + mode)));
            ControllerClusterGameTests.expansion(helper, core.above(), ExpansionContent.SECURITY_MODULE);
            NetworkGameTests.controllerEntity(helper, core)
                    .setSecurity(SecuritySettings.DEFAULT.withPlayer(owner.getUUID(), owner.getGameProfile().getName(),
                            mode.equals("denied") ? AccessLevel.CRAFT : AccessLevel.LOGIC));
        }
        LogicControllerGameTests.Graph graph = new LogicControllerGameTests.Graph()
                .node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, NodeTypes.byId(Marker.TYPE.id()).orElseThrow(), s -> s.withText("tag", tag))
                .wire(1, "changed", 2, "in");
        if (mode.equals("failed")) {
            graph.node(3, NodeTypes.byId(Marker.BREAKS.id()).orElseThrow(), s -> s).wire(1, "changed", 3, "in");
        }
        if (secured) {
            graph.node(3, StorageActions.NOTIFY, s -> s.withText("text", "storage").withFlag("toast", false)).wire(1,
                    "changed", 3, "do");
        }
        LogicGraph<LogicKey> built = graph.build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenWaitUntil(() -> helper.assertTrue(
                        !secured || NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).secured(),
                        "the security module is not active yet"))
                .thenExecute(() -> entity.worker().setGraph(0, "Addon action", built))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> {
                    if (mode.equals("simulated")) {
                        entity.worker().setSimulate(0, true);
                    }
                    Marker.DONE.remove(tag);
                    pulse(helper);
                }).thenWaitUntil(() -> {
                    if (mode.equals("failed")) {
                        helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.PAUSED, "paused");
                    } else {
                        helper.assertTrue(evaluator(entity).trace().find(2) >= 0 || Marker.DONE.containsKey(tag),
                                "the marker ran");
                    }
                }).thenIdle(3).thenExecute(() -> {
                    int done = Marker.DONE.getOrDefault(tag, 0);
                    helper.assertValueEqual(Marker.DONE.getOrDefault(tag + Marker.NODE_LEAK, 0), 0,
                            "the node got the action service or the worker while the rule evaluated");
                    switch (mode) {
                        case "real" -> {
                            helper.assertValueEqual(done, 1, "carried out once");
                            helper.assertTrue(entity.worker().lastActionPoints(0) >= 5, "charged its points");
                            helper.assertValueEqual(recorded(entity), List.of("addon"), "recorded");
                            helper.assertValueEqual(entity.worker().actions().get(0).text(), Marker.TYPE.nameKey(),
                                    "recorded with its node's name");
                            helper.assertValueEqual(Marker.DONE.getOrDefault(tag + Marker.LEAK, 0), 0,
                                    "the action reached more of the controller than its action service");
                            helper.assertTrue(entity.worker().service(ActionHost.class).isPresent(), "action service");
                            helper.assertTrue(
                                    !(entity.worker().service(ActionHost.class).orElseThrow() instanceof LogicWorker),
                                    "the action service is the worker");
                            helper.assertTrue(entity.worker().readService(ActionHost.class).isEmpty(),
                                    "nodes get the action service");
                            helper.assertTrue(
                                    entity.worker().readService(CraftLookup.class).<Object>map(crafts -> crafts)
                                            .filter(crafts -> !(crafts instanceof LogicWorker)).isPresent(),
                                    "craft lookup");
                            helper.assertTrue(entity.worker().service(LogicWorker.class).isEmpty(),
                                    "the worker itself");
                            helper.assertTrue(entity.worker().service(Object.class).isEmpty(), "any object");
                        }
                        case "simulated" -> {
                            helper.assertValueEqual(done, 0, "not carried out while simulating");
                            helper.assertValueEqual(why(entity, 2), LogicLang.WHY_SIMULATED, "the why line");
                            helper.assertValueEqual(recorded(entity), List.of("would addon"), "recorded as simulated");
                        }
                        case "denied" -> {
                            helper.assertValueEqual(done, 0, "not carried out without the logic level");
                            helper.assertValueEqual(why(entity, 2), StorageActions.WHY_ADDON_DENIED, "the why line");
                            helper.assertTrue(recorded(entity).contains("notify"), "Storage's notice still went out");
                        }
                        case "allowed" -> {
                            helper.assertValueEqual(done, 1,
                                    "carried out with the logic level; why: " + why(entity, 2));
                            helper.assertTrue(recorded(entity).contains("notify"), "Storage's notice");
                        }
                        default -> helper.assertValueEqual(done, 0, "nothing of the failed run");
                    }
                    Marker.DONE.remove(tag);
                    Marker.DONE.remove(tag + Marker.LEAK);
                }).thenSucceed();
    }

    /**
     * An addon's behaviour node runs in a controller's rule between Storage's own behaviour nodes: the cobblestone
     * count (Storage's item count) goes through the addon's doubler into a compare, and the notice comes once twice the
     * count passes the limit, with the rule still running.
     */
    private static void addonBehaviourNode(GameTestHelper helper) {
        NodeType doubler = NodeTypes.byId(Doubler.TYPE.id()).orElseThrow();
        LogicControllerBlockEntity entity = setUp(helper, "la_addon_node");
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ITEM_COUNT, s -> s.withItem("item", LogicKey.of(COBBLE))).node(2, doubler, s -> s)
                .node(3, NodeTypes.COMPARE, s -> s.withText("mode", "above").withNumber("threshold", 9))
                .node(4, StorageActions.NOTIFY, s -> s.withText("text", "doubled").withFlag("toast", false))
                .wire(1, "count", 2, "value").wire(2, "twice", 3, "value").wire(3, "turned_yes", 4, "do").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Addon rule", graph))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().actions().size(), 0, "nothing before the items");
                    NetworkGameTests.insert(network(helper, entity), COBBLE, 4);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().actions().size(), 0, "8 is not above 9");
                    NetworkGameTests.insert(network(helper, entity), COBBLE, 1);
                }).thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), 1, "the notice"))
                .thenExecute(
                        () -> helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.RUNNING, "status"))
                .thenSucceed();
    }

    /** What {@link LogicEvents} told, per controller position: {@code notice:<rule>:<text>} and {@code ran:<rule>}. */
    private static final Map<BlockPos, List<String>> HEARD = new ConcurrentHashMap<>();
    private static final LogicEvents.Listener HEARING = new LogicEvents.Listener() {
        @Override
        public boolean wantsRuns() {
            return true;
        }

        @Override
        public void ruleRan(ServerLevel level, BlockPos pos, String rule, int index, int cost, int actions,
                boolean simulated, long gameTime) {
            HEARD.computeIfAbsent(pos, p -> new CopyOnWriteArrayList<>()).add("ran:" + rule);
        }

        @Override
        public void notice(ServerLevel level, BlockPos pos, String rule, String text, int channels, UUID team) {
            HEARD.computeIfAbsent(pos, p -> new CopyOnWriteArrayList<>()).add("notice:" + rule + ":" + text);
        }
    };

    /**
     * A script node type (registered as KubeJS's {@code registerNodeTypes} would, with a Java callback) runs in a
     * controller's graph: its first trigger passes on to a notice, which the logic events hear with the rule's name, as
     * they hear every run. Its second trigger throws: the graph pauses with the script's message on the node and
     * nothing of that run is carried out.
     */
    private static void scriptNode(GameTestHelper helper) {
        LogicEvents.setListener(HEARING);
        NodeType relay = Relay.TYPE;
        LogicControllerBlockEntity entity = setUp(helper, "la_script");
        BlockPos pos = entity.getBlockPos();
        HEARD.remove(pos);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, relay, s -> s)
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "relayed").withFlag("toast", false))
                .wire(1, "changed", 2, "in").wire(2, "out", 3, "do").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Relay rule", graph))
                .thenWaitUntil(() -> ran(helper, entity)).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), 1, "the notice"))
                .thenExecute(() -> {
                    List<String> heard = HEARD.getOrDefault(pos, List.of());
                    helper.assertTrue(heard.contains("notice:Relay rule:relayed"), "heard the notice: " + heard);
                    helper.assertTrue(heard.contains("ran:Relay rule"), "heard the run: " + heard);
                    helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.RUNNING, "status");
                    pulse(helper);
                }).thenWaitUntil(() -> helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.PAUSED,
                        "status after the script failed"))
                .thenIdle(3).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().actions().size(), 1, "no second notice");
                    List<GraphError> errors = entity.worker().errors(0);
                    helper.assertValueEqual(errors.size(), 1, "errors");
                    helper.assertValueEqual(errors.getFirst().node(), 2, "on the script node");
                    helper.assertValueEqual(errors.getFirst().key(), LogicLang.SCRIPT_FAILED, "key");
                    helper.assertValueEqual(errors.getFirst().arg(), "second trigger", "the script's message");
                    HEARD.remove(pos);
                    // The batch teardown removes it too, should the test fail before this.
                    LogicEvents.setListener(null);
                }).thenSucceed();
    }

    /**
     * {@link #scriptNode} with the real KubeJS: the startup script's {@code registerNodeTypes} registered
     * {@code kjs_gametest:relay} (KubeJS runs it in its own constructor; the registry stays open until Lib's common
     * setup), and the server script's {@code ruleRan} and {@code notice} listeners hear the rule. The script's second
     * trigger throws: the graph pauses with the error on the script node.
     */
    private static void kubeJsScriptNode(GameTestHelper helper) {
        NodeType relay = ScriptNodes.byId("kjs_gametest:relay")
                .orElseThrow(() -> new GameTestAssertException("the startup script registered no relay node"));
        LogicControllerBlockEntity entity = setUp(helper, "la_kubejs");
        String rule = "KubeJS rule " + entity.getBlockPos().asLong();
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, relay, s -> s)
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "relayed").withFlag("toast", false))
                .wire(1, "changed", 2, "in").wire(2, "out", 3, "do").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, rule, graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), 1, "the notice"))
                .thenWaitUntil(() -> {
                    List<String> heard = KubeJsProbe.lines();
                    helper.assertTrue(heard.contains("notice:" + rule + ":relayed"), "the script heard the notice");
                    helper.assertTrue(heard.contains("ran:" + rule), "the script heard the run");
                }).thenExecute(() -> pulse(helper))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.PAUSED,
                        "status after the script threw"))
                .thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().actions().size(), 1, "no second notice");
                    List<GraphError> errors = entity.worker().errors(0);
                    helper.assertValueEqual(errors.size(), 1, "errors");
                    helper.assertValueEqual(errors.getFirst().node(), 2, "on the script node");
                    helper.assertValueEqual(errors.getFirst().key(), LogicLang.SCRIPT_FAILED, "key");
                    helper.assertTrue(errors.getFirst().arg().contains("second trigger"),
                            "the script's message: " + errors.getFirst().arg());
                }).thenSucceed();
    }

    /**
     * The owner's team is cached: repeated lookups (every graph run) ask Lib's team sources once, and a team change a
     * team mod reports ({@link FakeTeams}) asks again and applies the new team; leaving puts the owner alone.
     */
    private static void teamSourceCached(GameTestHelper helper) {
        OwnerRecord owner = OwnerRecord.of(NetworkGameTests.player(helper.getLevel(), "la_team_cached"));
        UUID id = owner.owner();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        FakeTeams.join(id, first);
        FakeTeams.LOOKUPS.remove(id);
        for (int i = 0; i < 5; i++) {
            helper.assertValueEqual(TeamBudget.team(helper.getLevel(), owner), first, "the team");
        }
        helper.assertValueEqual(FakeTeams.LOOKUPS.getOrDefault(id, 0), 1, "lookups for five runs");
        FakeTeams.join(id, second);
        helper.assertValueEqual(TeamBudget.team(helper.getLevel(), owner), second, "the team after a change");
        helper.assertValueEqual(FakeTeams.LOOKUPS.getOrDefault(id, 0), 2, "lookups after a change");
        FakeTeams.leave(id);
        helper.assertValueEqual(TeamBudget.team(helper.getLevel(), owner), Teams.soloTeam(id),
                "the team after leaving");
        FakeTeams.LOOKUPS.remove(id);
        helper.succeed();
    }

    /**
     * A team mod's team (FTB Teams through Lib's {@code compat.ftbteams}; here {@link FakeTeams}) decides the logic
     * team: the owner and a teammate in its team share it and both get a team toast, a player in no team keeps their
     * own (the research-team fallback) and gets nothing, and the run is charged to the team. The fake is installed for
     * the whole run and answers only for this test's players, so tests running beside it see no team mod.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel is the way to put a player on the player list
    private static void teamSource(GameTestHelper helper) {
        NoticeDelivery.setSender(RECORDER);
        ServerPlayer owner = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ServerPlayer teammate = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ServerPlayer outsider = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        UUID team = UUID.randomUUID();
        FakeTeams.join(owner.getUUID(), team);
        FakeTeams.join(teammate.getUUID(), team);
        LogicControllerBlockEntity entity = setUp(helper, "la_team_source");
        entity.setOwner(OwnerRecord.of(owner));
        helper.assertValueEqual(TeamBudget.team(helper.getLevel(), entity), team, "the controller's team");
        helper.assertValueEqual(TeamBudget.team(helper.getLevel(), OwnerRecord.of(teammate)), team, "teammate's team");
        helper.assertValueEqual(TeamBudget.team(helper.getLevel(), OwnerRecord.of(outsider)),
                Teams.soloTeam(outsider.getUUID()), "the outsider's team");
        String text = "pump on";
        String expected = "toast:" + text;
        LogicGraph<LogicKey> graph = onPulse(StorageActions.NOTIFY,
                s -> s.withText("text", text).withFlag("log", false).withFlag("toast", true).withFlag("chat", false));
        long[] before = new long[1];
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Team", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenExecute(() -> {
                    before[0] = TeamBudget.total(team);
                    pulse(helper);
                })
                .thenWaitUntil(() -> helper.assertValueEqual(received(teammate), List.of(expected), "the teammate got"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(received(owner), List.of(expected), "the owner got");
                    helper.assertValueEqual(received(outsider), List.of(), "the outsider got");
                    helper.assertTrue(TeamBudget.total(team) > before[0], "the run was not charged to the team");
                    FakeTeams.leave(owner.getUUID());
                    FakeTeams.leave(teammate.getUUID());
                    helper.getLevel().getServer().getPlayerList().remove(owner);
                    helper.getLevel().getServer().getPlayerList().remove(teammate);
                    helper.getLevel().getServer().getPlayerList().remove(outsider);
                }).thenSucceed();
    }

    /**
     * The terminal's network log tab: the network's owner gets the log's lines through an open terminal; a player the
     * security module gives no access gets nothing.
     */
    private static void terminalLog(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "la_terminal_log");
        BlockPos core = NetworkGameTests.at(1);
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "la_log_owner");
        ServerPlayer stranger = NetworkGameTests.player(helper.getLevel(), "la_log_stranger");
        NetworkGameTests.controllerEntity(helper, core).setOwner(OwnerRecord.of(owner));
        ControllerClusterGameTests.expansion(helper, core.above(), ExpansionContent.SECURITY_MODULE);
        NetworkGameTests.controllerEntity(helper, core).setSecurity(SecuritySettings.DEFAULT
                .withPlayer(stranger.getUUID(), stranger.getGameProfile().getName(), AccessLevel.NONE));
        helper.setBlock(PORT, TerminalContent.TERMINAL.get());
        List<CustomPacketPayload> toOwner = new ArrayList<>();
        List<CustomPacketPayload> toStranger = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper
                                .assertTrue(
                                        GameTestHelpers.getBlockEntity(helper, PORT, TerminalBlockEntity.class)
                                                .network() == network(helper, entity),
                                        "the terminal is not in the network"))
                .thenExecute(() -> {
                    network(helper, entity).notices().post(new NetworkNotices.Notice(1, "", "pump stopped", ""));
                    helper.assertTrue(NetworkLogPayloads.answer(terminalSession(helper, owner, toOwner, 51)),
                            "the owner's answer");
                    helper.assertValueEqual(toOwner.size(), 1, "payloads to the owner");
                    NetworkLogPayloads.Log log = (NetworkLogPayloads.Log) toOwner.getFirst();
                    helper.assertValueEqual(log.containerId(), 51, "container id");
                    helper.assertValueEqual(log.lines().size(), 1, "lines");
                    helper.assertValueEqual(log.lines().getFirst().line().getString(), "pump stopped", "line");
                    helper.assertFalse(NetworkLogPayloads.answer(terminalSession(helper, stranger, toStranger, 52)),
                            "the stranger's answer");
                    helper.assertValueEqual(toStranger.size(), 0, "payloads to the stranger");
                }).thenSucceed();
    }

    private static CraftingSession terminalSession(GameTestHelper helper, ServerPlayer player,
            List<CustomPacketPayload> sent, int containerId) {
        TerminalMenu menu = TerminalMenu.server(containerId, player.getInventory(),
                GameTestHelpers.getBlockEntity(helper, PORT, TerminalBlockEntity.class), update -> {
                }, sent::add);
        player.containerMenu = menu;
        return Objects.requireNonNull(menu.crafting());
    }

    // ---- triggers

    /** A counter (node 2) counting events of node 1. */
    private static LogicGraph<LogicKey> counting(NodeType trigger, String output,
            UnaryOperator<NodeSettings<LogicKey>> settings) {
        return new LogicControllerGameTests.Graph().node(1, trigger, settings).node(2, NodeTypes.COUNTER, s -> s)
                .wire(1, output, 2, "up").build();
    }

    private static long counted(LogicControllerBlockEntity entity) {
        LogicEvaluator<LogicKey> evaluator = evaluator(entity);
        return evaluator.value(evaluator.graph().slot(2, "count"));
    }

    /**
     * Redstone placed next to the test drive labelled "door" fires once, without other triggers; a block placed
     * elsewhere does not.
     */
    private static void redstoneIntoLabel(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "lt_redstone");
        TestStorage.TestDevice drive = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(2),
                TestStorage.TestDevice.class);
        drive.setLabel(DeviceLabel.of("door", null));
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Door",
                        counting(NodeTypes.REDSTONE_CHANGES, "changed", s -> s.withText("label", "door"))))
                .thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> {
                    runs[0] = entity.worker().runs();
                    helper.setBlock(NetworkGameTests.at(8), Blocks.REDSTONE_BLOCK);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().runs(), runs[0], "runs for a block elsewhere");
                    helper.setBlock(NetworkGameTests.at(2).north(), Blocks.REDSTONE_BLOCK);
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "fired")).thenIdle(10)
                .thenExecute(() -> helper.assertValueEqual(counted(entity), 1L, "fired once")).thenSucceed();
    }

    /**
     * A port placed with the label "pumps" fires "added" once; relabelling the test drive "pumps" fires it again;
     * breaking the port fires "removed" once.
     */
    private static void labelDevices(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "lt_devices");
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.LABEL_DEVICES, s -> s.withText("label", "pumps"))
                .node(2, NodeTypes.COUNTER, s -> s).node(3, NodeTypes.COUNTER, s -> s).wire(1, "added", 2, "up")
                .wire(1, "removed", 3, "up").build();
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Pumps", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "nothing at the start");
                    port(helper, PortMode.IMPORT, "pumps");
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "added"))
                .thenExecute(() -> GameTestHelpers
                        .getBlockEntity(helper, NetworkGameTests.at(2), TestStorage.TestDevice.class)
                        .setLabel(DeviceLabel.of("Pumps", null)))
                .thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 2L, "relabelled"))
                .thenExecute(() -> helper.setBlock(PORT, Blocks.AIR)).thenWaitUntil(() -> {
                    LogicEvaluator<LogicKey> evaluator = evaluator(entity);
                    helper.assertValueEqual(evaluator.value(evaluator.graph().slot(3, "count")), 1L, "removed");
                }).thenIdle(10).thenExecute(() -> {
                    LogicEvaluator<LogicKey> evaluator = evaluator(entity);
                    helper.assertValueEqual(evaluator.value(evaluator.graph().slot(3, "count")), 1L, "removed once");
                    helper.assertValueEqual(counted(entity), 2L, "added twice in all");
                }).thenSucceed();
    }

    /** Filling a drive's only cell fires "a cell filled" once; more inserts, refused, fire nothing. */
    private static void cellFull(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "lt_full");
        DriveBlockEntity drive = CellGameTests.drive(helper, PORT);
        drive.insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 1));
        drive.setLabel(DeviceLabel.of("bank", null));
        helper.startSequence().thenWaitUntil(() -> {
            network(helper, entity);
            CellGameTests.mounted(helper, drive, 0);
        }).thenExecute(() -> entity.worker().setGraph(0, "Full",
                counting(StorageNodes.STORAGE_FULL, "filled", s -> s.withText("label", "bank"))))
                .thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "nothing full yet");
                    NetworkGameTests.insert(network(helper, entity), COBBLE, 100);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "a cell with room");
                    // Far more than one cell holds: the test drive at x 2 is not labelled, the cell fills.
                    for (int i = 0; i < 64 && drive.fullCells() == 0; i++) {
                        try (Transaction transaction = Transaction.openRoot()) {
                            CellGameTests.mounted(helper, drive, 0).insert(COBBLE, 1_000_000, transaction);
                            transaction.commit();
                        }
                    }
                    helper.assertValueEqual(drive.fullCells(), 1, "full cells");
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "fired")).thenIdle(10)
                .thenExecute(() -> helper.assertValueEqual(counted(entity), 1L, "fired once")).thenSucceed();
    }

    /**
     * A bulk drive labelled "bank" filled to one below its cap fires nothing; the last item fires "a cell filled" once.
     * Taking one out and putting it back fires it once more.
     */
    private static void bulkDriveFull(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "lt_bulk_full");
        BulkDriveBlockEntity bulk = BulkDriveGameTests.drive(helper, PORT);
        bulk.setLabel(DeviceLabel.of("bank", null));
        long max = StorageServerConfig.BULK_DRIVE_MAX_COUNT.getAsLong();
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertTrue(bulk.network() != null && bulk.network() == network(helper, entity),
                                "the bulk drive is not in the network"))
                .thenExecute(() -> entity.worker().setGraph(0, "Bulk full",
                        counting(StorageNodes.STORAGE_FULL, "filled", s -> s.withText("label", "bank"))))
                .thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "an empty drive");
                    helper.assertValueEqual(bulkMove(bulk, max - 1, true), max - 1, "filled to one below the cap");
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "a drive with room for one");
                    bulkMove(bulk, 1, true);
                    helper.assertTrue(bulk.isFull(), "the drive is not full");
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "fired")).thenIdle(10)
                .thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 1L, "fired once");
                    bulkMove(bulk, 1, false);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 1L, "room again fires nothing");
                    bulkMove(bulk, 1, true);
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 2L, "full again")).thenIdle(10)
                .thenExecute(() -> helper.assertValueEqual(counted(entity), 2L, "full again, once")).thenSucceed();
    }

    private static long bulkMove(BulkDriveBlockEntity bulk, long amount, boolean in) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = in
                    ? bulk.store().insert(COBBLE, amount, transaction)
                    : bulk.store().extract(COBBLE, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /**
     * A storage chest faced by the port labelled "bank" (switched off, so it moves nothing) fires "a cell filled" once
     * when its last free slot is taken, not before; emptying a slot and filling it again fires once more.
     */
    private static void storageChestFull(GameTestHelper helper) {
        LogicControllerBlockEntity entity = setUp(helper, "lt_chest_full");
        PortBlockEntity port = port(helper, PortMode.IMPORT, "bank");
        port.setSwitchedOff(true);
        helper.setBlock(CHEST, StorageChestContent.STORAGE_CHEST.get());
        StorageChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, CHEST, StorageChestBlockEntity.class);
        int stacks = StorageChestBlockEntity.SLOTS - 1;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(port.network() == network(helper, entity),
                        "the port is not in the network"))
                .thenExecute(() -> entity.worker().setGraph(0, "Chest full",
                        counting(StorageNodes.STORAGE_FULL, "filled", s -> s.withText("label", "bank"))))
                .thenWaitUntil(() -> ran(helper, entity)).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "an empty chest");
                    helper.assertValueEqual(chestMove(chest, COBBLE, stacks * 64L, true), stacks * 64L,
                            "all slots but one");
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 0L, "a chest with a free slot");
                    chestMove(chest, StorageKeys.of(ItemKey.of(Items.DIRT)), 1, true);
                    helper.assertTrue(chest.isFull(), "the chest is not full");
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "fired")).thenIdle(10)
                .thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 1L, "fired once");
                    chestMove(chest, StorageKeys.of(ItemKey.of(Items.DIRT)), 1, false);
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 1L, "a free slot again fires nothing");
                    chestMove(chest, StorageKeys.of(ItemKey.of(Items.DIRT)), 1, true);
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 2L, "full again")).thenIdle(10)
                .thenExecute(() -> helper.assertValueEqual(counted(entity), 2L, "full again, once")).thenSucceed();
    }

    private static long chestMove(StorageChestBlockEntity chest, StoredKey<?> key, long amount, boolean in) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = in ? chest.insert(key, amount, transaction) : chest.extract(key, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /**
     * Three more devices on the tier-1 cable of the test drive labelled "busy" fill its route past 50 % of its channels
     * (M7N): "overloaded" fires once, and the graph sees the load fall back once they are gone, without new events.
     */
    private static void linkOverloaded(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.cables(helper, 2, 2, CableContent.STORAGE_CABLE_TIER_1.type().get());
        TestStorage.TestDevice busy = NetworkGameTests.device(helper, NetworkGameTests.at(3));
        busy.setLabel(DeviceLabel.of("busy", null));
        helper.setBlock(NetworkGameTests.at(4), LogicContent.CONTROLLER.get());
        NetworkGameTests.power(helper, controller, 1_000_000);
        LogicControllerBlockEntity entity = LogicControllerGameTests.entity(helper, NetworkGameTests.at(4));
        entity.setOwner(OwnerRecord.of(NetworkGameTests.player(helper.getLevel(), "lt_load")));
        long[] taskRuns = new long[1];
        LogicGraph<LogicKey> graph = counting(StorageNodes.LINK_OVERLOADED, "overloaded",
                s -> s.withText("label", "busy").withNumber("threshold", 50).withNumber("switch_back", 30));
        List<BlockPos> more = List.of(new BlockPos(2, 1, 0), new BlockPos(2, 1, 2), new BlockPos(2, 2, 1));
        helper.startSequence().thenWaitUntil(() -> network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Load", graph)).thenWaitUntil(() -> ran(helper, entity))
                .thenIdle(5).thenExecute(() -> {
                    // The drive and the logic controller behind it use 2 of the cable's 8 channels (25 %).
                    helper.assertValueEqual(counted(entity), 0L, "idle link");
                    for (BlockPos pos : more) {
                        NetworkGameTests.device(helper, pos);
                    }
                }).thenWaitUntil(() -> helper.assertValueEqual(counted(entity), 1L, "fired")).thenExecute(() -> {
                    for (BlockPos pos : more) {
                        helper.destroyBlock(pos);
                    }
                }).thenWaitUntil(() -> {
                    LogicEvaluator<LogicKey> evaluator = evaluator(entity);
                    helper.assertValueEqual(evaluator.value(evaluator.graph().slot(1, "over")), 0L, "drained");
                }).thenExecute(() -> {
                    helper.assertValueEqual(counted(entity), 1L, "fired once");
                    // The look that saw it drop may wake the task once more; after that it sleeps.
                }).thenIdle(5).thenExecute(() -> taskRuns[0] = entity.worker().taskRuns())
                .thenIdle(4 * StorageServerConfig.CONDITION_MIN_INTERVAL.getAsInt())
                // Below the limit the load is not looked at again: the controller's task sleeps.
                .thenExecute(() -> helper.assertValueEqual(entity.worker().taskRuns(), taskRuns[0],
                        "task runs once the load drained"))
                .thenSucceed();
    }
}
