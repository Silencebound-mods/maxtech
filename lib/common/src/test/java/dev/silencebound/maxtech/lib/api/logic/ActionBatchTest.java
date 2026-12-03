package dev.silencebound.maxtech.lib.api.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An action batch keeps one-shot work once and lets the last setting of a target win, in its first place. */
class ActionBatchTest {
    /** A one-shot action: done once per run however often it is asked. */
    record Craft(String item) implements NodeAction {
        @Override
        public void perform(LogicServices host) {
            DONE.add("craft " + item);
        }
    }

    /** A setting: the last one asked for a device wins. */
    record Switch(String device, boolean on) implements NodeAction {
        @Override
        public void perform(LogicServices host) {
            DONE.add(device + (on ? " on" : " off"));
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof Switch that && that.device.equals(device);
        }
    }

    private static final List<String> DONE = new ArrayList<>();
    private static final LogicServices NONE = new LogicServiceMap();

    @Test
    void laterSettingsReplaceEarlierOnesInTheirPlace() {
        DONE.clear();
        ActionBatch batch = new ActionBatch();
        assertTrue(batch.add(new Switch("lamp", true)));
        assertTrue(batch.add(new Craft("glass")));
        assertTrue(batch.add(new Switch("pump", true)));
        assertTrue(batch.add(new Switch("lamp", false)), "a later value for the lamp replaces the first");
        assertEquals(3, batch.size());
        batch.performAll(NONE, (action, e) -> DONE.add("failed"));
        assertEquals(List.of("lamp off", "craft glass", "pump on"), DONE);
    }

    @Test
    void oneShotWorkIsKeptOnce() {
        DONE.clear();
        ActionBatch batch = new ActionBatch();
        assertTrue(batch.add(new Craft("glass")));
        assertFalse(batch.add(new Craft("glass")), "the same craft twice is done once");
        assertTrue(batch.add(new Craft("sand")));
        batch.performAll(NONE, (action, e) -> DONE.add("failed"));
        assertEquals(List.of("craft glass", "craft sand"), DONE);
    }

    @Test
    void aClearedBatchDoesNothing() {
        DONE.clear();
        ActionBatch batch = new ActionBatch();
        batch.add(new Switch("lamp", true));
        batch.clear();
        batch.performAll(NONE, (action, e) -> DONE.add("failed"));
        assertEquals(List.of(), DONE, "a failed or simulated run carries nothing out");
    }
}
