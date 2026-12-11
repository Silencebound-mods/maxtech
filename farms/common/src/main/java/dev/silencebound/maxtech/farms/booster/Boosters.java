package dev.silencebound.maxtech.farms.booster;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The booster slots of a specimen block (owner 2026-12-11, P2 and open choice 8a): a catalyst slot and a climate card
 * slot, one item each, after the block's other slots, so an older save loads with both empty. Gel vats and mineral vats
 * have their own pair; a soil rack's or stall row's controller has one pair for all its plots. The slots are part of
 * the block's {@link ItemSlots}, so they save, drop and copy with the rest. Server thread, but for the pure helpers.
 */
public final class Boosters {
    /** Booster slots per block. */
    public static final int COUNT = 2;
    /** The catalyst slot, counted from the first booster slot. */
    public static final int CATALYST = 0;
    /** The climate card slot, counted from the first booster slot. */
    public static final int CLIMATE = 1;

    private Boosters() {
    }

    /** {@code shape} with the two booster slots from {@code first} on; returns {@code shape}. */
    public static ItemSlots.Builder shape(ItemSlots.Builder shape, int first) {
        return shape.input(first + CATALYST, first + CATALYST + 1, Boosters::isCatalyst)
                .limit(first + CATALYST, first + CATALYST + 1, 1)
                .input(first + CLIMATE, first + CLIMATE + 1, Boosters::isClimateCard)
                .limit(first + CLIMATE, first + CLIMATE + 1, 1);
    }

    /** Whether {@code stack} goes into a catalyst slot. */
    public static boolean isCatalyst(ItemStack stack) {
        return stack.getItem() instanceof CatalystItem;
    }

    /**
     * Whether {@code stack} goes into a climate card slot: an item of {@link BoosterContent#CLIMATE_CARDS}, and for the
     * climate card a recorded one.
     */
    public static boolean isClimateCard(ItemStack stack) {
        return stack.is(BoosterContent.CLIMATE_CARDS)
                && (!(stack.getItem() instanceof ClimateCardItem) || ClimateCardItem.climate(stack) != null);
    }

    /**
     * The biome tag the loot of the block owning {@code slots} sees: the one recorded on the climate card in
     * {@code slot}, null without one (biome conditions then never hold). Every roll that reads a card goes through
     * here, so shared slots only need to pass their own {@code slots} and {@code slot}. No allocation.
     */
    public static @Nullable TagKey<Biome> climate(ItemSlots slots, int slot) {
        return ClimateCardItem.climate(slots.stack(slot));
    }

    /** The chance in percent of the catalyst in {@code slot}, from the config; 0 without one. */
    public static int catalystPercent(ItemSlots slots, int slot) {
        return FarmsServerConfig.boostersCatalystPercent(CatalystItem.tierOf(slots.stack(slot)));
    }

    /**
     * Counts one successful cycle on the catalyst in {@code slot}, which lasts {@code cycles} in all: at the last it is
     * gone. Nothing without a catalyst. Not inside a transaction ({@link ItemSlots#set}).
     */
    public static void wear(ItemSlots slots, int slot, int cycles) {
        ItemStack stack = slots.stack(slot);
        if (CatalystItem.tierOf(stack) == 0) {
            return;
        }
        int used = CatalystItem.uses(stack) + 1;
        if (used >= cycles) {
            slots.set(slot, ItemStack.EMPTY);
            return;
        }
        ItemStack worn = stack.copy();
        worn.set(BoosterContent.CATALYST_USES.get(), used);
        slots.set(slot, worn);
    }
}
