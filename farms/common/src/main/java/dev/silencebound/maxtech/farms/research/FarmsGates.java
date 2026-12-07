package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Farms' gates, one per unlock id of the tree's cells ({@link ResearchEntries}); the ids are saved in data packs and
 * must stay stable. What is not listed here is never gated: danger classes I and II, speed upgrades I and II, the
 * Normal rate, the sampler and its first range.
 * <p>
 * Checked: the danger classes (a gel vat pauses); the other gates follow the card rule, an unresearched thing simply
 * does not apply and nothing pauses: the gel vat's upgrade cards count nothing, a vat runs at Normal without its rate
 * and stores no experience without {@code xp_store}, and a sampler acts as if it had its highest researched range and
 * scan speed tier.
 */
public final class FarmsGates {
    /** Danger classes III to V, by level - 3: {@code class_3} to {@code class_5}. */
    private static final FarmsGate[] CLASSES = numbered("class_", 3, DangerClass.V.level());
    /** Speed upgrades III to V, by tier - 3: {@code speed_3} to {@code speed_5}. */
    private static final FarmsGate[] SPEED = numbered("speed_", 3, CycleNumbers.SPEED_TIERS);
    /** Batch upgrades I to IV, by tier - 1: {@code batch_1} to {@code batch_4}. */
    private static final FarmsGate[] BATCH = numbered("batch_", 1, CycleNumbers.BATCH_TIERS);
    /** The player-kill upgrade. */
    public static final FarmsGate PLAYER_KILL = gate("player_kill");
    /** The Boost rate. */
    public static final FarmsGate RATE_BOOST = gate("rate_boost");
    /** The Auto rate. */
    public static final FarmsGate RATE_AUTO = gate("rate_auto");
    /** The lab hub's experience store. */
    public static final FarmsGate XP_STORE = gate("xp_store");
    /** The sampler's range upgrades II and III, by tier - 2. */
    private static final FarmsGate[] SAMPLER_RANGE = numbered("sampler_range_", 2, 3);
    /** The sampler's scan speed upgrades I to III, by tier - 1. */
    private static final FarmsGate[] SCAN_SPEED = numbered("scan_speed_", 1, 3);

    private FarmsGates() {
    }

    /** The gate of culturing {@code danger} specimens; null for classes I and II, which need no research. */
    public static @Nullable FarmsGate ofClass(DangerClass danger) {
        int index = danger.level() - 3;
        return index < 0 ? null : CLASSES[index];
    }

    /**
     * The gate of a gel vat upgrade card of {@code kind} at {@code tier}; null for speed I and II, which need no
     * research, for the shrink card (no research until the balance pass) and for a tier the kind does not have.
     */
    public static @Nullable FarmsGate ofCard(VatUpgradeItem.Kind kind, int tier) {
        return switch (kind) {
            case SPEED -> tier >= 3 && tier - 3 < SPEED.length ? SPEED[tier - 3] : null;
            case BATCH -> tier >= 1 && tier <= BATCH.length ? BATCH[tier - 1] : null;
            case PLAYER_KILL -> PLAYER_KILL;
            case SHRINK -> null;
        };
    }

    /**
     * The gate of growing the mineral {@code mineral} (a mineral specimen's target) in a mineral vat; null for none.
     * The Minerals tab has no entries yet, so every mineral grows without research.
     */
    public static @Nullable FarmsGate ofMineral(ResourceLocation mineral) {
        return null;
    }

    /** The gate of the rate {@code mode}; null for Normal. */
    public static @Nullable FarmsGate ofRate(RateMode mode) {
        return switch (mode) {
            case NORMAL -> null;
            case BOOST -> RATE_BOOST;
            case AUTO -> RATE_AUTO;
        };
    }

    /** The gate of the sampler's range upgrade {@code tier} (2 or 3); null for the first. */
    public static @Nullable FarmsGate ofSamplerRange(int tier) {
        return tier >= 2 && tier - 2 < SAMPLER_RANGE.length ? SAMPLER_RANGE[tier - 2] : null;
    }

    /** The gate of the sampler's scan speed upgrade {@code tier} (1 to 3). */
    public static @Nullable FarmsGate ofScanSpeed(int tier) {
        return tier >= 1 && tier <= SCAN_SPEED.length ? SCAN_SPEED[tier - 1] : null;
    }

    private static FarmsGate gate(String unlock) {
        return new FarmsGate(MaxtechFarms.id(unlock));
    }

    private static FarmsGate[] numbered(String prefix, int from, int to) {
        FarmsGate[] gates = new FarmsGate[to - from + 1];
        for (int i = 0; i < gates.length; i++) {
            gates[i] = gate(prefix + (from + i));
        }
        return gates;
    }
}
