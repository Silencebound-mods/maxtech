package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import org.junit.jupiter.api.Test;

/** {@link MekanismSides#guarded}: a Mekanism whose internals changed leaves the faces unknown instead of crashing. */
class MekanismSidesTest {
    @Test
    void readPassesThrough() {
        assertEquals(0b101, MekanismSides.guarded(() -> 0b101));
    }

    @Test
    void missingMethodIsUnknown() {
        assertEquals(ResourceBridge.UNKNOWN_FACES, MekanismSides.guarded(() -> {
            throw new NoSuchMethodError("TileComponentConfig.getSlotInfo");
        }));
    }

    @Test
    void missingClassIsUnknown() {
        assertEquals(ResourceBridge.UNKNOWN_FACES, MekanismSides.guarded(() -> {
            throw new NoClassDefFoundError("mekanism/common/tile/interfaces/ISideConfiguration");
        }));
    }
}
