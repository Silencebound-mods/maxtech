package dev.silencebound.maxtech.lib.logic;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The services a host mod's {@link LogicContext} offers beyond the core's reads and actions, for the nodes that need
 * the host's own features: crafting, machine pools, stock keepers, task boards and displays. The evaluator asks the
 * context for each once ({@link LogicContext#service}) and keeps the answer while the context stays the same; a context
 * without a service leaves those nodes doing nothing. Called only from {@link LogicEvaluator#run}, on the server
 * thread, under the same rules as {@link LogicContext}'s calls. These Storage-shaped kinds move to Storage in the next
 * step of the logic move (PR D), when its nodes become behaviours.
 */
public final class HostServices {
    private HostServices() {
    }

    /**
     * Crafting jobs: what request craft and cancel craft nodes do.
     *
     * @param <K>
     *            what items are
     */
    public interface Crafting<K> {
        /** Whether a crafting job for {@code item} is running or waiting, so a request now would be a second one. */
        boolean craftRunning(K item);

        /** Request a crafting job for {@code amount} of {@code item}. */
        void requestCraft(K item, long amount);

        /**
         * {@link #craftRunning(Object)} on the network {@code label} names ({@link NetworkRef}: {@code @name} is
         * another network, empty the controller's own). By default the own network.
         */
        default boolean craftRunning(K item, String label) {
            return craftRunning(item);
        }

        /**
         * {@link #requestCraft(Object, long)} on the network {@code label} names ({@link NetworkRef}; empty: the
         * controller's own). By default the own network.
         */
        default void requestCraft(K item, long amount, String label) {
            requestCraft(item, amount);
        }

        /**
         * Cancel the waiting and running crafting jobs for {@code item} on the network, or only those the running graph
         * requested when {@code ownOnly}. Cancelling goes through the job queue's own cancel, which gives back what the
         * jobs hold; jobs the controller's owner may not cancel are left alone.
         */
        void cancelCraft(K item, boolean ownOnly);
    }

    /**
     * Machine pools: what the send to pool node does.
     *
     * @param <K>
     *            what items are
     */
    public interface PoolSends<K> {
        /**
         * Send up to {@code amount} of {@code item} from the network's storage to the machine pool labelled
         * {@code label} (its ports and interfaces) by {@code strategy} ({@code Pools.FIRST_IDLE}, {@code ROUND_ROBIN},
         * {@code LEAST_FULL} or {@code SPREAD_EVENLY}). Only idle members take part: those whose machine's sensor value
         * {@code idleValue} meets {@code idle} ({@link Pools#packIdle}), every member when {@code idleValue} is empty.
         * Members the owner may not change are skipped; each move runs through the member itself, so only what moved
         * counts. {@code cursor} is where round robin and spread evenly start (saved in the node); returns where the
         * next send starts.
         */
        long sendToPool(K item, String label, long amount, int strategy, String idleValue, long idle, long cursor);
    }

    /**
     * Stock keepers: what the stock rule nodes change, and the items a For each over a keeper goes through.
     *
     * @param <K>
     *            what items are
     */
    public interface Stock<K> {
        /** {@link #setStockAmount} field: the keep amount. */
        int STOCK_KEEP = 0;
        /** {@link #setStockAmount} field: the restart threshold. */
        int STOCK_RESTART = 1;
        /** {@link #setStockAmount} field: the batch size (0 for no limit). */
        int STOCK_BATCH = 2;

        /**
         * Switch the rules for {@code item} (every rule when null; a tag matches each item in it) of the stock keepers
         * labelled {@code label} on or off. A switched-off rule requests no more crafts; a job it has out keeps
         * running. As a player's edit at the keeper's screen, and only for an owner allowed to change the keeper.
         */
        void switchStockRule(String label, @Nullable K item, boolean on);

        /**
         * Set one amount of the rules for {@code item} of the stock keepers labelled {@code label}: {@code field}
         * {@link #STOCK_KEEP}, {@link #STOCK_RESTART} or {@link #STOCK_BATCH}, clamped as the keeper clamps it (a
         * restart threshold at most keep). Only rules that exist change; logic never adds a rule. As
         * {@link #switchStockRule}.
         */
        void setStockAmount(String label, K item, int field, long amount);

        /**
         * Adds the items of the rules of the stock keepers labelled {@code label} (keepers in label order, rules in
         * slot order, only those the keeper runs: within {@code crafting.stockKeeperRules} and not switched off) to
         * {@code out}, while it holds fewer than {@code max}. Allocates nothing. None by default.
         */
        default void stockItems(String label, List<K> out, int max) {
        }
    }

    /** Task boards: what the set task node does. */
    public interface Tasks {
        /**
         * Tick the task {@code name} names (scope, board and task, as the host's text hook made it,
         * {@link LogicCompiler#registerText}) on a task board, or open it again with {@code done} false, as a player's
         * right-click would (M7C item 15). A task that does not exist is left alone.
         */
        void setTask(String name, boolean done);
    }

    /** Displays: what the write display node does. */
    public interface Displays {
        /**
         * Show {@code text} (display markup, the player's own words) on the displays labelled {@code label}, with
         * {@code {a}} and {@code {b}} replaced by {@code a} and {@code b} ({@link #fillValues}). The controller limits
         * how often one display is written.
         */
        void writeDisplay(String label, String text, long a, long b);

        /**
         * {@code text} with every {@code {a}} and {@code {b}} replaced by the numbers; other braces stay as they are.
         */
        static String fillValues(String text, long a, long b) {
            if (text.indexOf('{') < 0) {
                return text;
            }
            return text.replace("{a}", Long.toString(a)).replace("{b}", Long.toString(b));
        }
    }
}
