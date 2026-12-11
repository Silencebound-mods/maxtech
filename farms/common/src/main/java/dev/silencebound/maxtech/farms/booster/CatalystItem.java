package dev.silencebound.maxtech.farms.booster;

import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A catalyst vial of tier I to III (owner 2026-12-11, K1 and open choices 9a and 10a): in a specimen block's catalyst
 * slot, each loot entry that needs a killer rolls as if its condition held at the tier's chance
 * ({@code boosters.catalystPercentI} to {@code III}). It lasts {@code boosters.catalystCycles} successful cycles that
 * it opened something in, counted in {@link BoosterContent#CATALYST_USES} and shown as a bar; at the last it is gone.
 * Does not stack.
 */
public class CatalystItem extends Item {
    /** Lang key of the tooltip's chance line; args: the chance in percent. */
    public static final String CHANCE_KEY = "tooltip.maxtech_farms.catalyst.chance";
    /** Lang key of the tooltip's cycles line; args: cycles left, cycles in all. */
    public static final String CYCLES_KEY = "tooltip.maxtech_farms.catalyst.cycles";
    /** Lang key of the tooltip's usage line. */
    public static final String USAGE_KEY = "tooltip.maxtech_farms.catalyst.usage";

    private final int tier;

    public CatalystItem(Item.Properties properties, int tier) {
        super(properties);
        this.tier = tier;
    }

    /** The tier, 1 to 3. */
    public int tier() {
        return tier;
    }

    /** The tier of {@code stack}'s catalyst, 0 when it is none. */
    public static int tierOf(ItemStack stack) {
        return stack.getItem() instanceof CatalystItem catalyst ? catalyst.tier : 0;
    }

    /** Successful cycles {@code stack} has been used for. */
    public static int uses(ItemStack stack) {
        return stack.getOrDefault(BoosterContent.CATALYST_USES.get(), 0);
    }

    /**
     * {@code result} with the spent uses of the catalyst among {@code slots}' {@code count} slots from {@code first},
     * when {@code result} is a catalyst: a catalyst upgraded in the bio-forge keeps its wear. {@code result} itself
     * otherwise.
     */
    public static ItemStack keepWear(ItemStack result, ItemSlots slots, int first, int count) {
        if (!(result.getItem() instanceof CatalystItem)) {
            return result;
        }
        for (int i = first; i < first + count; i++) {
            int spent = uses(slots.stack(i));
            if (spent > 0) {
                result.set(BoosterContent.CATALYST_USES.get(), spent);
                return result;
            }
        }
        return result;
    }

    /** Cycles {@code stack} still lasts with {@code cycles} in all; at least 0. */
    public static int cyclesLeft(ItemStack stack, int cycles) {
        return Math.max(0, cycles - uses(stack));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return uses(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int cycles = Math.max(1, FarmsServerConfig.boostersCatalystCycles());
        return Math.round(13.0F * cyclesLeft(stack, cycles) / cycles);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        int cycles = Math.max(1, FarmsServerConfig.boostersCatalystCycles());
        float left = (float) cyclesLeft(stack, cycles) / cycles;
        return Mth.hsvToRgb(left / 3.0F, 1.0F, 1.0F);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        int cycles = FarmsServerConfig.boostersCatalystCycles();
        lines.add(Component.translatable(CHANCE_KEY, FarmsServerConfig.boostersCatalystPercent(tier))
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(CYCLES_KEY, cyclesLeft(stack, cycles), cycles).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(USAGE_KEY).withStyle(ChatFormatting.DARK_GRAY));
    }
}
