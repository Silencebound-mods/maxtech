package dev.silencebound.maxtech.lib.shim.gametest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class PortGameTestsSelectorTest {
    private static final List<String> IDS = List.of("maxtech_lib:flaky_one", "maxtech_lib:flaky_two",
            "maxtech_lib:other", "maxtech_storage:flaky_one", "maxtech_lib:a[b]");

    private static boolean picks(String selector, String id) {
        return PortGameTests.matches(PortGameTests.patterns(selector), id);
    }

    @Test
    void starMatchesAnyRun() {
        assertTrue(picks("maxtech_lib:flaky_*", "maxtech_lib:flaky_one"));
        assertFalse(picks("maxtech_lib:flaky_*", "maxtech_lib:other"));
        assertFalse(picks("maxtech_lib:flaky_*", "maxtech_storage:flaky_one"));
    }

    @Test
    void questionMarkMatchesOneCharacter() {
        assertTrue(picks("maxtech_lib:flaky_t?o", "maxtech_lib:flaky_two"));
        assertFalse(picks("maxtech_lib:flaky_?", "maxtech_lib:flaky_one"));
    }

    @Test
    void commaListIsAnyOfTheEntries() {
        assertTrue(picks("maxtech_lib:other, maxtech_storage:flaky_*", "maxtech_storage:flaky_one"));
        assertTrue(picks("maxtech_lib:other, maxtech_storage:flaky_*", "maxtech_lib:other"));
        assertFalse(picks("maxtech_lib:other, maxtech_storage:flaky_*", "maxtech_lib:flaky_one"));
    }

    @Test
    void bareNamespaceSelectsAllItsTests() {
        assertTrue(picks("maxtech_lib", "maxtech_lib:flaky_two"));
        assertFalse(picks("maxtech_lib", "maxtech_storage:flaky_one"));
    }

    @Test
    void bracketsAreLiteral() {
        List<Pattern> set = PortGameTests.patterns("maxtech_lib:flaky_[o]ne");
        assertFalse(PortGameTests.matches(set, "maxtech_lib:flaky_one"));
        assertTrue(picks("maxtech_lib:a[b]", "maxtech_lib:a[b]"));
        assertFalse(picks("maxtech_lib:a[b]", "maxtech_lib:ab"));
    }

    @Test
    void entryMatchingNothingIsReported() {
        assertEquals(List.of(), PortGameTests.unmatched("maxtech_lib:flaky_*,maxtech_storage", IDS));
        assertEquals(List.of("maxtech_lib:flaky_thre?"),
                PortGameTests.unmatched("maxtech_lib:flaky_*,maxtech_lib:flaky_thre?", IDS));
        assertEquals(List.of("maxtech_typo:*"), PortGameTests.unmatched("maxtech_lib:other,maxtech_typo", IDS));
    }
}
