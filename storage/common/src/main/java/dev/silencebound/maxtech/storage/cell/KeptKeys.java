package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;

/**
 * Palette entries of a cell whose keys no longer load: an item or fluid of a removed mod, or with a data component that
 * is gone. Each is kept as its saved key tag and count and written back unchanged, so reinstalling the mod restores it.
 * Kept entries are in no view and cannot be extracted, but they still take the bytes and the kind they took when they
 * were stored, so the cell cannot be overfilled while they wait.
 *
 * <p>
 * Immutable; built when the cell loads. Server thread only.
 */
final class KeptKeys {
    private final List<Tag> keys;
    private final long[] counts;

    /** {@code keys} (saved key tags, one per distinct key) and per key its count; both of the same length. */
    KeptKeys(List<Tag> keys, long[] counts) {
        if (keys.size() != counts.length) {
            throw new IllegalArgumentException(keys.size() + " kept keys but " + counts.length + " counts");
        }
        this.keys = List.copyOf(keys);
        this.counts = counts;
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

    /**
     * Bytes the kept entries take in a cell of {@code type}, with {@code kindBytes} per kind
     * ({@code componentKindBytes} for keys saved with components). The kind and components are read from the saved tag
     * ({@code KindKey.CODEC}'s {@code kind} and {@code components} fields, or {@code StackKey.CODEC}'s in a key saved
     * before cells used kind keys). A key of a kind other than items and fluids (an unknown resource) takes one byte
     * per unit, the most any kind can need, so it still fits when its mod returns and the rest of the cell stays
     * usable. {@link Long#MAX_VALUE} when {@code type} stores another of the two kinds, so no capacity is enough.
     * Saturates.
     */
    long bytes(CellType type, long kindBytes, long componentKindBytes) {
        long total = 0;
        for (int i = 0; i < keys.size(); i++) {
            StackKey.@Nullable Kind kind = kind(keys.get(i));
            if (kind != null && kind != type.kind()) {
                return Long.MAX_VALUE;
            }
            long bytes = CellBytes.bytes(counts[i], hasComponents(keys.get(i)) ? componentKindBytes : kindBytes,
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
    static StackKey.@Nullable Kind kind(Tag key) {
        String kind = key instanceof CompoundTag tag ? Nbt.getStringOr(tag, "kind", "") : "";
        return switch (kind) {
            case "", "item", "maxtech_lib:item" -> StackKey.Kind.ITEM;
            case "fluid", "maxtech_lib:fluid" -> StackKey.Kind.FLUID;
            default -> null;
        };
    }

    /** Whether a saved key tag carries a non-empty {@code components} map. */
    static boolean hasComponents(Tag key) {
        return key instanceof CompoundTag tag && !Nbt.getCompoundOrEmpty(tag, "components").isEmpty();
    }
}
