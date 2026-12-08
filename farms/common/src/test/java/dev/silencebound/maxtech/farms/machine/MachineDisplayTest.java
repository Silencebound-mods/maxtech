package dev.silencebound.maxtech.farms.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class MachineDisplayTest {
    private static final MachineDisplay SET = new MachineDisplay(true, HologramMode.ALWAYS, PanelSide.RIGHT, false);

    @Test
    void newMachineHologramIsOff() {
        assertFalse(MachineDisplay.DEFAULT.hologram());
        assertEquals(HologramMode.LOOKED_AT, MachineDisplay.DEFAULT.mode());
        assertEquals(PanelSide.FRONT, MachineDisplay.DEFAULT.side());
        assertTrue(MachineDisplay.DEFAULT.insideView());
        assertTrue(MachineDisplay.DEFAULT.isDefault());
    }

    @Test
    void savedAndSentFormsRoundTrip() {
        assertEquals(SET,
                MachineDisplay.CODEC
                        .parse(JsonOps.INSTANCE, MachineDisplay.CODEC.encodeStart(JsonOps.INSTANCE, SET).getOrThrow())
                        .getOrThrow());
        CompoundTag tag = new CompoundTag();
        SET.write(tag);
        assertEquals(SET, MachineDisplay.read(tag));
        CompoundTag empty = new CompoundTag();
        MachineDisplay.DEFAULT.write(empty);
        assertTrue(empty.isEmpty());
        assertEquals(MachineDisplay.DEFAULT, MachineDisplay.read(empty));
    }

    @Test
    void insideViewOffSkipsTheInside() {
        assertTrue(MachineDisplay.DEFAULT.drawsInside());
        assertFalse(MachineDisplay.DEFAULT.withInsideView(false).drawsInside());
        assertFalse(SET.drawsInside());
    }

    @Test
    void panelSideCountsFromTheFront() {
        // A controller facing south: a player in front looks north, so their left is west.
        assertEquals(Direction.SOUTH, PanelSide.FRONT.facing(Direction.SOUTH));
        assertEquals(Direction.WEST, PanelSide.LEFT.facing(Direction.SOUTH));
        assertEquals(Direction.EAST, PanelSide.RIGHT.facing(Direction.SOUTH));
        assertEquals(Direction.NORTH, PanelSide.BACK.facing(Direction.SOUTH));
        assertEquals(Direction.EAST, PanelSide.LEFT.facing(Direction.NORTH));
        assertEquals(Direction.SOUTH, PanelSide.LEFT.facing(Direction.EAST));
        assertEquals(0F, PanelSide.yaw(Direction.SOUTH));
        assertEquals(90F, PanelSide.yaw(Direction.EAST));
        assertEquals(180F, PanelSide.yaw(Direction.NORTH));
        assertEquals(270F, PanelSide.yaw(Direction.WEST));
    }
}
