package dev.silencebound.maxtech.lib.api.menu;

import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Handle of the {@link MenuSlotNote}s of one slot group, declared with {@link MenuDefinition.Builder#slotNotes}: one
 * enum value per slot of the group, read on the server every tick and synced with the menu's other values. Immutable;
 * any thread (reads through a {@link MenuValueView} on that view's thread).
 *
 * @param <E>
 *            the enum of reasons
 */
@ApiStatus.Experimental
public final class SlotNotes<E extends Enum<E> & MenuSlotNote> {
    private final MenuSlots group;
    private final List<EnumValue<E>> values;

    SlotNotes(MenuSlots group, List<EnumValue<E>> values) {
        this.group = group;
        this.values = List.copyOf(values);
    }

    /** The slot group the notes belong to. */
    public MenuSlots group() {
        return group;
    }

    /**
     * The note of inventory slot {@code slot} (from {@link MenuSlots#from()} to {@link MenuSlots#to()}, exclusive) as
     * {@code view} has it: the server's last read, or what a client menu last received (the enum's first constant
     * before the first payload). Never null.
     *
     * @throws IndexOutOfBoundsException
     *             for a slot outside the group
     */
    public E get(MenuValueView view, int slot) {
        if (slot < group.from() || slot >= group.to()) {
            throw new IndexOutOfBoundsException("Slot " + slot + " outside " + group.from() + " to " + group.to());
        }
        return view.get(values.get(slot - group.from()));
    }

    /**
     * What the host says about one slot; runs on the server thread every menu tick, so it should be a few field reads
     * (a cached gate, not a search).
     *
     * @param <H>
     *            the menu's host
     * @param <E>
     *            the enum of reasons
     */
    @FunctionalInterface
    public interface Getter<H, E> {
        /**
         * The note of inventory slot {@code slot} of {@code host}; never null (return the plain constant for a slot
         * that is not dimmed).
         */
        E note(H host, int slot);
    }
}
