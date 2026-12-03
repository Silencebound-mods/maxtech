package dev.silencebound.maxtech.lib.api.logic;

import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a node sees while its {@link NodeBehaviour} runs: its inputs, settings, outputs and memory by the names its type
 * declared, the host's services, and a way to ask for actions. The host reuses one context for every node and run; it
 * is valid only during the call. A name the type does not have, a port of another type or a memory slot out of range
 * throws {@link IllegalArgumentException}, which pauses the rule with that message. Numbers stay within
 * {@link LogicSetting#MAX_NUMBER}. Server thread only; the methods allocate nothing (an {@code Optional} a method
 * returns is one the host keeps for that value).
 */
@ApiStatus.Experimental
public interface NodeContext extends LogicServices {
    /** The type of the node running now. */
    LogicNodeType type();

    /** The game time of the run. */
    long gameTime();

    /** Whether a wire goes into input {@code name} (else it reads its same-named setting or its fallback). */
    boolean isWired(String name);

    /** Number input {@code name}: its wire's value, else its same-named setting, else the port's fallback. */
    long number(String name);

    /** Yes/no input {@code name}: its wire's value, else its same-named setting, else the port's fallback. */
    boolean yes(String name);

    /** Whether the event into input {@code name} fired in this run. */
    boolean fired(String name);

    /** Text, label or choice setting {@code name} (a choice by its id); empty when unset. */
    String text(String name);

    /**
     * Item input {@code name} (its wire's key, else its same-named setting) or item, fluid or tag setting {@code name};
     * empty when unset. The host resolves the key; see {@link NodeKey}.
     */
    Optional<NodeKey> key(String name);

    /** Label input {@code name} (its wire's label, else its same-named setting) or label setting; empty when unset. */
    String label(String name);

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

    /**
     * Asks the host to carry out {@code action} after this run (see {@link NodeAction} for when and whether); it costs
     * the type's {@link LogicNodeType#actionPoints()} of the team's action budget. False when the host takes no actions
     * from this run (it has no action budget left, or acts on nothing); an equal action asked twice in a run is done
     * once. Throws {@link IllegalArgumentException} for a type whose action points are 0.
     */
    boolean act(NodeAction action);
}
