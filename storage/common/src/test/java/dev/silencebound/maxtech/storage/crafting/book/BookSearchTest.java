package dev.silencebound.maxtech.storage.crafting.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.crafting.book.BookSearch.Kind;
import dev.silencebound.maxtech.storage.crafting.book.BookSearch.Term;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The search text's tags (finding design, item 5): JEI-like @ and #, > and < and their long forms. */
class BookSearchTest {
    @Test
    void tagsAndAliasesPickTheirKind() {
        assertEquals(
                List.of(new Term(Kind.MOD_OR_MACHINE, "mekanism"), new Term(Kind.TAG, "c:ingots"),
                        new Term(Kind.OUTPUT, "iron"), new Term(Kind.INPUT, "coal"), new Term(Kind.TEXT, "gear")),
                BookSearch.parse("@Mekanism #c:ingots >iron <coal gear"));
        assertEquals(
                List.of(new Term(Kind.MACHINE, "furnace"), new Term(Kind.OUTPUT, "iron"), new Term(Kind.INPUT, "raw")),
                BookSearch.parse("machine:furnace out:iron in:raw"));
    }

    @Test
    void aTagAfterAnInputOrOutputLooksAtThatSideOnly() {
        assertEquals(
                List.of(new Term(Kind.INPUT_TAG, "c:ingots"), new Term(Kind.OUTPUT_TAG, "c:gems"),
                        new Term(Kind.INPUT_TAG, "logs"), new Term(Kind.MOD_OR_MACHINE, "create")),
                BookSearch.parse("<#c:ingots >#c:gems in:#logs @create"));
        assertEquals(List.of(new Term(Kind.TEXT, "x")), BookSearch.parse("<# >#  x"));
    }

    @Test
    void quotesKeepSpacesAndEmptyTagsAreDropped() {
        assertEquals(List.of(new Term(Kind.OUTPUT, "iron ingot")), BookSearch.parse(">\"iron ingot\""));
        assertEquals(List.of(new Term(Kind.TEXT, "x")), BookSearch.parse("@ > < # in: \"\" x"));
        assertEquals(List.of(), BookSearch.parse("   "));
    }

    @Test
    void everyTermMustMatchItsKind() {
        Map<Kind, String> recipe = Map.of(Kind.TEXT, "iron ingot", Kind.MOD_OR_MACHINE, "minecraft blast furnace",
                Kind.MACHINE, "blast furnace", Kind.OUTPUT, "iron ingot", Kind.INPUT, "raw iron", Kind.TAG,
                "c:ingots/iron");
        BookSearch.Subject subject = (kind, text) -> recipe.getOrDefault(kind, "").contains(text);
        assertTrue(BookSearch.matches(BookSearch.parse(">iron <raw @blast"), subject));
        assertFalse(BookSearch.matches(BookSearch.parse(">iron <coal"), subject));
        // The inputs are not the outputs: <ingot finds nothing.
        assertFalse(BookSearch.matches(BookSearch.parse("<ingot"), subject));
        assertTrue(BookSearch.matches(BookSearch.parse("#ingots"), subject));
        assertTrue(BookSearch.matches(List.of(), subject));
    }
}
