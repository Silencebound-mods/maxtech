package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;

/**
 * The groups of a {@link TooltipBuilder} tooltip, in the order they always show, so players learn where to look: what
 * the item is, its numbers, what it holds, its state, then tips. Rows keep the order they were added in within a group.
 * A drawn tooltip with three or more groups showing gets a small header over each; with fewer it has none.
 */
@ApiStatus.Experimental
public enum TooltipSection {
    /** What the item is: its parts, kind and identity. */
    ABOUT("about"),
    /** Its numbers: capacity, energy, rates. */
    STATS("stats"),
    /** What it holds: a {@link TooltipBuilder#preview content preview} (Lib 0.17.0). */
    CONTENTS("contents"),
    /** Its state: bound, charged, locked. */
    STATE("state"),
    /** Tips on what to do with it. */
    HINTS("hints");

    private final String headerKey;

    TooltipSection(String name) {
        this.headerKey = "tooltip.maxtech_lib.section." + name;
    }

    /** The lang key of the group's default header. */
    public String headerKey() {
        return headerKey;
    }
}
