package dev.silencebound.maxtech.lib.client.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.client.gui.PanView;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Zoom limits and steps, the zoom bar and minimap placement, and the minimap's mapping. */
class CanvasOverlayTest {
    @Test
    void zoomIsClampedToItsLevels() {
        assertEquals(PanView.MIN_ZOOM, PanView.clampZoom(0.01), 1e-9);
        assertEquals(PanView.MAX_ZOOM, PanView.clampZoom(50), 1e-9);
        assertEquals(1.0, PanView.clampZoom(1.02), 1e-9);
        assertEquals(PanView.MAX_ZOOM, PanView.stepped(PanView.MAX_ZOOM, 5), 1e-9, "no step past the top");
        assertEquals(PanView.MIN_ZOOM, PanView.stepped(PanView.MIN_ZOOM, -5), 1e-9, "no step past the bottom");
        assertEquals(1.25, PanView.stepped(1.0, 1), 1e-9);
        assertEquals(0.85, PanView.stepped(1.0, -1), 1e-9);
        PanView view = new PanView();
        view.setViewport(10, 10, 200, 100);
        view.setZoom(9);
        assertEquals(PanView.MAX_ZOOM, view.zoom(), 1e-9);
        view.setZoom(0);
        assertEquals(PanView.MIN_ZOOM, view.zoom(), 1e-9);
    }

    @Test
    void zoomingKeepsThePointUnderTheMouse() {
        PanView view = new PanView();
        view.setViewport(10, 10, 200, 100);
        view.setContent(-500, -500, 1500, 1500, 24);
        view.scrollTo(100, 50);
        double before = view.canvasX(60);
        double beforeY = view.canvasY(40);
        view.zoomAt(2.0, 60, 40);
        assertEquals(before, view.canvasX(60), 1.0);
        assertEquals(beforeY, view.canvasY(40), 1.0);
        assertEquals(100, view.visibleWidth(), "twice as close shows half the canvas");
        view.drag(-20, 0);
        assertEquals(before - 25 + 10, view.scrollX() + 0.0, 12, "a drag of 20 screen units is 10 canvas units at 2x");
    }

    @Test
    void fitPicksTheLargestLevelThatShowsAllOfIt() {
        assertEquals(1.0, PanView.fitting(190, 90, 200, 100), 1e-9);
        assertEquals(PanView.MIN_ZOOM, PanView.fitting(5000, 5000, 200, 100), 1e-9, "never below the readable limit");
        assertEquals(PanView.MAX_ZOOM, PanView.fitting(10, 10, 200, 100), 1e-9);
    }

    @Test
    void overlayPartsFitTheViewAndKeepApart() {
        // Breadcrumbs at the deepest nesting (the rule and four sub-rules), with short and long names.
        int[][] crumbs = {{20, 30, 40, 50, 60}, {200, 200, 200, 200, 200}, {10}};
        for (int width = 180; width <= 800; width += 13) {
            for (int height = 90; height <= 400; height += 17) {
                List<LayoutCheck.Box> parts = new ArrayList<>(
                        List.of(CanvasOverlay.crumbs(0, 0, width, crumbs[(width + height) % crumbs.length])));
                for (int part = CanvasOverlay.MINUS; part <= CanvasOverlay.FIT; part++) {
                    parts.add(CanvasOverlay.bar(0, 0, width, part));
                }
                for (int tool = 0; tool < CanvasOverlay.TOOLS; tool++) {
                    parts.add(CanvasOverlay.tool(0, 0, height, tool));
                }
                if (CanvasOverlay.roomForMap(width, height)) {
                    parts.add(CanvasOverlay.map(0, 0, width, height));
                }
                LayoutCheck.Box view = new LayoutCheck.Box("view", 0, 0, width, height);
                for (LayoutCheck.Box part : parts) {
                    assertTrue(view.contains(part), part.name() + " inside " + width + " x " + height);
                }
                assertEquals(List.of(), LayoutCheck.problems(width, height, List.of(), parts),
                        "at " + width + " x " + height);
            }
        }
        assertFalse(CanvasOverlay.roomForMap(150, 200), "a narrow view has no minimap");
        LayoutCheck.Box[] roomy = CanvasOverlay.crumbs(0, 0, 800, new int[]{20, 30});
        assertEquals(28, roomy[0].width(), "with room, a part is as wide as its label");
        for (LayoutCheck.Box part : CanvasOverlay.crumbs(0, 0, 180, crumbs[1])) {
            assertTrue(part.width() >= CanvasOverlay.CRUMB_MIN, "never narrower than " + CanvasOverlay.CRUMB_MIN);
        }
    }

    @Test
    void minimapMapsBothWays() {
        CanvasOverlay.Map map = CanvasOverlay.Map.of(80, 50, -100, -50, 700, 350);
        assertEquals(0.1, map.scale(), 1e-9, "800 wide into 80");
        assertEquals(0.0, map.toMapX(-100), 1e-9);
        assertEquals(5.0, map.toMapY(-50), 1e-9, "400 high is 40 of 50, centred");
        for (double x : new double[]{-100, 0, 333, 700}) {
            assertEquals(x, map.toCanvasX(map.toMapX(x)), 1e-9);
            assertEquals(x / 2, map.toCanvasY(map.toMapY(x / 2)), 1e-9);
        }
    }
}
