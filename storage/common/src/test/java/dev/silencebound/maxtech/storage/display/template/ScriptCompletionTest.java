package dev.silencebound.maxtech.storage.display.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.template.TemplateCompletion.Context;
import dev.silencebound.maxtech.storage.display.template.TemplateCompletion.Need;
import org.junit.jupiter.api.Test;

/** Autocomplete in the layout script editor: keywords where a widget starts, items and placeholders after. */
class ScriptCompletionTest {
    private static Context at(String text) {
        return TemplateCompletion.atScript(text, text.length());
    }

    @Test
    void aLineStartOffersWidgetsRowAndColumns() {
        Context context = at("#script\nga");
        assertEquals(Need.KEYWORD, context.need());
        assertEquals("ga", context.prefix());
        assertEquals(8, context.start());
        assertTrue(context.choices().containsAll(LayoutScript.WIDGETS));
        assertTrue(context.choices().contains("row:"));
        assertTrue(context.choices().contains("columns"));
    }

    @Test
    void afterRowAndPipeOnlyWidgetsAreOffered() {
        Context afterRow = at("#script\nrow: ");
        assertEquals(Need.KEYWORD, afterRow.need());
        assertFalse(afterRow.choices().contains("row:"));
        Context afterPipe = at("#script\nrow: big 1 | ri");
        assertEquals(Need.KEYWORD, afterPipe.need());
        assertEquals("ri", afterPipe.prefix());
        assertEquals(21, afterPipe.start());
        assertFalse(afterPipe.choices().contains("columns"));
    }

    @Test
    void indentedLinesOfAColumnsBlockOfferWidgetsOnly() {
        Context context = at("#script\ncolumns 2\n  ");
        assertEquals(Need.KEYWORD, context.need());
        assertFalse(context.choices().contains("columns"));
        assertEquals(Need.WORD, at("#script\ncolumns ").need());
    }

    @Test
    void bracesTakePlaceholdersAndTextLinesAlsoTags() {
        assertEquals(Need.INNER_NAME, at("#script\ngauge {po").need());
        assertEquals(Need.INNER_NAME, at("#script\nrow: big 1 | ring {").need());
        assertEquals(Need.NAME, at("#script\ntext {cy").need());
        assertEquals(Need.ITEM_OR_TAG, at("#script\nbig {count ir").need());
    }

    @Test
    void iconGridAndTableOfferItems() {
        Context icon = at("#script\nicon dia");
        assertEquals(Need.ITEM, icon.need());
        assertEquals("dia", icon.prefix());
        assertEquals(Need.ITEM, at("#script\ngrid diamond iro").need());
        assertEquals(Need.ITEM, at("#script\ntable ").need());
    }

    @Test
    void acceptingAKeywordLeavesASpaceForTheArguments() {
        Context context = at("#script\ngau");
        assertEquals("gauge ", TemplateCompletion.insertion(context, "gauge", (char) 0));
    }

    @Test
    void jobWidgetsAreOfferedAndTakeAnItem() {
        assertTrue(at("#script\nbl").choices().contains("blockers"));
        assertTrue(at("#script\nst").choices().contains("steps"));
        assertEquals(Need.ITEM, at("#script\nblockers iro").need());
        assertEquals(Need.ITEM, at("#script\nrow: big 1 | steps dia").need());
    }
}
