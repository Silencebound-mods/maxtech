package dev.silencebound.maxtech.storage.crafting.record;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What a recording notes from looks at a machine's input and output slots. */
class RecordTallyTest {
    private static final Map<String, Long> NONE = Map.of();

    @Test
    void aSmeltIsOneInputAndOneOutput() {
        RecordTally<String> tally = new RecordTally<>();
        assertFalse(tally.observe(NONE, NONE), "the first look is the baseline");
        assertTrue(tally.observe(Map.of("ore", 1L), NONE));
        assertTrue(tally.observe(Map.of("ore", 1L, "coal", 1L), NONE));
        assertTrue(tally.observe(Map.of("ore", 1L), NONE), "the coal burns");
        assertTrue(tally.observe(NONE, Map.of("ingot", 1L)));
        assertFalse(tally.observe(NONE, Map.of("ingot", 1L)), "nothing changed");
        assertEquals(List.of(Map.entry("ore", 1L), Map.entry("coal", 1L)), tally.inputs());
        assertEquals(List.of(Map.entry("ingot", 1L)), tally.outputs());
        assertTrue(tally.outputsSeen());
    }

    @Test
    void whatWasThereBeforeDoesNotCount() {
        RecordTally<String> tally = new RecordTally<>();
        tally.observe(Map.of("ore", 5L), Map.of("ingot", 3L));
        tally.observe(Map.of("ore", 6L), Map.of("ingot", 3L));
        tally.observe(Map.of("ore", 5L), Map.of("ingot", 4L));
        assertEquals(List.of(Map.entry("ore", 1L)), tally.inputs());
        assertEquals(List.of(Map.entry("ingot", 1L)), tally.outputs());
    }

    @Test
    void toppingUpAnInputStaysOneCraft() {
        RecordTally<String> tally = new RecordTally<>();
        tally.observe(NONE, NONE);
        tally.observe(Map.of("ore", 2L), NONE);
        tally.observe(NONE, Map.of("ingot", 1L));
        tally.observe(Map.of("ore", 1L), Map.of("ingot", 1L));
        assertEquals(List.of(Map.entry("ore", 2L)), tally.inputs());
    }

    @Test
    void takingOutputsOutKeepsThem() {
        RecordTally<String> tally = new RecordTally<>();
        tally.observe(NONE, NONE);
        tally.observe(Map.of("ore", 1L), NONE);
        tally.observe(NONE, Map.of("ingot", 1L));
        assertTrue(tally.observe(NONE, NONE), "the player took the ingot");
        assertEquals(List.of(Map.entry("ingot", 1L)), tally.outputs());
        assertEquals(List.of(Map.entry("ore", 1L)), tally.inputs());
    }

    @Test
    void aNewKeyInAnInputSlotAfterUseIsAnOutput() {
        RecordTally<String> tally = new RecordTally<>();
        tally.observe(NONE, NONE);
        tally.observe(Map.of("water", 1000L), NONE);
        tally.observe(Map.of("steam", 500L), NONE);
        assertEquals(List.of(Map.entry("water", 1000L)), tally.inputs());
        assertEquals(List.of(Map.entry("steam", 500L)), tally.outputs());
    }
}
