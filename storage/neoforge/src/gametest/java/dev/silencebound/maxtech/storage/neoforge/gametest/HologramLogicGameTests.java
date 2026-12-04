package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.GraphError;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorPages;
import dev.silencebound.maxtech.storage.hologram.ProjectorRules;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicWorker;
import dev.silencebound.maxtech.storage.logic.nodes.ActionHost;
import dev.silencebound.maxtech.storage.logic.nodes.HologramActions;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkNames;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.hologram.ProjectionStyle;
import dev.silencebound.maxtech.storage.hologram.ProjectorClicks;
import dev.silencebound.maxtech.storage.hologram.ProjectorSettings;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.nodes.HologramEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Hologram logic actions in a real controller: each node changes what a labelled projector shows (shown, page, tone,
 * text, item, chart values); a label naming another network is refused both by the compiler and at run time; at most
 * {@code holograms.logicUpdatesPerSecond} changes reach a panel per second, the newest winning; nothing runs while
 * nothing changes; the rules' content and the pages survive a save. Network A is
 * {@link LogicControllerGameTests#setUp}'s, with a projector labelled "holo" at x 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class HologramLogicGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final String LABEL = "holo";
    /** {@code holograms.logicUpdatesPerSecond} in both presets: 4, so one change every 5 ticks. */
    private static final int GAP = 5;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("holo_logic_show_hide", HologramLogicGameTests::showHide);
        register("holo_logic_page", HologramLogicGameTests::page);
        register("holo_logic_tone", HologramLogicGameTests::tone);
        register("holo_logic_text", HologramLogicGameTests::text);
        register("holo_logic_item", HologramLogicGameTests::item);
        register("holo_logic_chart", HologramLogicGameTests::chart);
        register("holo_logic_other_network_refused", HologramLogicGameTests::otherNetwork);
        register("holo_logic_rate_cap", HologramLogicGameTests::rateCap);
        register("holo_logic_idle_no_work", HologramLogicGameTests::idle);
        register("holo_logic_saves", HologramLogicGameTests::saves);
        register("holo_logic_button_clicked", HologramLogicGameTests::clicked);
        register("holo_logic_press_level", HologramLogicGameTests::pressLevel);
        register("holo_logic_label_mismatch", HologramLogicGameTests::labelMismatch);
        register("holo_logic_hidden_no_clicks", HologramLogicGameTests::hiddenNoClicks);
        register("holo_logic_set_denied", HologramLogicGameTests::setDenied);
        register("holo_logic_player_near", HologramLogicGameTests::playerNear);
    }

    private HologramLogicGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("holo_logic"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 300);
        }
    }

    // ---- helpers

    /** A projector labelled "holo" on network A, at x 4. */
    private static HologramProjectorBlockEntity projector(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = HologramGameTests.projector(helper, NetworkGameTests.at(4),
                ProjectorContent.BASIC.get(), Direction.NORTH);
        projector.setLabel(DeviceLabel.of(LABEL, null));
        return projector;
    }

    /** "Redstone into the controller changes" does {@code action} (node 2) on "holo". */
    private static LogicGraph<LogicKey> onRedstone(NodeType action, UnaryOperator<NodeSettings<LogicKey>> settings) {
        return new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, action, s -> settings.apply(s.withText("label", LABEL))).wire(1, "changed", 2, "do").build();
    }

    private static void toggle(GameTestHelper helper) {
        BlockPos top = NetworkGameTests.at(3).above();
        helper.setBlock(top, helper.getBlockState(top).is(Blocks.REDSTONE_BLOCK) ? Blocks.AIR : Blocks.REDSTONE_BLOCK);
    }

    private static LogicEvaluator<LogicKey> evaluator(LogicControllerBlockEntity entity) {
        if (entity.worker().size() == 0) {
            throw new GameTestAssertException("no graph yet");
        }
        return entity.worker().evaluator(0).orElseThrow(() -> new GameTestAssertException("graph 0 is paused"));
    }

    /** Sets {@code graph} as graph 0 once the network is up, toggles the redstone and waits for {@code done}. */
    private static void runOnRedstone(GameTestHelper helper, LogicGraph<LogicKey> graph, Runnable done) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "hl_" + helper.getTick());
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Holo", graph))
                .thenWaitUntil(() -> helper.assertTrue(evaluator(entity).runs() > 0, "graph 0 has not run yet"))
                .thenExecute(() -> toggle(helper)).thenWaitUntil(done).thenSucceed();
    }

    // ---- the nodes

    /** "Show" follows the controller's redstone: hidden without, shown with; a hidden panel takes no clicks. */
    private static void showHide(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "hl_show");
        HologramProjectorBlockEntity projector = projector(helper);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_STRENGTH, s -> s)
                .node(2, HologramActions.SHOW_HIDE, s -> s.withText("label", LABEL)).wire(1, "powered", 2, "show")
                .build();
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Holo", graph))
                .thenWaitUntil(() -> helper.assertTrue(projector.rules().hidden(), "hidden without redstone"))
                .thenExecute(() -> {
                    helper.assertFalse(projector.shown(), "a hidden panel is not shown");
                    toggle(helper);
                }).thenWaitUntil(() -> helper.assertFalse(projector.rules().hidden(), "shown with redstone"))
                .thenSucceed();
    }

    /** Set page shows page 3 of three: the projector's display settings are that page's. */
    private static void page(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper);
        DisplaySettings third = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TEXT).withText("Third");
        projector.applyPages(
                new ProjectorPages(List.of(DisplaySettings.DEFAULT, DisplaySettings.DEFAULT.withAccent(2), third), 0));
        runOnRedstone(helper, onRedstone(HologramActions.SET_PAGE, s -> s.withNumber("page", 3)), () -> {
            helper.assertValueEqual(projector.pages().page(), 2, "page");
            helper.assertValueEqual(projector.settings(), third, "the shown settings");
            helper.assertValueEqual(projector.pages().count(), 3, "no page added or lost");
        });
    }

    private static void tone(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper);
        runOnRedstone(helper, onRedstone(HologramActions.SET_TONE, s -> s.withText("tone", "amber")),
                () -> helper.assertValueEqual(projector.rules().content().tone(), ProjectorRules.TONE_AMBER, "tone"));
    }

    /** A text with {value}: the shown page shows it as its text source, the value filled in. */
    private static void text(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper);
        runOnRedstone(helper,
                onRedstone(HologramActions.SET_TEXT, s -> s.withText("text", "Vat {value}%").withNumber("value", 74)),
                () -> {
                    helper.assertValueEqual(projector.settings().source(), DisplaySourceKind.TEXT, "source");
                    helper.assertValueEqual(projector.settings().text(), "Vat 74%", "text");
                });
    }

    private static void item(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper);
        runOnRedstone(helper, onRedstone(HologramActions.SET_ITEM, s -> s.withItem("item", LogicKey.of(COBBLE))),
                () -> helper.assertValueEqual(projector.rules().content().item(), Optional.of(Items.COBBLESTONE),
                        "highlighted item"));
    }

    /** Two number inputs fed by constants give the chart two columns. */
    private static void chart(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, HologramActions.SET_CHART, s -> s.withText("label", LABEL).withNumber(HologramActions.BARS, 2))
                .node(3, NodeTypes.CONSTANT, s -> s.withNumber("value", 5))
                .node(4, NodeTypes.CONSTANT, s -> s.withNumber("value", 10)).wire(1, "changed", 2, "do")
                .wire(3, "value", 2, HologramActions.number(1)).wire(4, "value", 2, HologramActions.number(2)).build();
        runOnRedstone(helper, graph,
                () -> helper.assertValueEqual(projector.rules().content().bars(), List.of(5L, 10L), "chart values"));
    }

    // ---- limits

    /**
     * A projector labelled "holo" on network B, owned by A's owner, so A's rules may read B: a rule naming "holo@B"
     * pauses with the "not on this network" error, and the controller's action service refuses the label even while B
     * is bound for another rule's reads.
     */
    private static void otherNetwork(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "hl_other");
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "hl_other_owner");
        entity.setOwner(OwnerRecord.of(owner));
        BlockPos b = new BlockPos(1, 1, 5);
        helper.setBlock(b, ControllerContent.CONTROLLER.get());
        NetworkGameTests.device(helper, b.east());
        HologramProjectorBlockEntity remote = HologramGameTests.projector(helper, b.east(2),
                ProjectorContent.BASIC.get(), Direction.NORTH);
        remote.setLabel(DeviceLabel.of(LABEL, null));
        ControllerBlockEntity core = NetworkGameTests.controllerEntity(helper, b);
        core.setOwner(OwnerRecord.of(owner));
        core.buffer().receive(1_000_000);
        String name = "hl other B";
        if (core.rename(name) != NetworkNames.Renamed.DONE) {
            throw new GameTestAssertException("network B not renamed");
        }
        LogicGraph<LogicKey> refused = onRedstone(HologramActions.SET_TONE,
                s -> s.withText("label", LABEL + "@" + name).withText("tone", "red"));
        LogicGraph<LogicKey> reads = new LogicControllerGameTests.Graph().node(1, StorageNodes.ITEM_COUNT,
                s -> s.withItem("item", LogicKey.of(COBBLE)).withText("label", "@" + name)).build();
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, entity);
            helper.assertTrue(core.network() != null, "network B is up");
        }).thenExecute(() -> {
            entity.worker().setGraph(0, "Refused", refused);
            entity.worker().setGraph(1, "Reads", reads);
        }).thenWaitUntil(() -> helper.assertValueEqual(entity.worker().remoteState(name),
                Optional.of(LogicWorker.RemoteState.OK), "B bound for the reads")).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.PAUSED, "status");
                    boolean found = false;
                    for (GraphError error : entity.worker().errors(0)) {
                        found |= error.key().equals(LogicLang.NET_NOT_HERE);
                    }
                    helper.assertTrue(found, "not-here error in " + entity.worker().errors(0));
                    @SuppressWarnings("unchecked")
                    ActionHost<LogicKey> host = entity.worker().service(ActionHost.class).orElseThrow();
                    host.setHologram(LABEL + "@" + name, ActionHost.HOLO_SHOW, 0, null, "", new long[0], 0);
                    host.setHologram(LABEL + "@" + name, ActionHost.HOLO_TONE, ProjectorRules.TONE_RED, null, "",
                            new long[0], 0);
                }).thenIdle(GAP + 2).thenExecute(() -> {
                    helper.assertValueEqual(remote.rules().content(), ProjectorRules.Content.NONE,
                            "B's projector unchanged");
                    helper.assertValueEqual(remote.rules().applied(), 0L, "no change applied on B");
                }).thenSucceed();
    }

    /**
     * Three tone changes in one tick: the first shows at once, the others wait and only the newest shows, one gap
     * later, as one more change.
     */
    private static void rateCap(GameTestHelper helper) {
        LogicControllerGameTests.setUp(helper, "hl_rate");
        HologramProjectorBlockEntity projector = projector(helper);
        long[] first = new long[1];
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            ProjectorRules rules = projector.rules();
            rules.tone(ProjectorRules.TONE_TEAL);
            first[0] = helper.getLevel().getGameTime();
            helper.assertValueEqual(rules.content().tone(), ProjectorRules.TONE_TEAL, "the first change at once");
            rules.tone(ProjectorRules.TONE_AMBER);
            rules.tone(ProjectorRules.TONE_RED);
            helper.assertValueEqual(rules.content().tone(), ProjectorRules.TONE_TEAL, "the others wait");
            helper.assertTrue(rules.waiting(), "a change waits");
        }).thenWaitUntil(() -> helper.assertValueEqual(projector.rules().content().tone(), ProjectorRules.TONE_RED,
                "the newest after the gap")).thenExecute(() -> {
                    long waited = helper.getLevel().getGameTime() - first[0];
                    helper.assertTrue(waited >= GAP && waited <= GAP + 2, "shown after the gap: " + waited);
                    helper.assertValueEqual(projector.rules().applied(), 2L, "two changes applied, amber skipped");
                    helper.assertFalse(projector.rules().waiting(), "nothing waits");
                }).thenSucceed();
    }

    /**
     * Once the panel shows what the rule asks, nothing runs: the rule does not run again, the projector's rule task
     * does not run, and no change is applied, however long it stays so.
     */
    private static void idle(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "hl_idle");
        HologramProjectorBlockEntity projector = projector(helper);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_STRENGTH, s -> s)
                .node(2, HologramActions.SHOW_HIDE, s -> s.withText("label", LABEL)).wire(1, "powered", 2, "show")
                .build();
        long[] before = new long[3];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Holo", graph))
                .thenWaitUntil(() -> helper.assertTrue(projector.rules().hidden(), "hidden")).thenIdle(GAP + 5)
                .thenExecute(() -> {
                    before[0] = evaluator(entity).runs();
                    before[1] = projector.rules().taskRuns();
                    before[2] = projector.rules().applied();
                }).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(evaluator(entity).runs(), before[0], "the rule did not run again");
                    helper.assertValueEqual(projector.rules().taskRuns(), before[1], "the rule task did not run");
                    helper.assertValueEqual(projector.rules().applied(), before[2], "no change applied");
                }).thenSucceed();
    }

    /** The lead's rule content and the group's pages survive a save and load, a waiting change included. */
    private static void saves(GameTestHelper helper) {
        LogicControllerGameTests.setUp(helper, "hl_save");
        HologramProjectorBlockEntity projector = projector(helper);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            projector.applyPages(projector.pages().added());
            ProjectorRules rules = projector.rules();
            rules.show(false);
            rules.item(Items.STICK);
            rules.chart(new long[]{3, -1, 7}, 3);
            CompoundTag saved = projector.saveWithoutMetadata(helper.getLevel().registryAccess());
            HologramProjectorBlockEntity loaded = HologramGameTests.projector(helper, NetworkGameTests.at(6).north(),
                    ProjectorContent.BASIC.get(), Direction.NORTH);
            loaded.loadCustomOnly(saved, helper.getLevel().registryAccess());
            helper.assertValueEqual(loaded.pages(), projector.pages(), "pages");
            helper.assertValueEqual(loaded.pages().page(), 1, "the shown page");
            ProjectorRules.Content content = loaded.rules().content();
            helper.assertTrue(content.hidden(), "hidden");
            helper.assertValueEqual(content.item(), Optional.of(Items.STICK), "item, which waited for the gap");
            helper.assertValueEqual(content.bars(), List.of(3L, 0L, 7L), "chart values, negatives at 0");
            helper.assertValueEqual(GameTestHelpers
                    .getBlockEntity(helper, NetworkGameTests.at(4), HologramProjectorBlockEntity.class).pages().count(),
                    2, "two pages");
        }).thenSucceed();
    }

    // ---- events

    /** A button rig: a secured network whose owner and players of fixed levels can press a "holo" button. */
    private record Rig(ServerPlayer owner, ServerPlayer viewer, ServerPlayer crafter, ServerPlayer logician,
            ServerPlayer stranger, BlockPos core, HologramProjectorBlockEntity projector,
            LogicControllerBlockEntity entity, BlockPos pos) {
    }

    private static Rig buttonRig(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int n = level.getRandom().nextInt(100_000);
        ServerPlayer owner = NetworkGameTests.player(level, "hl_rig_owner_" + n);
        ServerPlayer viewer = NetworkGameTests.connectedPlayer(level, "hl_rig_viewer_" + n);
        ServerPlayer crafter = NetworkGameTests.connectedPlayer(level, "hl_rig_crafter_" + n);
        ServerPlayer logician = NetworkGameTests.connectedPlayer(level, "hl_rig_logician_" + n);
        ServerPlayer stranger = NetworkGameTests.connectedPlayer(level, "hl_rig_stranger_" + n);
        BlockPos core = new BlockPos(5, 1, 5);
        helper.setBlock(core, ControllerContent.CONTROLLER.get());
        BlockState controller = helper.getBlockState(core);
        controller.getBlock().setPlacedBy(level, helper.absolutePos(core), controller, owner,
                new ItemStack(ControllerContent.CONTROLLER.item().get()));
        ControllerClusterGameTests.expansion(helper, core.above(), ExpansionContent.SECURITY_MODULE);
        NetworkGameTests.controllerEntity(helper, core)
                .setSecurity(SecuritySettings.DEFAULT
                        .withPlayer(viewer.getUUID(), viewer.getGameProfile().getName(), AccessLevel.VIEW)
                        .withPlayer(crafter.getUUID(), crafter.getGameProfile().getName(), AccessLevel.CRAFT)
                        .withPlayer(logician.getUUID(), logician.getGameProfile().getName(), AccessLevel.LOGIC));
        HologramProjectorBlockEntity projector = HologramGameTests.projector(helper, core.east(),
                ProjectorContent.BASIC.get(), Direction.SOUTH);
        projector.setLabel(DeviceLabel.of(LABEL, null));
        projector.setProjector(projector.projector().withStyle(ProjectionStyle.BUTTON));
        helper.setBlock(core.west(), LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity entity = LogicControllerGameTests.entity(helper, core.west());
        entity.setOwner(OwnerRecord.of(owner));
        return new Rig(owner, viewer, crafter, logician, stranger, core, projector, entity,
                helper.absolutePos(core.east()));
    }

    private static ProjectorClicks.Result press(Rig rig, ServerPlayer player) {
        HologramGameTests.lookAt(player, rig.pos());
        return ProjectorClicks.click(player, rig.pos());
    }

    private static LogicGraph<LogicKey> buttonCounter(String label) {
        return new LogicControllerGameTests.Graph()
                .node(1, HologramEvents.HOLOGRAM_CLICKED, s -> s.withText("label", label))
                .node(2, NodeTypes.COUNTER, s -> s).wire(1, HologramEvents.CLICKED, 2, "up").build();
    }

    /** Starts {@code rig}'s network and sets {@code graph}; {@code steps} run 10 ticks apart once the graph has run. */
    private static void startRig(GameTestHelper helper, Rig rig, boolean lit, LogicGraph<LogicKey> graph,
            Runnable... steps) {
        var sequence = helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, rig.core(), 1_000_000))
                .thenWaitUntil(() -> helper.assertTrue(rig.projector().lit() || !lit, "lit"))
                .thenExecute(() -> rig.entity().worker().setGraph(0, "Button", graph))
                .thenWaitUntil(() -> helper.assertTrue(evaluator(rig.entity()).runs() > 0, "graph 0 has not run yet"));
        for (Runnable step : steps) {
            sequence = sequence.thenExecute(step).thenIdle(10);
        }
        sequence.thenSucceed();
    }

    /**
     * The press level: with the default (craft) a viewer is refused and fires nothing, a crafter fires, a stranger is
     * refused; raised to logic the crafter is refused and the logician fires.
     */
    private static void pressLevel(GameTestHelper helper) {
        Rig rig = buttonRig(helper);
        helper.assertValueEqual(rig.projector().projector().pressLevel(), AccessLevel.CRAFT, "default press level");
        startRig(helper, rig, true, buttonCounter(LABEL), () -> {
            helper.assertValueEqual(press(rig, rig.viewer()), ProjectorClicks.Result.DENIED, "a viewer is refused");
            helper.assertValueEqual(press(rig, rig.stranger()), ProjectorClicks.Result.DENIED, "a stranger is refused");
        }, () -> {
            helper.assertValueEqual(value(rig.entity(), 2, "count"), 0L, "refused presses fire nothing");
            helper.assertValueEqual(press(rig, rig.crafter()), ProjectorClicks.Result.PRESSED, "a crafter presses");
        }, () -> {
            helper.assertValueEqual(value(rig.entity(), 2, "count"), 1L, "the crafter's press fired");
            rig.projector().setProjector(rig.projector().projector().withPressLevel(AccessLevel.LOGIC));
            helper.assertValueEqual(press(rig, rig.crafter()), ProjectorClicks.Result.DENIED,
                    "a crafter is refused at logic");
        }, () -> {
            helper.assertValueEqual(value(rig.entity(), 2, "count"), 1L, "the raised level refused the crafter");
            helper.assertValueEqual(press(rig, rig.logician()), ProjectorClicks.Result.PRESSED,
                    "a logician presses at logic");
        }, () -> helper.assertValueEqual(value(rig.entity(), 2, "count"), 2L, "the logician's press fired"));
    }

    /** A watcher with another label, and one with none, do not fire for the "holo" button; one with "holo" does. */
    private static void labelMismatch(GameTestHelper helper) {
        Rig rig = buttonRig(helper);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, HologramEvents.HOLOGRAM_CLICKED, s -> s.withText("label", "other"))
                .node(2, NodeTypes.COUNTER, s -> s).wire(1, HologramEvents.CLICKED, 2, "up")
                .node(3, HologramEvents.HOLOGRAM_CLICKED, s -> s.withText("label", ""))
                .node(4, NodeTypes.COUNTER, s -> s).wire(3, HologramEvents.CLICKED, 4, "up")
                .node(5, HologramEvents.HOLOGRAM_CLICKED, s -> s.withText("label", LABEL))
                .node(6, NodeTypes.COUNTER, s -> s).wire(5, HologramEvents.CLICKED, 6, "up").build();
        startRig(helper, rig, true, graph, () -> helper.assertValueEqual(press(rig, rig.owner()),
                ProjectorClicks.Result.PRESSED, "the owner presses"), () -> {
                    helper.assertValueEqual(value(rig.entity(), 6, "count"), 1L, "the matching label fired");
                    helper.assertValueEqual(value(rig.entity(), 2, "count"), 0L, "another label did not");
                    helper.assertValueEqual(value(rig.entity(), 4, "count"), 0L, "an empty label did not");
                });
    }

    /** A hidden panel takes no clicks and fires nothing; shown again it works. */
    private static void hiddenNoClicks(GameTestHelper helper) {
        Rig rig = buttonRig(helper);
        startRig(helper, rig, true, buttonCounter(LABEL), () -> {
            rig.projector().rules().show(false);
            helper.assertValueEqual(press(rig, rig.owner()), ProjectorClicks.Result.MISSED,
                    "a hidden panel takes no click");
        }, () -> {
            helper.assertValueEqual(value(rig.entity(), 2, "count"), 0L, "no event from a hidden panel");
            rig.projector().rules().show(true);
            helper.assertValueEqual(press(rig, rig.owner()), ProjectorClicks.Result.PRESSED,
                    "shown again, it takes clicks");
        }, () -> helper.assertValueEqual(value(rig.entity(), 2, "count"), 1L, "the shown panel fired"));
    }

    /** A rule whose owner may not configure the projector (another player owns it) changes nothing. */
    private static void setDenied(GameTestHelper helper) {
        Rig rig = buttonRig(helper);
        rig.projector().setOwner(OwnerRecord.of(rig.owner()));
        rig.entity().setOwner(OwnerRecord.of(rig.stranger()));
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_STRENGTH, s -> s)
                .node(2, HologramActions.SHOW_HIDE, s -> s.withText("label", LABEL)).wire(1, "powered", 2, "show")
                .build();
        startRig(helper, rig, false, graph,
                () -> helper.assertFalse(rig.projector().rules().hidden(), "a denied rule did not hide the panel"));
    }

    private static long value(LogicControllerBlockEntity entity, int node, String port) {
        LogicEvaluator<LogicKey> evaluator = evaluator(entity);
        return evaluator.value(evaluator.graph().slot(node, port));
    }

    /**
     * A lit button panel labelled "holo": the owner's click fires Hologram clicked once (a counter counts 1, and stays
     * there), a stranger's click is refused and fires nothing, and a later click of the owner counts again.
     */
    private static void clicked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = NetworkGameTests.player(level, "hl_click_owner_" + level.getRandom().nextInt(100_000));
        ServerPlayer stranger = NetworkGameTests.connectedPlayer(level,
                "hl_click_stranger_" + level.getRandom().nextInt(100_000));
        BlockPos core = new BlockPos(5, 1, 5);
        helper.setBlock(core, ControllerContent.CONTROLLER.get());
        BlockState controller = helper.getBlockState(core);
        controller.getBlock().setPlacedBy(level, helper.absolutePos(core), controller, owner,
                new ItemStack(ControllerContent.CONTROLLER.item().get()));
        HologramProjectorBlockEntity projector = HologramGameTests.projector(helper, core.east(),
                ProjectorContent.BASIC.get(), Direction.SOUTH);
        projector.setLabel(DeviceLabel.of(LABEL, null));
        projector.setProjector(projector.projector().withStyle(ProjectionStyle.BUTTON));
        helper.setBlock(core.west(), LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity entity = LogicControllerGameTests.entity(helper, core.west());
        entity.setOwner(OwnerRecord.of(owner));
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, HologramEvents.HOLOGRAM_CLICKED, s -> s.withText("label", LABEL))
                .node(2, NodeTypes.COUNTER, s -> s).wire(1, HologramEvents.CLICKED, 2, "up").build();
        BlockPos pos = helper.absolutePos(core.east());
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, core, 1_000_000))
                .thenWaitUntil(() -> helper.assertTrue(projector.lit(), "lit"))
                .thenExecute(() -> entity.worker().setGraph(0, "Button", graph))
                .thenWaitUntil(() -> helper.assertTrue(evaluator(entity).runs() > 0, "graph 0 has not run yet"))
                .thenExecute(() -> {
                    HologramGameTests.lookAt(owner, pos);
                    helper.assertValueEqual(ProjectorClicks.click(owner, pos), ProjectorClicks.Result.PRESSED,
                            "the owner presses");
                }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 2, "count"), 1L, "clicked once"))
                .thenIdle(10).thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 2, "count"), 1L, "one click fires once");
                    HologramGameTests.lookAt(stranger, pos);
                    helper.assertValueEqual(ProjectorClicks.click(stranger, pos), ProjectorClicks.Result.DENIED,
                            "a stranger is refused");
                }).thenIdle(10).thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 2, "count"), 1L, "a refused click fires nothing");
                    helper.assertValueEqual(ProjectorClicks.click(owner, pos), ProjectorClicks.Result.PRESSED,
                            "the owner presses again");
                }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 2, "count"), 2L, "clicked twice"))
                .thenSucceed();
    }

    /**
     * A projector labelled "holo" with a Player near range of 4: nothing runs while nobody comes; a player stepping
     * within 4 blocks fires "came" once, stepping away fires "left" once.
     */
    private static void playerNear(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "hl_near");
        HologramProjectorBlockEntity projector = projector(helper);
        projector.setProjector(projector.projector().with(ProjectorSettings.Field.NEAR_RANGE, 4));
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        Vec3 far = helper.absoluteVec(new Vec3(30.5, 1, 20.5));
        Vec3 near = helper.absoluteVec(Vec3.atBottomCenterOf(NetworkGameTests.at(4).south(3)));
        Vec3 outside = helper.absoluteVec(Vec3.atBottomCenterOf(NetworkGameTests.at(4).south(6)));
        player.setPos(far);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, HologramEvents.PLAYER_NEAR, s -> s.withText("label", LABEL)).node(2, NodeTypes.COUNTER, s -> s)
                .node(3, NodeTypes.COUNTER, s -> s).wire(1, HologramEvents.CAME, 2, "up")
                .wire(1, HologramEvents.LEFT, 3, "up").build();
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Near", graph))
                .thenWaitUntil(() -> helper.assertTrue(evaluator(entity).runs() > 0, "graph 0 has not run yet"))
                .thenIdle(2).thenExecute(() -> runs[0] = entity.worker().runs()).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().runs(), runs[0], "graph runs while nobody came");
                    player.setPos(outside);
                }).thenIdle(45).thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 2, "count"), 0L, "6 blocks away is outside a range of 4");
                    player.setPos(near);
                }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 2, "count"), 1L, "came"))
                .thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 1, HologramEvents.PLAYERS), 1L, "one player");
                    helper.assertValueEqual(value(entity, 3, "count"), 0L, "not left yet");
                }).thenIdle(45).thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 2, "count"), 1L, "came once while staying");
                    player.setPos(far);
                }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 3, "count"), 1L, "left")).thenIdle(45)
                .thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 3, "count"), 1L, "left once");
                    helper.assertValueEqual(value(entity, 2, "count"), 1L, "came once");
                    helper.getLevel().getServer().getPlayerList().remove(player);
                }).thenSucceed();
    }
}
