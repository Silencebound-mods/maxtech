package dev.silencebound.maxtech.storage.cell;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipStack;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/**
 * A storage cell item's content summary ({@code maxtech_storage:cell_contents}) for its tooltip's preview: the
 * {@link TooltipBuilder#PREVIEW_MAX} biggest kinds by amount and how many kinds the cell held, as of the last time its
 * stats were written ({@link CellData}). A cache like the stats, never the contents (those live in
 * {@link CellStorage}); the keys are saved without their components, so a cell of written books or filled shulker boxes
 * does not grow its item. A summary that no longer reads (an item of a removed mod) reads as none.
 */
public final class CellContents {
    /** A cell without readable contents; never set on an item. */
    public static final CellContents EMPTY = new CellContents(List.of(), 0);

    private static final Codec<Entry> ENTRY_CODEC = RecordCodecBuilder
            .create(i -> i.group(StorageKeys.STACK_FORMAT.fieldOf("key").forGetter(Entry::key),
                    Codec.LONG.fieldOf("amount").forGetter(Entry::amount)).apply(i, Entry::new));
    /** The summary as saved; a bad entry turns the whole summary into {@link #EMPTY} instead of failing the stack. */
    public static final Codec<CellContents> CODEC = RecordCodecBuilder.<CellContents>create(i -> i
            .group(ENTRY_CODEC.sizeLimitedListOf(TooltipBuilder.PREVIEW_MAX).fieldOf("top")
                    .forGetter(CellContents::top), Codec.INT.fieldOf("kinds").forGetter(CellContents::kinds))
            .apply(i, CellContents::new)).orElse(EMPTY);
    public static final StreamCodec<RegistryFriendlyByteBuf, CellContents> STREAM_CODEC = StreamCodec.composite(
            StreamCodec.composite(StorageKeys.STACK_STREAM_FORMAT, Entry::key, ByteBufCodecs.VAR_LONG, Entry::amount,
                    Entry::new).apply(ByteBufCodecs.list(TooltipBuilder.PREVIEW_MAX)),
            CellContents::top, ByteBufCodecs.VAR_INT, CellContents::kinds, CellContents::new);

    private final List<Entry> top;
    private final int kinds;
    /** The preview's cells, built on first use; component values are shared and never change. */
    private volatile @Nullable List<TooltipStack> preview;

    public CellContents(List<Entry> top, int kinds) {
        this.top = List.copyOf(top);
        this.kinds = Math.max(kinds, this.top.size());
    }

    /**
     * The biggest {@link TooltipBuilder#PREVIEW_MAX} items and fluids of {@code counts} (by key id in {@code keys}),
     * biggest first, and how many kinds there are, other kinds (chemicals) included. One pass with no collections but
     * the result; for writing a cell's stats.
     */
    static CellContents of(Int2LongMap counts, CellKeys keys) {
        int max = TooltipBuilder.PREVIEW_MAX;
        int[] ids = new int[max];
        long[] amounts = new long[max];
        int size = 0;
        int kinds = 0;
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(counts);
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            long amount = entry.getLongValue();
            StoredKey<?> held = keys.storedKey(entry.getIntKey());
            if (amount <= 0 || held == null) {
                continue;
            }
            kinds++;
            // Only items and fluids are previewed (and saved in the stack key format); other kinds only count.
            if (!StorageKeys.movable(held) || (size == max && amount <= amounts[max - 1])) {
                continue;
            }
            int at = size == max ? max - 1 : size++;
            while (at > 0 && amounts[at - 1] < amount) {
                ids[at] = ids[at - 1];
                amounts[at] = amounts[at - 1];
                at--;
            }
            ids[at] = entry.getIntKey();
            amounts[at] = amount;
        }
        if (kinds == 0) {
            return EMPTY;
        }
        List<Entry> top = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            StoredKey<?> key = keys.storedKey(ids[i]);
            if (key != null) {
                top.add(new Entry(base(key), amounts[i]));
            }
        }
        return new CellContents(top, kinds);
    }

    private static StoredKey<?> base(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> StorageKeys.of(ItemKey.of(item.item()));
            case FluidKey fluid -> StorageKeys.of(FluidKey.of(fluid.fluid()));
            default -> key;
        };
    }

    /** The biggest kinds, biggest first. */
    public List<Entry> top() {
        return top;
    }

    /** Kinds the cell held, at least {@link #top()}'s size. */
    public int kinds() {
        return kinds;
    }

    /** Whether there is nothing to show. */
    public boolean isEmpty() {
        return kinds == 0;
    }

    /** The preview's cells, built once per summary. */
    public List<TooltipStack> preview() {
        List<TooltipStack> cells = preview;
        if (cells == null) {
            List<TooltipStack> built = new ArrayList<>(top.size());
            for (Entry entry : top) {
                switch (entry.key().key()) {
                    case ItemKey item -> built.add(TooltipStack.item(item.toStack(1), entry.amount()));
                    case FluidKey fluid -> built.add(TooltipStack.fluid(fluid.fluid(),
                            StackKeys.toResource(fluid).getHoverName(), entry.amount()));
                    default -> {
                    }
                }
            }
            cells = List.copyOf(built);
            preview = cells;
        }
        return cells;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CellContents contents && kinds == contents.kinds && top.equals(contents.top);
    }

    @Override
    public int hashCode() {
        return 31 * top.hashCode() + kinds;
    }

    @Override
    public String toString() {
        return "CellContents" + top + "/" + kinds;
    }

    /**
     * One kind of the summary.
     *
     * @param key
     *            the item or fluid, without components
     * @param amount
     *            how much the cell held
     */
    public record Entry(StoredKey<?> key, long amount) {
    }
}
