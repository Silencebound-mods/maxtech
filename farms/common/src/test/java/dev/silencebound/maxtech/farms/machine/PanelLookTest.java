package dev.silencebound.maxtech.farms.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PanelLookTest {
    private static final MachineDisplay LOOKED_AT = MachineDisplay.DEFAULT.withHologram(true);

    @Test
    void offNeverLights() {
        PanelLook look = new PanelLook();
        assertFalse(look.lit(MachineDisplay.DEFAULT, true, 100));
        assertFalse(look.lit(MachineDisplay.DEFAULT.withMode(HologramMode.ALWAYS), false, 100));
    }

    @Test
    void lookedAtStaysLitForTheGrace() {
        PanelLook look = new PanelLook();
        assertFalse(look.lit(LOOKED_AT, false, 100), "never looked at");
        assertTrue(look.lit(LOOKED_AT, true, 100));
        assertTrue(look.lit(LOOKED_AT, false, 100 + PanelLook.GRACE_TICKS), "lit 20 ticks after looking away");
        assertFalse(look.lit(LOOKED_AT, false, 101 + PanelLook.GRACE_TICKS), "dark after the grace");
        assertTrue(look.lit(LOOKED_AT, true, 200), "lit again on the next look");
    }

    @Test
    void alwaysLightsWithoutALook() {
        assertTrue(new PanelLook().lit(LOOKED_AT.withMode(HologramMode.ALWAYS), false, 5));
    }
}
