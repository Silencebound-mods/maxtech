package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.LogicSettingKind;
import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Another mod's nodes run through their behaviours ({@link Op#BEHAVIOUR}): a node watching a kind of its own wakes when
 * the host offers a new value or passes its event on, reads it, and asks before waking whether a value matters.
 */
class BehaviourNodesTest {
    /** A mod's own watch kinds, as an enum. */
    enum TankWatch implements LogicWatchKind {
        LEVEL("testmod:level", false), EMPTIED("testmod:emptied", true);

        private final String id;
        private final boolean signal;

        TankWatch(String id, boolean signal) {
            this.id = id;
            this.signal = signal;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean signal() {
            return signal;
        }
    }

    /** Sets "level" to the tank's level; a change below 10 never matters. */
    static final class Level implements NodeBehaviour {
        @Override
        public void evaluate(NodeContext context) {
            context.setNumber("level", context.watched(0));
            if (context.signalled(1)) {
                context.setNumber("emptied", context.signalAmount(1));
                context.fire("empty");
            }
        }

        @Override
        public boolean matters(NodeContext context, int watch, long value) {
            return value >= 10;
        }
    }

    private static final NodeType TANK = register();

    private static NodeType register() {
        NodeTypes.init();
        String id = "testmod:tank_level";
        if (LogicRegistry.node(id).isEmpty()) {
            LogicRegistry.register(LogicNodeType.builder("testmod", id)
                    .setting(new LogicSetting("label", LogicSettingKind.LABEL, 0, 0, 0, List.of(), false,
                            "gui.testmod.logic.setting.label"))
                    .numberSetting("radius", 1, 16, 4).output("level", LogicPortType.NUMBER)
                    .output("emptied", LogicPortType.NUMBER).output("empty", LogicPortType.EVENT)
                    .watch(LogicWatch.of(TankWatch.LEVEL).label("label").number(settings -> settings.number("radius")))
                    .watch(LogicWatch.of(TankWatch.EMPTIED).label("label")).behaviour(new Level()).build());
        }
        return NodeTypes.byId(id).orElseThrow();
    }

    @Test
    void anotherModsNodeIsListedAndResolvedLikeTheCoresOwn() {
        assertTrue(NodeTypes.all().contains(TANK), "the palette lists it");
        assertEquals(TANK, NodeTypes.byId("testmod:tank_level").orElseThrow(), "saved rules and the editor find it");
        assertEquals(3, TANK.outputs(NodeSettings.empty()).size(), "its outputs can be wired");
    }

    @Test
    void theNodeWatchesWhatItsTypeDeclares() {
        CompiledGraph<String> graph = new TestGraph()
                .node(1, TANK, s -> s.withText("label", "tank").withNumber("radius", 9)).compiled();
        assertEquals(2, graph.watches().size());
        Watch<String> level = graph.watches().getFirst();
        assertEquals(TankWatch.LEVEL, level.kind());
        assertEquals("tank", level.label());
        assertEquals(9, level.number());
        assertEquals(TankWatch.EMPTIED, graph.watches().get(1).kind());
    }

    @Test
    void itWakesOnItsWatchAndReadsTheNewValue() {
        CompiledGraph<String> graph = new TestGraph().node(1, TANK, s -> s.withText("label", "tank"))
                .node(2, NodeTypes.COUNTER).wire(1, "empty", 2, "up").compiled();
        FakeContext context = new FakeContext().set(TankWatch.LEVEL, "", "tank", "", 7);
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(context, 0);
        assertEquals(7, evaluator.value(graph.slot(1, "level")));
        assertFalse(evaluator.pending(1), "nothing changed, so no run");
        context.set(TankWatch.LEVEL, "", "tank", "", 12);
        evaluator.changed(0);
        assertTrue(evaluator.pending(1));
        evaluator.run(context, 1);
        assertEquals(12, evaluator.value(graph.slot(1, "level")));
        evaluator.signal(1, 3);
        evaluator.signal(1, 2);
        evaluator.run(context, 2);
        assertEquals(5, evaluator.value(graph.slot(1, "emptied")), "the amounts since the last run add up");
        assertEquals(1, evaluator.value(graph.slot(2, "count")), "the event fired once");
    }

    @Test
    void theHostAsksTheBehaviourWhetherAValueMatters() {
        CompiledGraph<String> graph = new TestGraph().node(1, TANK, s -> s.withText("label", "tank")).compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new FakeContext(), 0);
        assertFalse(evaluator.matters(0, 5));
        assertTrue(evaluator.matters(0, 10));
    }

    @Test
    void aWatchReadByACoreNodeTooAlwaysMatters() {
        CompiledGraph<String> graph = new TestGraph().node(1, TANK, s -> s.withText("label", "tank"))
                .node(2, NodeTypes.REDSTONE_CHANGES).compiled();
        LogicEvaluator<String> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new FakeContext(), 0);
        int redstone = graph.watchAt(graph.position(2));
        assertTrue(evaluator.matters(redstone, 0), "the core's own watch is not filtered");
    }
}
