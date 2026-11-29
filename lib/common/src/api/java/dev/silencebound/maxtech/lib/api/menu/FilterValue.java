package dev.silencebound.maxtech.lib.api.menu;

import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * Handle of a host's item {@link SlotFilter} in a menu, declared with {@link MenuDefinition.Builder#filter}; a
 * {@link Layout#filter} node edits it and {@link MenuValueView#filter} reads it. The whole filter is synced from server
 * to client when it changes (compared with {@code equals}, so a host that keeps the filter it was given costs one
 * reference check a tick). Every edit is a request the server checks against the declared shape before it calls the
 * definition's setter. Immutable; any thread.
 */
@ApiStatus.Experimental
public final class FilterValue extends MenuValue {
    /**
     * The most filters one definition may declare; each takes {@link #BUTTON_STRIDE} button ids above Lib's filter
     * buttons.
     */
    public static final int MAX_FILTERS = 64;
    /**
     * The button ids one filter takes: set ({@code slot}) and clear ({@code 64 + slot}) a ghost slot, clear a tag slot
     * ({@code 128 + slot}), mode and components ({@code 192} to {@code 195}), and set tag slot {@code t} to tag
     * {@code i} of the carried item ({@code 256 + t * }{@link #MAX_TAG_CHOICES}{@code  + i}).
     */
    @ApiStatus.Internal
    public static final int BUTTON_STRIDE = 1 << 14;
    /** The most tags of one item a tag slot can pick from (in id order); later ones cannot be picked. */
    public static final int MAX_TAG_CHOICES = 256;
    /**
     * The most bytes an item's encoded components may take in a ghost slot of a filter that matches components; a
     * larger item is refused, so a client cannot make saves and syncs grow.
     */
    public static final int MAX_COMPONENT_BYTES = 2048;

    private final int index;
    private final int slots;
    private final int tags;

    FilterValue(int value, int index, int slots, int tags) {
        super(value);
        this.index = index;
        this.slots = slots;
        this.tags = tags;
    }

    /** The number of ghost slots. */
    public int slots() {
        return slots;
    }

    /** The number of tag slots. */
    public int tags() {
        return tags;
    }

    /**
     * The tags a tag slot can pick for {@code stack}, ordered by id: its item's tags, at most {@link #MAX_TAG_CHOICES};
     * empty for an empty stack. A click on a tag slot names a position in this list, which the server reads again from
     * its own copy of the carried stack, so it only ever sets a tag the item is in. Allocates; for clicks and screens.
     * Main thread of either side (tags must be bound).
     */
    public static List<ResourceLocation> tagChoices(ItemStack stack) {
        if (stack.isEmpty()) {
            return List.of();
        }
        List<ResourceLocation> out = new ArrayList<>();
        stack.getItem().builtInRegistryHolder().tags().forEach(tag -> out.add(tag.location()));
        out.sort(Comparator.comparing(ResourceLocation::toString));
        return out.size() > MAX_TAG_CHOICES ? List.copyOf(out.subList(0, MAX_TAG_CHOICES)) : List.copyOf(out);
    }

    /** The filter's position among its definition's filters, for the button id. */
    @ApiStatus.Internal
    public int filterIndex() {
        return index;
    }

    /** An empty filter of this shape: what a client shows before the first values arrive. */
    @ApiStatus.Internal
    public SlotFilter<ItemKey> emptyFilter() {
        return SlotFilter.items(slots, tags);
    }
}
