package dev.silencebound.maxtech.lib.client.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The node editor's parts and top bar pass {@link LayoutCheck} from its narrowest layout up to a wide window, with the
 * narrowest and widest palette.
 */
class EditorLayoutTest {
    private static final int[] PRIMARY = {30, 30, 30, 30};
    private static final int[] SECONDARY = {44, 54, 44};

    private static List<String> problems(int width, int height, int paletteWidth) {
        EditorLayout layout = EditorLayout.of(width, height, paletteWidth);
        List<LayoutCheck.Box> parts = new ArrayList<>(List.of(layout.palette(), layout.canvas(), layout.panel()));
        EditorTopBar.Layout bar = EditorTopBar.layout(width, EditorLayout.GAP, 100, 170, 90, PRIMARY, SECONDARY, 40,
                44);
        parts.add(new LayoutCheck.Box("name", bar.nameX(), 2, bar.nameWidth(), 12));
        for (int i = 0; i < PRIMARY.length; i++) {
            parts.add(new LayoutCheck.Box("button " + i, bar.primaryX().get(i), 2, PRIMARY[i], 12));
        }
        if (bar.menu()) {
            parts.add(new LayoutCheck.Box("more", bar.moreX(), 2, 40, 12));
        } else {
            for (int i = 0; i < SECONDARY.length; i++) {
                parts.add(new LayoutCheck.Box("secondary " + i, bar.secondaryX().get(i), 2, SECONDARY[i], 12));
            }
        }
        return LayoutCheck.problems(width, height, List.of(), parts);
    }

    @Test
    void editorPartsFitAndKeepApart() {
        for (int palette : new int[]{EditorLayout.PALETTE_MIN, EditorLayout.PALETTE_MAX}) {
            int narrowest = EditorLayout.designWidth(palette);
            for (int width = narrowest; width <= 960; width += 7) {
                for (int height = EditorLayout.DESIGN_HEIGHT; height <= 540; height += 50) {
                    assertEquals(List.of(), problems(width, height, palette),
                            "at " + width + " x " + height + ", palette " + palette);
                }
            }
        }
    }

    @Test
    void canvasKeepsItsRoom() {
        EditorLayout layout = EditorLayout.of(EditorLayout.designWidth(EditorLayout.PALETTE_MAX),
                EditorLayout.DESIGN_HEIGHT, EditorLayout.PALETTE_MAX);
        assertTrue(layout.canvas().width() >= EditorLayout.MIN_CANVAS);
        LayoutCheck.Box view = layout.view();
        assertTrue(layout.canvas().contains(view), "the view lies inside the canvas column");
        assertTrue(view.bottom() + EditorLayout.WHY_HEIGHT <= layout.canvas().bottom(), "room for the why line");
    }
}
