package dev.silencebound.maxtech.farms.config;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.config.ConfigBuilder;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.Configs;
import dev.silencebound.maxtech.lib.api.config.PresetConfig;
import dev.silencebound.maxtech.farms.mixer.MixerNumbers;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Farms' server config: balance and behaviour, synced to clients. Defaults are the built-in {@code standalone} preset
 * in {@code maxtech_farms/presets/}; {@code pack} holds what modpacks change. Values are declared on {@code BUILDER} in
 * the static initialiser, before {@link #register()}. FM1 adds them with the features that read them.
 */
public final class FarmsServerConfig {
    private static final PresetConfig CONFIG = Configs.presetConfig(MaxtechFarms.MOD_ID, FarmsServerConfig.class);
    private static final ConfigBuilder BUILDER = CONFIG.builder();

    /** The configured preset name ({@code preset}). */
    public static final Supplier<String> PRESET = CONFIG.preset();

    private static final LongSupplier SAMPLER_MU_PER_SAMPLE;
    private static final LongSupplier SAMPLER_CAPACITY_MU;
    private static final IntSupplier[] SAMPLER_RANGE_BONUS = new IntSupplier[3];
    private static final IntSupplier[] SAMPLER_SCAN_SPEED = new IntSupplier[3];
    private static final IntSupplier HUB_TANK_CAPACITY;
    private static final LongSupplier HUB_ENERGY_CAPACITY;
    private static final LongSupplier HUB_FUEL_MU_PER_TICK;
    private static final LongSupplier HUB_SAMPLER_CHARGE_MU_PER_TICK;
    private static final IntSupplier CANISTER_SMALL;
    private static final IntSupplier CANISTER_MEDIUM;
    private static final IntSupplier CANISTER_LARGE;
    private static final IntSupplier MIXER_TANK_CAPACITY;
    private static final IntSupplier MIXER_BONE_MEAL;
    private static final IntSupplier MIXER_WATER;
    private static final IntSupplier MIXER_MEDIUM;
    private static final IntSupplier MIXER_DURATION;
    private static final IntSupplier MIXER_MU_PER_TICK;
    /**
     * The enriched and the advanced mixer recipes' numbers, as five suppliers each (items, water, medium, ticks, MU).
     */
    private static final IntSupplier[][] MIXER_TIERS = new IntSupplier[2][];
    private static final IntSupplier ROLLS_CYCLE_TICKS;
    private static final LongSupplier ROLLS_NUTRIENT_PER_ROLL;
    private static final LongSupplier ROLLS_MU_PER_ROLL;

    private static volatile @Nullable ConfigFile file;

    static {
        BUILDER.push("sampler");
        SAMPLER_MU_PER_SAMPLE = BUILDER.comment("MU the sampler spends on one sample.").defineInRange("muPerSample",
                CONFIG.longDefault("sampler.muPerSample"), 0L, 1L << 40);
        SAMPLER_CAPACITY_MU = BUILDER.comment("MU a fully charged sampler holds.").defineInRange("capacityMu",
                CONFIG.longDefault("sampler.capacityMu"), 1L, 1L << 40);
        for (int tier = 1; tier <= 3; tier++) {
            SAMPLER_RANGE_BONUS[tier - 1] = BUILDER
                    .comment("Extra reach of range upgrade " + tier + ", in percent of the interaction range.")
                    .defineInRange("rangeBonusTier" + tier, CONFIG.intDefault("sampler.rangeBonusTier" + tier), 1,
                            1000);
            SAMPLER_SCAN_SPEED[tier - 1] = BUILDER
                    .comment("Scan speed of speed upgrade " + tier + ", in percent; 200 scans in half the time.")
                    .defineInRange("scanSpeedTier" + tier, CONFIG.intDefault("sampler.scanSpeedTier" + tier), 100,
                            1000);
        }
        BUILDER.pop();
        BUILDER.push("hub");
        HUB_TANK_CAPACITY = BUILDER.comment("Nutrient the lab hub's tank holds, in mB.").defineInRange("tankCapacity",
                CONFIG.intDefault("hub.tankCapacity"), 1000, 1_000_000);
        HUB_ENERGY_CAPACITY = BUILDER.comment("MU the lab hub stores.").defineInRange("energyCapacity",
                CONFIG.longDefault("hub.energyCapacity"), 1L, 1L << 40);
        HUB_FUEL_MU_PER_TICK = BUILDER.comment("MU the lab hub's fuel slot makes per tick of furnace burn time.")
                .defineInRange("fuelMuPerTick", CONFIG.longDefault("hub.fuelMuPerTick"), 0L, 1L << 20);
        HUB_SAMPLER_CHARGE_MU_PER_TICK = BUILDER
                .comment("MU per tick the lab hub moves from its store into its sampler.").defineInRange(
                        "samplerChargeMuPerTick", CONFIG.longDefault("hub.samplerChargeMuPerTick"), 0L, 1L << 20);
        BUILDER.pop();
        BUILDER.push("canister");
        CANISTER_SMALL = BUILDER.comment("Medium the small canister holds, in mB.").defineInRange("smallMb",
                CONFIG.intDefault("canister.smallMb"), 1, 1_000_000);
        CANISTER_MEDIUM = BUILDER.comment("Medium the medium canister holds, in mB.").defineInRange("mediumMb",
                CONFIG.intDefault("canister.mediumMb"), 1, 1_000_000);
        CANISTER_LARGE = BUILDER.comment("Medium the large canister holds, in mB.").defineInRange("largeMb",
                CONFIG.intDefault("canister.largeMb"), 1, 1_000_000);
        BUILDER.pop();
        BUILDER.push("mixer");
        MIXER_TANK_CAPACITY = BUILDER.comment("Water and medium each of the mixer's two tanks hold, in mB.")
                .defineInRange("tankCapacity", CONFIG.intDefault("mixer.tankCapacity"), 1000, 1_000_000);
        MIXER_BONE_MEAL = BUILDER.comment("Bone meal one mixer run uses.").defineInRange("boneMealPerRun",
                CONFIG.intDefault("mixer.boneMealPerRun"), 1, 64);
        MIXER_WATER = BUILDER
                .comment("Water one mixer run uses, in mB; at most the tank capacity, or the mixer never runs.")
                .defineInRange("waterPerRun", CONFIG.intDefault("mixer.waterPerRun"), 1, 1_000_000);
        MIXER_MEDIUM = BUILDER
                .comment("Medium one mixer run makes, in mB; at most the tank capacity, or the mixer never runs.")
                .defineInRange("mediumPerRun", CONFIG.intDefault("mixer.mediumPerRun"), 1, 1_000_000);
        MIXER_DURATION = BUILDER.comment("Ticks one mixer run takes.").defineInRange("durationTicks",
                CONFIG.intDefault("mixer.durationTicks"), 1, 1_000_000);
        MIXER_MU_PER_TICK = BUILDER.comment("MU the mixer draws each tick of a run.").defineInRange("muPerTick",
                CONFIG.intDefault("mixer.muPerTick"), 0, 1_000_000);
        MIXER_TIERS[0] = mixerTier("enriched", "Nether ingredient");
        MIXER_TIERS[1] = mixerTier("advanced", "End ingredient");
        BUILDER.pop();
        BUILDER.push("rolls");
        ROLLS_CYCLE_TICKS = BUILDER.comment("Ticks between a lab's batched rolls of its specimens.")
                .defineInRange("cycleTicks", CONFIG.intDefault("rolls.cycleTicks"), 20, 72_000);
        ROLLS_NUTRIENT_PER_ROLL = BUILDER
                .comment("Nutrient one roll of one specimen takes from the hub's tank, in mB; scales with the output.")
                .defineInRange("nutrientPerRoll", CONFIG.longDefault("rolls.nutrientPerRoll"), 0L, 1_000_000L);
        ROLLS_MU_PER_ROLL = BUILDER
                .comment("MU one roll of one specimen takes from the hub's store; scales with the output.")
                .defineInRange("muPerRoll", CONFIG.longDefault("rolls.muPerRoll"), 0L, 1L << 30);
        BUILDER.pop();
    }

    private FarmsServerConfig() {
    }

    private static IntSupplier[] mixerTier(String tier, String item) {
        return new IntSupplier[]{
                BUILDER.comment(item + " one " + tier + " mixer run uses.").defineInRange(tier + "ItemsPerRun",
                        CONFIG.intDefault("mixer." + tier + "ItemsPerRun"), 1, 64),
                BUILDER.comment("Water one " + tier + " mixer run uses, in mB; at most the tank capacity.")
                        .defineInRange(tier + "WaterPerRun", CONFIG.intDefault("mixer." + tier + "WaterPerRun"), 1,
                                1_000_000),
                BUILDER.comment("Medium one " + tier + " mixer run makes, in mB; at most the tank capacity.")
                        .defineInRange(tier + "MediumPerRun", CONFIG.intDefault("mixer." + tier + "MediumPerRun"), 1,
                                1_000_000),
                BUILDER.comment("Ticks one " + tier + " mixer run takes.").defineInRange(tier + "DurationTicks",
                        CONFIG.intDefault("mixer." + tier + "DurationTicks"), 1, 1_000_000),
                BUILDER.comment("MU the mixer draws each tick of an " + tier + " run.").defineInRange(
                        tier + "MuPerTick", CONFIG.intDefault("mixer." + tier + "MuPerTick"), 0, 1_000_000)};
    }

    /** MU per sample ({@code sampler.muPerSample}); the preset default while no server config is loaded. */
    public static long samplerMuPerSample() {
        return loadedOr(SAMPLER_MU_PER_SAMPLE, "sampler.muPerSample");
    }

    /** The sampler's capacity in MU ({@code sampler.capacityMu}); the preset default while none is loaded. */
    public static long samplerCapacityMu() {
        return loadedOr(SAMPLER_CAPACITY_MU, "sampler.capacityMu");
    }

    /** Extra reach of range upgrade {@code tier} (1 to 3) in percent ({@code sampler.rangeBonusTier<n>}). */
    public static int samplerRangeBonusPercent(int tier) {
        return loadedInt(SAMPLER_RANGE_BONUS[tier - 1], "sampler.rangeBonusTier" + tier);
    }

    /** Scan speed of speed upgrade {@code tier} (1 to 3) in percent ({@code sampler.scanSpeedTier<n>}). */
    public static int samplerScanSpeedPercent(int tier) {
        return loadedInt(SAMPLER_SCAN_SPEED[tier - 1], "sampler.scanSpeedTier" + tier);
    }

    /** The lab hub's tank capacity in mB ({@code hub.tankCapacity}); the preset default while none is loaded. */
    public static int hubTankCapacity() {
        return loadedInt(HUB_TANK_CAPACITY, "hub.tankCapacity");
    }

    /** MU the lab hub stores ({@code hub.energyCapacity}); the preset default while none is loaded. */
    public static long hubEnergyCapacity() {
        return loadedOr(HUB_ENERGY_CAPACITY, "hub.energyCapacity");
    }

    /** MU per burn tick of the hub's fuel slot ({@code hub.fuelMuPerTick}); the preset default while none is loaded. */
    public static long hubFuelMuPerTick() {
        return loadedOr(HUB_FUEL_MU_PER_TICK, "hub.fuelMuPerTick");
    }

    /**
     * MU per tick the hub charges its sampler with ({@code hub.samplerChargeMuPerTick}); the preset default while none
     * is loaded.
     */
    public static long hubSamplerChargeMuPerTick() {
        return loadedOr(HUB_SAMPLER_CHARGE_MU_PER_TICK, "hub.samplerChargeMuPerTick");
    }

    /** The small canister's capacity in mB ({@code canister.smallMb}); the preset default while none is loaded. */
    public static int canisterSmallMb() {
        return loadedInt(CANISTER_SMALL, "canister.smallMb");
    }

    /** The medium canister's capacity in mB ({@code canister.mediumMb}); the preset default while none is loaded. */
    public static int canisterMediumMb() {
        return loadedInt(CANISTER_MEDIUM, "canister.mediumMb");
    }

    /** The large canister's capacity in mB ({@code canister.largeMb}); the preset default while none is loaded. */
    public static int canisterLargeMb() {
        return loadedInt(CANISTER_LARGE, "canister.largeMb");
    }

    /** Capacity of each mixer tank in mB ({@code mixer.tankCapacity}); the preset default while none is loaded. */
    public static int mixerTankCapacity() {
        return loadedInt(MIXER_TANK_CAPACITY, "mixer.tankCapacity");
    }

    /**
     * The mixer's numbers for {@code tier}'s recipes: the {@code mixer.*PerRun}, {@code durationTicks} and
     * {@code muPerTick} values for basic, the {@code mixer.enriched*} and {@code mixer.advanced*} ones for the others.
     */
    public static MixerNumbers mixerNumbers(MediumTier tier) {
        if (tier == MediumTier.BASIC) {
            return new MixerNumbers(loadedInt(MIXER_BONE_MEAL, "mixer.boneMealPerRun"),
                    loadedInt(MIXER_WATER, "mixer.waterPerRun"), loadedInt(MIXER_MEDIUM, "mixer.mediumPerRun"),
                    loadedInt(MIXER_DURATION, "mixer.durationTicks"), loadedInt(MIXER_MU_PER_TICK, "mixer.muPerTick"));
        }
        String name = tier == MediumTier.ENRICHED ? "enriched" : "advanced";
        IntSupplier[] v = MIXER_TIERS[tier == MediumTier.ENRICHED ? 0 : 1];
        return new MixerNumbers(loadedInt(v[0], "mixer." + name + "ItemsPerRun"),
                loadedInt(v[1], "mixer." + name + "WaterPerRun"), loadedInt(v[2], "mixer." + name + "MediumPerRun"),
                loadedInt(v[3], "mixer." + name + "DurationTicks"), loadedInt(v[4], "mixer." + name + "MuPerTick"));
    }

    /** Ticks between a lab's rolls ({@code rolls.cycleTicks}); the preset default while none is loaded. */
    public static int rollsCycleTicks() {
        return loadedInt(ROLLS_CYCLE_TICKS, "rolls.cycleTicks");
    }

    /**
     * mB of nutrient per roll of one specimen ({@code rolls.nutrientPerRoll}); the preset default while none is loaded.
     */
    public static long rollsNutrientPerRoll() {
        return loadedOr(ROLLS_NUTRIENT_PER_ROLL, "rolls.nutrientPerRoll");
    }

    /** MU per roll of one specimen ({@code rolls.muPerRoll}); the preset default while none is loaded. */
    public static long rollsMuPerRoll() {
        return loadedOr(ROLLS_MU_PER_ROLL, "rolls.muPerRoll");
    }

    /** Where the built-in presets and the declared values disagree; empty when they agree. */
    public static List<String> presetProblems() {
        return CONFIG.presetProblems();
    }

    /** Registers the file; called once from {@link MaxtechFarms#init()}. */
    public static void register() {
        file = CONFIG.register();
    }

    private static int loadedInt(IntSupplier value, String path) {
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return value.getAsInt();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.intDefault(path);
    }

    private static long loadedOr(LongSupplier value, String path) {
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return value.getAsLong();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.longDefault(path);
    }
}
