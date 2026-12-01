package dev.silencebound.maxtech.storage.priority;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StoragePriorityTest {
    @Test
    void newPriorityIsDefaultAndLinked() {
        StoragePriority priority = new StoragePriority();
        assertTrue(priority.isDefault());
        assertTrue(priority.linked());
    }

    @Test
    void linkedSetIgnoresTheExtractValue() {
        StoragePriority priority = new StoragePriority();
        assertTrue(priority.set(5, -3, true));
        assertEquals(5, priority.insert());
        assertEquals(5, priority.extract());
        assertFalse(priority.set(5, 99, true), "nothing changed");
    }

    @Test
    void splitKeepsBothAndSingleValueSetsBoth() {
        StoragePriority priority = new StoragePriority();
        priority.set(5, -3, false);
        assertEquals(-3, priority.extract());
        assertFalse(priority.isDefault());
        priority.setBoth(Integer.MIN_VALUE);
        assertEquals(Integer.MIN_VALUE, priority.insert());
        assertEquals(Integer.MIN_VALUE, priority.extract());
        assertFalse(priority.linked(), "the single value keeps the split");
    }

    @Test
    void linkedEditEditsBoth() {
        PriorityEdit edit = new PriorityEdit(4, 4, true);
        edit.insert(7);
        assertEquals(7, edit.extract());
        edit.extract(-2);
        assertEquals(-2, edit.insert());
    }

    @Test
    void splitEditEditsOneAndLinkingCopiesInsert() {
        PriorityEdit edit = new PriorityEdit(4, 9, false);
        edit.insert(7);
        assertEquals(9, edit.extract());
        edit.extract(1);
        assertEquals(7, edit.insert());
        edit.linked(true);
        assertEquals(7, edit.extract());
    }
}
