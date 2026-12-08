package dev.silencebound.maxtech.lib.client.menu;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.transfer.RelativeFace;

import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The block net's cells, and stepping back through the modes a kind allows, as a right click on a face does. */
class FacesWidgetTest {
    @Test
    void netIsThreeWideWithBackInTheBottomRightCorner() {
        assertArrayEquals(new int[]{1, 0}, FacesWidget.cell(RelativeFace.TOP));
        assertArrayEquals(new int[]{0, 1}, FacesWidget.cell(RelativeFace.LEFT));
        assertArrayEquals(new int[]{1, 1}, FacesWidget.cell(RelativeFace.FRONT));
        assertArrayEquals(new int[]{2, 1}, FacesWidget.cell(RelativeFace.RIGHT));
        assertArrayEquals(new int[]{1, 2}, FacesWidget.cell(RelativeFace.BOTTOM));
        assertArrayEquals(new int[]{2, 2}, FacesWidget.cell(RelativeFace.BACK));
        Set<Integer> taken = new HashSet<>();
        for (RelativeFace face : RelativeFace.values()) {
            int[] at = FacesWidget.cell(face);
            assertTrue(at[0] * Layout.FACE < Layout.FACES_NET_WIDTH, face + " is inside the net's width");
            assertTrue(at[1] * Layout.FACE < Layout.FACES_NET_HEIGHT, face + " is inside the net's height");
            assertTrue(taken.add(at[0] * 3 + at[1]), face + " has its own cell");
            assertTrue(at[0] != 2 || at[1] != 0, "the top right corner is free for the kind's name");
        }
    }

    @Test
    void previousStepsBackThroughAllowedModes() {
        Set<PortFaceMode> all = EnumSet.allOf(PortFaceMode.class);
        assertEquals(PortFaceMode.PULL, FacesWidget.previous(PortFaceMode.OFF, all));
        assertEquals(PortFaceMode.OFF, FacesWidget.previous(PortFaceMode.PUSH, all));
        assertEquals(PortFaceMode.PUSH, FacesWidget.previous(PortFaceMode.PULL, all));
        Set<PortFaceMode> pushOnly = EnumSet.of(PortFaceMode.OFF, PortFaceMode.PUSH);
        assertEquals(PortFaceMode.PUSH, FacesWidget.previous(PortFaceMode.OFF, pushOnly));
        assertEquals(PortFaceMode.OFF, FacesWidget.previous(PortFaceMode.PUSH, pushOnly));
        assertEquals(PortFaceMode.OFF, FacesWidget.previous(PortFaceMode.OFF, EnumSet.of(PortFaceMode.OFF)));
    }
}
