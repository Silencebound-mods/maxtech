package dev.silencebound.maxtech.storage.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.silencebound.maxtech.storage.display.DisplaySettings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProjectorPagesTest {
    private static final DisplaySettings GREEN = DisplaySettings.DEFAULT.withAccent(1);

    @Test
    void addingCopiesTheShownPageAndShowsIt() {
        ProjectorPages pages = ProjectorPages.of(GREEN).added();
        assertEquals(2, pages.count());
        assertEquals(1, pages.page());
        assertEquals(GREEN, pages.shown());
    }

    @Test
    void addingStopsAtTheMostPages() {
        ProjectorPages pages = ProjectorPages.DEFAULT;
        for (int i = 0; i < ProjectorPages.MAX_PAGES + 3; i++) {
            pages = pages.added();
        }
        assertEquals(ProjectorPages.MAX_PAGES, pages.count());
        assertSame(pages, pages.added());
    }

    @Test
    void removingShowsThePageBeforeAndKeepsOne() {
        ProjectorPages pages = new ProjectorPages(List.of(DisplaySettings.DEFAULT, GREEN), 1).removed();
        assertEquals(List.of(DisplaySettings.DEFAULT), pages.pages());
        assertEquals(0, pages.page());
        assertSame(pages, pages.removed(), "the last page stays");
    }

    @Test
    void settingTheShownPageChangesOnlyIt() {
        ProjectorPages pages = new ProjectorPages(List.of(DisplaySettings.DEFAULT, DisplaySettings.DEFAULT), 1)
                .withShown(GREEN);
        assertEquals(List.of(DisplaySettings.DEFAULT, GREEN), pages.pages());
    }

    @Test
    void pagesAndTheShownPageAreClamped() {
        List<DisplaySettings> many = new ArrayList<>();
        for (int i = 0; i < ProjectorPages.MAX_PAGES + 4; i++) {
            many.add(DisplaySettings.DEFAULT);
        }
        ProjectorPages pages = new ProjectorPages(many, 99);
        assertEquals(ProjectorPages.MAX_PAGES, pages.count());
        assertEquals(ProjectorPages.MAX_PAGES - 1, pages.page());
        assertEquals(1, new ProjectorPages(List.of(), -4).count(), "no pages reads as one default page");
        assertEquals(0, pages.withPage(-1).page());
    }
}
