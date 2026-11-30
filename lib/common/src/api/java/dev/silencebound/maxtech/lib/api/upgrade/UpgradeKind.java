package dev.silencebound.maxtech.lib.api.upgrade;

import java.util.Objects;
import java.util.function.IntToLongFunction;
import java.util.function.LongFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * What an upgrade changes: its tiers, each tier's value (read from the mod's config, so it follows a reload), how cards
 * of the kind stack in one block and an optional cap on the total. Kinds are compared by identity; make each once, as a
 * constant. Immutable; any thread, though {@link #value} and {@link #describe} run the mod's functions.
 * <p>
 * Stacking (owner 2026-11-30): cards of one kind add up. A {@link Stacking#BONUS} kind adds each card's bonus above the
 * {@link #neutral()} value, so two cards at 250 % with neutral 100 give 400 %. A {@link Stacking#SUM} kind adds the
 * cards' values, each counted as at least the neutral value, so two batch cards of 4 kills give 8. Without a card the
 * total is the neutral value. The total is at most {@link #cap()} and saturates at {@link Long#MAX_VALUE}.
 */
@ApiStatus.Experimental
public final class UpgradeKind {
    /** How cards of one kind add up. */
    @ApiStatus.Experimental
    public enum Stacking {
        /** Each card adds its value above the neutral value (a speed percent: neutral 100). */
        BONUS,
        /** The cards' values add up, each at least the neutral value (kills per cycle: neutral 1). */
        SUM
    }

    /** The cap of a kind without one. */
    public static final long NO_CAP = Long.MAX_VALUE;

    private final ResourceLocation id;
    private final int maxTier;
    private final Stacking stacking;
    private final long neutral;
    private final long cap;
    private final IntToLongFunction value;
    private final LongFunction<Component> describe;

    private UpgradeKind(Builder builder, IntToLongFunction value, LongFunction<Component> describe) {
        this.id = builder.id;
        this.maxTier = builder.maxTier;
        this.stacking = builder.stacking;
        this.neutral = builder.neutral;
        this.cap = builder.cap;
        this.value = value;
        this.describe = describe;
    }

    /**
     * A builder for the kind {@code id} with tiers 1 to {@code maxTier}; {@code id} names the kind in logs and
     * {@link #toString()} only and is never saved. Throws {@link IllegalArgumentException} for a {@code maxTier} below
     * 1.
     */
    public static Builder builder(ResourceLocation id, int maxTier) {
        return new Builder(id, maxTier);
    }

    /** The kind's name, for logs. */
    public ResourceLocation id() {
        return id;
    }

    /** The highest tier; tiers start at 1. */
    public int maxTier() {
        return maxTier;
    }

    /** How cards of the kind add up. */
    public Stacking stacking() {
        return stacking;
    }

    /** The total without a card: 100 for a percent, 1 for a multiplier, 0 for a chance. */
    public long neutral() {
        return neutral;
    }

    /** The highest total, {@link #NO_CAP} for none. */
    public long cap() {
        return cap;
    }

    /** The value of one card of {@code tier}, clamped to 1 to {@link #maxTier()}, read now from the mod's function. */
    public long value(int tier) {
        return value.applyAsLong(Math.clamp(tier, 1, maxTier));
    }

    /** The line that describes {@code value} of this kind, for a card's tooltip and a slot group's totals. */
    public Component describe(long value) {
        return describe.apply(value);
    }

    /**
     * What {@code count} cards of {@code value} each add to the kind's running sum (see {@link #total(long, int)}):
     * their bonus above the neutral value, or their values each at least the neutral value. 0 for no cards. Pure.
     */
    public long contribution(long value, int count) {
        if (count <= 0) {
            return 0;
        }
        long each = stacking == Stacking.BONUS ? Math.max(0, saturatedSub(value, neutral)) : Math.max(neutral, value);
        return saturatedMul(each, count);
    }

    /**
     * The kind's total from the sum of its cards' {@link #contribution contributions} and the number of cards: the
     * neutral value for no cards, else the neutral value plus the bonuses ({@link Stacking#BONUS}) or the sum
     * ({@link Stacking#SUM}), at most {@link #cap()}. Pure.
     */
    public long total(long contributions, int cards) {
        long total;
        if (cards <= 0) {
            total = neutral;
        } else if (stacking == Stacking.BONUS) {
            total = saturatedAdd(neutral, contributions);
        } else {
            total = contributions;
        }
        return Math.min(total, cap);
    }

    /** The total of one card of each of {@code values}; for tests and previews, it allocates. Pure. */
    public long totalOf(long... values) {
        long sum = 0;
        for (long each : values) {
            sum = saturatedAdd(sum, contribution(each, 1));
        }
        return total(sum, values.length);
    }

    static long saturatedAdd(long a, long b) {
        long sum = a + b;
        // Overflow when both have the other sign than the result.
        if (((a ^ sum) & (b ^ sum)) < 0) {
            return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return sum;
    }

    private static long saturatedSub(long a, long b) {
        return b == Long.MIN_VALUE ? (a >= 0 ? Long.MAX_VALUE : a - b) : saturatedAdd(a, -b);
    }

    private static long saturatedMul(long a, int b) {
        long high = Math.multiplyHigh(a, b);
        long low = a * b;
        if ((high == 0 && low >= 0) || (high == -1 && low < 0)) {
            return low;
        }
        return (a < 0) == (b < 0) ? Long.MAX_VALUE : Long.MIN_VALUE;
    }

    @Override
    public String toString() {
        return "UpgradeKind[" + id + "]";
    }

    /** Builds an {@link UpgradeKind}; {@link #value} and {@link #describe} must be set. Not thread-safe. */
    @ApiStatus.Experimental
    public static final class Builder {
        private final ResourceLocation id;
        private final int maxTier;
        private Stacking stacking = Stacking.BONUS;
        private long neutral = 100;
        private long cap = NO_CAP;
        private @Nullable IntToLongFunction value;
        private @Nullable LongFunction<Component> describe;

        private Builder(ResourceLocation id, int maxTier) {
            if (maxTier < 1) {
                throw new IllegalArgumentException("An upgrade kind has at least one tier: " + id);
            }
            this.id = Objects.requireNonNull(id);
            this.maxTier = maxTier;
        }

        /** Cards add their value above {@code neutral} ({@link Stacking#BONUS}); the default, with neutral 100. */
        public Builder bonusAbove(long neutral) {
            this.stacking = Stacking.BONUS;
            this.neutral = neutral;
            return this;
        }

        /** Cards' values add up, each at least {@code neutral}, the total without a card ({@link Stacking#SUM}). */
        public Builder sum(long neutral) {
            this.stacking = Stacking.SUM;
            this.neutral = neutral;
            return this;
        }

        /** The highest total, however many cards stack; none by default. */
        public Builder cap(long cap) {
            this.cap = cap;
            return this;
        }

        /**
         * Each tier's value, called with a tier from 1 to the highest; read the mod's config here, since slot groups
         * call it again after a config reload.
         */
        public Builder value(IntToLongFunction value) {
            this.value = value;
            return this;
        }

        /** The text for a value of the kind (a card's or a total), as a lang-key component with its style. */
        public Builder describe(LongFunction<Component> describe) {
            this.describe = describe;
            return this;
        }

        /** The kind. Throws {@link IllegalStateException} without {@link #value} or {@link #describe}. */
        public UpgradeKind build() {
            IntToLongFunction v = value;
            LongFunction<Component> d = describe;
            if (v == null || d == null) {
                throw new IllegalStateException("An upgrade kind needs value and describe: " + id);
            }
            return new UpgradeKind(this, v, d);
        }
    }
}
