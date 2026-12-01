package dev.silencebound.maxtech.storage.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The searches a player typed lately, newest first, for the terminal search box's up and down arrows. Blank searches
 * are not kept, a search typed again moves to the front instead of appearing twice, and the list holds at most
 * {@link #MAX} entries. Client thread.
 */
public final class SearchHistory {
    /** Most remembered searches. */
    public static final int MAX = 20;

    private final List<String> entries = new ArrayList<>();
    private int cursor = -1;
    private String draft = "";

    /** Remembers {@code search} (stripped) as the newest; returns whether the list changed. Resets the cursor. */
    public boolean record(String search) {
        cursor = -1;
        String text = search.strip();
        if (text.isEmpty() || text.length() > TerminalPrefs.MAX_TAB_LENGTH) {
            return false;
        }
        if (!entries.isEmpty() && entries.get(0).equals(text)) {
            return false;
        }
        entries.remove(text);
        entries.add(0, text);
        if (entries.size() > MAX) {
            entries.remove(entries.size() - 1);
        }
        return true;
    }

    /**
     * The up arrow: the next older search, or null at the oldest or with no history. {@code current} is what the box
     * shows; it is kept as the draft when the walk starts and comes back at the end of the way down.
     */
    public @Nullable String older(String current) {
        if (cursor + 1 >= entries.size()) {
            return null;
        }
        if (cursor < 0) {
            draft = current;
        }
        cursor++;
        return entries.get(cursor);
    }

    /** The down arrow: the next newer search, then the draft; null when the walk is not under way. */
    public @Nullable String newer() {
        if (cursor < 0) {
            return null;
        }
        cursor--;
        return cursor < 0 ? draft : entries.get(cursor);
    }

    /** Ends the walk; the next up arrow starts at the newest search. Call when the player edits the text. */
    public void resetCursor() {
        cursor = -1;
    }

    /** Replaces the list with {@code loaded} (newest first, capped and cleaned like edits). */
    public void load(List<String> loaded) {
        entries.clear();
        for (String search : loaded) {
            String text = search.strip();
            if (!text.isEmpty() && text.length() <= TerminalPrefs.MAX_TAB_LENGTH && !entries.contains(text)
                    && entries.size() < MAX) {
                entries.add(text);
            }
        }
        cursor = -1;
    }

    /** The searches, newest first; read-only. */
    public List<String> entries() {
        return Collections.unmodifiableList(entries);
    }
}
