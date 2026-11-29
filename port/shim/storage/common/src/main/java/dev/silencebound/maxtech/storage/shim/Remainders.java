package dev.silencebound.maxtech.storage.shim;

import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Port only: 26.1's {@code Item.getCraftingRemainder(ItemStack)} and {@code ItemStack.getCraftingRemainder()}, which
 * return a template or {@code null}; 1.21.1 has NeoForge's stack-aware {@code getCraftingRemainingItem()}.
 */
public final class Remainders {
    private Remainders() {
    }

    /** What crafting with {@code stack} leaves behind, or {@code null} for nothing. Any thread; reads only. */
    public static @Nullable ItemStackTemplate of(ItemStack stack) {
        ItemStack remainder = stack.getCraftingRemainingItem();
        return remainder.isEmpty() ? null : ItemStackTemplate.fromNonEmptyStack(remainder);
    }
}
