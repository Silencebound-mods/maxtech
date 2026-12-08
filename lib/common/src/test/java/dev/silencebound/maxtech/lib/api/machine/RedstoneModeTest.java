package dev.silencebound.maxtech.lib.api.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Saved redstone mode names, the current ones and those of Lib 0.58 and earlier. */
class RedstoneModeTest {
    @Test
    void currentNamesRoundTrip() {
        for (RedstoneMode mode : RedstoneMode.values()) {
            assertEquals(mode, RedstoneMode.byName(mode.serializedName()));
        }
    }

    @Test
    void oldNamesLoadAsTheirNewModes() {
        assertEquals(RedstoneMode.IGNORE, RedstoneMode.byName("always"));
        assertEquals(RedstoneMode.WITH_SIGNAL, RedstoneMode.byName("high"));
        assertEquals(RedstoneMode.WITHOUT_SIGNAL, RedstoneMode.byName("low"));
        assertEquals(RedstoneMode.PULSE, RedstoneMode.byName("pulse"));
        assertEquals(RedstoneMode.IGNORE, RedstoneMode.byName("never"));
        assertEquals(RedstoneMode.IGNORE, RedstoneMode.byName("unknown"));
    }

    @Test
    void overflowNames() {
        assertEquals(PulseOverflow.QUEUE, PulseOverflow.byName("queue"));
        assertEquals(PulseOverflow.DROP, PulseOverflow.byName("drop"));
        assertEquals(PulseOverflow.DROP, PulseOverflow.byName(""));
    }
}
