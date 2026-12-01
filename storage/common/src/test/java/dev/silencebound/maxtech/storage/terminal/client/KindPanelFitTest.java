package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck.Box;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kinds panel stays on the screen at every window width, expanded rail or collapsed. */
class KindPanelFitTest {
    private static final int[] WIDTHS = {LayoutCheck.MIN_GUI_WIDTH, 360, 400, 432, 480, 640, 854};

    @Test
    void panelStaysOnScreenAtEveryWidth() {
        for (int screenWidth : WIDTHS) {
            for (boolean expanded : new boolean[]{true, false}) {
                RailLayout.Placement placed = RailLayout.place(screenWidth, TerminalScreen.WIDTH, 28, 19, expanded);
                int x = TerminalScreen.kindsX(placed.railX() + placed.railWidth(), screenWidth);
                List<Box> widgets = List.of(new Box("Kinds", x, 24, TerminalScreen.KINDS_WIDTH, 106));
                assertEquals(List.of(), LayoutCheck.problems(screenWidth, 272, List.of(), widgets),
                        "kinds panel at x " + x + " on a window " + screenWidth + " wide");
            }
        }
    }
}
