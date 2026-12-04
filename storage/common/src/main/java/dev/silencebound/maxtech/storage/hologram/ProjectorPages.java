package dev.silencebound.maxtech.storage.hologram;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import java.util.ArrayList;
import java.util.List;

/**
 * A projector group's pages: up to {@link #MAX_PAGES} sets of display settings, each a whole content setup, and the one
 * the panel shows (owner 2026-12-04, hologram logic: a rule picks the page, setup stays in the projector's screen). The
 * shown page is what the display settings screen, the display copier and logic's Write to display change. Kept on every
 * member of a group like the display settings, and in the item while there is more than one page. Immutable;
 * out-of-range values are clamped, so an edited save cannot break a projector.
 *
 * @param pages
 *            the pages in order, 1 to {@link #MAX_PAGES}
 * @param page
 *            the index of the shown page
 */
public record ProjectorPages(List<DisplaySettings> pages, int page) {
    /** Most pages one projector keeps. */
    public static final int MAX_PAGES = 8;
    public static final ProjectorPages DEFAULT = of(DisplaySettings.DEFAULT);
    public static final Codec<ProjectorPages> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(DisplaySettings.CODEC.listOf().fieldOf("pages").forGetter(ProjectorPages::pages),
                    Codec.INT.optionalFieldOf("page", 0).forGetter(ProjectorPages::page))
            .apply(instance, ProjectorPages::new));

    public ProjectorPages {
        if (pages.isEmpty()) {
            pages = List.of(DisplaySettings.DEFAULT);
        } else if (pages.size() > MAX_PAGES) {
            pages = pages.subList(0, MAX_PAGES);
        }
        pages = List.copyOf(pages);
        page = Math.clamp(page, 0, pages.size() - 1);
    }

    /** One page showing {@code settings}. */
    public static ProjectorPages of(DisplaySettings settings) {
        return new ProjectorPages(List.of(settings), 0);
    }

    /** The shown page's settings. */
    public DisplaySettings shown() {
        return pages.get(page);
    }

    /** How many pages there are. */
    public int count() {
        return pages.size();
    }

    /** These pages with the shown one set to {@code settings}. */
    public ProjectorPages withShown(DisplaySettings settings) {
        if (shown().equals(settings)) {
            return this;
        }
        List<DisplaySettings> changed = new ArrayList<>(pages);
        changed.set(page, settings);
        return new ProjectorPages(changed, page);
    }

    /** These pages showing page {@code index} (0-based), clamped to the pages there are. */
    public ProjectorPages withPage(int index) {
        int clamped = Math.clamp(index, 0, pages.size() - 1);
        return clamped == page ? this : new ProjectorPages(pages, clamped);
    }

    /**
     * These pages with a new page after the last, a copy of the shown one, and showing it; unchanged at
     * {@link #MAX_PAGES}.
     */
    public ProjectorPages added() {
        if (pages.size() >= MAX_PAGES) {
            return this;
        }
        List<DisplaySettings> changed = new ArrayList<>(pages);
        changed.add(shown());
        return new ProjectorPages(changed, changed.size() - 1);
    }

    /** These pages without the shown one, showing the one before it; unchanged with one page. */
    public ProjectorPages removed() {
        if (pages.size() <= 1) {
            return this;
        }
        List<DisplaySettings> changed = new ArrayList<>(pages);
        changed.remove(page);
        return new ProjectorPages(changed, Math.max(0, page - 1));
    }
}
