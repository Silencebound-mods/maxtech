package dev.silencebound.maxtech.lib.logic.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.logic.CanvasLayout;
import dev.silencebound.maxtech.lib.logic.CardEdits;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Wire;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Editing sticky notes and reroute points (canvas batch 3): the snapshot carries them, caps hold, points follow their
 * wire, and other edits of the rule keep them.
 */
class CanvasNotesEditingTest {
    private static final Wire WIRE = new Wire(1, "yes", 2, "value");

    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    /** A shared variable (1) into a not (2). */
    private static LogicGraph<String> graph() {
        LogicNode<String> source = new LogicNode<>(1, NodeTypes.SHARED_VARIABLE, 0, 0,
                NodeSettings.<String>empty().withText(NodeTypes.NAME, "on"));
        return new LogicGraph<>(List.of(source, new LogicNode<>(2, NodeTypes.NOT, 80, 0, NodeSettings.empty())),
                List.of(WIRE));
    }

    @Test
    void notesSaveWithTheSnapshotAndAreCapped() {
        EditorGraph<String> graph = new EditorGraph<>(graph());
        int id = graph.addNote(8, 16, "Turns the §clamp\n on");
        assertTrue(id > 0);
        assertEquals("Turns the  clamp  on", Objects.requireNonNull(graph.stickyNote(id)).text(),
                "codes and control characters cleaned");
        assertTrue(graph.moveNote(id, 40, 48));
        assertTrue(graph.setNoteText(id, "x".repeat(CanvasLayout.MAX_TEXT + 10)));
        assertEquals(CanvasLayout.MAX_TEXT, Objects.requireNonNull(graph.stickyNote(id)).text().length(),
                "cut to the cap");
        LogicGraph<String> snapshot = graph.snapshot();
        assertEquals(List.of(new CanvasLayout.Note(id, 40, 48, "x".repeat(CanvasLayout.MAX_TEXT))),
                snapshot.layout().notes());
        for (int i = 1; i < CanvasLayout.MAX_NOTES; i++) {
            assertTrue(graph.addNote(0, 0, "n") > 0);
        }
        assertEquals(-1, graph.addNote(0, 0, "one too many"));
        assertTrue(graph.removeNote(id));
        assertFalse(graph.removeNote(id));
    }

    @Test
    void reroutePointsFollowTheirWire() {
        EditorGraph<String> graph = new EditorGraph<>(graph());
        assertTrue(graph.addPoint(WIRE, 0, 40, 40));
        assertTrue(graph.addPoint(WIRE, 0, 20, 40), "inserted nearer the output");
        assertEquals(List.of(20, 40, 40, 40), graph.points(WIRE));
        assertTrue(graph.movePoint(WIRE, 1, 44, 48));
        for (int i = 2; i < CanvasLayout.MAX_POINTS; i++) {
            assertTrue(graph.addPoint(WIRE, 9, 60, 60));
        }
        assertFalse(graph.addPoint(WIRE, 0, 1, 1), "at most " + CanvasLayout.MAX_POINTS + " points");
        assertTrue(graph.removePoint(WIRE, 0));
        assertEquals(List.of(44, 48, 60, 60, 60, 60), graph.snapshot().layout().points(WIRE));
        assertFalse(graph.addPoint(new Wire(2, "result", 1, "value"), 0, 0, 0), "no such wire");

        assertTrue(graph.remove(WIRE));
        assertTrue(graph.connect(1, "yes", 2, "value").made());
        assertEquals(List.of(), graph.points(WIRE), "a wire made again runs straight");
        assertEquals(CanvasLayout.EMPTY, graph.snapshot().layout());
    }

    @Test
    void undoGivesBackNotesAndPoints() {
        EditorGraph<String> graph = new EditorGraph<>(graph());
        graph.addNote(0, 0, "before");
        graph.addPoint(WIRE, 0, 30, 30);
        LogicGraph<String> before = graph.snapshot();
        graph.removeNote(graph.stickyNotes().get(0).id());
        graph.removePoint(WIRE, 0);
        graph.load(before);
        assertEquals(before, graph.snapshot(), "undo restores both");
    }

    @Test
    void aCardEditKeepsThem() {
        EditorGraph<String> graph = new EditorGraph<>(graph());
        graph.addNote(0, 0, "keep me");
        graph.addPoint(WIRE, 0, 30, 30);
        LogicGraph<String> annotated = graph.snapshot();
        LogicGraph<String> edited = CardEdits
                .set(annotated, 1, NodeTypes.NAME, new dev.silencebound.maxtech.lib.logic.SettingValue.Text<>("other"))
                .graph().orElseThrow();
        assertEquals(annotated.layout(), edited.layout());
    }

    @Test
    void cleaningNeverSplitsASurrogatePair() {
        String text = "x".repeat(CanvasLayout.MAX_TEXT - 1) + "\uD83D\uDE00";
        String clean = EditorGraph.cleanNoteText(text);
        assertEquals("x".repeat(CanvasLayout.MAX_TEXT - 1), clean, "the emoji that does not fit goes whole");
        assertEquals("a\uD83D\uDE00b", EditorGraph.cleanNoteText("a\uD83D\uDE00b"), "one that fits stays");
    }
}
