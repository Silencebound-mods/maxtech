package dev.silencebound.maxtech.farms.bench;

import dev.silencebound.maxtech.farms.research.ExperimentOption;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Matches an experiment's inputs against the bench's input slots: each input takes what it needs from the first slots
 * holding matching items, in order, so two inputs never count the same item twice. Server thread (tags as loaded).
 */
final class BenchInputs {
    private BenchInputs() {
    }

    /**
     * Works out how many items {@code inputs} take from each of the first {@code take.length} slots of {@code slots}
     * into {@code take}; returns whether every input is met. {@code take} holds a partial plan when it is not.
     */
    static boolean plan(List<ExperimentOption.Input> inputs, Container slots, int[] take) {
        java.util.Arrays.fill(take, 0);
        for (int i = 0; i < inputs.size(); i++) {
            ExperimentOption.Input input = inputs.get(i);
            int needed = input.count();
            for (int slot = 0; slot < take.length && needed > 0; slot++) {
                ItemStack stack = slots.getItem(slot);
                int left = stack.getCount() - take[slot];
                if (left > 0 && matches(input, stack)) {
                    int taken = Math.min(left, needed);
                    take[slot] += taken;
                    needed -= taken;
                }
            }
            if (needed > 0) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code stack} is the input's item or in its item tag. */
    static boolean matches(ExperimentOption.Input input, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (input.item().tag()) {
            return stack.is(TagKey.create(Registries.ITEM, input.item().id()));
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(input.item().id());
    }
}
