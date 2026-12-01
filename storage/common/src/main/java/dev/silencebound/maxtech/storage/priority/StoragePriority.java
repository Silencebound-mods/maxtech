package dev.silencebound.maxtech.storage.priority;

import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * A storage device's insert and extract priority and whether they are linked (owner decision 2026-12-01): inserts go to
 * the highest insert priority first, extracts take from the highest extract priority first. Linked, the two are always
 * equal. A device saved with one {@code priority} loads with both at that value, linked; the extract priority is saved
 * under {@link #EXTRACT} only while the two are split, so a split shows by that key alone. Server side, not
 * thread-safe.
 */
public final class StoragePriority {
    /** The save key and item data name of the extract priority, present only while it is split from the insert one. */
    public static final String EXTRACT = "extract_priority";

    private int insert;
    private int extract;
    private boolean linked = true;

    /** Where inserts try first: higher first. */
    public int insert() {
        return insert;
    }

    /** Where extracts take from first: higher first. Equal to {@link #insert()} while linked. */
    public int extract() {
        return extract;
    }

    /** Whether the extract priority follows the insert one. */
    public boolean linked() {
        return linked;
    }

    /** Whether this is the default (0, linked), which saves and drops as nothing. */
    public boolean isDefault() {
        return insert == 0 && linked;
    }

    /**
     * Sets both priorities and the link; linked, {@code extract} is ignored and the extract priority becomes
     * {@code insert}. Returns whether anything changed.
     */
    public boolean set(int insert, int extract, boolean linked) {
        int next = linked ? insert : extract;
        if (insert == this.insert && next == this.extract && linked == this.linked) {
            return false;
        }
        this.insert = insert;
        this.extract = next;
        this.linked = linked;
        return true;
    }

    /** Sets both priorities to {@code value}, keeping the link (the single priority of logic and older paths). */
    public boolean setBoth(int value) {
        return set(value, value, linked);
    }

    /** Takes {@code other}'s values. */
    public boolean set(StoragePriority other) {
        return set(other.insert, other.extract, other.linked);
    }

    /** Writes the insert priority under {@code key} unless 0, and the extract priority while split. */
    public void save(ValueOutput output, String key) {
        if (insert != 0) {
            output.putInt(key, insert);
        }
        if (!linked) {
            output.putInt(EXTRACT, extract);
        }
    }

    /** Reads what {@link #save} wrote; an older save with {@code key} alone loads linked. */
    public void load(ValueInput input, String key) {
        int saved = Nbt.getIntOr(input, key, 0);
        Optional<Integer> split = input.getInt(EXTRACT);
        set(saved, split.orElse(saved), split.isEmpty());
    }

    /** {@link #load} from a raw tag (an item's block entity data, for its tooltip). */
    public static StoragePriority of(CompoundTag tag, String key) {
        StoragePriority priority = new StoragePriority();
        int saved = Nbt.getIntOr(tag, key, 0);
        boolean split = tag.contains(EXTRACT);
        priority.set(saved, split ? Nbt.getIntOr(tag, EXTRACT, saved) : saved, !split);
        return priority;
    }

    /** The value a line shows: "5" while linked, "insert 5, extract 3" while split. */
    public Component value() {
        return value(insert, extract, linked);
    }

    /** {@link #value()} for given values. */
    public static Component value(int insert, int extract, boolean linked) {
        return linked
                ? Component.literal(Integer.toString(insert))
                : Component.translatable(PriorityControl.PAIR_KEY, Integer.toString(insert), Integer.toString(extract));
    }

    /** "Priority: 5" or "Priority: insert 5, extract 3". */
    public Component line() {
        return Component.translatable(PriorityControl.VALUE_KEY, value());
    }

    @Override
    public String toString() {
        return linked ? Integer.toString(insert) : insert + "/" + extract;
    }
}
