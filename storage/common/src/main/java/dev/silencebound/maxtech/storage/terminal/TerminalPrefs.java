package dev.silencebound.maxtech.storage.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A player's terminal preferences: pinned entries, saved search tabs, the grid's {@link ResourceTypeChoice} and the
 * screen's {@link TerminalSize} per {@link TerminalKind}, whether the rail is expanded, and the recently used entries.
 * Pins, tabs, the kind choices, the sizes and the rail are kept by the client between sessions; the recent list lives
 * for the session. Generic over the entry kind so the bookkeeping can be tested without registries. Client thread.
 *
 * @param <K>
 *            the entry kind (a stack key in the game)
 */
public final class TerminalPrefs<K> {
    /** Most pinned entries; four rows of the base grid. */
    public static final int MAX_PINS = 36;
    /** Most saved tabs; as many as fit beside the panel. */
    public static final int MAX_TABS = 8;
    /** Recent entries kept: one row of the grid. */
    public static final int RECENT = 9;
    /** Longest saved search, as long as the search box takes. */
    public static final int MAX_TAB_LENGTH = 100;

    private final LinkedHashSet<K> pins = new LinkedHashSet<>();
    private final List<String> tabs = new ArrayList<>();
    private final List<K> recent = new ArrayList<>(RECENT + 1);
    private final EnumMap<TerminalKind, ResourceTypeChoice> choices = new EnumMap<>(TerminalKind.class);
    private final EnumMap<TerminalKind, TerminalSize> sizes = new EnumMap<>(TerminalKind.class);
    private final Map<String, String> groupTabs = new java.util.LinkedHashMap<>();
    private final SearchHistory history = new SearchHistory();
    private boolean railExpanded = true;
    private int version;
    private boolean dirty;

    /** Pins {@code key}, or unpins it if pinned. Returns whether it is pinned now; false when the pins are full. */
    public boolean togglePin(K key) {
        if (pins.remove(key)) {
            changed(true);
            return false;
        }
        if (pins.size() >= MAX_PINS) {
            return false;
        }
        pins.add(key);
        changed(true);
        return true;
    }

    public boolean isPinned(K key) {
        return pins.contains(key);
    }

    /** The pins in the order they were made; read-only. */
    public Set<K> pins() {
        return Collections.unmodifiableSet(pins);
    }

    /**
     * Saves {@code search} as a tab. Returns false for a blank search, one already saved, one that is too long, or when
     * the tabs are full.
     */
    public boolean addTab(String search) {
        String text = search.strip();
        if (text.isEmpty() || text.length() > MAX_TAB_LENGTH || tabs.contains(text) || tabs.size() >= MAX_TABS) {
            return false;
        }
        tabs.add(text);
        changed(true);
        return true;
    }

    /** Removes tab {@code index}; nothing for an index out of range. */
    public void removeTab(int index) {
        if (index >= 0 && index < tabs.size()) {
            tabs.remove(index);
            changed(true);
        }
    }

    /** The saved searches; read-only. */
    public List<String> tabs() {
        return Collections.unmodifiableList(tabs);
    }

    /** The recent searches behind the search box's arrow keys; saved with the pins and tabs. */
    public SearchHistory history() {
        return history;
    }

    /** Remembers {@code search} in the history; marks the prefs for saving when the list changed. */
    public void recordSearch(String search) {
        if (history.record(search)) {
            changed(true);
        }
    }

    /**
     * Which kinds the grid of terminal kind {@code kind} lists; {@link ResourceTypeChoice#ALL} until the player picks.
     */
    public ResourceTypeChoice choice(TerminalKind kind) {
        return choices.getOrDefault(kind, ResourceTypeChoice.ALL);
    }

    /** Sets which kinds the grid of terminal kind {@code kind} lists; saved with the pins and tabs. */
    public void setChoice(TerminalKind kind, ResourceTypeChoice choice) {
        if (!choice(kind).equals(choice)) {
            choices.put(kind, choice);
            changed(true);
        }
    }

    /** Whether the terminal's left rail shows its labels; true until the player collapses it. */
    public boolean railExpanded() {
        return railExpanded;
    }

    /** Expands the rail with labels or collapses it to icons; saved with the pins and tabs. */
    public void setRailExpanded(boolean expanded) {
        if (railExpanded != expanded) {
            railExpanded = expanded;
            changed(true);
        }
    }

    /** The id of the tab the player last used in the rail's group {@code group}, null when none yet. */
    public @org.jspecify.annotations.Nullable String groupTab(String group) {
        return groupTabs.get(group);
    }

    /** Remembers {@code tab} as the group's last used tab; saved with the pins and tabs. */
    public void setGroupTab(String group, String tab) {
        if (!tab.equals(groupTabs.put(group, tab))) {
            changed(true);
        }
    }

    /** The last used tab of each group; read-only. */
    public Map<String, String> groupTabs() {
        return Collections.unmodifiableMap(groupTabs);
    }

    /** Replaces the remembered tabs with loaded ones; no change to save. */
    public void loadGroupTabs(Map<String, String> loaded) {
        groupTabs.clear();
        groupTabs.putAll(loaded);
    }

    /** The kind choices the player made, by terminal kind; read-only. */
    public Map<TerminalKind, ResourceTypeChoice> choices() {
        return Collections.unmodifiableMap(choices);
    }

    /** The screen size of terminal kind {@code kind}; {@link TerminalSize#SMALL} until the player picks one. */
    public TerminalSize size(TerminalKind kind) {
        return sizes.getOrDefault(kind, TerminalSize.SMALL);
    }

    /** Sets the screen size of terminal kind {@code kind}; saved with the pins and tabs. */
    public void setSize(TerminalKind kind, TerminalSize size) {
        if (size(kind) != size) {
            sizes.put(kind, size);
            changed(true);
        }
    }

    /** The sizes the player picked, by kind; read-only. */
    public Map<TerminalKind, TerminalSize> sizes() {
        return Collections.unmodifiableMap(sizes);
    }

    /** {@code key} was just used: it moves to the front of the recent list. */
    public void used(K key) {
        if (!recent.isEmpty() && recent.getFirst().equals(key)) {
            return;
        }
        recent.remove(key);
        recent.addFirst(key);
        if (recent.size() > RECENT) {
            recent.removeLast();
        }
        changed(false);
    }

    /** {@code key}'s place in the recent list (0 is the latest), or -1. */
    public int recentRank(K key) {
        return recent.indexOf(key);
    }

    /** Raised on every change, so a view knows to rearrange. */
    public int version() {
        return version;
    }

    /** Whether pins, tabs, kind choices or sizes changed since {@link #markSaved}. */
    public boolean isDirty() {
        return dirty;
    }

    public void markSaved() {
        dirty = false;
    }

    /**
     * Replaces pins, tabs, the kind choices and the sizes with loaded ones (capped and de-duplicated like edits); keeps
     * the recent list.
     */
    public void load(List<K> loadedPins, List<String> loadedTabs, Map<TerminalKind, ResourceTypeChoice> loadedChoices,
            Map<TerminalKind, TerminalSize> loadedSizes) {
        load(loadedPins, loadedTabs, loadedChoices, loadedSizes, true);
    }

    /** As the four-argument {@link #load}, with the rail's state too. */
    public void load(List<K> loadedPins, List<String> loadedTabs, Map<TerminalKind, ResourceTypeChoice> loadedChoices,
            Map<TerminalKind, TerminalSize> loadedSizes, boolean loadedRailExpanded) {
        railExpanded = loadedRailExpanded;
        choices.clear();
        choices.putAll(loadedChoices);
        sizes.clear();
        sizes.putAll(loadedSizes);
        pins.clear();
        tabs.clear();
        for (K key : loadedPins) {
            if (pins.size() < MAX_PINS) {
                pins.add(key);
            }
        }
        for (String tab : loadedTabs) {
            addTab(tab);
        }
        version++;
        dirty = false;
    }

    private void changed(boolean persistent) {
        version++;
        dirty |= persistent;
    }
}
