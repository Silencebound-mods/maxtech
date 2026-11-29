package dev.silencebound.maxtech.lib.api.text;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.ApiStatus;

/**
 * One cell of a {@link TooltipBuilder#preview content preview}: an item or a fluid, its name for text-only views and
 * how much of it there is. The drawn grid shows the item's icon or the fluid's sprite with the amount short in the
 * corner ("1.2k"; fluids in buckets, "16B"). Immutable as long as nobody changes {@link #icon()}; a mod may keep a list
 * of these on its own immutable data and pass it again each time, which saves building one per frame.
 *
 * @param icon
 *            the item shown, its count ignored; empty for a fluid
 * @param fluid
 *            the fluid shown; the empty fluid for an item
 * @param name
 *            the name text-only views show
 * @param amount
 *            items, or millibuckets of the fluid
 */
@ApiStatus.Experimental
public record TooltipStack(ItemStack icon, Fluid fluid, Component name, long amount) {
    /** {@code count} of {@code icon}'s item, named as the stack is. */
    public static TooltipStack item(ItemStack icon, long count) {
        return new TooltipStack(icon, Fluids.EMPTY, icon.getHoverName(), count);
    }

    /** {@code amount} millibuckets of {@code fluid}, named {@code name}. */
    public static TooltipStack fluid(Fluid fluid, Component name, long amount) {
        return new TooltipStack(ItemStack.EMPTY, fluid, name, amount);
    }

    /** Whether this is a fluid rather than an item. */
    public boolean isFluid() {
        return icon.isEmpty();
    }
}
