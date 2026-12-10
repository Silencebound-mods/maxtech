package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import java.math.BigDecimal;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The sampler's upgrades: a range tier and a scan speed tier, 0 to {@link #MAX_TIER}, and the mineral upgrade (one
 * tier, lets the sampler sample living mineral specimens) the botany upgrade (one tier, planted crops and saplings) and
 * the husbandry upgrade (one tier, animals as {@code ANIMAL} specimens), stored as data components on the sampler and
 * set by crafting it with an upgrade item. The numbers per tier come from the server config. Stateless; any thread.
 */
public final class SamplerUpgrades {
    /** The most tiers an upgrade has (range and scan speed). */
    public static final int MAX_TIER = 3;

    private SamplerUpgrades() {
    }

    /** The upgrades. */
    public enum Kind {
        RANGE("range", MAX_TIER), SPEED("speed", MAX_TIER), MINERAL("mineral", 1), BOTANY("botany",
                1), HUSBANDRY("husbandry", 1);

        private final String id;
        private final int maxTier;

        Kind(String id, int maxTier) {
            this.id = id;
            this.maxTier = maxTier;
        }

        /** The highest tier of this upgrade, 1 to {@link #MAX_TIER}. */
        public int maxTier() {
            return maxTier;
        }

        /** The name in item ids and lang keys. */
        public String id() {
            return id;
        }

        /** The component holding this upgrade's tier. */
        public DataComponentType<Integer> component() {
            return switch (this) {
                case RANGE -> FarmsContent.SAMPLER_RANGE_TIER.get();
                case SPEED -> FarmsContent.SAMPLER_SPEED_TIER.get();
                case MINERAL -> FarmsContent.SAMPLER_MINERAL_TIER.get();
                case BOTANY -> FarmsContent.SAMPLER_BOTANY_TIER.get();
                case HUSBANDRY -> FarmsContent.SAMPLER_HUSBANDRY_TIER.get();
            };
        }
    }

    /** The tier of {@code kind} in {@code components}; 0 when not upgraded. */
    public static int tier(DataComponentHolder components, Kind kind) {
        Integer stored = components.get(kind.component());
        return stored == null ? 0 : Mth.clamp(stored, 0, kind.maxTier());
    }

    /** Sets the tier of {@code kind} on {@code sampler}; 0 removes the component. */
    public static void setTier(ItemStack sampler, Kind kind, int tier) {
        int clamped = Mth.clamp(tier, 0, kind.maxTier());
        if (clamped == 0) {
            sampler.remove(kind.component());
        } else {
            sampler.set(kind.component(), clamped);
        }
    }

    /**
     * Whether an upgrade of {@code kind} at {@code tier} may replace one of tier {@code current}: only a higher one.
     */
    public static boolean canApply(Kind kind, int current, int tier) {
        return tier > current && tier <= kind.maxTier();
    }

    /** Whether {@code sampler} holds the mineral upgrade, which lets it sample living mineral specimens. */
    public static boolean hasMineral(DataComponentHolder sampler) {
        return tier(sampler, Kind.MINERAL) > 0;
    }

    /** Whether {@code sampler} holds the botany upgrade, which lets it sample planted crops and saplings. */
    public static boolean hasBotany(DataComponentHolder sampler) {
        return tier(sampler, Kind.BOTANY) > 0;
    }

    /** Whether {@code sampler} holds the husbandry upgrade, which makes an animal an {@code ANIMAL} specimen. */
    public static boolean hasHusbandry(DataComponentHolder sampler) {
        return tier(sampler, Kind.HUSBANDRY) > 0;
    }

    /**
     * The sampler's usage hint lang key for the upgrades it holds: {@code usage} plus {@code _mineral}, {@code _botany}
     * and {@code _husbandry} for each, in that order.
     */
    public static String usageKey(boolean mineral, boolean botany, boolean husbandry) {
        String key = "tooltip.maxtech_farms.sampler.usage";
        if (mineral) {
            key += "_mineral";
        }
        if (botany) {
            key += "_botany";
        }
        return husbandry ? key + "_husbandry" : key;
    }

    /**
     * The tier of {@code kind} that applies for {@code player} when the sampler holds {@code tier}: the highest tier up
     * to it the player's team has researched, 0 for none. Asked once when a sample starts, never per tick; true for
     * every tier on a client and with research off. These are the Mobs tab's gates; the mineral, botany and husbandry
     * upgrades are free (the first row of their tab).
     */
    public static int researchedTier(Player player, Kind kind, int tier) {
        return researchedTier(player, kind, tier, Subject.MOB);
    }

    /** What a sampler samples, which decides the tab whose Sampling cells gate its scan speed. */
    public enum Subject {
        /** A mob: the Mobs tab's {@code scan_speed_*}. */
        MOB,
        /** A living mineral bed: the Minerals tab's {@code bed_scan_speed_*} (owner 2026-12-07). */
        BED,
        /** A planted crop or sapling: the Crops tab's {@code plant_scan_speed_*} (FM5 item 4). */
        PLANT,
        /** An animal: the Animals tab's {@code animal_scan_speed_*} (FM6 item 4). */
        ANIMAL
    }

    /**
     * {@link #researchedTier(Player, Kind, int)} for sampling {@code subject}; the range upgrade is the Mobs tab's for
     * every subject (blocks are sampled at block reach).
     */
    public static int researchedTier(Player player, Kind kind, int tier, Subject subject) {
        if (kind == Kind.MINERAL || kind == Kind.BOTANY || kind == Kind.HUSBANDRY) {
            return Math.min(tier, kind.maxTier());
        }
        for (int candidate = Math.min(tier, MAX_TIER); candidate > 0; candidate--) {
            FarmsGate gate = kind == Kind.RANGE ? FarmsGates.ofSamplerRange(candidate) : switch (subject) {
                case MOB -> FarmsGates.ofScanSpeed(candidate);
                case BED -> FarmsGates.ofBedScanSpeed(candidate);
                case PLANT -> FarmsGates.ofPlantScanSpeed(candidate);
                case ANIMAL -> FarmsGates.ofAnimalScanSpeed(candidate);
            };
            if (gate == null || gate.test(player)) {
                return candidate;
            }
        }
        return 0;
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

    /** Ticks a sample with {@code sampler} takes, at the tier it holds. */
    public static int useTicks(ItemStack sampler) {
        return useTicks(sampler, tier(sampler, Kind.SPEED));
    }

    /** Ticks a sample takes at scan speed {@code speedTier}. */
    public static int useTicks(ItemStack sampler, int speedTier) {
        return useTicks(SamplerItem.BASE_USE_TICKS, scanSpeedPercent(speedTier));
    }
}
