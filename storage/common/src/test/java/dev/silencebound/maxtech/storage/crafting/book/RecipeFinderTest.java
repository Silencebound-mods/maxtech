package dev.silencebound.maxtech.storage.crafting.book;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.storage.crafting.book.RecipeFinder.Candidate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The add-when-needed picker (finding design, item 7): best first by preference, and when to pick without asking. */
class RecipeFinderTest {
    private static final int NONE = BookPreferences.UNRANKED;

    private static Candidate<String> of(String name, int rank, String worker, boolean stocked) {
        return new Candidate<>(name, rank, worker, stocked);
    }

    private static List<String> names(List<Candidate<String>> candidates) {
        return candidates.stream().map(Candidate::row).toList();
    }

    @Test
    void preferredFirstThenStockedThenAsTheyCame() {
        List<Candidate<String>> ordered = RecipeFinder.order(List.of(of("arc", NONE, "arc", true),
                of("furnace ore", 1, "furnace", false), of("furnace raw", 1, "furnace", true),
                of("blast ore", 0, "blast", false), of("crusher", NONE, "crusher", false)));
        assertEquals(List.of("blast ore", "furnace raw", "furnace ore", "arc", "crusher"), names(ordered));
    }

    @Test
    void picksWithoutAskingOnlyWhenAPreferenceMakesItClear() {
        // Preferred and its inputs are in storage.
        assertEquals(0, RecipeFinder.auto(RecipeFinder
                .order(List.of(of("furnace ore", 1, "furnace", false), of("furnace raw", 1, "furnace", true)))));
        // Preferred, nothing stocked, but the machine has another recipe for it: ask.
        assertEquals(-1, RecipeFinder.auto(RecipeFinder
                .order(List.of(of("furnace ore", 1, "furnace", false), of("furnace raw", 1, "furnace", false)))));
        // Preferred and its machine's only recipe: pick it, though not stocked.
        assertEquals(0, RecipeFinder
                .auto(RecipeFinder.order(List.of(of("blast", 0, "blast", false), of("arc", NONE, "arc", true)))));
        // No preference names any machine: ask.
        assertEquals(-1, RecipeFinder.auto(RecipeFinder.order(List.of(of("arc", NONE, "arc", true)))));
        assertEquals(-1, RecipeFinder.auto(List.<Candidate<String>>of()));
    }
}
