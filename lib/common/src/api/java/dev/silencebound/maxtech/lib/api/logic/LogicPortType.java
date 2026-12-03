package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a wire between two node ports carries; a wire joins an output and an input of the same type. Events are one-shot
 * signals, numbers, yes/no values, lists and texts are levels that hold until they change, and items and labels are
 * fixed when the rule is saved. Immutable.
 */
@ApiStatus.Experimental
public enum LogicPortType {
    /** A one-shot signal: something just happened. */
    EVENT("event"),
    /** A whole number. */
    NUMBER("number"),
    /** Yes or no (1 or 0). */
    YES_NO("yes_no"),
    /** An item, fluid or tag, fixed when the rule is saved. */
    ITEM("item"),
    /** A device label, fixed when the rule is saved. */
    LABEL("label"),
    /**
     * A list of up to {@link LogicList#MAX_SIZE} items, fluids or tags, each with an amount (Lib 0.46.0); read with
     * {@link NodeContext#list}, written with {@link NodeContext#writeList}.
     */
    LIST("list"),
    /**
     * A text of up to {@link NodeContext#MAX_TEXT} characters (Lib 0.46.0); read with {@link NodeContext#text}, set
     * with {@link NodeContext#setText}.
     */
    TEXT("text");

    private final String id;

    LogicPortType(String id) {
        this.id = id;
    }

    /** The lower-case name used in lang keys. */
    public String id() {
        return id;
    }

    /** Whether the value is fixed when the rule is saved rather than computed while it runs. */
    public boolean fixed() {
        return this == ITEM || this == LABEL;
    }
}
