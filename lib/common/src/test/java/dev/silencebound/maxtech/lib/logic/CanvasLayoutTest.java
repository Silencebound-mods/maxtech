package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Sticky notes and reroute points (canvas batch 3) are saved with the rule: they round-trip, a rule saved before them
 * saves back byte for byte, bad data does not decode, and they change nothing the compiler makes.
 */
class CanvasLayoutTest {
    private static final Codec<LogicGraph<String>> CODEC = LogicGraph.codec(Codec.STRING);
    private static final Wire WIRE = new Wire(1, "yes", 2, NodeTypes.VALUE);

    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static LogicGraph<String> base() {
        return new TestGraph().node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "on"))
                .node(2, NodeTypes.NOT).wire(1, "yes", 2, NodeTypes.VALUE).build();
    }

    private static LogicGraph<String> annotated() {
        return base().withLayout(new CanvasLayout(List.of(new CanvasLayout.Note(1, 40, -20, "Keeps iron stocked")),
                List.of(new CanvasLayout.Reroute(WIRE, List.of(16, 40, 24, 40)))));
    }

    private static JsonElement encode(LogicGraph<String> graph) {
        return CODEC.encodeStart(JsonOps.INSTANCE, graph).getOrThrow();
    }

    @Test
    void notesAndReroutesRoundTrip() {
        LogicGraph<String> graph = annotated();
        JsonObject json = encode(graph).getAsJsonObject();
        assertTrue(json.has("notes") && json.has("reroutes"), json.toString());
        assertEquals(graph, CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void aGraphSavedBeforeThemSavesExactlyAsBefore() {
        String saved = "{\"version\":1,\"nodes\":[{\"x\":10,\"id\":1,\"type\":\"not\"},"
                + "{\"x\":20,\"id\":2,\"type\":\"not\"}],\"wires\":[{\"from\":1,\"out\":\"result\","
                + "\"to\":2,\"in\":\"value\"}],\"groups\":[{\"id\":1,\"title\":\"A\",\"nodes\":[1]}]}";
        JsonElement json = JsonParser.parseString(saved);
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(CanvasLayout.EMPTY, loaded.layout());
        JsonObject again = encode(loaded).getAsJsonObject();
        assertFalse(again.has("notes") || again.has("reroutes"), "no new keys for a graph without them");
        assertEquals(json, again, "the same data back");
    }

    @Test
    void reroutesOfWiresThatAreGoneAreDroppedOnLoad() {
        LogicGraph<String> base = base();
        Wire gone = new Wire(2, "result", 1, NodeTypes.VALUE);
        LogicGraph<String> graph = new LogicGraph<>(base.nodes(), base.wires(), List.of(), List.of(),
                new CanvasLayout(List.of(), List.of(new CanvasLayout.Reroute(gone, List.of(0, 0)),
                        new CanvasLayout.Reroute(WIRE, List.of(1, 2)), new CanvasLayout.Reroute(WIRE, List.of(3, 4)))));
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, encode(graph)).getOrThrow();
        assertEquals(List.of(new CanvasLayout.Reroute(WIRE, List.of(1, 2))), loaded.layout().reroutes(),
                "the missing wire's points and the second entry for one wire are dropped");
    }

    private static boolean decodes(String layout) {
        String text = "{\"version\":1,\"nodes\":[{\"id\":1,\"type\":\"not\"},{\"id\":2,\"type\":\"not\"}],"
                + "\"wires\":[{\"from\":1,\"out\":\"result\",\"to\":2,\"in\":\"value\"}]," + layout + "}";
        return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(text)).result().isPresent();
    }

    private static String notes(int count, String text) {
        StringBuilder out = new StringBuilder("\"notes\":[");
        for (int i = 0; i < count; i++) {
            out.append(i == 0 ? "" : ",").append("{\"id\":").append(i).append(",\"text\":\"").append(text)
                    .append("\"}");
        }
        return out.append(']').toString();
    }

    private static String reroute(int points) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < points; i++) {
            list.append(i == 0 ? "" : ",").append(i);
        }
        return "\"reroutes\":[{\"from\":1,\"out\":\"result\",\"to\":2,\"in\":\"value\",\"points\":[" + list + "]}]";
    }

    @Test
    void capsAreEnforcedWhenDecoding() {
        assertTrue(decodes(notes(CanvasLayout.MAX_NOTES, "a")));
        assertFalse(decodes(notes(CanvasLayout.MAX_NOTES + 1, "a")), "too many notes");
        assertTrue(decodes(notes(1, "x".repeat(CanvasLayout.MAX_TEXT))));
        assertFalse(decodes(notes(1, "x".repeat(CanvasLayout.MAX_TEXT + 1))), "a text too long");
        assertFalse(decodes(notes(1, "§cred")), "a formatting code");
        assertFalse(decodes(notes(1, "two\\nlines")), "a control character");
        assertTrue(decodes(reroute(CanvasLayout.MAX_POINTS * 2)));
        assertFalse(decodes(reroute(CanvasLayout.MAX_POINTS * 2 + 2)), "too many points");
        assertFalse(decodes(reroute(3)), "points come in pairs");
    }

    @Test
    void theCompilerIgnoresThem() {
        CompileResult<String> plain = LogicCompiler.compile(base(), 64);
        CompileResult<String> annotated = LogicCompiler.compile(annotated(), 64);
        assertEquals(plain.errors(), annotated.errors());
        assertEquals(plain.graph().orElseThrow().nodes.length, annotated.graph().orElseThrow().nodes.length);
        assertEquals(plain.graph().orElseThrow().initialValues.length,
                annotated.graph().orElseThrow().initialValues.length);
    }

    @Test
    void aSubRuleBodyKeepsItsNotes() {
        LogicGraph<String> body = annotated();
        SubRule<String> rule = new SubRule<>(7, "Inner", body, 0);
        LogicGraph<String> graph = base().withSubRules(List.of(rule));
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, encode(graph)).getOrThrow();
        assertEquals(body.layout(), loaded.subRule(7).orElseThrow().body().layout());
    }

    @Test
    void duplicateNoteIdsAreDroppedOnLoad() {
        LogicGraph<String> graph = base().withLayout(new CanvasLayout(List.of(new CanvasLayout.Note(3, 0, 0, "first"),
                new CanvasLayout.Note(3, 8, 8, "second"), new CanvasLayout.Note(4, 0, 0, "other")), List.of()));
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, encode(graph)).getOrThrow();
        assertEquals(List.of(new CanvasLayout.Note(3, 0, 0, "first"), new CanvasLayout.Note(4, 0, 0, "other")),
                loaded.layout().notes(), "the first note of an id stays");
    }

    @Test
    void aSubRuleBodyIsPrunedOnLoad() {
        LogicGraph<String> base = base();
        Wire gone = new Wire(2, "result", 1, NodeTypes.VALUE);
        LogicGraph<String> body = new LogicGraph<>(base.nodes(), base.wires(), List.of(), List.of(), new CanvasLayout(
                List.of(new CanvasLayout.Note(1, 0, 0, "a"), new CanvasLayout.Note(1, 0, 0, "b")),
                List.of(new CanvasLayout.Reroute(gone, List.of(0, 0)), new CanvasLayout.Reroute(WIRE, List.of(1, 2)))));
        LogicGraph<String> graph = base().withSubRules(List.of(new SubRule<>(7, "Inner", body, 0)));
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, encode(graph)).getOrThrow();
        assertEquals(
                new CanvasLayout(List.of(new CanvasLayout.Note(1, 0, 0, "a")),
                        List.of(new CanvasLayout.Reroute(WIRE, List.of(1, 2)))),
                loaded.subRule(7).orElseThrow().body().layout());
    }

    @Test
    void positionsAreClampedWhenDecoding() {
        String text = "{\"version\":1,\"nodes\":[{\"id\":1,\"type\":\"not\"},{\"id\":2,\"type\":\"not\"}],"
                + "\"wires\":[{\"from\":1,\"out\":\"result\",\"to\":2,\"in\":\"value\"}],"
                + "\"notes\":[{\"id\":1,\"x\":2000000000,\"y\":-2000000000}],"
                + "\"reroutes\":[{\"from\":1,\"out\":\"result\",\"to\":2,\"in\":\"value\","
                + "\"points\":[2147483647,-2147483648]}]}";
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(text)).getOrThrow();
        CanvasLayout.Note note = loaded.layout().notes().get(0);
        assertEquals(CanvasLayout.MAX_COORD, note.x());
        assertEquals(-CanvasLayout.MAX_COORD, note.y());
        assertEquals(List.of(CanvasLayout.MAX_COORD, -CanvasLayout.MAX_COORD),
                loaded.layout().reroutes().get(0).points());
    }

    @Test
    void makingASubRuleCarriesTheBendsOfWiresMovedInside() {
        LogicGraph<String> graph = new TestGraph()
                .node(1, NodeTypes.SHARED_VARIABLE, s -> s.withText(NodeTypes.NAME, "on")).node(2, NodeTypes.NOT)
                .node(3, NodeTypes.NOT).wire(1, "yes", 2, NodeTypes.VALUE).wire(2, "result", 3, NodeTypes.VALUE)
                .build();
        Wire outside = new Wire(2, "result", 3, NodeTypes.VALUE);
        graph = graph.withLayout(new CanvasLayout(List.of(new CanvasLayout.Note(1, 0, 0, "outer")), List.of(
                new CanvasLayout.Reroute(WIRE, List.of(16, 40)), new CanvasLayout.Reroute(outside, List.of(90, 40)))));
        SubRules.Extracted<String> made = SubRules.extract(graph, List.of(1, 2), 9, "Inner").made().orElseThrow();
        assertEquals(List.of(new CanvasLayout.Reroute(WIRE, List.of(16, 40))), made.rule().body().layout().reroutes(),
                "the bend of the wire moved inside goes with it");
        assertEquals(List.of(), made.rule().body().layout().notes(), "notes stay on the outer level");
        assertEquals(List.of(new CanvasLayout.Note(1, 0, 0, "outer")), made.graph().layout().notes());
    }
}
