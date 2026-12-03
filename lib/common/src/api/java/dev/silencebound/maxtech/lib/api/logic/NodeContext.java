package dev.silencebound.maxtech.lib.api.logic;

import java.util.Optional;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a node sees while its {@link NodeBehaviour} runs: its inputs, settings, outputs and memory by the names its type
 * declared, the host's services, and a way to ask for actions. The services are the host's read-only ones: a node
 * changes the world only through {@link #act}, which the host carries out after the run with its own checks. The host
 * reuses one context for every node and run; it is valid only during the call. A name the type does not have, a port of
 * another type, or an output, watch or memory index out of range throws {@link IllegalArgumentException}, which pauses
 * the rule with that message. Numbers stay within {@link LogicSetting#MAX_NUMBER}. Server thread only; the methods
 * allocate nothing (an {@code Optional} a method returns is one the host keeps for that value).
 */
@ApiStatus.Experimental
public interface NodeContext extends LogicServices {
    /** Most characters a text wire carries (Lib 0.46.0); a longer text is cut there. */
    int MAX_TEXT = 256;

    /** The type of the node running now. */
    LogicNodeType type();

    /**
     * What the node's behaviour {@linkplain NodeBehaviour#prepare prepared} from its settings when the rule was
     * compiled; the same instance every run, {@link NodeBehaviour#NOTHING_PREPARED} when it prepared nothing.
     */
    Object prepared();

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

    /**
     * Text input {@code name} (its wire's text, else its same-named text setting), or text, label or choice setting
     * {@code name} (a choice by its id); empty when unset. A wired text is made into a {@code String} once per change.
     */
    String text(String name);

    /**
     * List input {@code name}: its wire's list, else an empty list (Lib 0.46.0). The view is the engine's own; see
     * {@link LogicList}.
     */
    LogicList list(String name);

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

    /**
     * Sets text output {@code name} to {@code text}, cut at {@link #MAX_TEXT} characters (Lib 0.46.0); the nodes it
     * feeds run when the text changed. Copies the characters, so a node may reuse one builder.
     */
    void setText(String name, CharSequence text);

    /** {@link #setText(String, CharSequence)} by the output's index (see {@link #setNumber(int, long)}). */
    void setText(int output, CharSequence text);

    /**
     * Starts list output {@code name} afresh and returns its writer (Lib 0.46.0): the entries added in this run are its
     * new value. An output not started in a run keeps its list.
     */
    LogicList.Writer writeList(String name);

    /** {@link #writeList(String)} by the output's index (see {@link #setNumber(int, long)}). */
    LogicList.Writer writeList(int output);

    /**
     * Most entries a list holds in this host, 1 to {@link LogicList#MAX_SIZE} (a server may allow fewer); writers stop
     * there (Lib 0.46.0).
     */
    int listLimit();

    /**
     * {@link #setNumber(String, long)} by the output's index among the outputs the node shows (see
     * {@link LogicNodeType#outputIndex}): no name lookup, for nodes that run often. Throws
     * {@link IllegalArgumentException} for an index outside the node's outputs or an output that is not a number.
     */
    void setNumber(int output, long value);

    /**
     * {@link #setYes(String, boolean)} by the output's index (see {@link #setNumber(int, long)}). Throws
     * {@link IllegalArgumentException} for an index outside the node's outputs or an output that is not a yes/no.
     */
    void setYes(int output, boolean value);

    /**
     * {@link #fire(String)} by the output's index (see {@link #setNumber(int, long)}). Throws
     * {@link IllegalArgumentException} for an index outside the node's outputs or an output that is not an event.
     */
    void fire(int output);

    /**
     * Whether setting {@code name} holds a saved value rather than its default: for a setting that matters only once a
     * player set it.
     */
    boolean isSet(String name);

    /** Whether a wire leaves output {@code name}; a node may skip work for an output nothing reads. */
    boolean isUsed(String name);

    /**
     * {@link #isUsed(String)} by the output's index (see {@link #setNumber(int, long)}). Throws
     * {@link IllegalArgumentException} for an index outside the node's outputs.
     */
    boolean isUsed(int output);

    /**
     * The value of the node's watch {@code watch} (its index among its type's {@link LogicNodeType#watches()}) as the
     * host offered it for this run. For a watch whose item the node takes while the rule runs (see {@link LogicWatch}),
     * the host reads it now for that item, which costs the run a read. 0 for a signal watch; read those with
     * {@link #signalAmount}.
     */
    long watched(int watch);

    /** Whether the event of signal watch {@code watch} happened since the rule's last run. */
    boolean signalled(int watch);

    /**
     * What came with the events of signal watch {@code watch} since the rule's last run, added up (items moved, items
     * missing); 0 when none happened or the host tells no amount.
     */
    long signalAmount(int watch);

    /**
     * The text the host told with the first event of signal watch {@code watch} in this run, for why lines; or empty.
     */
    String signalText(int watch);

    /**
     * Sends the item the host told with the first event of signal watch {@code watch} in this run (a failed job's
     * missing item, say) out of item output {@code output}: the item inputs it feeds take it in this run, and the
     * host's notices name it as the run's item. False when no item came with the event; the output then carries none.
     */
    boolean passSignalItem(int watch, String output);

    /**
     * Adds a line for this node to the rule's why trace: lang key {@code reasonKey} formatted with {@code a} and
     * {@code b}. The trace keeps the first few lines of a run.
     */
    default void explain(String reasonKey, long a, long b) {
        explain(reasonKey, a, b, "");
    }

    /** {@link #explain(String, long, long)} with {@code text} filling the reason's first {@code %s} in place of a. */
    void explain(String reasonKey, long a, long b, String text);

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
