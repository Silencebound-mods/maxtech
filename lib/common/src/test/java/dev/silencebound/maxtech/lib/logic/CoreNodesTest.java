package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.logic.NodeKey;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The core's behaviour nodes of the first batch after the move: Band, Text format and the list nodes. */
class CoreNodesTest {
    /** Items as the api's keys, so lists can hold them. */
    record Key(Kind kind, ResourceLocation id) implements NodeKey {
        static Key item(String path) {
            return new Key(Kind.ITEM, ResourceLocation.withDefaultNamespace(path));
        }

        static Key tag(String path) {
            return new Key(Kind.ITEM_TAG, ResourceLocation.fromNamespaceAndPath("c", path));
        }
    }

    /** A host with nothing to read or do but a list limit. */
    static final class Host implements LogicContext<Key> {
        int listLimit = LogicList.MAX_SIZE;
        /** What every watch reads (a shared variable's value). */
        long value;

        @Override
        public long read(Watch<Key> watch) {
            return value;
        }

        @Override
        public void redstone(String label, int strength) {
        }

        @Override
        public void pulse(String label, int strength, boolean on) {
        }

        @Override
        public void setVariable(String name, long value, boolean yesNo) {
        }

        @Override
        public void runRule(String rule) {
        }

        @Override
        public int maxListItems() {
            return listLimit;
        }
    }

    /** Builds graphs of keys. */
    static final class Graph {
        private final List<LogicNode<Key>> nodes = new ArrayList<>();
        private final List<Wire> wires = new ArrayList<>();

        Graph node(int id, NodeType type, UnaryOperator<NodeSettings<Key>> settings) {
            nodes.add(new LogicNode<>(id, type, id * 10, 0, settings.apply(NodeSettings.empty())));
            return this;
        }

        Graph wire(int from, String output, int to, String input) {
            wires.add(new Wire(from, output, to, input));
            return this;
        }

        CompileResult<Key> compile() {
            return LogicCompiler.compile(new LogicGraph<>(nodes, wires), 64);
        }

        CompiledGraph<Key> compiled() {
            CompileResult<Key> result = compile();
            if (result.paused()) {
                throw new AssertionError("Graph has errors: " + result.errors());
            }
            return result.graph().orElseThrow();
        }
    }

    static {
        NodeTypes.init();
    }

    private static final Key IRON = Key.item("iron_ingot");
    private static final Key GOLD = Key.item("gold_ingot");
    private static final Key COAL = Key.item("coal");
    private static final Key STONE = Key.item("stone");

    /** A Make a list node (id 1) of the given items, amounts from settings. */
    private static Graph made(Graph graph, Key[] items, long[] amounts) {
        return graph.node(1, ListNodes.MAKE_LIST, settings -> {
            NodeSettings<Key> s = settings.withNumber(ListNodes.ENTRIES, items.length);
            for (int k = 0; k < items.length; k++) {
                s = s.withItem("item_" + (k + 1), items[k]).withNumber("amount_" + (k + 1), amounts[k]);
            }
            return s;
        });
    }

    private static String describe(LogicList list) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            out.append(i == 0 ? "" : ", ").append(list.key(i).id().getPath()).append('=').append(list.amount(i));
        }
        return out.toString();
    }

    @Test
    void bandTurnsOnBelowAndOffAboveAndHoldsBetween() {
        CompiledGraph<Key> graph = new Graph()
                .node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "stock"))
                .node(2, CoreNodes.BAND,
                        s -> s.withNumber(CoreNodes.ON_BELOW, 100).withNumber(CoreNodes.OFF_ABOVE, 300))
                .node(3, NodeTypes.COUNTER, s -> s).node(4, NodeTypes.COUNTER, s -> s).wire(1, "value", 2, "value")
                .wire(2, "turned_on", 3, "up").wire(2, "turned_off", 4, "up").compiled();
        Host host = new Host();
        host.value = 50;
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        int on = graph.slot(2, "on");
        evaluator.run(host, 0);
        assertEquals(1, evaluator.value(on), "50 is below 100");
        assertEquals(1, evaluator.value(graph.slot(3, "count")));

        long[] steps = {200, 300, 301, 200, 100, 99};
        long[] expected = {1, 1, 0, 0, 0, 1};
        for (int i = 0; i < steps.length; i++) {
            host.value = steps[i];
            evaluator.changed(0);
            evaluator.run(host, i + 1);
            assertEquals(expected[i], evaluator.value(on), "at " + steps[i]);
        }
        assertEquals(2, evaluator.value(graph.slot(3, "count")), "turned on twice");
        assertEquals(1, evaluator.value(graph.slot(4, "count")), "turned off once");
    }

    @Test
    void bandPutsSwappedBoundsRight() {
        CompiledGraph<Key> graph = new Graph().node(1, NodeTypes.CONSTANT, s -> s.withNumber(NodeTypes.VALUE, 150))
                .node(2, CoreNodes.BAND,
                        s -> s.withNumber(CoreNodes.ON_BELOW, 200).withNumber(CoreNodes.OFF_ABOVE, 100))
                .wire(1, "value", 2, "value").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals(0, evaluator.value(graph.slot(2, "on")), "150 is between 100 and 200, starting off");
    }

    @Test
    void textFormatFillsNamedPlaceholders() {
        CompiledGraph<Key> graph = new Graph().node(1, NodeTypes.CONSTANT, s -> s.withNumber(NodeTypes.VALUE, 1234))
                .node(2, NodeTypes.CONSTANT, s -> s.withNumber(NodeTypes.VALUE, 25))
                .node(3, CoreNodes.TEXT_FORMAT,
                        s -> s.withText(CoreNodes.TEMPLATE, "Iron: {iron} ({iron:short}, +{rate}/min) {c} {nope} {}")
                                .withText("name_a", "iron").withText("name_b", " rate "))
                .wire(1, "value", 3, "a").wire(2, "value", 3, "b").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("Iron: 1234 (1.2k, +25/min) 0 {nope} {}", evaluator.text(graph.slot(3, "text")),
                "named inputs, short form, an unwired input reads 0, unknown names and empty braces stay");
    }

    @Test
    void textFormatReadsATextWire() {
        CompiledGraph<Key> graph = new Graph()
                .node(1, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, "low {a"))
                .node(2, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, "[{text}]"))
                .wire(1, "text", 2, "text").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("[low {a]", evaluator.text(graph.slot(2, "text")), "a lone brace stays");
    }

    @Test
    void shortNumbers() {
        long[] values = {0, 999, 1000, 1234, 12_345, 123_456, 999_999, 1_250_000, -4_500, 7_000_000_000L};
        String[] shown = {"0", "999", "1k", "1.2k", "12.3k", "123k", "999k", "1.2M", "-4.5k", "7G"};
        for (int i = 0; i < values.length; i++) {
            StringBuilder out = new StringBuilder();
            TextFormat.appendShort(out, values[i]);
            assertEquals(shown[i], out.toString(), "for " + values[i]);
        }
    }

    @Test
    void topKeepsTheHighestOrLowestInListOrderOnTies() {
        Key[] items = {IRON, GOLD, COAL, STONE};
        long[] amounts = {50, 200, 50, 10};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts)
                .node(2, ListNodes.LIST_TOP, s -> s.withNumber(ListNodes.HOW_MANY, 3))
                .node(3, ListNodes.LIST_TOP,
                        s -> s.withNumber(ListNodes.HOW_MANY, 2).withText(ListNodes.ORDER, "lowest"))
                .wire(1, "list", 2, "list").wire(1, "list", 3, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("iron_ingot=50, gold_ingot=200, coal=50, stone=10",
                describe(evaluator.list(graph.slot(1, "list"))));
        assertEquals("gold_ingot=200, iron_ingot=50, coal=50", describe(evaluator.list(graph.slot(2, "list"))));
        assertEquals("stone=10, iron_ingot=50", describe(evaluator.list(graph.slot(3, "list"))));
    }

    @Test
    void statsAndChecks() {
        Key[] items = {IRON, GOLD, COAL};
        long[] amounts = {30, 90, 60};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts).node(2, ListNodes.LIST_STATS, s -> s)
                .node(3, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "any_above").withNumber("limit", 80))
                .node(4, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "all_above").withNumber("limit", 80))
                .node(5, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "all_below").withNumber("limit", 100))
                .node(6, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "any_below").withNumber("limit", 30))
                .wire(1, "list", 2, "list").wire(1, "list", 3, "list").wire(1, "list", 4, "list")
                .wire(1, "list", 5, "list").wire(1, "list", 6, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals(3, evaluator.value(graph.slot(2, "entries")));
        assertEquals(180, evaluator.value(graph.slot(2, "total")));
        assertEquals(30, evaluator.value(graph.slot(2, "min")));
        assertEquals(90, evaluator.value(graph.slot(2, "max")));
        assertEquals(60, evaluator.value(graph.slot(2, "average")));
        assertEquals(1, evaluator.value(graph.slot(3, "result")), "any above 80");
        assertEquals(0, evaluator.value(graph.slot(4, "result")), "not all above 80");
        assertEquals(1, evaluator.value(graph.slot(5, "result")), "all below 100");
        assertEquals(0, evaluator.value(graph.slot(6, "result")), "none below 30");
    }

    @Test
    void anEmptyListPassesNoCheck() {
        CompiledGraph<Key> graph = new Graph().node(1, ListNodes.LIST_STATS, s -> s)
                .node(2, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "all_below").withNumber("limit", 100))
                .node(3, ListNodes.LIST_TOP, s -> s).wire(3, "list", 1, "list").wire(3, "list", 2, "list")
                .node(4, ListNodes.MAKE_LIST, s -> s).wire(4, "list", 3, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals(0, evaluator.value(graph.slot(1, "entries")));
        assertEquals(0, evaluator.value(graph.slot(1, "average")));
        assertEquals(0, evaluator.value(graph.slot(2, "result")), "all of nothing is no");
    }

    @Test
    void filterKeepsOrDropsATagsEntries() {
        Key ingots = Key.tag("ingots");
        Key[] items = {ingots, Key.tag("gems")};
        long[] amounts = {5, 7};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts)
                .node(2, ListNodes.LIST_FILTER, s -> s.withItem(NodeTypes.TAG, ingots))
                .node(3, ListNodes.LIST_FILTER,
                        s -> s.withItem(NodeTypes.TAG, ingots).withText(ListNodes.KEEP, "drop_tag"))
                .wire(1, "list", 2, "list").wire(1, "list", 3, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("ingots=5", describe(evaluator.list(graph.slot(2, "list"))));
        assertEquals("gems=7", describe(evaluator.list(graph.slot(3, "list"))));
    }

    @Test
    void listsStopAtTheHostsLimit() {
        Key[] items = {IRON, GOLD, COAL, STONE};
        long[] amounts = {1, 2, 3, 4};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts).compiled();
        Host host = new Host();
        host.listLimit = 2;
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(host, 0);
        assertEquals("iron_ingot=1, gold_ingot=2", describe(evaluator.list(graph.slot(1, "list"))));
    }

    @Test
    void anUnchangedListOrTextFeedsNothing() {
        // A shared variable feeds a node whose output does not change with it; the node after that must not run.
        Key[] items = {IRON};
        long[] amounts = {5};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts)
                .node(2, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "n"))
                .node(3, ListNodes.LIST_TOP, s -> s).node(4, ListNodes.LIST_STATS, s -> s)
                .node(5, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, "same"))
                .node(6, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, "[{text}]"))
                .wire(1, "list", 3, "list").wire(2, "value", 3, ListNodes.HOW_MANY).wire(3, "list", 4, "list")
                .wire(2, "value", 5, "a").wire(5, "text", 6, "text").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        Host host = new Host();
        host.value = 3;
        evaluator.run(host, 0);
        long list = evaluator.value(graph.slot(3, "list"));
        long text = evaluator.value(graph.slot(5, "text"));
        host.value = 4;
        evaluator.changed(0);
        evaluator.run(host, 1);
        assertEquals(list, evaluator.value(graph.slot(3, "list")), "the same list is no change");
        assertEquals(text, evaluator.value(graph.slot(5, "text")), "the same text is no change");
        // The read, the variable, Top of a list and the first Text format ran; List statistics and the second did not.
        int ran = LogicEvaluator.READ_COST + NodeTypes.SHARED_VARIABLE.cost() + ListNodes.LIST_TOP.cost()
                + CoreNodes.TEXT_FORMAT.cost();
        assertEquals(ran, evaluator.lastCost(), "nothing after an unchanged list or text ran");
    }

    @Test
    void listsAndTextsFitOnlyTheirOwnInputs() {
        Key[] items = {IRON};
        long[] amounts = {5};
        CompileResult<Key> list = made(new Graph(), items, amounts).node(2, CoreNodes.BAND, s -> s)
                .wire(1, "list", 2, NodeTypes.VALUE).compile();
        assertTrue(list.paused(), "a list into a number");
        assertTrue(list.errors().stream().anyMatch(e -> e.key().equals(PortType.NUMBER.wrongTypeKey())),
                list.errors().toString());
        CompileResult<Key> text = new Graph().node(1, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, "5"))
                .node(2, CoreNodes.BAND, s -> s).wire(1, "text", 2, NodeTypes.VALUE).compile();
        assertTrue(text.paused(), "a text into a number");
        assertTrue(text.errors().stream().anyMatch(e -> e.key().equals(PortType.NUMBER.wrongTypeKey())),
                text.errors().toString());
    }

    @Test
    void aLowerLimitTrimsAHeldListWhenItIsRead() {
        Key[] items = {IRON, GOLD, COAL, STONE};
        long[] amounts = {1, 2, 3, 4};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts)
                .node(2, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "n"))
                .node(3, ListNodes.LIST_CHECK, s -> s.withText(NodeTypes.MODE, "any_above")).wire(1, "list", 3, "list")
                .wire(2, "value", 3, ListNodes.LIMIT).compiled();
        Host host = new Host();
        host.value = 3;
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(host, 0);
        assertEquals(1, evaluator.value(graph.slot(3, "result")), "4 is above 3");
        host.listLimit = 2;
        host.value = 2;
        evaluator.changed(0);
        evaluator.run(host, 1);
        assertEquals(0, evaluator.value(graph.slot(3, "result")),
                "Make a list did not run again, yet its list reads as its first two (1 and 2), none above 2");
    }

    @Test
    void textsAreCutAt256WithoutSplittingAPair() {
        String pair = "\uD83D\uDE00";
        String template = "x".repeat(255) + pair + "tail";
        CompiledGraph<Key> graph = new Graph()
                .node(1, CoreNodes.TEXT_FORMAT, s -> s.withText(CoreNodes.TEMPLATE, template)).compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("x".repeat(255), evaluator.text(graph.slot(1, "text")), "the pair would cross 256, so it goes");
        assertEquals(256, LiveText.cut("y".repeat(300)));
    }

    /** Writes its list output twice in one run, the second time with one entry less. */
    private static final NodeType DOUBLE_WRITER = NodeTypes.registerHosted(
            dev.silencebound.maxtech.lib.api.logic.LogicNodeType.builder("testmod", "testmod:double_writer")
                    .output("list", dev.silencebound.maxtech.lib.api.logic.LogicPortType.LIST)
                    .requiredInput("list", dev.silencebound.maxtech.lib.api.logic.LogicPortType.LIST)
                    .behaviour(context -> {
                        LogicList in = context.list("list");
                        LogicList.Writer first = context.writeList("list");
                        for (int i = 0; i < in.size(); i++) {
                            first.add(in.key(i), in.amount(i));
                        }
                        LogicList.Writer again = context.writeList(0);
                        for (int i = 1; i < in.size(); i++) {
                            again.add(in.key(i), in.amount(i));
                        }
                    }).build(),
            NodeHints.NONE);

    @Test
    void aListWrittenAgainInOneRunKeepsTheLastWriting() {
        Key[] items = {IRON, GOLD, COAL};
        long[] amounts = {1, 2, 3};
        CompiledGraph<Key> graph = made(new Graph(), items, amounts).node(2, DOUBLE_WRITER, s -> s)
                .node(3, ListNodes.LIST_STATS, s -> s).wire(1, "list", 2, "list").wire(2, "list", 3, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals("gold_ingot=2, coal=3", describe(evaluator.list(graph.slot(2, "list"))));
        assertEquals(2, evaluator.value(graph.slot(3, "entries")), "the stale third entry is gone");
    }

    /** Gives the length of its item's id path: a number from the item of a For each pass. */
    private static final NodeType ITEM_LENGTH = NodeTypes.registerHosted(
            dev.silencebound.maxtech.lib.api.logic.LogicNodeType.builder("testmod", "testmod:item_length")
                    .input("item", dev.silencebound.maxtech.lib.api.logic.LogicPortType.ITEM)
                    .setting(new dev.silencebound.maxtech.lib.api.logic.LogicSetting("item",
                            dev.silencebound.maxtech.lib.api.logic.LogicSettingKind.ITEM, 0, 0, 0, List.of(), false,
                            "gui.testmod.logic.setting.item"))
                    .output("length", dev.silencebound.maxtech.lib.api.logic.LogicPortType.NUMBER)
                    .behaviour(context -> context.setNumber("length",
                            context.key("item").map(key -> (long) key.id().getPath().length()).orElse(0L)))
                    .build(),
            NodeHints.NONE.takingRuntimeItem().fittingBranches());

    @Test
    void aForEachBodyWritesListsPerItem() {
        CompiledGraph<Key> graph = new Graph().node(1, NodeTypes.GRAPH_START, s -> s)
                .node(2, NodeTypes.FOR_EACH,
                        s -> s.withText("source", "list").withNumber("items", 2).withItem("item_1", GOLD)
                                .withItem("item_2", COAL))
                .node(3, ITEM_LENGTH, s -> s)
                .node(4, ListNodes.MAKE_LIST, s -> s.withNumber(ListNodes.ENTRIES, 1).withItem("item_1", STONE))
                .node(5, ListNodes.LIST_STATS, s -> s).wire(1, "started", 2, "do").wire(2, "item", 3, "item")
                .wire(3, "length", 4, "amount_1").wire(4, "list", 5, "list").compiled();
        LogicEvaluator<Key> evaluator = new LogicEvaluator<>(graph);
        evaluator.run(new Host(), 0);
        assertEquals(2, evaluator.value(graph.slot(2, "checked")), "two passes");
        assertEquals("stone=4", describe(evaluator.list(graph.slot(4, "list"))), "the last pass's list: coal");
        assertEquals(4, evaluator.value(graph.slot(5, "total")));
    }
}
