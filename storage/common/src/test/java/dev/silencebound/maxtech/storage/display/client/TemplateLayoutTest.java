package dev.silencebound.maxtech.storage.display.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.TemplateReader;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Where a template line's text and widgets go, in font pixels, and the numbers the widgets read. */
class TemplateLayoutTest {
    /** Six font pixels per character of text, values as one character. */
    private static final TemplateLayout.TextWidth WIDTH = (runs, from, to) -> {
        int width = 0;
        for (int i = from; i < to; i++) {
            width += runs.get(i) instanceof DisplayTemplate.Text text ? text.text().length() * 6 : 6;
        }
        return width;
    };

    private static List<DisplayTemplate.Run> line(String text) {
        DisplayTemplate template = DisplayTemplate.parse(text, 24, 32, Set.of("minecraft:diamond")::contains);
        return template.lines().getFirst().left();
    }

    @Test
    void textAndValuesMakeOneSegmentAndWidgetsTheirOwn() {
        TemplateLayout.Placed placed = TemplateLayout.place(line("Iron {bytes used} {bar 5 10}x{icon diamond}"), WIDTH);
        // "Iron " + value + " " is 7 characters, then the bar with a pixel on each side, "x", the icon.
        assertEquals(
                List.of(new TemplateLayout.Segment(0, 3, 0, 42),
                        new TemplateLayout.Segment(3, 4, 43, TemplateLayout.BAR_WIDTH),
                        new TemplateLayout.Segment(4, 5, 42 + TemplateLayout.BAR_WIDTH + 2, 6),
                        new TemplateLayout.Segment(5, 6, 48 + TemplateLayout.BAR_WIDTH + 3, TemplateLayout.ICON)),
                placed.segments());
        assertEquals(48 + TemplateLayout.BAR_WIDTH + 2 + TemplateLayout.ICON + 2, placed.width());
    }

    @Test
    void aLineOfWidgetsOnly() {
        TemplateLayout.Placed placed = TemplateLayout.place(line("{light 1 2 3}{light 1 2 3}"), WIDTH);
        assertEquals(2, placed.segments().size());
        assertEquals(1 + TemplateLayout.LIGHT + 2, placed.segments().get(1).x());
        assertEquals(2 * (TemplateLayout.LIGHT + 2), placed.width());
        assertEquals(0, TemplateLayout.place(List.of(), WIDTH).width());
    }

    @Test
    void widgetsFitTheRow() {
        // Every widget stays inside a row, so it scales with the line like the text.
        assertEquals(true, TemplateLayout.BAR_TOP + TemplateLayout.BAR_HEIGHT <= TemplateLayout.ROW);
        assertEquals(true, TemplateLayout.ICON <= TemplateLayout.ROW);
        assertEquals(true, TemplateLayout.MIDDLE + TemplateLayout.LIGHT / 2F <= TemplateLayout.ROW);
    }

    @Test
    void operandsReadTheirSlotsOrConstants() {
        long[] values = {7, TemplateReader.NONE};
        assertEquals(42, TemplateLayout.operand(DisplayTemplate.Operand.of(42), values));
        assertEquals(7, TemplateLayout.operand(DisplayTemplate.Operand.slot(0), values));
        assertEquals(DisplayView.NO_TEMPLATE_VALUE, TemplateLayout.operand(DisplayTemplate.Operand.slot(5), values));
        assertEquals(false, TemplateLayout.known(TemplateLayout.operand(DisplayTemplate.Operand.slot(1), values)));
        assertEquals(false, TemplateLayout.known(DisplayView.NO_TEMPLATE_VALUE));
        assertEquals(true, TemplateLayout.known(0));
    }
}
