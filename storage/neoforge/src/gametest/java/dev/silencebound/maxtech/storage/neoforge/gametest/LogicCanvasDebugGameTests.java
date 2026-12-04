package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.RunRecorder;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.logic.controller.EditorPayloads;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerMenu;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jspecify.annotations.Nullable;

/**
 * Debugging on the canvas (logic canvas batch 3): a paused rule takes no actions and resumes without acting on what
 * happened meanwhile; a step runs it exactly once; the runs kept for replay are bounded and dropped when the last
 * editor closes; every request needs an open editor session with logic access.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicCanvasDebugGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("logic_canvas_debug_pause_blocks_actions", LogicCanvasDebugGameTests::pauseBlocksActions);
        register("logic_canvas_debug_step_runs_once", LogicCanvasDebugGameTests::stepRunsOnce);
        register("logic_canvas_debug_replay_bounded", LogicCanvasDebugGameTests::replayBounded);
        register("logic_canvas_debug_needs_access", LogicCanvasDebugGameTests::needsAccess);
        register("logic_canvas_debug_resume_reads_now", LogicCanvasDebugGameTests::resumeReadsNow);
        register("logic_canvas_debug_logout_resumes", LogicCanvasDebugGameTests::logoutResumes);
        register("logic_canvas_debug_gone_editor_swept", LogicCanvasDebugGameTests::goneEditorSwept);
    }

    private LogicCanvasDebugGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("logic_canvas_debug"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
    }

    // ---- set-up

    private static ServerPlayer near(GameTestHelper helper, String name) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), name);
        player.setPos(helper.absolutePos(NetworkGameTests.at(3)).getCenter());
        return player;
    }

    private static LogicControllerMenu menu(ServerPlayer player, int id, LogicControllerBlockEntity entity) {
        LogicControllerMenu menu = LogicControllerMenu.forController(id, entity);
        player.containerMenu = menu;
        return menu;
    }

    private static <T> T present(@Nullable T value, String what) {
        if (value == null) {
            throw new GameTestAssertException("expected " + what);
        }
        return value;
    }

    private static void extract(NetworkState network, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            network.extract(COBBLE, amount, transaction);
            transaction.commit();
        }
    }

    /** A logic controller on a powered network, owned by {@code owner}. */
    private static LogicControllerBlockEntity opened(GameTestHelper helper, ServerPlayer owner) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, owner.getGameProfile().getName());
        entity.setOwner(OwnerRecord.of(owner));
        return entity;
    }

    // ---- tests

    /**
     * While paused, cobblestone crossing the limit and back runs nothing and sends no notice; after resume the rule
     * reads the count as it is now (back below), so the crossings during the pause are not acted on at once.
     */
    private static void pauseBlocksActions(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_pauser");
        LogicControllerBlockEntity entity = opened(helper, owner);
        long[] runs = new long[1];
        int[] actions = new int[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
            menu(owner, 21, entity);
            present(LogicEditing.open(owner, 21, 0), "the editor");
        }).thenWaitUntil(() -> helper.assertTrue(entity.worker().runs() > 0, "the rule ran once")).thenExecute(() -> {
            helper.assertTrue(
                    LogicEditing.debug(owner, new EditorPayloads.Debug(21, EditorPayloads.DEBUG_PAUSE, 0)) == null,
                    "pause answers nothing");
            helper.assertTrue(entity.worker().debugPaused(0), "paused");
            CustomPacketPayload update = menuOf(owner).editorUpdate(1_000_000);
            if (!(update instanceof EditorPayloads.Live live)
                    || (live.flags() & EditorPayloads.LIVE_DEBUG_PAUSED) == 0) {
                throw new GameTestAssertException("the editor hears of the pause: " + update);
            }
            runs[0] = entity.worker().runs();
            actions[0] = entity.worker().actions().size();
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 200);
        }).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().runs(), runs[0], "a paused rule does not run");
            helper.assertValueEqual(entity.worker().actions().size(), actions[0], "a paused rule takes no actions");
            extract(LogicControllerGameTests.network(helper, entity), 200);
        }).thenIdle(5).thenExecute(() -> {
            LogicEditing.debug(owner, new EditorPayloads.Debug(21, EditorPayloads.DEBUG_RESUME, 0));
            helper.assertTrue(!entity.worker().debugPaused(0), "resumed");
        }).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().actions().size(), actions[0],
                    "the crossing up and back during the pause is not acted on after it");
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 200);
        }).thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), actions[0] + 1,
                "a crossing after the resume acts as usual")).thenSucceed();
    }

    private static LogicControllerMenu menuOf(ServerPlayer player) {
        if (player.containerMenu instanceof LogicControllerMenu menu) {
            return menu;
        }
        throw new GameTestAssertException("no controller menu open");
    }

    /** A step runs the paused rule exactly once, also when nothing changed, and only while it is paused. */
    private static void stepRunsOnce(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_stepper");
        LogicControllerBlockEntity entity = opened(helper, owner);
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
            menu(owner, 22, entity);
            present(LogicEditing.open(owner, 22, 0), "the editor");
        }).thenWaitUntil(() -> helper.assertTrue(entity.worker().runs() > 0, "the rule ran once")).thenExecute(() -> {
            helper.assertTrue(!entity.worker().step(0), "no step while running");
            LogicEditing.debug(owner, new EditorPayloads.Debug(22, EditorPayloads.DEBUG_PAUSE, 0));
            runs[0] = entity.worker().runs();
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 50);
        }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().runs(), runs[0], "paused: no run");
            LogicEditing.debug(owner, new EditorPayloads.Debug(22, EditorPayloads.DEBUG_STEP, 0));
        }).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().runs(), runs[0] + 1, "one step, one run");
            LogicEditing.debug(owner, new EditorPayloads.Debug(22, EditorPayloads.DEBUG_STEP, 0));
        }).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().runs(), runs[0] + 2, "a step with nothing waiting still runs once");
            RunRecorder recorder = present(entity.worker().recorder(0).orElse(null), "the runs kept");
            helper.assertValueEqual(recorder.run(recorder.size() - 1),
                    entity.worker().evaluator(0).orElseThrow().runs(), "the step's run is kept");
        }).thenSucceed();
    }

    /**
     * The runs kept for replay stop at {@code logic.debugReplayRuns}; a replay request gets the run with its values and
     * evaluated nodes; when the last editor closes the runs are dropped and a pause ends.
     */
    private static void replayBounded(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_replayer");
        LogicControllerBlockEntity entity = opened(helper, owner);
        int most = StorageServerConfig.LOGIC_DEBUG_REPLAY_RUNS.getAsInt();
        long[] wanted = new long[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            helper.assertTrue(entity.worker().recorder(0).isEmpty(), "nothing kept before the rule exists");
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 1_000_000, "full"));
            helper.assertTrue(entity.worker().recorder(0).isEmpty(), "nothing kept while no editor is open");
            menu(owner, 23, entity);
            present(LogicEditing.open(owner, 23, 0), "the editor");
            LogicEditing.debug(owner, new EditorPayloads.Debug(23, EditorPayloads.DEBUG_PAUSE, 0));
        }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
            // Twice as many steps as kept, one every few ticks (steps are rate limited like every request).
            stepEach(helper, owner, 2 * most);
        }).thenIdle(2 * most * (LogicEditing.DEBUG_INTERVAL + 2) + 10).thenExecute(() -> {
            RunRecorder recorder = present(entity.worker().recorder(0).orElse(null), "the runs kept");
            helper.assertValueEqual(recorder.size(), most, "bounded by logic.debugReplayRuns");
            wanted[0] = recorder.run(0);
        }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
            EditorPayloads.Replay replay = present(
                    LogicEditing.debug(owner, new EditorPayloads.Debug(23, EditorPayloads.DEBUG_REPLAY, wanted[0])),
                    "a replay");
            helper.assertValueEqual(replay.run(), wanted[0], "the run asked for");
            helper.assertTrue(replay.evaluated().contains(1), "the count node ran: " + replay.evaluated());
            helper.assertTrue(replay.values().contains(new EditorPayloads.LiveValue(1, "count", 0)),
                    "its count on the wire: " + replay.values());
        }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
            EditorPayloads.Replay gone = present(
                    LogicEditing.debug(owner, new EditorPayloads.Debug(23, EditorPayloads.DEBUG_REPLAY, 1)),
                    "an answer");
            helper.assertValueEqual(gone.run(), -1L, "run 1 is no longer kept");
            LogicEditing.close(owner, 23);
            helper.assertTrue(entity.worker().recorder(0).isEmpty(), "the runs are dropped with the last editor");
            helper.assertTrue(!entity.worker().debugPaused(0), "the pause ends with the last editor");
        }).thenSucceed();
    }

    private static void stepEach(GameTestHelper helper, ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            helper.runAfterDelay((long) i * (LogicEditing.DEBUG_INTERVAL + 2),
                    () -> LogicEditing.debug(player, new EditorPayloads.Debug(23, EditorPayloads.DEBUG_STEP, 0)));
        }
    }

    /**
     * Craft access gets no session and so no debugging, and a player lowered to craft access cannot debug from the
     * editor they still have open; a logic player's request without an open editor does nothing; a request of the same
     * kind sooner than {@link LogicEditing#DEBUG_INTERVAL} after the last is dropped, another kind is not. Pausing is
     * seen by every open editor.
     */
    private static void needsAccess(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_owner");
        ServerPlayer crafter = near(helper, "ld_crafter");
        ServerPlayer logician = near(helper, "ld_logician");
        LogicControllerBlockEntity entity = opened(helper, owner);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            BlockPos core = NetworkGameTests.at(1);
            NetworkGameTests.controllerEntity(helper, core).setOwner(OwnerRecord.of(owner));
            ControllerClusterGameTests.expansion(helper, core.above(), ExpansionContent.SECURITY_MODULE);
            NetworkGameTests.controllerEntity(helper, core)
                    .setSecurity(SecuritySettings.DEFAULT
                            .withPlayer(crafter.getUUID(), crafter.getGameProfile().getName(), AccessLevel.CRAFT)
                            .withPlayer(logician.getUUID(), logician.getGameProfile().getName(), AccessLevel.LOGIC));
        }).thenWaitUntil(() -> helper.assertTrue(
                NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).secured(), "module active"))
                .thenExecute(() -> {
                    entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
                    LogicControllerMenu crafterMenu = menu(crafter, 25, entity);
                    // In reach, so only the access level can refuse the crafter below.
                    helper.assertTrue(entity.stillValid(crafter), "the crafter is in reach");
                    helper.assertTrue(!crafterMenu.stillValid(crafter), "craft access fails the menu's check");
                    helper.assertTrue(LogicEditing.open(crafter, 25, 0) == null, "craft access opens no editor");
                    helper.assertTrue(LogicEditing.debug(crafter,
                            new EditorPayloads.Debug(25, EditorPayloads.DEBUG_PAUSE, 0)) == null
                            && !entity.worker().debugPaused(0), "craft access cannot pause");
                    menu(logician, 26, entity);
                    LogicEditing.debug(logician, new EditorPayloads.Debug(26, EditorPayloads.DEBUG_PAUSE, 0));
                    helper.assertTrue(!entity.worker().debugPaused(0), "no pause without an open editor");
                    helper.assertTrue(entity.worker().recorder(0).isEmpty(), "no runs kept without an editor");
                }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
                    present(LogicEditing.open(logician, 26, 0), "the editor");
                    present(LogicEditing.debug(logician, new EditorPayloads.Debug(26, EditorPayloads.DEBUG_REPLAY, 1)),
                            "replay with a session");
                    helper.assertTrue(
                            LogicEditing.debug(logician,
                                    new EditorPayloads.Debug(26, EditorPayloads.DEBUG_REPLAY, 1)) == null,
                            "the same kind again too soon is dropped");
                    LogicEditing.debug(logician, new EditorPayloads.Debug(26, EditorPayloads.DEBUG_PAUSE, 0));
                    helper.assertTrue(entity.worker().debugPaused(0), "another kind right after goes through");
                    LogicControllerMenu ownerMenu = menu(owner, 27, entity);
                    present(LogicEditing.open(owner, 27, 0), "a second editor, read-only");
                    if (!(ownerMenu.editorUpdate(1_000_000) instanceof EditorPayloads.Live live)
                            || (live.flags() & EditorPayloads.LIVE_DEBUG_PAUSED) == 0) {
                        throw new GameTestAssertException("the other editor sees the pause");
                    }
                    NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1))
                            .setSecurity(SecuritySettings.DEFAULT.withPlayer(crafter.getUUID(),
                                    crafter.getGameProfile().getName(), AccessLevel.CRAFT)
                                    .withPlayer(logician.getUUID(), logician.getGameProfile().getName(),
                                            AccessLevel.CRAFT));
                }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
                    LogicEditing.debug(logician, new EditorPayloads.Debug(26, EditorPayloads.DEBUG_RESUME, 0));
                    helper.assertTrue(entity.worker().debugPaused(0),
                            "lowered to craft access, the open editor cannot resume");
                    LogicEditing.close(logician, 26);
                    helper.assertTrue(entity.worker().debugPaused(0), "still paused while the owner looks");
                    LogicEditing.close(owner, 27);
                    helper.assertTrue(!entity.worker().debugPaused(0), "resumed when the last editor closed");
                }).thenSucceed();
    }

    /**
     * A crossing that happened during the pause and still holds at resume fires once after it; one that held already
     * before the pause does not fire again.
     */
    private static void resumeReadsNow(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_resumer");
        LogicControllerBlockEntity entity = opened(helper, owner);
        int[] actions = new int[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
            menu(owner, 28, entity);
            present(LogicEditing.open(owner, 28, 0), "the editor");
        }).thenWaitUntil(() -> helper.assertTrue(entity.worker().runs() > 0, "the rule ran once")).thenExecute(() -> {
            LogicEditing.debug(owner, new EditorPayloads.Debug(28, EditorPayloads.DEBUG_PAUSE, 0));
            actions[0] = entity.worker().actions().size();
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 200);
        }).thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(entity.worker().actions().size(), actions[0], "paused: no action");
            LogicEditing.debug(owner, new EditorPayloads.Debug(28, EditorPayloads.DEBUG_RESUME, 0));
        }).thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), actions[0] + 1,
                "the crossing that still holds fires once after the resume")).thenExecute(() -> {
                    LogicEditing.debug(owner, new EditorPayloads.Debug(28, EditorPayloads.DEBUG_PAUSE, 0));
                }).thenIdle(LogicEditing.DEBUG_INTERVAL + 1).thenExecute(() -> {
                    LogicEditing.debug(owner, new EditorPayloads.Debug(28, EditorPayloads.DEBUG_RESUME, 0));
                }).thenIdle(10).thenExecute(() -> helper.assertValueEqual(entity.worker().actions().size(),
                        actions[0] + 1, "a crossing that held before the pause does not fire again"))
                .thenSucceed();
    }

    /** The pausing player logs out with the editor open: the rule resumes and its kept runs are dropped at once. */
    private static void logoutResumes(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_leaver");
        LogicControllerBlockEntity entity = opened(helper, owner);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
            menu(owner, 29, entity);
            present(LogicEditing.open(owner, 29, 0), "the editor");
            LogicEditing.debug(owner, new EditorPayloads.Debug(29, EditorPayloads.DEBUG_PAUSE, 0));
            helper.assertTrue(entity.worker().debugPaused(0), "paused");
            owner.disconnect();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
            helper.assertTrue(!entity.worker().debugPaused(0), "the rule resumes when its pauser logs out");
            helper.assertTrue(!entity.worker().debugWatched(0), "its kept runs are dropped");
            // A dimension change leaves a menu open; reach alone would let it stay at the same coordinates.
            ServerLevel nether = present(helper.getLevel().getServer().getLevel(Level.NETHER), "the nether");
            ServerPlayer away = NetworkGameTests.player(nether, "ld_traveller");
            away.setPos(owner.position());
            helper.assertTrue(entity.stillValid(owner), "in reach here");
            helper.assertTrue(!entity.stillValid(away), "out of reach in another dimension at the same spot");
        }).thenSucceed();
    }

    /**
     * The backstop: an editor that went away without its menu closing or a logout event (here a player only marked
     * disconnected) ends the rule's debugging state within a second.
     */
    private static void goneEditorSwept(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ld_vanisher");
        LogicControllerBlockEntity entity = opened(helper, owner);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            entity.worker().setGraph(0, "Cobble", LogicControllerGameTests.crossesNotify(COBBLE, 100, "full"));
            menu(owner, 30, entity);
            present(LogicEditing.open(owner, 30, 0), "the editor");
            LogicEditing.debug(owner, new EditorPayloads.Debug(30, EditorPayloads.DEBUG_PAUSE, 0));
            helper.assertTrue(entity.worker().debugPaused(0), "paused");
            owner.disconnect();
        }).thenWaitUntil(() -> {
            helper.assertTrue(!entity.worker().debugPaused(0), "the rule resumes once its editor is gone");
            helper.assertTrue(!entity.worker().debugWatched(0), "its kept runs are dropped");
        }).thenSucceed();
    }
}
