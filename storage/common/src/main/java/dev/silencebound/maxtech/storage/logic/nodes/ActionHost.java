package dev.silencebound.maxtech.storage.logic.nodes;

import org.jspecify.annotations.Nullable;

/**
 * What Storage's logic actions ({@link StorageActions}) do in the world: the Logic Controller's service, and a fake's
 * in tests. An action finds it as a service of the context it is performed with. Each call is one action of a run that
 * ended without error, made on the server thread in the order the run asked; the host checks the rule owner's access to
 * every device, records the action (only records it while the rule simulates) and adds why lines for what it could not
 * do. Moving items goes through the devices' own handlers in transfer transactions and counts only what moved.
 *
 * @param <K>
 *            what items are ({@code LogicKey} in game)
 */
public interface ActionHost<K> {
    /** {@link #notify} channel: the network's log. */
    int CHANNEL_LOG = 1;
    /** {@link #notify} channel: a toast for the network team's players. */
    int CHANNEL_TOAST = 2;
    /** {@link #notify} channel: a chat line for the network team's players. */
    int CHANNEL_CHAT = 4;
    /** {@link #notify} channel: the displays bound to the controller. */
    int CHANNEL_DISPLAYS = 8;

    /** {@link #setFilter} port mode: leave the mode as it is. */
    int PORT_KEEP = 0;
    /** {@link #setFilter} port mode: import. */
    int PORT_IMPORT = 1;
    /** {@link #setFilter} port mode: export. */
    int PORT_EXPORT = 2;

    /** {@link #setStockAmount} field: the keep amount. */
    int STOCK_KEEP = 0;
    /** {@link #setStockAmount} field: the restart threshold. */
    int STOCK_RESTART = 1;
    /** {@link #setStockAmount} field: the batch size (0 for no limit). */
    int STOCK_BATCH = 2;

    /** Switch the devices labelled {@code label} on or off. */
    void switchDevice(String label, boolean on);

    /** Set the priority of the devices labelled {@code label}. */
    void setPriority(String label, long priority);

    /**
     * Set the power priority (1 essential to 5 optional, M7L2 load shedding) of the devices labelled {@code label} that
     * load shedding can pause. Does nothing by default.
     */
    default void setPowerPriority(String label, long priority) {
    }

    /**
     * Move up to {@code amount} of {@code item} from the devices labelled {@code from} to those labelled {@code to}; an
     * empty label is the network's storage. The controller caps the amount per run.
     */
    void moveItems(K item, String from, String to, long amount);

    /** Post {@code text} (the player's own words) to the channels set in {@code channels} (the CHANNEL bits). */
    void notify(String text, int channels);

    /**
     * Raise an alert with {@code text}: with {@code sound} a sound and with {@code toast} a toast for the players of
     * the network owner's team within {@code radius} blocks of the controller, and with {@code chat} a chat line for
     * every online player of that team. Does nothing by default.
     */
    default void alert(String text, boolean sound, boolean toast, boolean chat, int radius) {
    }

    /** The name a notice shows for {@code item} in place of {@code {item}} (a failed job's missing item, M7L2). */
    default String itemName(K item) {
        return item.toString();
    }

    /**
     * Change the ports labelled {@code label}: when {@code slot} is 1 to 9, filter slot {@code slot} names {@code item}
     * (null clears it); when {@code portMode} is {@link #PORT_IMPORT} or {@link #PORT_EXPORT}, the port switches to
     * that mode. As a player's edit, and only for an owner allowed to change the port.
     */
    void setFilter(String label, @Nullable K item, int slot, int portMode);

    /**
     * Whether a crafting job for {@code item} is running or waiting on the network {@code label} names ({@code @name}
     * another network, empty the controller's own), so a request now would be a second one.
     */
    boolean craftRunning(K item, String label);

    /** Request a crafting job for {@code amount} of {@code item} on the network {@code label} names. */
    void requestCraft(K item, long amount, String label);

    /**
     * Cancel the waiting and running crafting jobs for {@code item} on the network, or only those the running graph
     * requested when {@code ownOnly}. Cancelling goes through the job queue's own cancel, which gives back what the
     * jobs hold; jobs the controller's owner may not cancel are left alone.
     */
    void cancelCraft(K item, boolean ownOnly);

    /**
     * Send up to {@code amount} of {@code item} from the network's storage to the machine pool labelled {@code label}
     * (its ports and interfaces) by {@code strategy} ({@link Pools}). Only idle members take part: those whose
     * machine's sensor value {@code idleValue} meets {@code idle} ({@link Pools#packIdle}), every member when
     * {@code idleValue} is empty. Members the owner may not change are skipped; each move runs through the member
     * itself, so only what moved counts. {@code cursor} is where round robin and spread evenly start (saved in the
     * node); returns where the next send starts.
     */
    long sendToPool(K item, String label, long amount, int strategy, String idleValue, long idle, long cursor);

    /**
     * Switch the rules for {@code item} (every rule when null; a tag matches each item in it) of the stock keepers
     * labelled {@code label} on or off, as a player's edit at the keeper's screen, and only for an owner allowed to
     * change the keeper.
     */
    void switchStockRule(String label, @Nullable K item, boolean on);

    /**
     * Set one amount of the rules for {@code item} of the stock keepers labelled {@code label}: {@code field}
     * {@link #STOCK_KEEP}, {@link #STOCK_RESTART} or {@link #STOCK_BATCH}, clamped as the keeper clamps it. Only rules
     * that exist change; logic never adds a rule. As {@link #switchStockRule}.
     */
    void setStockAmount(String label, K item, int field, long amount);

    /**
     * Tick the task {@code name} names (scope, board and task, as {@code TaskNames#logicName} made it) on a task board,
     * or open it again with {@code done} false, as a player's right-click would (M7C item 15).
     */
    void setTask(String name, boolean done);

    /**
     * Show {@code text} (display markup, the player's own words) on the displays labelled {@code label}, with
     * {@code {a}} and {@code {b}} replaced by {@code a} and {@code b} ({@link #fillValues}). The controller limits how
     * often one display is written.
     */
    void writeDisplay(String label, String text, long a, long b);

    /** {@link #setHologram} kind: show the panel (value 1) or hide it (0). */
    int HOLO_SHOW = 0;
    /** {@link #setHologram} kind: show page {@code value} (0-based). */
    int HOLO_PAGE = 1;
    /** {@link #setHologram} kind: tone {@code value} ({@code ProjectorRules.TONE_*}). */
    int HOLO_TONE = 2;
    /** {@link #setHologram} kind: show {@code text} with {@code {value}} replaced by {@code value}. */
    int HOLO_TEXT = 3;
    /** {@link #setHologram} kind: highlight {@code item}, or the screen's own item with null. */
    int HOLO_ITEM = 4;
    /** {@link #setHologram} kind: chart the first {@code count} of {@code bars}. */
    int HOLO_CHART = 5;

    /**
     * Change what the hologram projectors labelled {@code label} show, by kind {@code what} ({@code HOLO_*}), on the
     * controller's own network only and only for an owner allowed to change each projector. Content only, never size or
     * place; each projector group takes at most {@code holograms.logicUpdatesPerSecond} changes a second, the newest
     * winning. {@code bars} is the caller's and read during the call only. Does nothing by default.
     */
    default void setHologram(String label, int what, long value, @Nullable K item, String text, long[] bars,
            int count) {
    }

    /** {@code text} with every {@code {a}} and {@code {b}} replaced by the numbers; other braces stay as they are. */
    static String fillValues(String text, long a, long b) {
        if (text.indexOf('{') < 0) {
            return text;
        }
        return text.replace("{a}", Long.toString(a)).replace("{b}", Long.toString(b));
    }
}
