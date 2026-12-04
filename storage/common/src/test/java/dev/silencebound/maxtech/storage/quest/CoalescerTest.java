package dev.silencebound.maxtech.storage.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Change marks become at most one check per key and interval ({@link Coalescer}). */
class CoalescerTest {
    @Test
    void firstMarkIsDueAtOnceAndRepeatsAddNothing() {
        Coalescer<String> marks = new Coalescer<>(20);

        assertTrue(marks.mark("a", 100));
        assertFalse(marks.mark("a", 100), "already pending");
        assertEquals(100, marks.nextDue());
        assertEquals(List.of("a"), marks.due(100));
        assertEquals(-1, marks.nextDue(), "nothing pending");
    }

    @Test
    void marksWithinTheIntervalWaitForItsEndAndCountOnce() {
        Coalescer<String> marks = new Coalescer<>(20);
        marks.mark("a", 100);
        marks.due(100);

        assertTrue(marks.mark("a", 105));
        for (long t = 106; t < 120; t++) {
            assertFalse(marks.mark("a", t));
        }
        assertEquals(120, marks.nextDue());
        assertEquals(List.of(), marks.due(119), "not before the interval is over");
        assertEquals(List.of("a"), marks.due(120));
    }

    @Test
    void keysAreIndependent() {
        Coalescer<String> marks = new Coalescer<>(20);
        marks.mark("a", 100);
        marks.due(100);
        marks.mark("a", 101);
        marks.mark("b", 101);

        assertEquals(101, marks.nextDue());
        assertEquals(List.of("b"), marks.due(101));
        assertEquals(List.of("a"), marks.due(120));
    }

    @Test
    void aKeyQuietForAWholeIntervalIsDueAtOnceAgain() {
        Coalescer<String> marks = new Coalescer<>(20);
        marks.mark("a", 100);
        marks.due(100);

        marks.mark("a", 150);

        assertEquals(150, marks.nextDue());
    }
}
