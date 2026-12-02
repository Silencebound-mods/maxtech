package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.jspecify.annotations.Nullable;

/**
 * Matches the resolved inputs a job hands over (key to total amount for all crafts) to a pattern's inputs, in order:
 * each input takes the first key that satisfies its ingredient and still has enough left. Called per push, never per
 * tick. Pure; any thread.
 */
public final class InputAssignment {
    private InputAssignment() {
    }

    /**
     * How much of input {@code index} of {@code pattern} {@code crafts} crafts need: once for an input that comes back
     * ({@link PatternReturns}).
     */
    public static long need(CraftingPattern pattern, int index, int crafts) {
        PatternInput input = pattern.inputs().get(index);
        return PatternReturns.returned(pattern, index) ? input.amount() : input.amount() * crafts;
    }

    /**
     * The key for each input of {@code pattern} for {@code crafts} crafts, or null when {@code inputs} cannot cover
     * them all.
     */
    public static KindKey<?> @Nullable [] assign(CraftingPattern pattern, int crafts,
            Object2LongMap<KindKey<?>> inputs) {
        Object2LongOpenHashMap<KindKey<?>> left = new Object2LongOpenHashMap<>(inputs);
        KindKey<?>[] keys = new KindKey<?>[pattern.inputs().size()];
        for (int i = 0; i < keys.length; i++) {
            PatternInput input = pattern.inputs().get(i);
            long need = need(pattern, i, crafts);
            KindKey<?> found = null;
            if (input.ingredient() instanceof PatternIngredient.Exact(KindKey<?> key)) {
                found = left.getLong(key) >= need ? key : null;
            } else {
                for (Object2LongMap.Entry<KindKey<?>> entry : left.object2LongEntrySet()) {
                    if (entry.getLongValue() >= need && input.ingredient().matches(entry.getKey())) {
                        found = entry.getKey();
                        break;
                    }
                }
            }
            if (found == null) {
                return null;
            }
            left.addTo(found, -need);
            keys[i] = found;
        }
        return keys;
    }

    /** The share of {@code inputs} that {@code crafts} crafts of {@code pattern} take, given {@code keys}. */
    public static Object2LongOpenHashMap<KindKey<?>> share(CraftingPattern pattern, int crafts, KindKey<?>[] keys) {
        Object2LongOpenHashMap<KindKey<?>> share = new Object2LongOpenHashMap<>(keys.length);
        share(pattern, crafts, keys, share);
        return share;
    }

    /** {@link #share(CraftingPattern, int, KindKey[])} added into {@code into}. */
    public static void share(CraftingPattern pattern, int crafts, KindKey<?>[] keys,
            Object2LongOpenHashMap<KindKey<?>> into) {
        for (int i = 0; i < keys.length; i++) {
            into.addTo(keys[i], need(pattern, i, crafts));
        }
    }
}
