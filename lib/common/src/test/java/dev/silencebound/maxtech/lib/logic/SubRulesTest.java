package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Sub-rules (canvas batch 2): making one from a selection, inlining it when the rule compiles, refusing loops and deep
 * nesting, saving it with the rule, and keeping a network's sub-rules apart.
 */
class SubRulesTest {
    private static final Codec<LogicGraph<String>> CODEC = LogicGraph.codec(Codec.STRING);

    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static LogicNode<CoreNodesTest.Key> node(int id, NodeType type,
            UnaryOperator<NodeSettings<CoreNodesTest.Key>> settings) {
        return new LogicNode<>(id, type, id * 10, id, settings.apply(NodeSettings.empty()));
    }

    /**
     * A shared variable (1) into a compare above 100 (2); its turned yes and turned no count up and down (3); the count
     * goes to a compare above 1 (4), and the compare's result to a not (5).
     */
    private static LogicGraph<CoreNodesTest.Key> stockRule() {
        List<LogicNode<CoreNodesTest.Key>> nodes = List.of(
                node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "stock")),
                node(2, NodeTypes.COMPARE, s -> s.withNumber(NodeTypes.THRESHOLD, 100)),
                node(3, NodeTypes.COUNTER, s -> s),
                node(4, NodeTypes.COMPARE, s -> s.withNumber(NodeTypes.THRESHOLD, 1)), node(5, NodeTypes.NOT, s -> s));
        List<Wire> wires = List.of(new Wire(1, "value", 2, "value"), new Wire(2, "turned_yes", 3, "up"),
                new Wire(2, "turned_no", 3, "down"), new Wire(3, "count", 4, "value"),
                new Wire(2, "result", 5, "value"));
        return new LogicGraph<>(nodes, wires);
    }

    private static SubRules.Extracted<CoreNodesTest.Key> extractStock() {
        return SubRules.extract(stockRule(), List.of(2, 3), 77, "Keep stock").made().orElseThrow();
    }

    @Test
    void portsComeFromTheWiresCrossingTheSelection() {
        SubRules.Extracted<CoreNodesTest.Key> made = extractStock();
        LogicNode<CoreNodesTest.Key> call = Objects.requireNonNull(made.graph().node(made.node()));
        List<Port> inputs = call.type().inputs(call.settings());
        List<Port> outputs = call.type().outputs(call.settings());
        assertEquals(1, inputs.size(), "one outside source feeds the selection");
        assertEquals(PortType.NUMBER, inputs.get(0).type());
        assertEquals("value", inputs.get(0).nameKey(), "named after the outside output");
        assertTrue(inputs.get(0).required(), "the compare inside needs its value");
        assertEquals(2, outputs.size(), "the count and the result leave the selection");
        assertEquals(Set.of(PortType.NUMBER, PortType.YES_NO), Set.of(outputs.get(0).type(), outputs.get(1).type()));
        assertEquals(List.of(77L), made.graph().subRules().stream().map(SubRule::id).toList());
        assertEquals(4, made.graph().nodes().size(), "1, 4, 5 and the sub-rule node");
        for (Wire wire : made.graph().wires()) {
            assertFalse(wire.from() == 2 || wire.to() == 2 || wire.from() == 3 || wire.to() == 3,
                    "no outside wire touches a node that moved inside: " + wire);
        }
        assertEquals(5, made.rule().body().wires().size(), "two wires inside, one from the input, two to outputs");
    }

    @Test
    void aRuleUsingASubRuleBehavesLikeTheInlinedGraph() {
        CompiledGraph<CoreNodesTest.Key> plain = LogicCompiler.compile(stockRule(), 64).graph().orElseThrow();
        CompileResult<CoreNodesTest.Key> withSub = LogicCompiler.compile(extractStock().graph(), 64);
        assertTrue(withSub.errors().isEmpty(), () -> "compiles: " + withSub.errors());
        CompiledGraph<CoreNodesTest.Key> sub = withSub.graph().orElseThrow();
        assertEquals(plain.size(), sub.size(), "same node count, so the same cost");
        CoreNodesTest.Host a = new CoreNodesTest.Host();
        CoreNodesTest.Host b = new CoreNodesTest.Host();
        LogicEvaluator<CoreNodesTest.Key> left = new LogicEvaluator<>(plain);
        LogicEvaluator<CoreNodesTest.Key> right = new LogicEvaluator<>(sub);
        long[] steps = {50, 150, 90, 200, 300, 20, 120};
        for (int i = 0; i < steps.length; i++) {
            a.value = steps[i];
            b.value = steps[i];
            left.changed(0);
            right.changed(0);
            left.run(a, i);
            right.run(b, i);
            assertEquals(left.value(plain.slot(4, "result")), right.value(sub.slot(4, "result")), "4 at step " + i);
            assertEquals(left.value(plain.slot(5, "result")), right.value(sub.slot(5, "result")), "5 at step " + i);
        }
        assertEquals(0, right.value(sub.slot(5, "result")), "120 is above 100, so not is no");
    }

    /** Per inlined copy, the type and settings of the body node it copies. */
    private static Map<Integer, String> copies(SubRules.Expanded<CoreNodesTest.Key> expanded) {
        Map<Integer, String> out = new HashMap<>();
        for (int id : expanded.origin().keySet()) {
            LogicNode<CoreNodesTest.Key> node = Objects.requireNonNull(expanded.graph().node(id));
            out.put(id, node.type().id() + " " + node.settings() + " from " + expanded.origin().get(id));
        }
        return out;
    }

    @Test
    void inlinedIdsStayTheSameWhenTheRuleChangesElsewhere() {
        SubRules.Extracted<CoreNodesTest.Key> made = extractStock();
        SubRules.Expanded<CoreNodesTest.Key> first = SubRules.expand(made.graph(), 64);
        Map<Integer, String> before = copies(first);
        assertEquals(2, before.size(), "the compare and the counter are copied");
        for (int id : before.keySet()) {
            assertTrue(id < 0 && id != GraphError.GRAPH, "copies have negative ids");
        }
        LogicNode<CoreNodesTest.Key> call = Objects.requireNonNull(made.graph().node(made.node()));
        List<LogicNode<CoreNodesTest.Key>> nodes = new ArrayList<>();
        for (LogicNode<CoreNodesTest.Key> each : made.graph().nodes()) {
            nodes.add(each.id() == call.id()
                    ? new LogicNode<>(call.id(), call.type(), call.x() + 300, call.y() - 50, call.settings())
                    : each);
        }
        LogicGraph<CoreNodesTest.Key> moved = new LogicGraph<>(nodes, made.graph().wires(), List.of(),
                made.graph().subRules()).with(node(40, NodeTypes.NOT, s -> s));
        assertEquals(before, copies(SubRules.expand(moved, 64)),
                "another node and a moved sub-rule node keep each copy's id, node and settings");

        LogicGraph<CoreNodesTest.Key> twice = made.graph()
                .with(new LogicNode<>(60, call.type(), 0, 0, call.settings()));
        Map<Integer, String> both = copies(SubRules.expand(twice, 64));
        assertEquals(4, both.size(), "a second sub-rule node gets its own copies");
        assertTrue(both.entrySet().containsAll(before.entrySet()), "and the first keeps its ids");
        assertEquals(both, copies(SubRules.expand(twice, 64)), "the same ids on every compile");
    }

    /** A sub-rule with id {@code id} whose body runs the sub-rule {@code calls} (0: none) once. */
    private static SubRule<CoreNodesTest.Key> nested(long id, long calls) {
        List<LogicNode<CoreNodesTest.Key>> body = new ArrayList<>();
        body.add(new LogicNode<>(1, NodeTypes.CONSTANT, 0, 0, NodeSettings.empty()));
        if (calls != 0) {
            body.add(new LogicNode<>(2, NodeTypes.SUBRULE, 0, 0,
                    NodeSettings.<CoreNodesTest.Key>empty().withNumber(SubRules.ID, calls)));
        }
        return new SubRule<>(id, "R" + id, new LogicGraph<>(body, List.of()));
    }

    private static LogicGraph<CoreNodesTest.Key> calling(long id, List<SubRule<CoreNodesTest.Key>> rules) {
        return new LogicGraph<>(
                List.of(new LogicNode<>(1, NodeTypes.SUBRULE, 0, 0,
                        NodeSettings.<CoreNodesTest.Key>empty().withNumber(SubRules.ID, id))),
                List.of(), List.of(), rules);
    }

    @Test
    void subRulesRunningEachOtherAreRefused() {
        CompileResult<CoreNodesTest.Key> loop = LogicCompiler.compile(calling(1, List.of(nested(1, 2), nested(2, 1))),
                64);
        assertEquals(List.of(GraphError.node(1, SubRules.LOOP)), loop.errors());
        CompileResult<CoreNodesTest.Key> self = LogicCompiler.compile(calling(3, List.of(nested(3, 3))), 64);
        assertEquals(List.of(GraphError.node(1, SubRules.LOOP)), self.errors());
        CompileResult<CoreNodesTest.Key> fine = LogicCompiler.compile(calling(1, List.of(nested(1, 2), nested(2, 0))),
                64);
        assertTrue(fine.errors().isEmpty(), () -> "a chain is fine: " + fine.errors());
    }

    @Test
    void nestingStopsAtTheDepthCapAndTheNodeLimit() {
        List<SubRule<CoreNodesTest.Key>> chain = new ArrayList<>();
        for (int i = 1; i <= SubRules.MAX_DEPTH + 1; i++) {
            chain.add(nested(i, i <= SubRules.MAX_DEPTH ? i + 1 : 0));
        }
        CompileResult<CoreNodesTest.Key> deep = LogicCompiler.compile(calling(1, chain), 64);
        assertEquals(List.of(new GraphError(1, "", SubRules.TOO_DEEP, Integer.toString(SubRules.MAX_DEPTH))),
                deep.errors());
        CompileResult<CoreNodesTest.Key> ok = LogicCompiler.compile(calling(2, chain), 64);
        assertTrue(ok.errors().isEmpty(), () -> "one level less is fine: " + ok.errors());
        CompileResult<CoreNodesTest.Key> big = LogicCompiler.compile(calling(2, chain), 3);
        assertEquals(LogicLang.TOO_MANY_NODES, big.errors().get(0).key(), "inlined nodes count against the limit");
    }

    @Test
    void problemsInsideShowOnTheSubRuleNode() {
        SubRules.Extracted<CoreNodesTest.Key> made = extractStock();
        LogicGraph<CoreNodesTest.Key> unwired = new LogicGraph<>(made.graph().nodes(),
                made.graph().wires().stream().filter(wire -> wire.to() != made.node()).toList(), List.of(),
                made.graph().subRules());
        CompileResult<CoreNodesTest.Key> result = LogicCompiler.compile(unwired, 64);
        assertEquals(1, result.errors().size());
        assertEquals(made.node(), result.errors().get(0).node());
        assertEquals(PortType.NUMBER.connectKey(), result.errors().get(0).key(), "the required input needs a wire");

        SubRule<CoreNodesTest.Key> rule = made.rule();
        List<Wire> inner = rule.body().wires().stream().filter(wire -> !wire.input().equals("up")).toList();
        LogicGraph<CoreNodesTest.Key> broken = made.graph()
                .withSubRules(List.of(rule.withBody(new LogicGraph<>(rule.body().nodes(), inner))));
        assertEquals(List.of(GraphError.node(made.node(), SubRules.BROKEN)), LogicCompiler.compile(broken, 64).errors(),
                "a counter inside without its count up wire");
    }

    @Test
    void boundaryNodesOutsideASubRuleAndForbiddenNodesInsideAreRefused() {
        LogicGraph<CoreNodesTest.Key> outside = new LogicGraph<>(
                List.of(node(1, NodeTypes.SUBRULE_INPUT, s -> SubRules.boundary("x", PortType.NUMBER))), List.of());
        assertEquals(List.of(GraphError.node(1, SubRules.OUTSIDE)), LogicCompiler.compile(outside, 64).errors());
        SubRule<CoreNodesTest.Key> holdsParameter = new SubRule<>(5, "P", new LogicGraph<>(
                List.of(node(1, NodeTypes.PARAMETER, s -> s.withText(NodeTypes.NAME, "p"))), List.of()));
        assertEquals(List.of(GraphError.node(1, SubRules.FORBIDDEN)),
                LogicCompiler.compile(calling(5, List.of(holdsParameter)), 64).errors());
        assertEquals(SubRules.BAD_SELECTION, SubRules.extract(stockRule(), List.of(), 9, "x").refused());
    }

    private static LogicGraph<String> stringRule() {
        SubRule<String> rule = new SubRule<>(-42, "Inner",
                new TestGraph().node(1, NodeTypes.SUBRULE_INPUT, s -> SubRules.boundary("in", PortType.YES_NO))
                        .node(2, NodeTypes.NOT)
                        .node(3, NodeTypes.SUBRULE_OUTPUT, s -> SubRules.boundary("out", PortType.YES_NO))
                        .wire(1, "value", 2, "value").wire(2, "result", 3, "value").build());
        LogicGraph<String> outer = new TestGraph()
                .node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "on"))
                .node(2, NodeTypes.SUBRULE, s -> SubRules.callSettings(rule)).node(3, NodeTypes.NOT)
                .wire(1, "yes", 2, "in1").wire(2, "out3", 3, "value").build();
        return outer.withSubRules(List.of(rule));
    }

    @Test
    void subRulesSaveWithTheRuleAndOldRulesSaveAsBefore() {
        LogicGraph<String> rule = stringRule();
        JsonElement json = CODEC.encodeStart(JsonOps.INSTANCE, rule).getOrThrow();
        assertTrue(json.getAsJsonObject().has("subrules"));
        assertEquals(rule, CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(), "round trip");
        assertTrue(LogicCompiler.compile(rule, 64).errors().isEmpty());

        String saved = "{\"version\":1,\"nodes\":[{\"x\":10,\"id\":1,\"type\":\"not\"},"
                + "{\"x\":20,\"id\":2,\"type\":\"not\"}],\"wires\":[{\"from\":1,\"out\":\"result\","
                + "\"to\":2,\"in\":\"value\"}]}";
        JsonElement old = JsonParser.parseString(saved);
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertEquals(List.of(), loaded.subRules());
        JsonObject again = CODEC.encodeStart(JsonOps.INSTANCE, loaded).getOrThrow().getAsJsonObject();
        assertFalse(again.has("subrules"));
        assertEquals(old, again, "byte for byte the same data");
    }

    @Test
    void malformedSubRulesDoNotDecode() {
        JsonObject json = CODEC.encodeStart(JsonOps.INSTANCE, stringRule()).getOrThrow().getAsJsonObject();
        JsonObject zeroId = json.deepCopy();
        zeroId.getAsJsonArray("subrules").get(0).getAsJsonObject().addProperty("id", 0);
        assertTrue(CODEC.parse(JsonOps.INSTANCE, zeroId).error().isPresent(), "id 0");
        JsonObject longName = json.deepCopy();
        longName.getAsJsonArray("subrules").get(0).getAsJsonObject().addProperty("name", "x".repeat(25));
        assertTrue(CODEC.parse(JsonOps.INSTANCE, longName).error().isPresent(), "name over 24");
        JsonObject many = json.deepCopy();
        for (int i = 0; i < SubRule.HARD_MAX; i++) {
            many.getAsJsonArray("subrules").add(many.getAsJsonArray("subrules").get(0).deepCopy());
        }
        assertTrue(CODEC.parse(JsonOps.INSTANCE, many).error().isPresent(), "more than the cap");
    }

    @Test
    void theHostRefusesWhatTheCodecLets() {
        LogicGraph<String> rule = stringRule();
        assertTrue(SubRules.check(rule, 64).isEmpty());
        SubRule<String> first = rule.subRules().get(0);
        assertEquals(List.of(SubRules.DAMAGED),
                SubRules.check(rule.withSubRules(List.of(first, first)), 64).orElseThrow(), "one id twice");
        assertEquals(LogicLang.TOO_MANY_NODES, SubRules.check(rule, 2).orElseThrow().get(0), "body over the limit");
        assertEquals(List.of(SubRules.DAMAGED), SubRules
                .check(rule.withSubRules(List.of(new SubRule<>(first.id(), "100%s", first.body()))), 64).orElseThrow(),
                "a name with a format sign");
        List<LogicNode<String>> wide = new ArrayList<>();
        for (int i = 1; i <= SubRules.MAX_PORTS + 1; i++) {
            wide.add(new LogicNode<>(i, NodeTypes.SUBRULE_INPUT, 0, i, SubRules.boundary("in " + i, PortType.NUMBER)));
        }
        LogicGraph<String> tooWide = rule.withSubRules(List.of(first.withBody(new LogicGraph<>(wide, List.of()))));
        assertEquals(SubRules.TOO_MANY_PORTS, SubRules.check(tooWide, 64).orElseThrow().get(0));
    }

    @Test
    void unusedSubRulesAreDroppedAndNestedOnesKept() {
        LogicGraph<CoreNodesTest.Key> graph = calling(1, List.of(nested(1, 2), nested(2, 0), nested(3, 0)));
        assertEquals(List.of(1L, 2L), SubRules.pruned(graph).subRules().stream().map(SubRule::id).toList());
    }

    @Test
    void savesKeepOtherPeoplesChangesAndImportsNeverOverwrite() {
        SubRule<CoreNodesTest.Key> mine = nested(1, 0);
        SubRule<CoreNodesTest.Key> theirs = new SubRule<>(1, "Changed", mine.body());
        LogicGraph<CoreNodesTest.Key> graph = calling(1, List.of(mine));
        Map<Long, SubRule<CoreNodesTest.Key>> library = Map.of(1L, theirs);

        SubRules.Saved<CoreNodesTest.Key> stale = SubRules.reconcile(graph, library, Set.of());
        assertEquals(List.of(theirs), stale.graph().subRules(), "not edited here: the network's version wins");
        assertTrue(stale.changed().isEmpty());
        assertEquals("Changed",
                Objects.requireNonNull(stale.graph().node(1)).settings().text(SubRules.NAME).orElseThrow(),
                "the node follows the sub-rule");

        SubRules.Saved<CoreNodesTest.Key> edited = SubRules.reconcile(graph, library, Set.of(1L));
        assertEquals(List.of(mine.withRev(1)), edited.graph().subRules(), "edited here: kept, one revision on");
        assertEquals(Map.of(1L, mine.withRev(1)), edited.changed(), "and carried to the network");

        LogicGraph<CoreNodesTest.Key> imported = SubRules.adopt(graph, library, () -> 99);
        assertEquals(List.of(99L), imported.subRules().stream().map(SubRule::id).toList(), "a clash gets a new id");
        assertEquals(99L, SubRules.id(Objects.requireNonNull(imported.node(1)).settings()));
        assertEquals(graph, SubRules.adopt(graph, Map.of(1L, mine), () -> 99), "the same sub-rule stays");
        assertNotEquals(0, SubRules.adopt(graph, library, () -> 99).subRules().get(0).id());
    }

    @Test
    void theNewerVersionWinsWhateverTheOrder() {
        SubRule<CoreNodesTest.Key> old = nested(1, 0);
        SubRule<CoreNodesTest.Key> newer = new SubRule<>(1, "Newer", old.body(), 3);
        LogicGraph<CoreNodesTest.Key> graph = calling(1, List.of(old.withRev(2)));

        assertEquals(List.of(newer), SubRules.reconcile(graph, Map.of(1L, newer), Set.of()).graph().subRules(),
                "the library's is newer: taken");
        SubRules.Saved<CoreNodesTest.Key> mineNewer = SubRules.reconcile(calling(1, List.of(old.withRev(5))),
                Map.of(1L, newer), Set.of());
        assertEquals(List.of(old.withRev(5)), mineNewer.graph().subRules(), "the rule's own is newer: kept");
        assertEquals(Map.of(1L, old.withRev(5)), mineNewer.changed(), "and carried to the others");
        assertEquals(List.of(newer.withRev(2)),
                SubRules.reconcile(graph, Map.of(1L, newer.withRev(2)), Set.of()).graph().subRules(),
                "a tie: the library's");

        SubRules.Saved<CoreNodesTest.Key> edited = SubRules.reconcile(graph, Map.of(1L, newer), Set.of(1L));
        assertEquals(List.of(old.withRev(4)), edited.graph().subRules(), "edited here: above both");

        for (List<SubRule<CoreNodesTest.Key>> order : List.of(List.of(old, newer, old.withRev(1)),
                List.of(old.withRev(1), newer, old), List.of(newer, old, old.withRev(1)))) {
            Map<Long, SubRule<CoreNodesTest.Key>> library = new LinkedHashMap<>();
            for (SubRule<CoreNodesTest.Key> rule : order) {
                SubRules.collect(calling(1, List.of(rule)), library);
            }
            assertEquals(newer, library.get(1L), "the highest revision in any order: " + order);
        }
    }

    @Test
    void aChangeCarriesTheNestedSubRulesItRuns() {
        LogicGraph<CoreNodesTest.Key> target = calling(1, List.of(nested(1, 0)));
        SubRule<CoreNodesTest.Key> one = nested(1, 2).withRev(1);
        SubRule<CoreNodesTest.Key> two = nested(2, 0);
        Map<Long, SubRule<CoreNodesTest.Key>> source = Map.of(1L, one, 2L, two);
        LogicGraph<CoreNodesTest.Key> carried = SubRules.carry(target, Map.of(1L, one), source, 64).orElseThrow();
        assertEquals(List.of(one, two), carried.subRules(), "the sub-rule it now runs came along");
        assertTrue(LogicCompiler.compile(carried, 64).errors().isEmpty(),
                () -> "and it compiles: " + LogicCompiler.compile(carried, 64).errors());

        assertEquals(Optional.empty(), SubRules.carry(calling(3, List.of(nested(3, 0))), Map.of(1L, one), source, 64),
                "a rule not using it is left alone");
        SubRule<CoreNodesTest.Key> loop = nested(2, 1);
        assertEquals(Optional.empty(),
                SubRules.carry(calling(2, List.of(nested(1, 0), loop)), Map.of(1L, one), source, 64),
                "its own 2 runs 1, which would now run 2: refused");
        assertEquals(Optional.empty(), SubRules.carry(target, Map.of(1L, one), Map.of(1L, one), 64),
                "the nested one not to be found: refused");
        List<SubRule<CoreNodesTest.Key>> chain = new ArrayList<>();
        Map<Long, SubRule<CoreNodesTest.Key>> deep = new HashMap<>();
        for (int i = 1; i <= SubRules.MAX_DEPTH + 1; i++) {
            SubRule<CoreNodesTest.Key> rule = nested(i, i <= SubRules.MAX_DEPTH ? i + 1 : 0).withRev(1);
            chain.add(rule);
            deep.put((long) i, rule);
        }
        assertEquals(Optional.empty(), SubRules.carry(target, Map.of(1L, chain.get(0)), deep, 64),
                "nesting past the cap: refused");
        assertTrue(SubRules.carry(target, Map.of(1L, chain.get(1).withId(1)), deep, 64).isPresent(),
                "one level less is fine");
    }

    @Test
    void subRuleOutputsFeedOtherSubRules() {
        LogicGraph<String> rule = stringRule();
        SubRule<String> inner = rule.subRules().get(0);
        LogicGraph<String> chained = new TestGraph()
                .node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "on"))
                .node(2, NodeTypes.SUBRULE, s -> SubRules.callSettings(inner))
                .node(3, NodeTypes.SUBRULE, s -> SubRules.callSettings(inner)).node(4, NodeTypes.NOT)
                .wire(1, "yes", 2, "in1").wire(2, "out3", 3, "in1").wire(3, "out3", 4, "value").build()
                .withSubRules(List.of(inner));
        assertEquals(List.of(), LogicCompiler.compile(chained, 64).errors(), "one sub-rule into another");

        SubRule<String> outer = new SubRule<>(7, "Outer",
                new TestGraph().node(1, NodeTypes.SUBRULE_INPUT, s -> SubRules.boundary("in", PortType.YES_NO))
                        .node(2, NodeTypes.SUBRULE, s -> SubRules.callSettings(inner))
                        .node(3, NodeTypes.SUBRULE_OUTPUT, s -> SubRules.boundary("out", PortType.YES_NO))
                        .wire(1, "value", 2, "in1").wire(2, "out3", 3, "value").build());
        LogicGraph<String> nestedRule = new TestGraph()
                .node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "on"))
                .node(2, NodeTypes.SUBRULE, s -> SubRules.callSettings(outer))
                .node(3, NodeTypes.SUBRULE, s -> SubRules.callSettings(outer)).node(4, NodeTypes.NOT)
                .wire(1, "yes", 2, "in1").wire(2, "out3", 3, "in1").wire(3, "out3", 4, "value").build()
                .withSubRules(List.of(outer, inner));
        assertEquals(List.of(), LogicCompiler.compile(nestedRule, 64).errors(),
                "an input passed straight on to a nested sub-rule, and its output on to the next");

        LogicGraph<String> wrong = new TestGraph().node(1, NodeTypes.COUNTER)
                .node(2, NodeTypes.SUBRULE, s -> SubRules.callSettings(inner)).wire(1, "count", 2, "in1").build()
                .withSubRules(List.of(inner));
        assertEquals(List.of(GraphError.port(2, "in1", PortType.YES_NO.wrongTypeKey())),
                LogicCompiler.compile(wrong, 64).errors(), "a number into a yes/no input is still refused");
    }

    @Test
    void aRevisionSavesAndLoads() {
        LogicGraph<String> rule = stringRule();
        LogicGraph<String> revised = rule.withSubRules(List.of(rule.subRules().get(0).withRev(7)));
        JsonElement json = CODEC.encodeStart(JsonOps.INSTANCE, revised).getOrThrow();
        assertEquals(7,
                json.getAsJsonObject().getAsJsonArray("subrules").get(0).getAsJsonObject().get("rev").getAsLong());
        assertEquals(revised, CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        JsonElement plain = CODEC.encodeStart(JsonOps.INSTANCE, rule).getOrThrow();
        assertFalse(plain.getAsJsonObject().getAsJsonArray("subrules").get(0).getAsJsonObject().has("rev"),
                "left out while 0");
    }
}
