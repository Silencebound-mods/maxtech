package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;

/**
 * Palette entries of a cell whose keys no longer load: an item or fluid of a removed mod, or with a data component that
 * is gone. Each is kept as its saved key tag and count and written back unchanged, so reinstalling the mod restores it.
 * Kept entries are in no view and cannot be extracted, but they still take the bytes and the kind they took when they
 * were stored, so the cell cannot be overfilled while they wait. A cell saves each entry's bytes with it (since
 * StoredKey part b1), so a kept entry reserves exactly those; one saved without them is estimated ({@link #bytes}).
 *
 * <p>
 * Immutable; built when the cell loads. Server thread only.
 */
final class KeptKeys {
    private final List<Tag> keys;
    private final long[] counts;
    private final long[] savedBytes;

    /**
     * {@code keys} (saved key tags, one per distinct key) and per key its count and its saved bytes (-1 when the save
     * has none); all of the same length.
     */
    KeptKeys(List<Tag> keys, long[] counts, long[] savedBytes) {
        if (keys.size() != counts.length || keys.size() != savedBytes.length) {
            throw new IllegalArgumentException(keys.size() + " kept keys but " + counts.length + " counts and "
                    + savedBytes.length + " byte costs");
        }
        this.keys = List.copyOf(keys);
        this.counts = counts;
        this.savedBytes = savedBytes;
    }

    /** Distinct kept keys. */
    int size() {
        return keys.size();
    }

    /** The saved tag of kept key {@code index}; not to be changed. */
    Tag key(int index) {
        return keys.get(index);
    }

    /** The count of kept key {@code index}. */
    long count(int index) {
        return counts[index];
    }

    /** The bytes kept key {@code index} took when it was saved; -1 when its save did not say. */
    long savedBytes(int index) {
        return savedBytes[index];
    }

    /**
     * Bytes the kept entries take in a cell of {@code type}: each its saved bytes when its save has them. Without, with
     * {@code kindBytes} per kind ({@code componentKindBytes} for keys saved with components); the kind and components
     * are read from the saved tag ({@code StoredKey.CODEC}'s {@code kind} and {@code components} fields, or
     * {@code StackKey.CODEC}'s in a key saved before cells used stored keys), and a key of a kind other than items and
     * fluids (an unknown resource) takes one byte per unit, the most any kind can need. {@link Long#MAX_VALUE} when
     * {@code type} stores another of the two kinds, so no capacity is enough. Saturates.
     */
    long bytes(CellType type, long kindBytes, long componentKindBytes) {
        long total = 0;
        for (int i = 0; i < keys.size(); i++) {
            @Nullable
            ResourceType<?> kind = kind(keys.get(i));
            if (kind != null && kind != type.kind()) {
                return Long.MAX_VALUE;
            }
            long bytes = savedBytes[i] >= 0
                    ? savedBytes[i]
                    : CellBytes.bytes(counts[i], hasComponents(keys.get(i)) ? componentKindBytes : kindBytes,
                            kind == null ? 1 : type.unitsPerByte(kind));
            long sum = total + bytes;
            total = sum < total ? Long.MAX_VALUE : sum;
        }
        return total;
    }

    /**
     * The kind a saved key tag names: an item for a tag without a readable kind (the codec's default type),
     * {@code null} for a kind that is neither items nor fluids.
     */
    static @Nullable ResourceType<?> kind(Tag key) {
        String kind = key instanceof CompoundTag tag ? Nbt.getStringOr(tag, "kind", "") : "";
        return switch (kind) {
            case "", "item", "maxtech_lib:item" -> ResourceTypes.ITEM;
            case "fluid", "maxtech_lib:fluid" -> ResourceTypes.FLUID;
            default -> null;
        };
    }

    /** Whether a saved key tag carries a non-empty {@code components} map. */
    static boolean hasComponents(Tag key) {
        return key instanceof CompoundTag tag && !Nbt.getCompoundOrEmpty(tag, "components").isEmpty();
    }
}
