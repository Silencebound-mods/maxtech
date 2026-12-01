package dev.silencebound.maxtech.storage.tool.wheel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WheelLayoutTest {
    @Test
    void slotsRunClockwiseFromTheTop() {
        assertEquals(0, WheelLayout.slotAt(0, -40));
        assertEquals(1, WheelLayout.slotAt(30, -30));
        assertEquals(2, WheelLayout.slotAt(40, 0));
        assertEquals(4, WheelLayout.slotAt(0, 40));
        assertEquals(6, WheelLayout.slotAt(-40, 0));
        assertEquals(7, WheelLayout.slotAt(-30, -30));
    }

    @Test
    void slotBordersLieBetweenTheSlots() {
        assertEquals(0, WheelLayout.slotAt(10, -40));
        assertEquals(1, WheelLayout.slotAt(20, -40));
        assertEquals(0, WheelLayout.slotAt(-10, -40));
        assertEquals(7, WheelLayout.slotAt(-20, -40));
    }

    @Test
    void theMiddleChoosesNothing() {
        assertEquals(-1, WheelLayout.slotAt(0, 0));
        assertEquals(-1, WheelLayout.slotAt(5, -5));
    }

    @Test
    void aSlotsCentreIsInsideItsOwnSector() {
        for (int slot = 0; slot < WheelPins.SLOTS; slot++) {
            assertEquals(slot, WheelLayout.slotAt(WheelLayout.offsetX(slot), WheelLayout.offsetY(slot)));
        }
    }
}
