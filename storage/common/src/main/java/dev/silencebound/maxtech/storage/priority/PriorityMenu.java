package dev.silencebound.maxtech.storage.priority;

import net.minecraft.world.entity.player.Player;

/**
 * A menu whose screen has the priority tab. It syncs the priority with {@link PriorityControl#sync} (a storage device's
 * with {@link PriorityControl#syncStorage}) and takes the page's {@link PriorityPayloads.Set} through
 * {@link #applyPriorities}.
 */
public interface PriorityMenu {
    /** The priority as last synced; on the server the block's own. A storage device's insert priority. */
    int priority();

    /**
     * Sets the block's priority after checking that {@code player} may configure it; false, changing nothing, when the
     * block is gone or the player may not. A storage device sets both priorities and keeps the link. Server side.
     */
    boolean applyPriority(Player player, int priority);

    /** Whether the page shows an insert and an extract priority with a link toggle (storage devices). */
    default boolean splitsPriority() {
        return false;
    }

    /** The extract priority as last synced; {@link #priority()} for a block with one priority. */
    default int extractPriority() {
        return priority();
    }

    /** Whether the two priorities are linked, as last synced; true for a block with one priority. */
    default boolean prioritiesLinked() {
        return true;
    }

    /**
     * Sets the block's insert and extract priority and the link as {@link #applyPriority} checks; a block with one
     * priority takes {@code insert} only.
     */
    default boolean applyPriorities(Player player, int insert, int extract, boolean linked) {
        return applyPriority(player, insert);
    }

    /** The lowest priority the block takes; the page limits its field to it. */
    default int minPriority() {
        return PriorityControl.MIN;
    }

    /** The highest priority the block takes. */
    default int maxPriority() {
        return PriorityControl.MAX;
    }
}
