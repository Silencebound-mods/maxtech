package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a graph's evaluation sees of the world and how its actions leave it, implemented by the Logic Controller (areas
 * B to E) and by fakes in tests. Called only from {@link LogicEvaluator#run}, on the server thread.
 *
 * <p>
 * Reads come first, while nodes run; actions come last, in one batch after every node has run, each at most once per
 * run (duplicates are dropped or merged by the evaluator). Actions are requests: moving items still goes through
 * transfer transactions and counts only what moved, and a device that is gone is skipped. Implementations must not run
 * a graph from inside these calls. The core's own actions (redstone, channels, shared variables, rule calls) are
 * methods here; behaviour nodes ask for theirs as {@link NodeAction}s, which the evaluator hands to {@link #perform} in
 * the run's order, after a run without error, with the host's {@link #service services}.
 *
 * @param <K>
 *            what items are ({@code LogicKey} in game)
 */
public interface LogicContext<K> extends LogicServices {
    /**
     * The current value of {@code watch}: a count, 1 or 0 for yes/no kinds, 0 to 15 for redstone. A label no device
     * carries reads 0. Never called for signal watches ({@link WatchKind#signal()}).
     */
    long read(Watch<K> watch);

    /**
     * Emit redstone {@code strength} (0 to 15) from the devices labelled {@code label}, or the controller when empty.
     */
    void redstone(String label, int strength);

    /**
     * Set the controller's share of the network's bundled redstone channel {@code channel} (0 white to 15 black, M7L2)
     * to {@code strength} (0 to 15). The channel gives the strongest share of all its writers. Does nothing by default.
     */
    default void channel(int channel, int strength) {
    }

    /**
     * A pulse on network redstone channel {@code channel}: on at {@code strength}, or its end ({@code on} false, with
     * the strength the pulse set), which sets the controller's share back to 0 only while it is still the pulse's. Does
     * nothing by default.
     */
    default void pulseChannel(int channel, int strength, boolean on) {
    }

    /**
     * A pulse from the devices labelled {@code label}: on at {@code strength}, or its end ({@code on} false, with the
     * strength the pulse set), which turns off only what this pulse turned on and so needs no fresh access.
     */
    void pulse(String label, int strength, boolean on);

    /**
     * Set the controller's shared variable {@code name} (as {@link LogicCompiler#variableName} keys it) to
     * {@code value}, a yes/no as 1 or 0 when {@code yesNo}. Graphs reading it see the change on their next run; the
     * controller holds a bounded number of variables and refuses a new one past it.
     */
    void setVariable(String name, long value, boolean yesNo);

    /**
     * Run the controller's graph that {@code rule} names (a row number, or a name): its "Run by another rule" nodes
     * fire on its next run. Graphs that would run each other in a circle are paused before they run, and the controller
     * limits how deep calls nest.
     */
    void runRule(String rule);

    /**
     * {@link #runRule(String)} with arguments (M7L2 row 19): when the rule has parameters and a "Run by another rule"
     * node, its call branch runs once for this call with the item parameter keyed {@code itemParam} set to {@code item}
     * and the number parameter keyed {@code amountParam} set to {@code amount} (an empty key fills nothing; keys as
     * {@link Parameters#key}). A rule without parameters runs as with {@link #runRule(String)}.
     */
    default void runRule(String rule, @Nullable K item, String itemParam, long amount, String amountParam) {
        runRule(rule);
    }

    /**
     * For a node that takes its item while the rule runs (a For each's pass, M7L2 row 18; a call; a failed job's
     * missing item): the current value of watch kind {@code kind}, with {@code label} and {@code number} as in a
     * {@link Watch}, for {@code item}. Not a watch: read while the node runs, once per item. 0 by default. Allocates
     * nothing.
     */
    default long readEach(LogicWatchKind kind, K item, String label, long number) {
        return 0;
    }

    /**
     * Adds the items a For each node goes through for {@code key} to {@code out}, while it holds fewer than
     * {@code max}: each item of an item tag in the tag's order, or the item itself. By default the key itself.
     */
    default void eachItem(K key, List<K> out, int max) {
        if (out.size() < max) {
            out.add(key);
        }
    }

    /**
     * Adds the items the host lists for the devices labelled {@code label} (Storage: the rules its stock keepers run)
     * to {@code out}, while it holds fewer than {@code max}, for a For each over them. Allocates nothing. None by
     * default.
     */
    default void labelItems(String label, List<K> out, int max) {
    }

    /**
     * Most entries a list wire holds ({@code logic.listMaxItems}), 1 to
     * {@link dev.silencebound.maxtech.lib.api.logic.LogicList#MAX_SIZE}; the engine keeps it within that.
     */
    default int maxListItems() {
        return dev.silencebound.maxtech.lib.api.logic.LogicList.MAX_SIZE;
    }

    /** Most items one run goes through over all its For each nodes ({@code logic.forEachMaxItems}). */
    default int maxEachItems() {
        return 64;
    }

    /**
     * Checks the team had left this second when the run started; a For each stops going through its items once the run
     * cost that much. Unlimited by default.
     */
    default long checksLeft() {
        return Long.MAX_VALUE;
    }

    /**
     * The action points the team has left in this second when the run started; a For each starts no further pass once
     * the run's actions cost that much. Unlimited by default.
     */
    default long actionPointsLeft() {
        return Long.MAX_VALUE;
    }

    /**
     * The host service of kind {@code type} this context offers, as Lib's {@link LogicServices} contract says: empty
     * when it offers none of that kind, and the nodes that need it do nothing; a hit returns the same {@code Optional}
     * each time. None by default.
     */
    @Override
    default <T> Optional<T> service(Class<T> type) {
        return Optional.empty();
    }

    /**
     * The host service of kind {@code type} a node may use while the rule evaluates, which is what
     * {@link dev.silencebound.maxtech.lib.api.logic.NodeContext#service} hands out: only lookups that change nothing,
     * never a service that acts and never the host itself, so every action goes through {@code NodeContext.act} and
     * {@link #perform}, where the host checks it. Same {@code Optional} rules as {@link #service}. None by default.
     */
    default <T> Optional<T> readService(Class<T> type) {
        return Optional.empty();
    }

    /**
     * Carries out {@code action}, which a behaviour node asked for in the run that just ended without error, with
     * {@code services} (this context's services and the {@link ActingNode}). The host decides whether: a simulating
     * rule records rather than acts, and the host checks access. Called in the order the run asked, each equal action
     * once; throwing is reported on the node and stops only this action. By default performs it.
     */
    default void perform(NodeAction action, LogicServices services) {
        action.perform(services);
    }
}
