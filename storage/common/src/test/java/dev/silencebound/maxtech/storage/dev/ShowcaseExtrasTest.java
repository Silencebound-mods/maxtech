package dev.silencebound.maxtech.storage.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShowcaseExtrasTest {
    @Test
    void theScriptStationShowsEveryWidgetButTheCraftingOnes() {
        LayoutScript script = LayoutScript.parse(ShowcaseExtras.SCRIPT_TEXT, 24, 32, id -> true);
        assertTrue(script.ok(), script.problems().toString());
        Set<LayoutScript.Kind> shown = EnumSet.noneOf(LayoutScript.Kind.class);
        boolean columns = false;
        boolean row = false;
        for (LayoutScript.Block block : script.blocks()) {
            columns |= block instanceof LayoutScript.Columns;
            row |= block instanceof LayoutScript.Row && block.elements().size() > 1;
            for (LayoutScript.Element element : block.elements()) {
                shown.add(element.kind());
            }
        }
        Set<LayoutScript.Kind> expected = EnumSet.allOf(LayoutScript.Kind.class);
        expected.removeIf(LayoutScript.Kind::job);
        assertEquals(expected, shown);
        assertTrue(columns && row, "rows and columns");
    }

    @Test
    void everyStationHasHintsAndASummary() {
        for (ShowcaseStation station : ShowcaseStation.values()) {
            assertEquals(3, station.hints().size(), station.id());
            assertTrue(!station.summary().isEmpty(), station.id());
        }
    }
}
