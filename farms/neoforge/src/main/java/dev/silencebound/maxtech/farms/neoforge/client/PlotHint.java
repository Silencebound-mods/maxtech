package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.lib.api.text.TextFit;
import java.util.List;
import java.util.function.ToIntFunction;

/** Where the rack screens' plot tab draws the hint beside the specimen slot, and how it wraps. */
final class PlotHint {
    /** The hint's left edge, right of the slot. */
    static final int X = 28;
    /** Room kept between the hint and the panel's right edge. */
    static final int MARGIN = 6;
    /** Most lines; a longer text ends in an ellipsis. */
    static final int MAX_LINES = 3;

    private PlotHint() {
    }

    /** {@code text} wrapped to the room between {@link #X} and the panel's right edge, {@code panelWidth} wide. */
    static List<String> lines(String text, int panelWidth, ToIntFunction<String> measure) {
        return TextFit.lines(text, panelWidth - X - MARGIN, MAX_LINES, measure);
    }
}
