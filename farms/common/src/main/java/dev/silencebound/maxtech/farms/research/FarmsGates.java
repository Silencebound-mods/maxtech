package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * Farms' gates, one per unlock id of the tree's cells ({@link ResearchEntries}); the ids are saved in data packs and
 * must stay stable. What is not listed here is never gated: danger classes I and II, speed upgrades I and II, the
 * Normal rate, the sampler and its first range; on the Minerals tab Overworld minerals, crystal seeds and the mineral
 * sampler upgrade.
 * <p>
 * Checked: the danger classes (a gel vat pauses) and the minerals' medium tiers (a mineral vat pauses); the other gates
 * follow the card rule, an unresearched thing simply does not apply and nothing pauses: the vats' upgrade cards count
 * nothing, a vat runs at Normal without its rate and stores no experience without {@code xp_store}, a culture output
 * that names an unlock is not rolled, and a sampler acts as if it had its highest researched range and scan speed tier.
 * Mineral vats and living mineral beds read the Minerals tab's own gates ({@code mineral_*}, {@code bed_scan_speed_*}),
 * soil racks and sampled plants the Crops tab's ({@code crop_*}, {@code plant_scan_speed_*}; FM5 item 4), stall rows
 * and sampled animals the Animals tab's ({@code animal_*}; FM6 item 4), gel vats and mobs the Mobs tab's.
 */
public final class FarmsGates {
    /** Every gate by unlock id, filled as the constants below are made. */
    private static final Map<ResourceLocation, FarmsGate> BY_UNLOCK = new HashMap<>();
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
    /** Speed upgrades III to V on mineral vats, by tier - 3. */
    private static final FarmsGate[] MINERAL_SPEED = numbered("mineral_speed_", 3, CycleNumbers.SPEED_TIERS);
    /** Batch upgrades I to IV on mineral vats, by tier - 1. */
    private static final FarmsGate[] MINERAL_BATCH = numbered("mineral_batch_", 1, CycleNumbers.BATCH_TIERS);
    /** The Boost rate on mineral vats. */
    public static final FarmsGate MINERAL_RATE_BOOST = gate("mineral_rate_boost");
    /** The Auto rate on mineral vats. */
    public static final FarmsGate MINERAL_RATE_AUTO = gate("mineral_rate_auto");
    /** Nether minerals, which need enriched medium. */
    public static final FarmsGate MINERAL_ENRICHED = gate("mineral_enriched");
    /** End minerals, which need advanced medium. */
    public static final FarmsGate MINERAL_ADVANCED = gate("mineral_advanced");
    /** The vitrium output of void salt cultures (renewable vitrium); named by the culture table's output. */
    public static final FarmsGate MINERAL_VITRIUM = gate("mineral_vitrium");
    /** The sampler's scan speed upgrades I to III on living mineral beds, by tier - 1. */
    private static final FarmsGate[] BED_SCAN_SPEED = numbered("bed_scan_speed_", 1, 3);
    /** Speed upgrades III to V on soil racks, by tier - 3. */
    private static final FarmsGate[] CROP_SPEED = numbered("crop_speed_", 3, CycleNumbers.SPEED_TIERS);
    /** Batch upgrades I to IV on soil racks, by tier - 1. */
    private static final FarmsGate[] CROP_BATCH = numbered("crop_batch_", 1, CycleNumbers.BATCH_TIERS);
    /** The Boost rate on soil racks. */
    public static final FarmsGate CROP_RATE_BOOST = gate("crop_rate_boost");
    /** The Auto rate on soil racks. */
    public static final FarmsGate CROP_RATE_AUTO = gate("crop_rate_auto");
    /** Nether plants, which need enriched medium. */
    public static final FarmsGate CROP_ENRICHED = gate("crop_enriched");
    /** End plants, which need advanced medium. */
    public static final FarmsGate CROP_ADVANCED = gate("crop_advanced");
    /** The sampler's scan speed upgrades I to III on planted crops and saplings, by tier - 1. */
    private static final FarmsGate[] PLANT_SCAN_SPEED = numbered("plant_scan_speed_", 1, 3);
    /** Speed upgrades III to V on stall rows, by tier - 3. */
    private static final FarmsGate[] ANIMAL_SPEED = numbered("animal_speed_", 3, CycleNumbers.SPEED_TIERS);
    /** Batch upgrades I to IV on stall rows, by tier - 1. */
    private static final FarmsGate[] ANIMAL_BATCH = numbered("animal_batch_", 1, CycleNumbers.BATCH_TIERS);
    /** The Boost rate on stall rows. */
    public static final FarmsGate ANIMAL_RATE_BOOST = gate("animal_rate_boost");
    /** The Auto rate on stall rows. */
    public static final FarmsGate ANIMAL_RATE_AUTO = gate("animal_rate_auto");
    /** Nether animals, which need enriched medium. */
    public static final FarmsGate ANIMAL_ENRICHED = gate("animal_enriched");
    /** End animals, which need advanced medium. */
    public static final FarmsGate ANIMAL_ADVANCED = gate("animal_advanced");
    /** The sampler's scan speed upgrades I to III on animals, by tier - 1. */
    private static final FarmsGate[] ANIMAL_SCAN_SPEED = numbered("animal_scan_speed_", 1, 3);
    /** The Gene Bridge (FM7 item 7): breeds only for a team with the unlock, from any tab's Sampling II. */
    public static final FarmsGate GENE_BRIDGE = gate("gene_bridge");
    /**
     * Catalysts II and III, by tier - 2: {@code catalyst_2} and {@code catalyst_3} (Output II and III of every tab).
     */
    private static final FarmsGate[] CATALYST = numbered("catalyst_", 2, 3);
    /** Climate cards in a block's climate slot (Containment II, Sampling II in Animals). */
    public static final FarmsGate CLIMATE_CARD = gate("climate_card");
    /** The tool cards in a stall row: {@code animal_card_<tool>}. */
    private static final Map<ToolCardItem.Kind, FarmsGate> TOOL_CARDS = toolCards();

    private FarmsGates() {
    }

    private static Map<ToolCardItem.Kind, FarmsGate> toolCards() {
        Map<ToolCardItem.Kind, FarmsGate> out = new EnumMap<>(ToolCardItem.Kind.class);
        for (ToolCardItem.Kind kind : ToolCardItem.Kind.values()) {
            out.put(kind, gate("animal_card_" + kind.id()));
        }
        return out;
    }

    /**
     * The gate of a stall row upgrade card of {@code kind} at {@code tier} (the Animals tab's); null for speed I and II
     * and for kinds a stall row does not take.
     */
    public static @Nullable FarmsGate ofAnimalCard(VatUpgradeItem.Kind kind, int tier) {
        return switch (kind) {
            case SPEED -> tier >= 3 && tier - 3 < ANIMAL_SPEED.length ? ANIMAL_SPEED[tier - 3] : null;
            case BATCH -> tier >= 1 && tier <= ANIMAL_BATCH.length ? ANIMAL_BATCH[tier - 1] : null;
            case PLAYER_KILL, SHRINK -> null;
        };
    }

    /** The gate of the tool card {@code kind} in a stall row (the Animals tab's Products column). */
    public static FarmsGate ofToolCard(ToolCardItem.Kind kind) {
        return Objects.requireNonNull(TOOL_CARDS.get(kind));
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
     * The gate of a mineral vat upgrade card of {@code kind} at {@code tier} (the Minerals tab's); null for speed I and
     * II and for kinds a mineral vat does not take.
     */
    public static @Nullable FarmsGate ofMineralCard(VatUpgradeItem.Kind kind, int tier) {
        return switch (kind) {
            case SPEED -> tier >= 3 && tier - 3 < MINERAL_SPEED.length ? MINERAL_SPEED[tier - 3] : null;
            case BATCH -> tier >= 1 && tier <= MINERAL_BATCH.length ? MINERAL_BATCH[tier - 1] : null;
            case PLAYER_KILL, SHRINK -> null;
        };
    }

    /**
     * The gate of growing a mineral culture that needs {@code medium} in a mineral vat; null for basic (Overworld
     * minerals) and for crystal seeds, which callers do not ask about.
     */
    public static @Nullable FarmsGate ofMineralMedium(MediumTier medium) {
        return switch (medium) {
            case BASIC -> null;
            case ENRICHED -> MINERAL_ENRICHED;
            case ADVANCED -> MINERAL_ADVANCED;
        };
    }

    /** The gate of the rate {@code mode} on a mineral vat; null for Normal. */
    public static @Nullable FarmsGate ofMineralRate(RateMode mode) {
        return switch (mode) {
            case NORMAL -> null;
            case BOOST -> MINERAL_RATE_BOOST;
            case AUTO -> MINERAL_RATE_AUTO;
        };
    }

    /**
     * The gate of a soil rack upgrade card of {@code kind} at {@code tier} (the Crops tab's); null for speed I and II
     * and for kinds a rack does not take.
     */
    public static @Nullable FarmsGate ofCropCard(VatUpgradeItem.Kind kind, int tier) {
        return switch (kind) {
            case SPEED -> tier >= 3 && tier - 3 < CROP_SPEED.length ? CROP_SPEED[tier - 3] : null;
            case BATCH -> tier >= 1 && tier <= CROP_BATCH.length ? CROP_BATCH[tier - 1] : null;
            case PLAYER_KILL, SHRINK -> null;
        };
    }

    /** The gate of growing a plant that needs {@code medium} on a soil rack; null for basic (Overworld plants). */
    public static @Nullable FarmsGate ofCropMedium(MediumTier medium) {
        return switch (medium) {
            case BASIC -> null;
            case ENRICHED -> CROP_ENRICHED;
            case ADVANCED -> CROP_ADVANCED;
        };
    }

    /** The gate of the rate {@code mode} on a soil rack; null for Normal. */
    public static @Nullable FarmsGate ofCropRate(RateMode mode) {
        return switch (mode) {
            case NORMAL -> null;
            case BOOST -> CROP_RATE_BOOST;
            case AUTO -> CROP_RATE_AUTO;
        };
    }

    /** The gate of the sampler's scan speed upgrade {@code tier} (1 to 3) when it samples a living mineral bed. */
    public static @Nullable FarmsGate ofBedScanSpeed(int tier) {
        return tier >= 1 && tier <= BED_SCAN_SPEED.length ? BED_SCAN_SPEED[tier - 1] : null;
    }

    /** The gate of the sampler's scan speed upgrade {@code tier} (1 to 3) when it samples a crop or sapling. */
    public static @Nullable FarmsGate ofPlantScanSpeed(int tier) {
        return tier >= 1 && tier <= PLANT_SCAN_SPEED.length ? PLANT_SCAN_SPEED[tier - 1] : null;
    }

    /** The gate of the sampler's scan speed upgrade {@code tier} (1 to 3) when it samples an animal. */
    public static @Nullable FarmsGate ofAnimalScanSpeed(int tier) {
        return tier >= 1 && tier <= ANIMAL_SCAN_SPEED.length ? ANIMAL_SCAN_SPEED[tier - 1] : null;
    }

    /** The gate of a catalyst of {@code tier}; null for tier I, which needs no research. */
    public static @Nullable FarmsGate ofCatalyst(int tier) {
        return tier >= 2 && tier - 2 < CATALYST.length ? CATALYST[tier - 2] : null;
    }

    /** The gate of the unlock id {@code unlock}, or null when Farms has none of that id (data a pack names). */
    public static @Nullable FarmsGate ofUnlock(ResourceLocation unlock) {
        return BY_UNLOCK.get(unlock);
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
        FarmsGate gate = new FarmsGate(MaxtechFarms.id(unlock));
        BY_UNLOCK.put(gate.unlock(), gate);
        return gate;
    }

    private static FarmsGate[] numbered(String prefix, int from, int to) {
        FarmsGate[] gates = new FarmsGate[to - from + 1];
        for (int i = 0; i < gates.length; i++) {
            gates[i] = gate(prefix + (from + i));
        }
        return gates;
    }
}
