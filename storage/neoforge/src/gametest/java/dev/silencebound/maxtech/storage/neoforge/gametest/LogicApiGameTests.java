package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicSettingKind;
import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.SensorReading;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.RunTrace;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicWorker;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.sensor.SensorBlock;
import dev.silencebound.maxtech.storage.sensor.SensorBlockEntity;
import dev.silencebound.maxtech.storage.sensor.SensorContent;
import dev.silencebound.maxtech.storage.sensor.SensorValue;
import dev.silencebound.maxtech.storage.sensor.SensorWorker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Another mod's logic node and sensor reading, written against Lib's logic api only (namespaced ids, a behaviour, a
 * watch of a host kind looked up by id, an action, a reading), in Storage's Logic Controller and sensor: the node
 * registers and compiles, sleeps until its watch changes, and its action runs only when the rule's owner has the LOGIC
 * level on the network; the reading is listed and read by a sensor and reaches a rule through the sensor value node.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicApiGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    /** Ticks the node is watched for runs it should not make. */
    private static final int QUIET = 40;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        // Registered during construction, as an addon registers from its constructor.
        Addon.init();
        register("logic_api_node_wakes_and_acts_with_logic_access", helper -> node(helper, true));
        register("logic_api_node_action_skipped_without_logic_access", helper -> node(helper, false));
        register("logic_api_sensor_reading_listed_and_read", LogicApiGameTests::reading);
    }

    private LogicApiGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("logic_api"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 400);
        }
    }

    /** The addon: what an addon mod writes, with Lib's logic api only. */
    private static final class Addon {
        /** Runs per tag, and actions carried out per tag. */
        static final Map<String, Integer> RUNS = new ConcurrentHashMap<>();
        static final Map<String, Integer> DONE = new ConcurrentHashMap<>();

        /** The addon's action: counts itself for its tag. */
        record Mark(String tag) implements NodeAction {
            @Override
            public void perform(LogicServices host) {
                DONE.merge(tag, 1, Integer::sum);
            }
        }

        /** Sets {@code count} to the watched item count and asks for its action while it is above {@code above}. */
        static final LogicNodeType WATCHER = LogicRegistry
                .register(
                        LogicNodeType.builder("gametest", "gametest:api_watcher").category(LogicCategory.ACT)
                                .actionPoints(1)
                                .setting(new LogicSetting("item", LogicSettingKind.ITEM, 0, 0, 0, List.of(), true,
                                        "gui.gametest.logic.setting.item"))
                                .setting(new LogicSetting("tag", LogicSettingKind.TEXT, 0, 0, 0, List.of(), false,
                                        "gui.gametest.logic.setting.tag"))
                                .numberSetting("above", 0, 1_000_000,
                                        0)
                                .output("count", LogicPortType.NUMBER)
                                .watch(LogicWatch
                                        .of(LogicRegistry.watchKind("maxtech_storage:item_count").orElseThrow(
                                                () -> new IllegalStateException("Storage's item count kind")))
                                        .item("item"))
                                .behaviour(Addon::evaluate).build());

        /** A reading on composters: ten times the fill level. */
        static final SensorReading COMPOST = LogicRegistry
                .register(new SensorReading(ResourceLocation.fromNamespaceAndPath("gametest", "compost"),
                        "gui.gametest.logic.reading.compost", state -> state.is(Blocks.COMPOSTER),
                        (level, pos, state, blockEntity) -> state.getValue(ComposterBlock.LEVEL) * 10L));
        /** A reading on composters that always throws: it reads 0 and never breaks the sensor. */
        static final SensorReading BROKEN = LogicRegistry.register(new SensorReading(
                ResourceLocation.fromNamespaceAndPath("gametest", "broken"), "gui.gametest.logic.reading.broken",
                state -> state.is(Blocks.COMPOSTER), (level, pos, state, blockEntity) -> {
                    throw new IllegalStateException("broken on purpose");
                }));

        private static void evaluate(NodeContext context) {
            String tag = context.text("tag");
            RUNS.merge(tag, 1, Integer::sum);
            long count = context.watched(0);
            context.setNumber("count", count);
            if (count > context.number("above")) {
                context.act(new Mark(tag));
            }
        }

        /** Loads the class, which registers everything; called during mod construction. */
        static void init() {
        }
    }

    private static LogicEvaluator<LogicKey> evaluator(LogicControllerBlockEntity entity) {
        if (entity.worker().size() == 0) {
            throw new GameTestAssertException("no graph yet");
        }
        return entity.worker().evaluator(0).orElseThrow(() -> new GameTestAssertException("graph 0 is paused"));
    }

    private static String why(LogicControllerBlockEntity entity, int node) {
        RunTrace trace = evaluator(entity).trace();
        int i = trace.find(node);
        return i < 0 ? "" : trace.reason(i);
    }

    /**
     * The addon's node in a rule on a secured network: it registers and compiles (the rule runs), its first run sees no
     * cobblestone and asks nothing, then it sleeps while nothing it watches changes; cobblestone coming in wakes it and
     * it asks for its action, which runs when the rule's owner has the LOGIC level ({@code allowed}) and is skipped
     * with a reason on the node with less, CRAFT here.
     */
    private static void node(GameTestHelper helper, boolean allowed) {
        String tag = (allowed ? "allowed@" : "denied@") + helper.absolutePos(BlockPos.ZERO).toShortString();
        Addon.RUNS.remove(tag);
        Addon.DONE.remove(tag);
        helper.assertTrue(LogicRegistry.node("gametest:api_watcher").equals(Optional.of(Addon.WATCHER)), "registered");
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "lapi_" + allowed);
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), allowed ? "lapi_ok" : "lapi_no");
        entity.setOwner(OwnerRecord.of(owner));
        BlockPos core = NetworkGameTests.at(1);
        NetworkGameTests.controllerEntity(helper, core)
                .setOwner(OwnerRecord.of(NetworkGameTests.player(helper.getLevel(), "lapi_net")));
        ControllerClusterGameTests.expansion(helper, core.above(), ExpansionContent.SECURITY_MODULE);
        NetworkGameTests.controllerEntity(helper, core).setSecurity(SecuritySettings.DEFAULT.withPlayer(owner.getUUID(),
                owner.getGameProfile().getName(), allowed ? AccessLevel.LOGIC : AccessLevel.CRAFT));
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, NodeTypes.byId(Addon.WATCHER.id()).orElseThrow(),
                        s -> s.withItem("item", LogicKey.of(COBBLE)).withText("tag", tag).withNumber("above", 2))
                .build();
        int[] runs = new int[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenWaitUntil(() -> helper.assertTrue(NetworkGameTests.controllerEntity(helper, core).secured(),
                        "the security module is not active yet"))
                .thenExecute(() -> entity.worker().setGraph(0, "Addon watcher", graph))
                .thenWaitUntil(() -> helper.assertTrue(Addon.RUNS.getOrDefault(tag, 0) > 0, "the node ran"))
                .thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.RUNNING, "compiled");
                    helper.assertValueEqual(Addon.DONE.getOrDefault(tag, 0), 0, "nothing asked without cobblestone");
                    runs[0] = Addon.RUNS.getOrDefault(tag, 0);
                }).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(Addon.RUNS.getOrDefault(tag, 0), runs[0], "runs while nothing changed");
                    NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 3);
                })
                .thenWaitUntil(
                        () -> helper.assertTrue(Addon.RUNS.getOrDefault(tag, 0) > runs[0], "the watch woke the node"))
                .thenIdle(3).thenExecute(() -> {
                    if (allowed) {
                        helper.assertValueEqual(Addon.DONE.getOrDefault(tag, 0), 1,
                                "carried out with LOGIC; why: " + why(entity, 1));
                    } else {
                        helper.assertValueEqual(Addon.DONE.getOrDefault(tag, 0), 0, "skipped without LOGIC");
                        helper.assertValueEqual(why(entity, 1), StorageActions.WHY_ADDON_DENIED, "the why line");
                    }
                    Addon.RUNS.remove(tag);
                    Addon.DONE.remove(tag);
                }).thenSucceed();
    }

    /**
     * A sensor facing a composter lists the addon's readings under its namespace and reads them; a broken one reads 0
     * and the sensor goes on; a reading no mod registers reads 0 and is not found; a rule's sensor value node reads it
     * by the sensor's label, and the value follows the composter into the rule.
     */
    private static void reading(GameTestHelper helper) {
        helper.assertTrue(LogicRegistry.reading(Addon.COMPOST.id()).equals(Optional.of(Addon.COMPOST)), "registered");
        helper.assertTrue(LogicRegistry.readings().contains(Addon.BROKEN), "both registered");
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "lapi_reading");
        BlockPos sensorPos = NetworkGameTests.at(4);
        helper.setBlock(sensorPos,
                SensorContent.SENSOR.get().defaultBlockState().setValue(SensorBlock.FACING, Direction.SOUTH));
        SensorBlockEntity block = GameTestHelpers.getBlockEntity(helper, sensorPos, SensorBlockEntity.class);
        block.setLabel(DeviceLabel.of("compost", null));
        SensorWorker sensor = block.sensor();
        BlockPos target = sensorPos.south();
        helper.setBlock(target, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 3));
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.SENSOR_VALUE,
                        s -> s.withText("label", "compost").withText("value", "reading.gametest:compost"))
                .node(2, NodeTypes.COMPARE, s -> s.withText("mode", "above").withNumber("threshold", 40))
                .node(3, StorageActions.NOTIFY, s -> s.withText("text", "compost").withFlag("toast", false))
                .wire(1, "value", 2, "value").wire(2, "turned_yes", 3, "do").build();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(sensor.value("reading.gametest:compost"), 30L, "read"))
                .thenExecute(() -> {
                    SensorValue listed = null;
                    for (SensorValue value : sensor.values()) {
                        if (value.id().equals("reading.gametest:compost")) {
                            listed = value;
                        }
                    }
                    if (listed == null) {
                        throw new GameTestAssertException("the reading is not listed");
                    }
                    helper.assertValueEqual(listed.group(), "gametest", "grouped under its namespace");
                    helper.assertValueEqual(listed.value(), 30L, "listed value");
                    helper.assertValueEqual(sensor.value("reading.gametest:broken"), 0L, "a broken reading");
                    helper.assertTrue(sensor.found("reading.gametest:broken"), "a broken reading still applies");
                    helper.assertValueEqual(sensor.value("state.level"), 3L, "the sensor's own values");
                    helper.assertValueEqual(sensor.value("reading.gametest:nothing"), 0L, "an unknown reading");
                    helper.assertFalse(sensor.found("reading.gametest:nothing"), "an unknown reading is not found");
                }).thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity))
                .thenExecute(() -> entity.worker().setGraph(0, "Compost", graph))
                .thenWaitUntil(() -> helper.assertTrue(evaluator(entity).runs() > 0, "the rule ran")).thenIdle(5)
                .thenExecute(() -> {
                    helper.assertValueEqual(entity.worker().actions().size(), 0, "30 is not above 40");
                    helper.setBlock(target, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 5));
                })
                .thenWaitUntil(() -> helper.assertValueEqual(sensor.value("reading.gametest:compost"), 50L, "followed"))
                .thenWaitUntil(() -> helper.assertValueEqual(entity.worker().actions().size(), 1,
                        "the rule saw 50 through the sensor value node"))
                .thenSucceed();
    }
}
