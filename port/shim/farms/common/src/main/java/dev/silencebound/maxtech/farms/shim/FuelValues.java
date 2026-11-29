package dev.silencebound.maxtech.farms.shim;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Port only: 26.1's {@code FuelValues}, a level's furnace fuels. On 1.21.1 burn times are not held per level:
 * NeoForge's {@code ItemStack.getBurnTime(RecipeType)} reads the item's hook and the furnace fuel data map, which every
 * level shares. So there is one instance, and {@link #of} only stands in for 26.1's {@code level.fuelValues()}.
 */
public final class FuelValues {
    private static final FuelValues SHARED = new FuelValues();

    private FuelValues() {
    }

    /** {@code level}'s fuels (26.1's {@code level.fuelValues()}); the same for every level. */
    public static FuelValues of(Level level) {
        return SHARED;
    }

    /** Ticks {@code stack} burns in a furnace (0 when it does not burn). Any thread that may read the data maps. */
    public int burnTime(ItemStack stack) {
        return stack.getBurnTime(RecipeType.SMELTING);
    }
}
