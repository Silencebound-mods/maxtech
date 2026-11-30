package dev.silencebound.maxtech.lib.api.upgrade;

import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A block entity's upgrade slots: a run of slots in its {@link ItemSlots} read through a {@link Spec}, with each
 * accepted kind's total kept. A total is summed again on the first read after {@link #invalidate()} (call it from the
 * slots' change listener and after a load) or after the spec's config generation changed, and read from the cache
 * otherwise, so reading a total per tick or per roll allocates nothing and sums nothing.
 * <p>
 * A slot counts when it holds an {@link UpgradeCard} the spec {@link Spec#accepts accepts}, as one card whatever the
 * stack's count (one card per slot). Empty slots, other items, unknown items and cards of a kind or tier the spec does
 * not take count nothing. Server thread, like the slots; not thread-safe.
 */
@ApiStatus.Experimental
public final class UpgradeSlots {
    private final Spec spec;
    private final CardSource source;
    private final int first;
    private final long[] totals;
    private final int[] cards;
    private boolean known;
    private int generation;

    private UpgradeSlots(Spec spec, CardSource source, int first) {
        this.spec = spec;
        this.source = source;
        this.first = first;
        this.totals = new long[spec.kinds.length];
        this.cards = new int[spec.kinds.length];
    }

    /** A spec builder for {@code count} upgrade slots; throws {@link IllegalArgumentException} below 1. */
    public static Spec.Builder spec(int count) {
        return new Spec.Builder(count);
    }

    /** The spec the slots are read with. */
    public Spec spec() {
        return spec;
    }

    /** The first upgrade slot's index in the block entity's {@link ItemSlots}. */
    public int first() {
        return first;
    }

    /**
     * The total of {@code kind}'s cards in the slots ({@link UpgradeKind#total(long, int)}): the kind's neutral value
     * without a card, at most its cap. Throws {@link IllegalArgumentException} for a kind the spec does not accept.
     */
    public long total(UpgradeKind kind) {
        int index = spec.indexOf(kind);
        refresh();
        return totals[index];
    }

    /** How many cards of {@code kind} the slots hold; 0 for none. Throws as {@link #total} does. */
    public int cards(UpgradeKind kind) {
        int index = spec.indexOf(kind);
        refresh();
        return cards[index];
    }

    /** Sums the slots again on the next read; call it when a slot changed and after the slots loaded. */
    public void invalidate() {
        known = false;
    }

    /**
     * Adds a line per accepted kind with at least one card, in the spec's order: {@link UpgradeKind#describe} of its
     * total. Nothing for empty slots.
     */
    public void appendTotals(TooltipBuilder tooltip) {
        refresh();
        for (int i = 0; i < totals.length; i++) {
            if (cards[i] > 0) {
                tooltip.line(spec.kinds[i].describe(totals[i]));
            }
        }
    }

    private void refresh() {
        int now = spec.generation.getAsInt();
        if (known && generation == now) {
            return;
        }
        known = true;
        generation = now;
        UpgradeKind[] kinds = spec.kinds;
        for (int i = 0; i < kinds.length; i++) {
            totals[i] = 0;
            cards[i] = 0;
        }
        for (int slot = 0; slot < spec.count; slot++) {
            UpgradeCard card = source.cardAt(slot);
            int index = card == null ? -1 : spec.acceptedIndex(card);
            if (card == null || index < 0) {
                continue;
            }
            totals[index] = UpgradeKind.saturatedAdd(totals[index], kinds[index].contribution(card.upgradeValue(), 1));
            cards[index]++;
        }
        for (int i = 0; i < kinds.length; i++) {
            totals[i] = kinds[i].total(totals[i], cards[i]);
        }
    }

    /** Reads the card in each upgrade slot; package-private so tests need no items. */
    interface CardSource {
        /** The card in upgrade slot {@code slot} (0 to the spec's count - 1), or null for none or another item. */
        @Nullable
        UpgradeCard cardAt(int slot);
    }

    /**
     * Which cards a group of upgrade slots takes: how many slots, which kinds up to which tier, an optional item
     * filter, and the config generation its totals follow. Immutable; any thread. Use {@link #accepts} as the slots'
     * input filter in {@link ItemSlots.Builder#input(int, int, Predicate)}, and {@link #over} for each block entity.
     */
    @ApiStatus.Experimental
    public static final class Spec {
        private final int count;
        private final UpgradeKind[] kinds;
        private final int[] maxTiers;
        private final Predicate<ItemStack> filter;
        private final IntSupplier generation;

        private Spec(Builder builder) {
            this.count = builder.count;
            this.kinds = builder.kinds.toArray(new UpgradeKind[0]);
            this.maxTiers = new int[kinds.length];
            for (int i = 0; i < kinds.length; i++) {
                maxTiers[i] = builder.maxTiers.get(i);
            }
            this.filter = builder.filter;
            this.generation = builder.generation;
        }

        /** The number of upgrade slots. */
        public int count() {
            return count;
        }

        /** The accepted kinds in the order they were added. */
        public List<UpgradeKind> kinds() {
            return List.of(kinds);
        }

        /** Whether {@code kind} is accepted. */
        public boolean acceptsKind(UpgradeKind kind) {
            for (UpgradeKind each : kinds) {
                if (each == kind) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Whether {@code stack} is a card of an accepted kind at a tier from 1 to the accepted highest that the item
         * filter passes; false for an empty stack.
         */
        public boolean accepts(ItemStack stack) {
            return !stack.isEmpty() && stack.getItem() instanceof UpgradeCard card && acceptedIndex(card) >= 0
                    && filter.test(stack);
        }

        /** The index of {@code card}'s kind when its kind and tier are accepted, else -1. */
        int acceptedIndex(UpgradeCard card) {
            UpgradeKind kind = card.upgradeKind();
            int tier = card.upgradeTier();
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] == kind) {
                    return tier >= 1 && tier <= maxTiers[i] ? i : -1;
                }
            }
            return -1;
        }

        /**
         * The upgrade slots of one block entity: slots {@code first} to {@code first + count() - 1} of {@code slots}.
         * Throws {@link IllegalArgumentException} when they do not fit.
         */
        public UpgradeSlots over(ItemSlots slots, int first) {
            if (first < 0 || first + count > slots.size()) {
                throw new IllegalArgumentException(
                        count + " upgrade slots from " + first + " do not fit " + slots.size() + " slots");
            }
            return new UpgradeSlots(this, slot -> {
                ItemStack stack = slots.stack(first + slot);
                return accepts(stack) ? (UpgradeCard) stack.getItem() : null;
            }, first);
        }

        /** Upgrade slots read from {@code source}, for tests without items. */
        UpgradeSlots over(CardSource source) {
            return new UpgradeSlots(this, source, 0);
        }

        int indexOf(UpgradeKind kind) {
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] == kind) {
                    return i;
                }
            }
            throw new IllegalArgumentException("Upgrade slots do not take " + kind);
        }

        /** Builds a {@link Spec}; at least one kind must be accepted. Not thread-safe. */
        @ApiStatus.Experimental
        public static final class Builder {
            private final int count;
            private final List<UpgradeKind> kinds = new ArrayList<>();
            private final List<Integer> maxTiers = new ArrayList<>();
            private Predicate<ItemStack> filter = stack -> true;
            private IntSupplier generation = () -> 0;

            private Builder(int count) {
                if (count < 1) {
                    throw new IllegalArgumentException("Upgrade slots need at least one slot, got " + count);
                }
                this.count = count;
            }

            /** Takes cards of {@code kind} at every tier. */
            public Builder accept(UpgradeKind kind) {
                return accept(kind, kind.maxTier());
            }

            /**
             * Takes cards of {@code kind} up to {@code maxTier}. Throws {@link IllegalArgumentException} for a kind
             * already accepted or a {@code maxTier} below 1.
             */
            public Builder accept(UpgradeKind kind, int maxTier) {
                if (kinds.contains(kind) || maxTier < 1) {
                    throw new IllegalArgumentException("Accept " + kind + " once, up to tier 1 or more");
                }
                kinds.add(kind);
                maxTiers.add(Math.min(maxTier, kind.maxTier()));
                return this;
            }

            /**
             * Takes only cards {@code filter} passes, besides kind and tier; it gets a stack it must not change or
             * keep, and should depend on the item and its components only.
             */
            public Builder filter(Predicate<ItemStack> filter) {
                this.filter = filter;
                return this;
            }

            /**
             * Sums the slots again whenever {@code generation} returns another number: the mod's config generation,
             * which changes on every load or reload of the file the kinds' values come from. It is read on every
             * {@link UpgradeSlots#total} call, so it must be cheap and must not allocate (an atomic read). Without it,
             * totals change on {@link UpgradeSlots#invalidate()} only.
             */
            public Builder reloadsWith(IntSupplier generation) {
                this.generation = generation;
                return this;
            }

            /** The spec. Throws {@link IllegalStateException} without an accepted kind. */
            public Spec build() {
                if (kinds.isEmpty()) {
                    throw new IllegalStateException("Upgrade slots accept at least one kind");
                }
                return new Spec(this);
            }
        }
    }
}
