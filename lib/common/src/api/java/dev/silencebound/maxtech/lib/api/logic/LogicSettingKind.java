package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/** What a node setting holds; the editor shows a field to match. Immutable. */
@ApiStatus.Experimental
public enum LogicSettingKind {
    /** A whole number between the setting's bounds. */
    NUMBER,
    /** Yes or no. */
    FLAG,
    /** One of the setting's choices, saved by its id. */
    CHOICE,
    /** Free text, at most {@link LogicSetting#MAX_TEXT} characters. */
    TEXT,
    /** A device label, at most {@link LogicSetting#MAX_LABEL} characters; empty means the whole network. */
    LABEL,
    /** An item (or fluid). */
    ITEM,
    /** A fluid or a fluid tag; saved like an item. */
    FLUID,
    /** An item tag; saved like an item. */
    TAG;

    /** Whether the setting holds an item, a fluid or a tag. */
    public boolean holdsKey() {
        return this == ITEM || this == FLUID || this == TAG;
    }
}
