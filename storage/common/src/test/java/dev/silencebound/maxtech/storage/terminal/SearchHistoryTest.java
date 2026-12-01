package dev.silencebound.maxtech.storage.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SearchHistoryTest {
    @Test
    void upAndDownWalkLikeAShell() {
        SearchHistory history = new SearchHistory();
        history.record("iron");
        history.record("@maxtech");
        history.record("gold");
        assertEquals("gold", history.older("dra"), "the newest first");
        assertEquals("@maxtech", history.older("gold"));
        assertEquals("iron", history.older("@maxtech"));
        assertNull(history.older("iron"), "nothing older stays on the oldest");
        assertEquals("@maxtech", history.newer());
        assertEquals("gold", history.newer());
        assertEquals("dra", history.newer(), "the way down ends at what was typed");
        assertNull(history.newer(), "no walk under way");
    }

    @Test
    void typingEndsTheWalk() {
        SearchHistory history = new SearchHistory();
        history.record("a");
        history.record("b");
        assertEquals("b", history.older(""));
        history.resetCursor();
        assertEquals("b", history.older("bx"), "starts again at the newest");
        assertEquals("bx", history.newer());
    }

    @Test
    void blankIsNotKeptAndADuplicateMovesToTheFront() {
        SearchHistory history = new SearchHistory();
        assertFalse(history.record("   "));
        assertTrue(history.record(" iron "));
        assertTrue(history.record("gold"));
        assertTrue(history.record("iron"), "an older duplicate comes forward");
        assertFalse(history.record("iron"), "the same as the newest changes nothing");
        assertEquals(List.of("iron", "gold"), history.entries());
        assertNull(new SearchHistory().older("x"), "an empty history has nothing");
    }

    @Test
    void theListIsCapped() {
        SearchHistory history = new SearchHistory();
        for (int i = 0; i < SearchHistory.MAX + 5; i++) {
            history.record("s" + i);
        }
        assertEquals(SearchHistory.MAX, history.entries().size());
        assertEquals("s" + (SearchHistory.MAX + 4), history.entries().get(0));
        assertEquals("s5", history.entries().get(SearchHistory.MAX - 1), "the oldest fell off");
        history.load(List.of("a", "a", " ", "b"));
        assertEquals(List.of("a", "b"), history.entries());
    }

    @Test
    void prefsMarkTheHistoryForSaving() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        prefs.recordSearch("");
        assertFalse(prefs.isDirty());
        prefs.recordSearch("iron");
        assertTrue(prefs.isDirty());
    }
}
