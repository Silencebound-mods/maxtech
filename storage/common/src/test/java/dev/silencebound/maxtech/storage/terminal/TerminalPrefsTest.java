package dev.silencebound.maxtech.storage.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TerminalPrefsTest {
    @Test
    void pinsToggleAndCap() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        assertTrue(prefs.togglePin("a"));
        assertTrue(prefs.isPinned("a"));
        assertFalse(prefs.togglePin("a"), "a second toggle unpins");
        assertFalse(prefs.isPinned("a"));
        for (int i = 0; i < TerminalPrefs.MAX_PINS; i++) {
            assertTrue(prefs.togglePin("k" + i));
        }
        assertFalse(prefs.togglePin("one more"), "full");
        assertFalse(prefs.isPinned("one more"));
        assertTrue(prefs.isDirty());
    }

    @Test
    void tabsRefuseBlankDuplicateAndOverflow() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        assertFalse(prefs.addTab("  "));
        assertTrue(prefs.addTab(" @maxtech_storage "));
        assertFalse(prefs.addTab("@maxtech_storage"), "the same search, trimmed");
        for (int i = 1; i < TerminalPrefs.MAX_TABS; i++) {
            assertTrue(prefs.addTab("tab" + i));
        }
        assertFalse(prefs.addTab("overflow"));
        assertFalse(prefs.addTab("x".repeat(TerminalPrefs.MAX_TAB_LENGTH + 1)));
        prefs.removeTab(0);
        prefs.removeTab(99);
        assertEquals(TerminalPrefs.MAX_TABS - 1, prefs.tabs().size());
        assertEquals("tab1", prefs.tabs().getFirst());
    }

    @Test
    void recentKeepsTheLatestFirstAndDoesNotDirty() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        for (int i = 0; i < TerminalPrefs.RECENT + 2; i++) {
            prefs.used("k" + i);
        }
        prefs.used("k5");
        assertEquals(0, prefs.recentRank("k5"));
        assertEquals(1, prefs.recentRank("k" + (TerminalPrefs.RECENT + 1)));
        assertEquals(-1, prefs.recentRank("k0"), "the oldest fell off");
        assertFalse(prefs.isDirty(), "the recent list is not saved");
    }

    @Test
    void loadReplacesPinsAndTabsWithinTheCaps() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        prefs.togglePin("old");
        int version = prefs.version();
        prefs.load(List.of("a", "b", "a"), List.of("x", "x", ""), Map.of(), Map.of());
        assertFalse(prefs.isPinned("old"));
        assertEquals(List.of("a", "b"), List.copyOf(prefs.pins()));
        assertEquals(List.of("x"), prefs.tabs());
        assertFalse(prefs.isDirty());
        assertTrue(prefs.version() != version);
    }

    @Test
    void kindChoiceIsSavedPerTerminalKindAndLoaded() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        assertEquals(ResourceTypeChoice.ALL, prefs.choice(TerminalKind.TERMINAL));
        int version = prefs.version();
        ResourceTypeChoice itemsOnly = ResourceTypeChoice.of(TerminalView.ITEMS);
        prefs.setChoice(TerminalKind.CRAFTING, itemsOnly);
        assertEquals(itemsOnly, prefs.choice(TerminalKind.CRAFTING));
        assertEquals(ResourceTypeChoice.ALL, prefs.choice(TerminalKind.TERMINAL), "each terminal type keeps its own");
        assertTrue(prefs.isDirty(), "the choice is saved with pins and tabs");
        assertTrue(prefs.version() != version);
        prefs.markSaved();
        prefs.setChoice(TerminalKind.CRAFTING, ResourceTypeChoice.of(TerminalView.ITEMS));
        assertFalse(prefs.isDirty(), "an equal choice again changes nothing");
        prefs.load(List.of(), List.of(), Map.of(TerminalKind.PATTERN, ResourceTypeChoice.NONE),
                Map.of(TerminalKind.PATTERN, TerminalSize.FIT));
        assertEquals(ResourceTypeChoice.NONE, prefs.choice(TerminalKind.PATTERN));
        assertEquals(ResourceTypeChoice.ALL, prefs.choice(TerminalKind.CRAFTING), "a kind not loaded lists everything");
        assertEquals(TerminalSize.FIT, prefs.size(TerminalKind.PATTERN));
        assertEquals(TerminalSize.SMALL, prefs.size(TerminalKind.TERMINAL), "a kind not loaded is small");
    }

    /** Each terminal kind keeps its own size (B09 item 21c). */
    @Test
    void sizesAreKeptPerKind() {
        TerminalPrefs<String> prefs = new TerminalPrefs<>();
        for (TerminalKind kind : TerminalKind.values()) {
            assertEquals(TerminalSize.SMALL, prefs.size(kind));
        }
        prefs.setSize(TerminalKind.CRAFTING, TerminalSize.TALL);
        assertTrue(prefs.isDirty(), "a size is saved with pins and tabs");
        assertEquals(TerminalSize.TALL, prefs.size(TerminalKind.CRAFTING));
        assertEquals(TerminalSize.SMALL, prefs.size(TerminalKind.TERMINAL), "other kinds keep theirs");
        assertEquals(TerminalSize.SMALL, prefs.size(TerminalKind.PATTERN));
        prefs.markSaved();
        prefs.setSize(TerminalKind.CRAFTING, TerminalSize.TALL);
        assertFalse(prefs.isDirty(), "the same size again changes nothing");
    }

    @Test
    void sizeButtonCyclesBothWays() {
        assertEquals(TerminalSize.MEDIUM, TerminalSize.SMALL.step(true));
        assertEquals(TerminalSize.TALL, TerminalSize.MEDIUM.step(true));
        assertEquals(TerminalSize.FIT, TerminalSize.TALL.step(true));
        assertEquals(TerminalSize.SMALL, TerminalSize.FIT.step(true));
        assertEquals(TerminalSize.FIT, TerminalSize.SMALL.step(false));
        for (TerminalSize size : TerminalSize.values()) {
            assertEquals(size, TerminalSize.bySerialName(size.serialName()));
        }
        assertEquals(TerminalSize.SMALL, TerminalSize.bySerialName("huge"));
    }
}
