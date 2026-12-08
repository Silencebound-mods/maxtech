package dev.silencebound.maxtech.farms.vat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class VatLookTest {
    @Test
    void everyBlockOfTheCageCountsAsTheVat() {
        BlockPos core = new BlockPos(10, 64, 10);
        // A 3x2x3 cage whose lowest corner is one block west of the controller.
        int[] look = {VatLook.BOX, -1, 0, 0, 3, 2, 3};
        assertTrue(VatLook.contains(look, core, core), "the controller");
        assertTrue(VatLook.contains(look, core, new BlockPos(11, 65, 12)), "a member block");
        assertTrue(VatLook.contains(look, core, new BlockPos(9, 64, 10)), "the lowest corner");
        assertFalse(VatLook.contains(look, core, new BlockPos(12, 64, 10)), "east of the cage");
        assertFalse(VatLook.contains(look, core, new BlockPos(10, 66, 10)), "above the cage");
    }
}
