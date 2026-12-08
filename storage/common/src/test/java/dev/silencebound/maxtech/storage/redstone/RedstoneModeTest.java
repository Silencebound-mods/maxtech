package dev.silencebound.maxtech.storage.redstone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Storage's pure redstone rules on Lib's modes (B09 item 9): the fixed ids old saves and items hold, the button's
 * cycles with and without pulse, and the menu's packed data slot.
 */
class RedstoneModeTest {
    /** Storage 0.15 and earlier saved these ids; each must load as the same mode. */
    @Test
    void oldIdsLoadAsTheirModes() {
        assertEquals(RedstoneMode.IGNORE, DeviceRedstone.modeById(0));
        assertEquals(RedstoneMode.WITH_SIGNAL, DeviceRedstone.modeById(1));
        assertEquals(RedstoneMode.WITHOUT_SIGNAL, DeviceRedstone.modeById(2));
        assertEquals(RedstoneMode.PULSE, DeviceRedstone.modeById(3));
        for (RedstoneMode mode : RedstoneMode.values()) {
            assertEquals(mode, DeviceRedstone.modeById(DeviceRedstone.modeId(mode)));
        }
        assertEquals(RedstoneMode.IGNORE, DeviceRedstone.modeById(99), "an unknown id is the default");
    }

    @Test
    void cyclesVisitEveryModeOnceAndBackUndoesForward() {
        for (boolean pulses : new boolean[]{true, false}) {
            List<RedstoneMode> seen = new ArrayList<>();
            RedstoneMode mode = RedstoneMode.IGNORE;
            do {
                seen.add(mode);
                assertEquals(mode, RedstoneSync.previous(RedstoneSync.next(mode, pulses), pulses),
                        "back after forward from " + mode);
                mode = RedstoneSync.next(mode, pulses);
            } while (mode != RedstoneMode.IGNORE);
            assertEquals(pulses ? 4 : 3, seen.size(), "modes with pulses " + pulses);
            assertEquals(pulses, seen.contains(RedstoneMode.PULSE));
        }
    }

    @Test
    void theDataSlotCarriesModeAndState() {
        RedstoneSync.State state = RedstoneSync.unpack(3 | 1 << 4 | 1 << 6 | 1 << 7);
        assertEquals(RedstoneMode.PULSE, state.mode());
        assertTrue(state.pulses());
        assertFalse(state.powered());
        assertTrue(state.inactive());
        assertEquals(PulseOverflow.QUEUE, state.overflow());
        RedstoneSync.State other = RedstoneSync.unpack(2 | 1 << 5);
        assertEquals(RedstoneMode.WITHOUT_SIGNAL, other.mode());
        assertTrue(other.powered());
        assertFalse(other.pulses() || other.inactive());
        assertEquals(PulseOverflow.DROP, other.overflow());
    }
}
