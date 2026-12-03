package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/** The node editor palette's groups. Immutable. */
@ApiStatus.Experimental
public enum LogicCategory {
    /** Starts a run when something happens. */
    EVENTS("events"),
    /** Reads a value. */
    READ("read"),
    /** Compares and combines values. */
    CHECK("check"),
    /** Keeps a value between runs. */
    REMEMBER("remember"),
    /** Does something. */
    ACT("act"),
    /** Waits. */
    TIME("time");

    private final String id;

    LogicCategory(String id) {
        this.id = id;
    }

    /** The lower-case name used in lang keys and scripts. */
    public String id() {
        return id;
    }
}
