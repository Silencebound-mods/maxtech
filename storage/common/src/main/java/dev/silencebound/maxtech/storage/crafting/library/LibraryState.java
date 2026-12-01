package dev.silencebound.maxtech.storage.crafting.library;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Arrays;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/**
 * What a Recipe Library's core holds for its multiblock: per shelf the recipe memory it held when last read (its
 * {@link #pack packed} tier counts), so shelves in unloaded chunks keep counting, and the total per tier. Lib saves it
 * with the core. The totals are worked out again only after an event marked it {@link #markDirty() dirty} (a shelf
 * joined or left, a memory went in or out), never per tick; the capacity multiplies them by the config's recipes per
 * tier when read, so a config change applies at once. Server thread.
 */
public final class LibraryState {
    private static final int BITS = 8;
    private static final int MASK = (1 << BITS) - 1;
    private static final String SHELVES = "shelves";
    private static final String MEMORY = "memory";

    /** The shelves' positions and packed tier counts, in two lists of the same length. */
    public static final Codec<LibraryState> CODEC = RecordCodecBuilder.<LibraryState>create(instance -> instance
            .group(Codec.LONG_STREAM.fieldOf(SHELVES).forGetter(state -> state.shelves.keySet().longStream()),
                    Codec.INT_STREAM.fieldOf(MEMORY).forGetter(LibraryState::packedStream))
            .apply(instance, LibraryState::new)).validate(LibraryState::validate);

    final Long2IntOpenHashMap shelves = new Long2IntOpenHashMap();
    private final int[] tiers = new int[RecipeMemoryItem.TIERS];
    private boolean dirty = true;
    private boolean mismatched;

    public LibraryState() {
    }

    private LibraryState(LongStream positions, IntStream packed) {
        long[] keys = positions.toArray();
        int[] values = packed.toArray();
        mismatched = keys.length != values.length;
        for (int i = 0; i < Math.min(keys.length, values.length); i++) {
            shelves.put(keys[i], values[i]);
        }
        total();
    }

    private static DataResult<LibraryState> validate(LibraryState state) {
        return state.mismatched
                ? DataResult.error(() -> "Library shelves and memory differ in length")
                : DataResult.success(state);
    }

    // Encodes in the map's iteration order, which matches keySet().longStream() for an unchanged map.
    private IntStream packedStream() {
        int[] values = new int[shelves.size()];
        int i = 0;
        for (long pos : shelves.keySet().toLongArray()) {
            values[i++] = shelves.get(pos);
        }
        return Arrays.stream(values);
    }

    /** {@code counts} (by tier, index 0 for tier 1) packed into one int: 8 bits per tier. */
    public static int pack(int[] counts) {
        int packed = 0;
        for (int tier = 0; tier < RecipeMemoryItem.TIERS; tier++) {
            packed |= Math.min(counts[tier], MASK) << (tier * BITS);
        }
        return packed;
    }

    /** The count of tier {@code tier} (1 to {@link RecipeMemoryItem#TIERS}) in {@code packed}. */
    public static int unpack(int packed, int tier) {
        return (packed >>> ((tier - 1) * BITS)) & MASK;
    }

    /** Something changed: the totals are worked out again at the next read. */
    public void markDirty() {
        dirty = true;
    }

    boolean dirty() {
        return dirty;
    }

    /** Takes the shelves' new packed counts and works out the totals again. */
    void refreshed(Long2IntOpenHashMap read) {
        shelves.clear();
        shelves.putAll(read);
        total();
        dirty = false;
    }

    private void total() {
        Arrays.fill(tiers, 0);
        ObjectIterator<Long2IntMap.Entry> entries = shelves.long2IntEntrySet().fastIterator();
        while (entries.hasNext()) {
            int packed = entries.next().getIntValue();
            for (int tier = 1; tier <= RecipeMemoryItem.TIERS; tier++) {
                tiers[tier - 1] += unpack(packed, tier);
            }
        }
    }

    /** Memories of {@code tier} on the shelves as of the last refresh. */
    public int count(int tier) {
        return tiers[tier - 1];
    }

    /** Every memory on the shelves as of the last refresh. */
    public int memories() {
        int all = 0;
        for (int count : tiers) {
            all += count;
        }
        return all;
    }

    /** Shelves counted as of the last refresh. */
    public int shelfCount() {
        return shelves.size();
    }

    /** Recipes the memory adds up to with the config's recipes per tier, at most {@link Integer#MAX_VALUE}. */
    public int capacity() {
        long sum = 0;
        for (int tier = 1; tier <= RecipeMemoryItem.TIERS; tier++) {
            sum += (long) tiers[tier - 1] * RecipeMemoryItem.recipes(tier);
        }
        return (int) Math.min(sum, Integer.MAX_VALUE);
    }
}
