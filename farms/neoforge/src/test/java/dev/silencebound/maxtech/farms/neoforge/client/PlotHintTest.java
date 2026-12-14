package dev.silencebound.maxtech.farms.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PlotHintTest {
    private static final String HINT = "Click with a specimen: it wins over the zone's.";
    /** Seven pixels a character, wider than the game's font. */
    private static final int CHAR = 7;

    @Test
    void wrappedLinesStayInsidePanel() {
        int panel = 236;
        List<String> lines = PlotHint.lines(HINT, panel, s -> s.length() * CHAR);
        assertTrue(lines.size() > 1, "the long hint wraps");
        for (String line : lines) {
            assertTrue(PlotHint.X + line.length() * CHAR <= panel - PlotHint.MARGIN, line + " passes the panel edge");
        }
    }

    @Test
    void hintWiderThanPanelWithoutWrapWouldOverflow() {
        assertTrue(PlotHint.X + HINT.length() * CHAR > 236, "guards the test's premise");
    }
}
