package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;

/**
 * What a node sees while its {@link NodeBehaviour} runs: its inputs, settings, outputs and memory by the names its type
 * declared, and the host's services. The host reuses one context for every node and run; it is valid only during the
 * call. A name the type does not have, a port of another type or a memory slot out of range throws
 * {@link IllegalArgumentException}, which pauses the rule with that message. Numbers stay within
 * {@link LogicSetting#MAX_NUMBER}. Server thread only; the methods allocate nothing.
 */
@ApiStatus.Experimental
public interface NodeContext extends LogicServices {
    /** The type of the node running now. */
    LogicNodeType type();

    /** The game time of the run. */
    long gameTime();

    /** Number input {@code name}: its wire's value, else its same-named setting, else the port's fallback. */
    long number(String name);

    /** Yes/no input {@code name}: its wire's value, else its same-named setting, else the port's fallback. */
    boolean yes(String name);

    /** Whether the event into input {@code name} fired in this run. */
    boolean fired(String name);

    /** Text, label or choice setting {@code name} (a choice by its id); empty when unset. */
    String text(String name);

    /** Sets number output {@code name}; the nodes it feeds run when the value changed. */
    void setNumber(String name, long value);

    /** Sets yes/no output {@code name}. */
    void setYes(String name, boolean value);

    /** Fires event output {@code name}: the nodes it feeds run in this run. */
    void fire(String name);

    /** Memory slot {@code slot} (0 until set); kept between runs and saved with the rule. */
    long memory(int slot);

    /** Sets memory slot {@code slot}. */
    void setMemory(int slot, long value);
}
