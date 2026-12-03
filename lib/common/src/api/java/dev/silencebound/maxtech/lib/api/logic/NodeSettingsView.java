package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * A node's saved settings as a {@link PortShape} reads them, without the host's own setting types. Valid only during
 * the call it is passed to; called on whatever thread shows or compiles the rule (the editor on the client, the
 * compiler on the server).
 */
@ApiStatus.Experimental
public interface NodeSettingsView {
    /**
     * Number setting {@code name} (a yes/no setting as 1 or 0): its saved value clamped to the setting's bounds, else
     * the setting's default; 0 for a name the type has no number setting for.
     */
    long number(String name);

    /** Text, label or choice setting {@code name} (a choice by its id); empty when unset or unknown. */
    String text(String name);

    /** Whether setting {@code name} holds a saved value rather than its default. */
    boolean isSet(String name);
}
