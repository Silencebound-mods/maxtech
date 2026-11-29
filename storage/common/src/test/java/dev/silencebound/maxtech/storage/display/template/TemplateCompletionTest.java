package dev.silencebound.maxtech.storage.display.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.template.TemplateCompletion.Context;
import dev.silencebound.maxtech.storage.display.template.TemplateCompletion.Need;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The editor's autocomplete: what the word at the cursor completes, ranking and what accepting inserts. */
class TemplateCompletionTest {
    private static Context at(String text) {
        return TemplateCompletion.at(text, text.length());
    }

    @Test
    void namesAfterAnOpenBrace() {
        Context context = at("Iron {co");
        assertEquals(Need.NAME, context.need());
        assertEquals("co", context.prefix());
        assertEquals(6, context.start());
        assertEquals(Need.NAME, at("{").need());
        assertEquals("", at("{").prefix());
        assertTrue(TemplateCompletion.names().containsAll(List.of("count", "bar", "cyan", "bold", "right", "/")));
    }

    @Test
    void nothingOutsideBracesOrAfterAClosedOne() {
        assertEquals(Need.NONE, at("plain text").need());
        assertEquals(Need.NONE, at("{count iron_ingot} more").need());
        assertEquals(Need.NONE, at("\\{co").need());
        // A brace on the line before does not count.
        assertEquals(Need.NONE, at("{count\nir").need());
        assertEquals(Need.NONE, at("{top 1").need());
    }

    @Test
    void argumentsByPlaceholder() {
        Context item = at("{count ir");
        assertEquals(Need.ITEM_OR_TAG, item.need());
        assertEquals("ir", item.prefix());
        assertEquals(7, item.start());
        assertEquals(Need.ITEM_OR_TAG, at("{rate #c:in").need());
        assertEquals(Need.WORD, at("{rate iron_ingot ").need());
        assertEquals(List.of("30s", "1m", "5m", "1h"), at("{rate iron_ingot 5").choices());
        assertEquals(Need.ITEM, at("{icon dia").need());
        assertEquals(Need.ITEM, at("{job dia").need());
        assertEquals(List.of("progress"), at("{job diamond p").choices());
        assertEquals(List.of("used", "free", "percent"), at("{bytes ").choices());
        assertEquals(List.of("stored", "in", "out"), at("{ power s").choices());
        assertEquals(Need.NONE, at("{count iron_ingot ").need());
    }

    @Test
    void insideAWidget() {
        Context inner = at("{bar {co");
        assertEquals(Need.INNER_NAME, inner.need());
        assertEquals("co", inner.prefix());
        assertEquals(Need.ITEM_OR_TAG, at("{bar {count ir").need());
        // After the placeholder closed, the bar's next word is a number: nothing to suggest.
        assertEquals(Need.NONE, at("{bar {count iron_ingot} 1").need());
        assertEquals(Need.INNER_NAME, at("{light {alarms count} 1 {").need());
    }

    @Test
    void cursorInTheMiddle() {
        String text = "{count iron_ingot}";
        Context context = TemplateCompletion.at(text, 10);
        assertEquals(Need.ITEM_OR_TAG, context.need());
        assertEquals("iro", context.prefix());
    }

    @Test
    void rankingPrefersPrefixesThenPathsThenWordsThenShorter() {
        List<String> items = List.of("minecraft:iron_ingot", "minecraft:iron_block", "minecraft:raw_iron", "mod:iron",
                "minecraft:diamond", "irony:thing", "minecraft:chain_iron_x");
        assertEquals(List.of("irony:thing", "mod:iron", "minecraft:iron_block", "minecraft:iron_ingot",
                "minecraft:raw_iron", "minecraft:chain_iron_x"), TemplateCompletion.rank("iron", items, 8));
        assertEquals(List.of("irony:thing", "mod:iron"), TemplateCompletion.rank("IRON", items, 2));
        assertEquals(List.of("minecraft:diamond"), TemplateCompletion.rank("minecraft:d", items, 8));
        assertEquals(List.of(), TemplateCompletion.rank("gold", items, 8));
        assertEquals(List.of("#c:ingots", "#c:ingots/iron"),
                TemplateCompletion.rank("#c:ing", List.of("#c:ingots/iron", "#c:ingots", "#minecraft:logs"), 8));
        assertEquals(List.of("#c:ingots/iron"),
                TemplateCompletion.rank("#iron", List.of("#c:ingots/iron", "#minecraft:logs"), 8));
        assertEquals(List.of("bar", "bold", "bytes"), TemplateCompletion.rank("b", TemplateCompletion.names(), 3));
    }

    @Test
    void acceptingClosesOrLeavesRoom() {
        Context name = at("{co");
        assertEquals("count ", TemplateCompletion.insertion(name, "count", (char) 0));
        assertEquals("cyan}", TemplateCompletion.insertion(name, "cyan", (char) 0));
        assertEquals("cyan", TemplateCompletion.insertion(name, "cyan", '}'));
        assertEquals("minecraft:iron_ingot}",
                TemplateCompletion.insertion(at("{count ir"), "minecraft:iron_ingot", (char) 0));
        assertEquals("minecraft:iron_ingot ",
                TemplateCompletion.insertion(at("{rate ir"), "minecraft:iron_ingot", (char) 0));
        assertEquals("5m}", TemplateCompletion.insertion(at("{rate iron_ingot 5"), "5m", (char) 0));
        assertEquals("bytes ", TemplateCompletion.insertion(at("{bar {by"), "bytes", (char) 0));
    }
}
