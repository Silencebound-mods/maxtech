package dev.silencebound.maxtech.storage.api.crafting;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import org.jetbrains.annotations.ApiStatus;

/**
 * One output of a pattern, per craft.
 *
 * <p>
 * Immutable; safe on any thread.
 * <p>
 * Experimental (Storage 0.5.0): may change in any Storage minor version, also after 1.0. The key is a {@link StoredKey}
 * since Storage 0.10.0.
 *
 * @param key
 *            what comes out; never energy or an unknown resource (of a kind no loaded mod registers)
 * @param amount
 *            items, or millibuckets for fluids, per craft; at least 1
 * @param chance
 *            how often it comes out, above 0 and at most 1; 1 is guaranteed
 */
@ApiStatus.Experimental
public record PatternOutput(StoredKey<?> key, long amount, float chance) {
    /**
     * Throws {@link IllegalArgumentException} if {@code key} is energy or an unknown resource, {@code amount} is below
     * 1 or {@code chance} is outside (0, 1].
     */
    public PatternOutput {
        if (key.type() == ResourceTypes.ENERGY || key.isUnknown()) {
            throw new IllegalArgumentException("a pattern cannot make a key of kind " + key.typeId());
        }
        if (amount < 1) {
            throw new IllegalArgumentException("amount must be at least 1: " + amount);
        }
        if (!(chance > 0f && chance <= 1f)) {
            throw new IllegalArgumentException("chance must be in (0, 1]: " + chance);
        }
    }

    /**
     * An output of the item or fluid {@code key}; allocates its stored key.
     *
     * @deprecated since Storage 0.10.0; use {@link #PatternOutput(StoredKey, long, float)}
     */
    @Deprecated(since = "0.10.0")
    public PatternOutput(StackKey key, long amount, float chance) {
        this(switch (key) {
            case ItemKey item -> new StoredKey<>(ResourceTypes.ITEM, item);
            case FluidKey fluid -> new StoredKey<>(ResourceTypes.FLUID, fluid);
        }, amount, chance);
    }

    /** Whether the output always comes out. */
    public boolean guaranteed() {
        return chance >= 1f;
    }
}
