package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a wire between two node ports carries; a wire joins an output and an input of the same type. Events are one-shot
 * signals, numbers and yes/no values are levels that hold until they change, and items and labels are fixed when the
 * rule is saved. Immutable.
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
    LABEL("label");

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
