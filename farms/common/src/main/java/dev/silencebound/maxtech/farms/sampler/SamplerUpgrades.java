package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.math.BigDecimal;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * The sampler's upgrades: a range tier and a scan speed tier, 0 to {@link #MAX_TIER}, stored as data components on the
 * sampler and set by crafting it with an upgrade item. The numbers per tier come from the server config. Stateless; any
 * thread.
 */
public final class SamplerUpgrades {
    /** Tiers each upgrade has. */
    public static final int MAX_TIER = 3;

    private SamplerUpgrades() {
    }

    /** The two upgrades. */
    public enum Kind {
        RANGE("range"), SPEED("speed");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        /** The name in item ids and lang keys. */
        public String id() {
            return id;
        }

        /** The component holding this upgrade's tier. */
        public DataComponentType<Integer> component() {
            return (this == RANGE ? FarmsContent.SAMPLER_RANGE_TIER : FarmsContent.SAMPLER_SPEED_TIER).get();
        }
    }

    /** The tier of {@code kind} in {@code components}; 0 when not upgraded. */
    public static int tier(DataComponentHolder components, Kind kind) {
        Integer stored = components.get(kind.component());
        return stored == null ? 0 : Mth.clamp(stored, 0, MAX_TIER);
    }

    /** Sets the tier of {@code kind} on {@code sampler}; 0 removes the component. */
    public static void setTier(ItemStack sampler, Kind kind, int tier) {
        int clamped = Mth.clamp(tier, 0, MAX_TIER);
        if (clamped == 0) {
            sampler.remove(kind.component());
        } else {
            sampler.set(kind.component(), clamped);
        }
    }

    /** Whether an upgrade of {@code tier} may replace one of tier {@code current}: only a higher one. */
    public static boolean canApply(int current, int tier) {
        return tier > current && tier <= MAX_TIER;
    }

    /** Extra reach of {@code tier} in percent of the player's interaction range; 0 for tier 0. */
    public static int rangeBonusPercent(int tier) {
        return tier <= 0 ? 0 : FarmsServerConfig.samplerRangeBonusPercent(Math.min(tier, MAX_TIER));
    }

    /** Scan speed of {@code tier} in percent, 100 being the base; 100 for tier 0. */
    public static int scanSpeedPercent(int tier) {
        return tier <= 0 ? 100 : FarmsServerConfig.samplerScanSpeedPercent(Math.min(tier, MAX_TIER));
    }

    /** The speed of {@code tier} as a factor for display: "1.5", "2", "3". */
    public static String speedFactorText(int tier) {
        int percent = scanSpeedPercent(tier);
        return percent % 100 == 0
                ? Integer.toString(percent / 100)
                : BigDecimal.valueOf(percent, 2).stripTrailingZeros().toPlainString();
    }

    /** Ticks a scan of {@code baseTicks} takes at {@code speedPercent}, at least 1. */
    public static int useTicks(int baseTicks, int speedPercent) {
        return Math.max(1, (int) Math.round(baseTicks * 100.0 / Math.max(1, speedPercent)));
    }

    /** Ticks a sample with {@code sampler} takes. */
    public static int useTicks(ItemStack sampler) {
        return useTicks(SamplerItem.BASE_USE_TICKS, scanSpeedPercent(tier(sampler, Kind.SPEED)));
    }
}
