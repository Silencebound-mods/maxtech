package dev.silencebound.maxtech.farms.config;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.lab.VirtualKills;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.breeding.Breeding;
import dev.silencebound.maxtech.farms.mixer.MixerNumbers;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.lib.api.config.ConfigBuilder;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.Configs;
import dev.silencebound.maxtech.lib.api.config.PresetConfig;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.jetbrains.annotations.VisibleForTesting;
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
    private static final IntSupplier SAMPLER_VIALS_PER_CRAFT;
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
    private static final IntSupplier BIO_FORGE_SMELT_TICKS;
    private static final IntSupplier BIO_FORGE_BIOMASS_BURN_TICKS;
    private static final IntSupplier MINERALS_CYCLE_TICKS;
    private static final LongSupplier MINERALS_NUTRIENT_PER_CYCLE;
    private static final LongSupplier MINERALS_MU_PER_CYCLE;
    private static final IntSupplier MINERALS_CRYSTAL_SUCCESS_PERCENT;
    private static final IntSupplier CROPS_CROP_CYCLE_TICKS;
    private static final IntSupplier CROPS_TREE_CYCLE_TICKS;
    private static final LongSupplier CROPS_NUTRIENT_PER_CYCLE;
    private static final LongSupplier CROPS_MU_PER_CYCLE;
    private static final IntSupplier CROPS_MAX_PLOTS_PER_RACK;
    private static final IntSupplier CROPS_MAX_LAYERS_PER_RACK;
    private static final IntSupplier CROPS_MAX_ZONES_PER_RACK;
    private static final IntSupplier CROPS_MAX_AISLE_WIDTH;
    private static final IntSupplier ANIMALS_CYCLE_TICKS;
    private static final LongSupplier ANIMALS_NUTRIENT_PER_CYCLE;
    private static final LongSupplier ANIMALS_MU_PER_CYCLE;
    private static final IntSupplier ANIMALS_MAX_STALLS_PER_ROW;
    private static final IntSupplier ANIMALS_MAX_LAYERS_PER_ROW;
    private static final IntSupplier ANIMALS_MAX_ZONES_PER_ROW;
    private static final IntSupplier ANIMALS_MAX_AISLE_WIDTH;
    private static final IntSupplier ANIMALS_ROW_TANK_MB;
    /**
     * The enriched and the advanced mixer recipes' numbers, as five suppliers each (items, water, medium, ticks, MU).
     */
    private static final IntSupplier[][] MIXER_TIERS = new IntSupplier[2][];
    /** The nucleotide gel recipe's numbers, as five suppliers (items, water, gel, ticks, MU). */
    private static final IntSupplier[] MIXER_GEL;
    private static final LongSupplier ROLLS_NUTRIENT_PER_ROLL;
    private static final LongSupplier ROLLS_MU_PER_ROLL;
    /** Per danger class, by {@link DangerClass#level()} - 1. */
    private static final String[] CYCLE_PATHS = perClass("rolls.cycleTicks", "");
    private static final String[] COST_PATHS = perClass("rolls.costPercent", "");
    private static final String[] SCORE_PATHS = perClass("danger.class", "Score");
    private static final String[] START_PATHS = perClass("success.start", "");
    private static final IntSupplier[] ROLLS_CYCLE_TICKS = new IntSupplier[5];
    private static final IntSupplier[] ROLLS_COST_PERCENT = new IntSupplier[5];
    /** Classes II to V; class I has no cut or start of its own. */
    private static final IntSupplier[] DANGER_SCORES = new IntSupplier[5];
    private static final IntSupplier[] SUCCESS_START = new IntSupplier[5];
    /** Per medium tier, by {@link #mediumIndex}: basic, enriched, advanced. */
    private static final String[] MEDIUM_NAMES = {"basic", "enriched", "advanced"};
    private static final String[] MEDIUM_PATHS = {"danger.basicMaxClass", "danger.enrichedMaxClass",
            "danger.advancedMaxClass"};
    private static final IntSupplier[] MEDIUM_MAX_CLASS = new IntSupplier[3];
    private static final Supplier<String> SUCCESS_CURVE;
    private static final IntSupplier SUCCESS_MAX_PERCENT;
    private static final IntSupplier RATES_BOOST_SPEED;
    private static final IntSupplier RATES_BOOST_NUTRIENT;
    private static final IntSupplier RATES_AUTO_BOOST_ABOVE;
    private static final IntSupplier RATES_AUTO_NORMAL_BELOW;
    private static final Supplier<RateLock> RATES_LOCKED_MODE;
    /** Gel vat speed upgrade tiers 1 to 5 and batch upgrade tiers 1 to 4, by tier - 1. */
    private static final String[] SPEED_PATHS = perTier("upgrades.speedPercentTier", 5);
    private static final String[] BATCH_PATHS = perTier("upgrades.batchKillsTier", 4);
    private static final IntSupplier[] UPGRADES_SPEED = new IntSupplier[5];
    private static final IntSupplier[] UPGRADES_BATCH = new IntSupplier[4];
    private static final IntSupplier UPGRADES_PLAYER_KILL;
    private static final Supplier<VirtualKills.Mode> DROPS_VIRTUAL_KILLS;
    private static final IntSupplier TRAITS_GROWTH_AT_10;
    private static final IntSupplier TRAITS_STRENGTH_AT_10;
    private static final IntSupplier TRAITS_GAIN_AT_10;
    private static final DoubleSupplier TRAITS_LUCKY_MULTIPLIER;
    private static final IntSupplier TRAITS_FRUGAL_EVERY;
    private static final IntSupplier TRAITS_HARDY_SPEED;
    private static final IntSupplier BOOSTERS_CATALYST_I;
    private static final IntSupplier BOOSTERS_CATALYST_II;
    private static final IntSupplier BOOSTERS_CATALYST_III;
    private static final IntSupplier BOOSTERS_CATALYST_CYCLES;
    private static final IntSupplier CLUSTERS_BONUS_PER_BLOCK;
    private static final IntSupplier CLUSTERS_BONUS_MAX;
    private static final IntSupplier LIMITS_MAX_VATS;
    private static final IntSupplier LIMITS_MAX_PLOTS;
    private static final IntSupplier LIMITS_MAX_STALLS;
    private static final IntSupplier VAT_MAX_SIZE;
    private static final IntSupplier BREEDING_TANK_CAPACITY;
    private static final IntSupplier BREEDING_GEL;
    private static final IntSupplier BREEDING_TICKS;
    private static final IntSupplier BREEDING_MU_PER_TICK;
    private static final IntSupplier BREEDING_VALUE_UP;
    private static final IntSupplier BREEDING_TRAIT_BOTH;
    private static final IntSupplier BREEDING_TRAIT_ONE;
    private static final IntSupplier BREEDING_TRAIT_NEW;
    /** The generation cap per open research row, I to III. */
    private static final IntSupplier[] BREEDING_CAPS = new IntSupplier[3];
    private static final IntSupplier LIMITS_MIN_CYCLE_SECONDS;
    private static final DoubleSupplier LIMITS_YIELD_MULTIPLIER;
    private static final BooleanSupplier LIMITS_XP_DROPS;
    private static final IntSupplier LIMITS_XP_CAPACITY;
    private static final BooleanSupplier LIMITS_PLAYER_KILL_DROPS;
    private static final Supplier<ResearchSetting> RESEARCH_MODE;
    private static final DoubleSupplier RESEARCH_COST_MULTIPLIER;
    private static final LongSupplier RESEARCH_POINTS_PER_CYCLE;
    private static final LongSupplier RESEARCH_FIRST_CULTURE_BONUS;
    private static final LongSupplier RESEARCH_MINERALS_POINTS_PER_CYCLE;
    private static final LongSupplier RESEARCH_MINERALS_FIRST_CULTURE_BONUS;
    private static final LongSupplier RESEARCH_CROPS_POINTS_PER_CYCLE;
    private static final LongSupplier RESEARCH_CROPS_FIRST_CULTURE_BONUS;
    private static final LongSupplier RESEARCH_ANIMALS_POINTS_PER_CYCLE;
    private static final LongSupplier RESEARCH_ANIMALS_FIRST_CULTURE_BONUS;
    /** Per ore by {@link FarmsOre#index()}: veins per chunk, vein size, lowest and highest vein centre. */
    private static final IntSupplier[][] WORLDGEN = new IntSupplier[FarmsOre.values().length][4];
    private static final String[][] WORLDGEN_PATHS = new String[FarmsOre.values().length][4];
    /** Per bed ore by {@link FarmsOre#index()} (null for the others): specimen and cluster chance. */
    private static final DoubleSupplier[][] BEDS = new DoubleSupplier[FarmsOre.values().length][];
    private static final String[][] BED_PATHS = new String[FarmsOre.values().length][];
    /** The last parsed {@code success.curve}, with the text it came from. */
    private static volatile ParsedCurve curve = new ParsedCurve("", null);

    private static volatile @Nullable ConfigFile file;
    /** Values GameTests set for a batch, by config path; empty outside tests. */
    private static volatile Map<String, Object> testOverrides = Map.of();
    /** Counts loads, reloads and test override changes, so values derived from the config know when to read again. */
    private static final AtomicInteger GENERATION = new AtomicInteger();
    /** Runs after every load, reload and test override change, on the thread that made it. */
    private static final List<Runnable> CHANGE_LISTENERS = new CopyOnWriteArrayList<>();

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
        SAMPLER_VIALS_PER_CRAFT = BUILDER.comment("Vials one vial recipe makes.").defineInRange("vialsPerCraft",
                CONFIG.intDefault("sampler.vialsPerCraft"), 1, 64);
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
        MIXER_GEL = new IntSupplier[]{
                BUILDER.comment("Nucleotide mix one gel mixer run uses.").defineInRange("gelItemsPerRun",
                        CONFIG.intDefault("mixer.gelItemsPerRun"), 1, 64),
                BUILDER.comment("Water one gel mixer run uses, in mB; at most the tank capacity.")
                        .defineInRange("gelWaterPerRun", CONFIG.intDefault("mixer.gelWaterPerRun"), 1, 1_000_000),
                BUILDER.comment("Nucleotide gel one gel mixer run makes, in mB; at most the tank capacity.")
                        .defineInRange("gelPerRun", CONFIG.intDefault("mixer.gelPerRun"), 1, 1_000_000),
                BUILDER.comment("Ticks one gel mixer run takes.").defineInRange("gelDurationTicks",
                        CONFIG.intDefault("mixer.gelDurationTicks"), 1, 1_000_000),
                BUILDER.comment("MU the mixer draws each tick of a gel run.").defineInRange("gelMuPerTick",
                        CONFIG.intDefault("mixer.gelMuPerTick"), 0, 1_000_000)};
        BUILDER.pop();
        BUILDER.push("bioForge");
        BIO_FORGE_SMELT_TICKS = BUILDER.comment("Ticks one bio-forge smelt takes (an alloy or raw cinderite).")
                .defineInRange("smeltTicks", CONFIG.intDefault("bioForge.smeltTicks"), 1, 1_000_000);
        BIO_FORGE_BIOMASS_BURN_TICKS = BUILDER
                .comment("Ticks one biomass burns as bio-forge fuel; the default lasts four smelts.")
                .defineInRange("biomassBurnTicks", CONFIG.intDefault("bioForge.biomassBurnTicks"), 1, 1_000_000);
        BUILDER.pop();
        BUILDER.push("minerals");
        MINERALS_CYCLE_TICKS = BUILDER.comment("Ticks between two cycles of a mineral vat's culture.")
                .defineInRange("cycleTicks", CONFIG.intDefault("minerals.cycleTicks"), 20, 72_000);
        MINERALS_NUTRIENT_PER_CYCLE = BUILDER
                .comment("Nutrient one mineral vat cycle takes from the hub's tank, in mB; scales with batch cards.")
                .defineInRange("nutrientPerCycle", CONFIG.longDefault("minerals.nutrientPerCycle"), 0L, 1_000_000L);
        MINERALS_MU_PER_CYCLE = BUILDER
                .comment("MU one mineral vat cycle takes from the hub's store; scales with batch cards.")
                .defineInRange("muPerCycle", CONFIG.longDefault("minerals.muPerCycle"), 0L, 1L << 30);
        MINERALS_CRYSTAL_SUCCESS_PERCENT = BUILDER.comment(
                "Chance in percent that a crystal seed's cycle in a mineral vat succeeds; fixed, seeds have no stability.")
                .defineInRange("crystalSuccessPercent", CONFIG.intDefault("minerals.crystalSuccessPercent"), 0, 100);
        BUILDER.pop();
        BUILDER.push("crops");
        CROPS_CROP_CYCLE_TICKS = BUILDER.comment("Ticks between two cycles of a soil rack plot holding a crop.")
                .defineInRange("cropCycleTicks", CONFIG.intDefault("crops.cropCycleTicks"), 20, 72_000);
        CROPS_TREE_CYCLE_TICKS = BUILDER
                .comment("Ticks between two cycles of a soil rack plot holding a sapling; one cycle yields one tree.")
                .defineInRange("treeCycleTicks", CONFIG.intDefault("crops.treeCycleTicks"), 20, 72_000);
        CROPS_NUTRIENT_PER_CYCLE = BUILDER
                .comment("Nutrient one soil rack plot cycle takes from the hub's tank, in mB; scales with batch cards.")
                .defineInRange("nutrientPerCycle", CONFIG.longDefault("crops.nutrientPerCycle"), 0L, 1_000_000L);
        CROPS_MU_PER_CYCLE = BUILDER
                .comment("MU one soil rack plot cycle takes from the hub's store; scales with batch cards.")
                .defineInRange("muPerCycle", CONFIG.longDefault("crops.muPerCycle"), 0L, 1L << 30);
        CROPS_MAX_PLOTS_PER_RACK = BUILDER
                .comment("Most soil trays (plots) one soil rack may have; a larger rack does not form.")
                .defineInRange("maxPlotsPerRack", CONFIG.intDefault("crops.maxPlotsPerRack"), 1, 4096);
        CROPS_MAX_LAYERS_PER_RACK = BUILDER
                .comment("Most tray layers one soil rack may have, a layer every two blocks; a taller rack does not"
                        + " form.")
                .defineInRange("maxLayersPerRack", CONFIG.intDefault("crops.maxLayersPerRack"), 1, 64);
        CROPS_MAX_ZONES_PER_RACK = BUILDER
                .comment("Most zones (named groups of plots with one specimen and rate) one soil rack may have.")
                .defineInRange("maxZonesPerRack", CONFIG.intDefault("crops.maxZonesPerRack"), 1, 31);
        CROPS_MAX_AISLE_WIDTH = BUILDER
                .comment("Widest aisle, in blocks, between two soil trays of one layer that still joins them into one"
                        + " rack; the frame is drawn over it, so at most 2. A change reaches a rack's look when a block next to it"
                        + " changes.")
                .defineInRange("maxAisleWidth", CONFIG.intDefault("crops.maxAisleWidth"), 0, 2);
        BUILDER.pop();
        BUILDER.push("animals");
        ANIMALS_CYCLE_TICKS = BUILDER.comment("Ticks between two cycles of a stall holding an animal.")
                .defineInRange("cycleTicks", CONFIG.intDefault("animals.cycleTicks"), 20, 72_000);
        ANIMALS_NUTRIENT_PER_CYCLE = BUILDER
                .comment("Nutrient one stall cycle takes from the hub's tank, in mB; scales with batch cards.")
                .defineInRange("nutrientPerCycle", CONFIG.longDefault("animals.nutrientPerCycle"), 0L, 1_000_000L);
        ANIMALS_MU_PER_CYCLE = BUILDER
                .comment("MU one stall cycle takes from the hub's store; scales with batch cards.")
                .defineInRange("muPerCycle", CONFIG.longDefault("animals.muPerCycle"), 0L, 1L << 30);
        ANIMALS_MAX_STALLS_PER_ROW = BUILDER
                .comment("Most stalls one stall row may have, both rows together; a larger row does not form.")
                .defineInRange("maxStallsPerRow", CONFIG.intDefault("animals.maxStallsPerRow"), 1, 4096);
        ANIMALS_MAX_LAYERS_PER_ROW = BUILDER
                .comment("Most stall layers one stall row may have, a layer every two blocks; a taller row does not"
                        + " form.")
                .defineInRange("maxLayersPerRow", CONFIG.intDefault("animals.maxLayersPerRow"), 1, 64);
        ANIMALS_MAX_ZONES_PER_ROW = BUILDER
                .comment("Most zones (named groups of stalls with one specimen and rate) one stall row may have.")
                .defineInRange("maxZonesPerRow", CONFIG.intDefault("animals.maxZonesPerRow"), 1, 31);
        ANIMALS_MAX_AISLE_WIDTH = BUILDER
                .comment("Widest aisle, in blocks, between two stalls that still joins them into one stall row.")
                .defineInRange("maxAisleWidth", CONFIG.intDefault("animals.maxAisleWidth"), 0, 2);
        ANIMALS_ROW_TANK_MB = BUILDER
                .comment("Capacity in mB of each of a stall row's two output tanks (milk, honey ...).")
                .defineInRange("rowTankMb", CONFIG.intDefault("animals.rowTankMb"), 1000, 1_000_000);
        BUILDER.pop();
        BUILDER.push("rolls");
        ROLLS_NUTRIENT_PER_ROLL = BUILDER
                .comment("Nutrient one roll of one specimen takes from the hub's tank, in mB; scales with the output.")
                .defineInRange("nutrientPerRoll", CONFIG.longDefault("rolls.nutrientPerRoll"), 0L, 1_000_000L);
        ROLLS_MU_PER_ROLL = BUILDER
                .comment("MU one roll of one specimen takes from the hub's store; scales with the output.")
                .defineInRange("muPerRoll", CONFIG.longDefault("rolls.muPerRoll"), 0L, 1L << 30);
        for (DangerClass danger : DangerClass.values()) {
            String name = danger.name();
            ROLLS_CYCLE_TICKS[danger.level() - 1] = BUILDER
                    .comment("Ticks between two rolls of a class " + name + " specimen." + placeholder(danger))
                    .defineInRange("cycleTicks" + name, CONFIG.intDefault(CYCLE_PATHS[danger.level() - 1]), 20, 72_000);
        }
        for (DangerClass danger : DangerClass.values()) {
            String name = danger.name();
            ROLLS_COST_PERCENT[danger.level() - 1] = BUILDER
                    .comment("Nutrient and MU per roll of a class " + name + " specimen, in percent of the base cost."
                            + placeholder(danger))
                    .defineInRange("costPercent" + name, CONFIG.intDefault(COST_PATHS[danger.level() - 1]), 0, 100_000);
        }
        BUILDER.pop();
        BUILDER.push("danger");
        for (DangerClass danger : DangerClass.values()) {
            if (danger != DangerClass.I) {
                String name = danger.name();
                DANGER_SCORES[danger.level() - 1] = BUILDER
                        .comment("Lowest danger score (health + 2 x attack + 3 x armour) of a class " + name
                                + " mob; tags override it.")
                        .defineInRange("class" + name + "Score", CONFIG.intDefault(SCORE_PATHS[danger.level() - 1]), 0,
                                1_000_000);
            }
        }
        for (MediumTier tier : MediumTier.values()) {
            int index = mediumIndex(tier);
            String name = MEDIUM_NAMES[index];
            MEDIUM_MAX_CLASS[index] = BUILDER
                    .comment("Highest danger class (1 for I to 5 for V) a lab cultures with " + name
                            + " medium in its hub's tank.")
                    .defineInRange(name + "MaxClass", CONFIG.intDefault("danger." + name + "MaxClass"), 1, 5);
        }
        BUILDER.pop();
        BUILDER.push("success");
        SUCCESS_CURVE = BUILDER.comment(
                "Chance a class I specimen's cycle succeeds, by stability: stability=percent pairs, linear between.")
                .define("curve", CONFIG.stringDefault("success.curve"), SuccessCurve::isValid);
        SUCCESS_MAX_PERCENT = BUILDER.comment("Highest chance in percent a cycle can have.").defineInRange("maxPercent",
                CONFIG.intDefault("success.maxPercent"), 0, 100);
        for (DangerClass danger : DangerClass.values()) {
            if (danger != DangerClass.I) {
                String name = danger.name();
                SUCCESS_START[danger.level() - 1] = BUILDER
                        .comment("Chance in percent of a stability 1 class " + name
                                + " specimen; the curve shifts by its distance to the curve's first point.")
                        .defineInRange("start" + name, CONFIG.intDefault(START_PATHS[danger.level() - 1]), 0, 100);
            }
        }
        BUILDER.pop();
        BUILDER.push("rates");
        RATES_BOOST_SPEED = BUILDER
                .comment("How fast a boosted gel vat cycles, in percent of the normal rate; 200 halves the cycle time.")
                .defineInRange("boostSpeedPercent", CONFIG.intDefault("rates.boostSpeedPercent"), 100, 10_000);
        RATES_BOOST_NUTRIENT = BUILDER
                .comment("Nutrient a boosted cycle takes, in percent of a normal cycle's; MU per cycle is unchanged.")
                .defineInRange("boostNutrientPercent", CONFIG.intDefault("rates.boostNutrientPercent"), 0, 100_000);
        RATES_AUTO_BOOST_ABOVE = BUILDER.comment("Hub tank fill in percent above which a gel vat on Auto boosts.")
                .defineInRange("autoBoostAbovePercent", CONFIG.intDefault("rates.autoBoostAbovePercent"), 0, 100);
        RATES_AUTO_NORMAL_BELOW = BUILDER
                .comment("Hub tank fill in percent below which a gel vat on Auto runs at the normal rate; in between it"
                        + " keeps its last rate.")
                .defineInRange("autoNormalBelowPercent", CONFIG.intDefault("rates.autoNormalBelowPercent"), 0, 100);
        RATES_LOCKED_MODE = BUILDER
                .comment("Runs every gel vat at one rate and hides the rate switch: off (players choose), normal,"
                        + " boost or auto.")
                .defineEnum("lockedMode", CONFIG.enumDefault("rates.lockedMode", RateLock.class));
        BUILDER.pop();
        BUILDER.push("upgrades");
        for (int tier = 1; tier <= UPGRADES_SPEED.length; tier++) {
            UPGRADES_SPEED[tier - 1] = BUILDER
                    .comment("Cycle speed of gel vat speed upgrade " + tier
                            + ", in percent of the normal rate; 200 halves the cycle time.")
                    .defineInRange("speedPercentTier" + tier, CONFIG.intDefault(SPEED_PATHS[tier - 1]), 100, 100_000);
        }
        for (int tier = 1; tier <= UPGRADES_BATCH.length; tier++) {
            UPGRADES_BATCH[tier - 1] = BUILDER.comment(
                    "Kills per cycle of gel vat batch upgrade " + tier + "; nutrient and MU per cycle scale with them.")
                    .defineInRange("batchKillsTier" + tier, CONFIG.intDefault(BATCH_PATHS[tier - 1]), 1,
                            CycleNumbers.MAX_KILLS);
        }
        UPGRADES_PLAYER_KILL = BUILDER.comment(
                "Chance in percent per kill that each player-kill drop (item tag maxtech_farms:player_kill_drops,"
                        + " skulls and heads by default) comes, per player-kill upgrade in a gel vat; the cards add up to"
                        + " at most " + CycleNumbers.PLAYER_KILL_CAP + ". Drops that need something about the killer"
                        + " (a creeper's discs) need a catalyst instead.")
                .defineInRange("playerKillPercent", CONFIG.intDefault("upgrades.playerKillPercent"), 0,
                        CycleNumbers.PLAYER_KILL_CAP);
        BUILDER.pop();
        BUILDER.push("drops");
        DROPS_VIRTUAL_KILLS = BUILDER
                .comment("When a gel vat kills its mob virtually to catch drops added in code: off, empty_tables (only"
                        + " mobs whose loot table is empty or missing) or every_roll. A virtual kill fires death and drop"
                        + " events that other mods see, and every_roll does it on every roll, which is slow.")
                .defineEnum("virtualKills", CONFIG.enumDefault("drops.virtualKills", VirtualKills.Mode.class));
        BUILDER.pop();
        BUILDER.push("traits");
        TRAITS_GROWTH_AT_10 = BUILDER
                .comment(
                        "Cycle time of a specimen with Growth 10, in percent of the base; linear from 100 at Growth 1.")
                .defineInRange("growthPercentAt10", CONFIG.intDefault("traits.growthPercentAt10"), 1, 100);
        TRAITS_STRENGTH_AT_10 = BUILDER
                .comment("Nutrient and MU per cycle of a specimen with Strength 10, in percent of the base; linear"
                        + " from 100 at Strength 1.")
                .defineInRange("strengthPercentAt10", CONFIG.intDefault("traits.strengthPercentAt10"), 0, 100);
        TRAITS_GAIN_AT_10 = BUILDER
                .comment("Chance in percent that each roll of a successful cycle of a specimen with Gain 10 rolls once"
                        + " more; linear from 0 at Gain 1.")
                .defineInRange("gainPercentAt10", CONFIG.intDefault("traits.gainPercentAt10"), 0, 100);
        TRAITS_LUCKY_MULTIPLIER = BUILDER
                .comment("Lucky specimens roll drops whose chance is under 10 percent at this many times the chance.")
                .defineInRange("luckyMultiplier", CONFIG.doubleDefault("traits.luckyMultiplier"), 1.0, 10.0);
        TRAITS_FRUGAL_EVERY = BUILDER.comment("One cycle in this many of a Frugal specimen uses no nutrient.")
                .defineInRange("frugalEvery", CONFIG.intDefault("traits.frugalEvery"), 2, 1000);
        TRAITS_HARDY_SPEED = BUILDER
                .comment("Speed in percent of a Hardy specimen's cycles while the hub's tank cannot pay its nutrient;"
                        + " such a cycle takes MU only.")
                .defineInRange("hardySpeedPercent", CONFIG.intDefault("traits.hardySpeedPercent"), 1, 100);
        BUILDER.pop();
        BUILDER.push("boosters");
        BOOSTERS_CATALYST_I = BUILDER
                .comment("Chance in percent that a drop needing a killer (a creeper's discs) rolls as if its killer"
                        + " condition held, with a catalyst I in the block's catalyst slot.")
                .defineInRange("catalystPercentI", CONFIG.intDefault("boosters.catalystPercentI"), 0, 100);
        BOOSTERS_CATALYST_II = BUILDER.comment("The same chance in percent with a catalyst II.")
                .defineInRange("catalystPercentII", CONFIG.intDefault("boosters.catalystPercentII"), 0, 100);
        BOOSTERS_CATALYST_III = BUILDER.comment("The same chance in percent with a catalyst III.")
                .defineInRange("catalystPercentIII", CONFIG.intDefault("boosters.catalystPercentIII"), 0, 100);
        BOOSTERS_CATALYST_CYCLES = BUILDER
                .comment("Successful cycles one catalyst lasts, counting only cycles whose loot it opened something"
                        + " in; a used-up catalyst is gone.")
                .defineInRange("catalystCycles", CONFIG.intDefault("boosters.catalystCycles"), 1, 100000);
        BUILDER.pop();
        BUILDER.push("clusters");
        CLUSTERS_BONUS_PER_BLOCK = BUILDER
                .comment("Yield bonus in percent per mineral vat of a cluster after the first (touching mineral vats"
                        + " share their slots and one tube).")
                .defineInRange("bonusPercentPerBlock", CONFIG.intDefault("clusters.bonusPercentPerBlock"), 0, 100);
        CLUSTERS_BONUS_MAX = BUILDER.comment("Most yield bonus in percent a cluster gives, however large.")
                .defineInRange("bonusMaxPercent", CONFIG.intDefault("clusters.bonusMaxPercent"), 0, 1000);
        BUILDER.pop();
        BUILDER.push("limits");
        LIMITS_MAX_VATS = BUILDER
                .comment("Server limit, off at 0: most gel vats one lab rolls; further vats show that the lab is full.")
                .defineInRange("maxVatsPerLab", CONFIG.intDefault("limits.maxVatsPerLab"), 0, 100_000);
        LIMITS_MAX_PLOTS = BUILDER.comment(
                "Server limit, off at 0: most soil rack plots one lab rolls, all racks together; further plots show that"
                        + " the lab is full. Gel and mineral vats count against maxVatsPerLab instead.")
                .defineInRange("maxPlotsPerLab", CONFIG.intDefault("limits.maxPlotsPerLab"), 0, 100_000);
        LIMITS_MAX_STALLS = BUILDER.comment(
                "Server limit, off at 0: most stalls one lab rolls, all stall rows together; further stalls show that"
                        + " the lab is full.")
                .defineInRange("maxStallsPerLab", CONFIG.intDefault("limits.maxStallsPerLab"), 0, 100_000);
        LIMITS_MIN_CYCLE_SECONDS = BUILDER
                .comment("Server limit, off at 0: shortest gel vat cycle in seconds, whatever the upgrades and Boost.")
                .defineInRange("minCycleSeconds", CONFIG.intDefault("limits.minCycleSeconds"), 0, 3600);
        LIMITS_YIELD_MULTIPLIER = BUILDER
                .comment("Multiplies the kills of every successful cycle, so its drops; the cost stays the same. A"
                        + " fraction is a chance of one more kill.")
                .defineInRange("yieldMultiplier", CONFIG.doubleDefault("limits.yieldMultiplier"), 0.0, 16.0);
        LIMITS_XP_DROPS = BUILDER.comment("Whether gel vat kills give the mob's vanilla experience, stored in the lab"
                + " hub until a player takes it (sneak and use the hub with an empty hand); the yield limits apply to"
                + " it too.").define("xpDrops", CONFIG.booleanDefault("limits.xpDrops"));
        LIMITS_XP_CAPACITY = BUILDER
                .comment("Experience points one lab hub stores; more is lost. 1395 is levels 0 to 30.")
                .defineInRange("xpCapacity", CONFIG.intDefault("limits.xpCapacity"), 0, 1_000_000_000);
        LIMITS_PLAYER_KILL_DROPS = BUILDER
                .comment("Whether player-kill upgrades work; off, gel vats never roll player-kill drops.")
                .define("playerKillDrops", CONFIG.booleanDefault("limits.playerKillDrops"));
        BUILDER.pop();
        BUILDER.push("vat");
        VAT_MAX_SIZE = BUILDER.comment("Most blocks a gel vat's cage has per side. A vat is the size of its mob,"
                + " rounded up, its width to an odd number (1, 3, 5): the model's size for vanilla mobs whose model is"
                + " bigger than their hitbox (Farms' entity type tags maxtech_farms:vat_size/<w>x<w>x<h>, a cow is"
                + " 3x3x2), the hitbox for the rest. Packs size other mods' mobs by adding them to those tags. A mob"
                + " bigger than this needs a shrink card in its vat, which shrinks it evenly until its largest side"
                + " fits.").defineInRange("maxSize", CONFIG.intDefault("vat.maxSize"), 1, 16);
        BUILDER.pop();
        BUILDER.push("breeding");
        BREEDING_TANK_CAPACITY = BUILDER.comment("Nucleotide gel the Gene Bridge's tank holds, in mB.")
                .defineInRange("tankCapacity", CONFIG.intDefault("breeding.tankCapacity"), 1000, 1_000_000);
        BREEDING_GEL = BUILDER.comment("Nucleotide gel one offspring uses, in mB; at most the tank capacity.")
                .defineInRange("gelPerOffspring", CONFIG.intDefault("breeding.gelPerOffspring"), 0, 1_000_000);
        BREEDING_TICKS = BUILDER.comment("Ticks the Gene Bridge takes for one offspring (20 ticks are a second).")
                .defineInRange("ticksPerOffspring", CONFIG.intDefault("breeding.ticksPerOffspring"), 1, 1_000_000);
        BREEDING_MU_PER_TICK = BUILDER.comment("MU the Gene Bridge draws from the lab hub each tick of a run.")
                .defineInRange("muPerTick", CONFIG.intDefault("breeding.muPerTick"), 0, 1_000_000);
        BREEDING_VALUE_UP = BUILDER
                .comment("Chance in percent that an offspring's Growth, Gain or Strength is one"
                        + " above the parents' average (rounded down), each value on its own.")
                .defineInRange("valueUpPercent", CONFIG.intDefault("breeding.valueUpPercent"), 0, 100);
        BREEDING_TRAIT_BOTH = BUILDER
                .comment("Chance in percent that an offspring inherits a trait both parents carry.")
                .defineInRange("traitBothPercent", CONFIG.intDefault("breeding.traitBothPercent"), 0, 100);
        BREEDING_TRAIT_ONE = BUILDER.comment("Chance in percent that an offspring inherits a trait one parent carries.")
                .defineInRange("traitOnePercent", CONFIG.intDefault("breeding.traitOnePercent"), 0, 100);
        BREEDING_TRAIT_NEW = BUILDER.comment("Chance in percent that an offspring gets a trait neither parent carries.")
                .defineInRange("traitNewPercent", CONFIG.intDefault("breeding.traitNewPercent"), 0, 100);
        for (int row = 1; row <= BREEDING_CAPS.length; row++) {
            BREEDING_CAPS[row - 1] = BUILDER.comment("Highest offspring generation while row " + row
                    + " is the highest open row of the" + " specimen's research tab.").defineInRange(
                            "generationCapTier" + row, CONFIG.intDefault("breeding.generationCapTier" + row), 1, 10);
        }
        BUILDER.pop();
        BUILDER.push("research");
        RESEARCH_MODE = BUILDER
                .comment("How research gates Farms: tree (every cell of the grid is researched on its own), milestones"
                        + " (only the rows gate: every cell of a row is free once the row's milestone is reached) or off"
                        + " (everything is open, nothing earns points). /maxtech research grant, revoke and reset work in"
                        + " every mode and ignore what a cell requires. To open single entries for everyone, override"
                        + " their file in a data pack with \"enabled\": false; their unlocks are then open for all.")
                .defineEnum("mode", CONFIG.enumDefault("research.mode", ResearchSetting.class));
        RESEARCH_COST_MULTIPLIER = BUILDER
                .comment("Multiplies every research cost: points cells, bench inputs, MU and medium, and the cycle and"
                        + " mob targets of the row milestones. 1.0 is the shipped tree, 2.0 costs twice as much, 0.5"
                        + " half. Times of bench runs are not scaled.")
                .defineInRange("costMultiplier", CONFIG.doubleDefault("research.costMultiplier"), 0.01, 100.0);
        RESEARCH_POINTS_PER_CYCLE = BUILDER
                .comment("Research points a gel vat's successful cycle gives its owner's team, per danger class level"
                        + " (class III gives three times this). A batch upgrade does not multiply them. 0 turns the"
                        + " income off; points then come only from the first-culture bonus.")
                .defineInRange("pointsPerCycle", CONFIG.longDefault("research.pointsPerCycle"), 0L, 1_000_000L);
        RESEARCH_FIRST_CULTURE_BONUS = BUILDER
                .comment("Research points a team gets once per mob, for its first successful cycle of that mob. The"
                        + " default is about an hour of one class I vat; 0 turns the bonus off.")
                .defineInRange("firstCultureBonus", CONFIG.longDefault("research.firstCultureBonus"), 0L,
                        1_000_000_000L);
        BUILDER.push("minerals");
        RESEARCH_MINERALS_POINTS_PER_CYCLE = BUILDER
                .comment("Research points a mineral vat's successful cycle gives its owner's team, per medium tier its"
                        + " culture needs (basic 1, enriched 2, advanced 3; a crystal seed 1). A batch upgrade does not"
                        + " multiply them. 0 turns the income off.")
                .defineInRange("pointsPerCycle", CONFIG.longDefault("research.minerals.pointsPerCycle"), 0L,
                        1_000_000L);
        RESEARCH_MINERALS_FIRST_CULTURE_BONUS = BUILDER
                .comment("Research points a team gets once per mineral (a crystal seed counts as one), for its first"
                        + " successful cycle of it. The default is about an hour of one basic mineral vat; 0 turns the"
                        + " bonus off.")
                .defineInRange("firstCultureBonus", CONFIG.longDefault("research.minerals.firstCultureBonus"), 0L,
                        1_000_000_000L);
        BUILDER.pop();
        BUILDER.push("crops");
        RESEARCH_CROPS_POINTS_PER_CYCLE = BUILDER
                .comment("Research points a soil rack plot's successful cycle gives the rack owner's team, per medium"
                        + " tier its plant needs (basic 1, enriched 2, advanced 3). A batch upgrade does not multiply"
                        + " them. 0 turns the income off.")
                .defineInRange("pointsPerCycle", CONFIG.longDefault("research.crops.pointsPerCycle"), 0L, 1_000_000L);
        RESEARCH_CROPS_FIRST_CULTURE_BONUS = BUILDER
                .comment("Research points a team gets once per crop or sapling, for its first successful cycle of it."
                        + " 0 turns the bonus off.")
                .defineInRange("firstCultureBonus", CONFIG.longDefault("research.crops.firstCultureBonus"), 0L,
                        1_000_000_000L);
        BUILDER.pop();
        BUILDER.push("animals");
        RESEARCH_ANIMALS_POINTS_PER_CYCLE = BUILDER
                .comment("Research points a stall's successful cycle gives the row owner's team, per medium tier its"
                        + " animal needs (basic 1, enriched 2, advanced 3). A batch upgrade does not multiply them."
                        + " 0 turns the income off.")
                .defineInRange("pointsPerCycle", CONFIG.longDefault("research.animals.pointsPerCycle"), 0L, 1_000_000L);
        RESEARCH_ANIMALS_FIRST_CULTURE_BONUS = BUILDER
                .comment("Research points a team gets once per animal, for its first successful cycle of it."
                        + " 0 turns the bonus off.")
                .defineInRange("firstCultureBonus", CONFIG.longDefault("research.animals.firstCultureBonus"), 0L,
                        1_000_000_000L);
        BUILDER.pop();
        BUILDER.pop();
        BUILDER.push("worldgen");
        for (FarmsOre ore : FarmsOre.values()) {
            BUILDER.push(ore.configName());
            String prefix = "worldgen." + ore.configName() + ".";
            String[] paths = {prefix + "veinsPerChunk", prefix + "veinSize", prefix + "minY", prefix + "maxY"};
            WORLDGEN_PATHS[ore.index()] = paths;
            IntSupplier[] values = WORLDGEN[ore.index()];
            values[0] = BUILDER
                    .comment("Veins of this ore per chunk; 0 turns its generation off. Read as chunks"
                            + " generate, so a change applies to new chunks only.")
                    .defineInRange("veinsPerChunk", CONFIG.intDefault(paths[0]), 0, 64);
            values[1] = BUILDER.comment("Blocks in one vein, roughly (vanilla's ore vein size; iron is 9).")
                    .defineInRange("veinSize", CONFIG.intDefault(paths[1]), 1, 64);
            values[2] = BUILDER.comment("Lowest height (y) of a vein's centre.").defineInRange("minY",
                    CONFIG.intDefault(paths[2]), -2032, 2031);
            values[3] = BUILDER.comment("Highest height (y) of a vein's centre.").defineInRange("maxY",
                    CONFIG.intDefault(paths[3]), -2032, 2031);
            if (ore.bed()) {
                String[] bedPaths = {prefix + "specimenChance", prefix + "clusterChance"};
                BED_PATHS[ore.index()] = bedPaths;
                BEDS[ore.index()] = new DoubleSupplier[]{BUILDER
                        .comment("Chance that a bed ore with air above it gets a living specimen on top. Placed as"
                                + " chunks generate; 0 turns them off.")
                        .defineInRange("specimenChance", CONFIG.doubleDefault(bedPaths[0]), 0.0, 1.0),
                        BUILDER.comment("Chance that a bed ore next to air gets a crystal cluster or bud on a cave"
                                + " surface within a few blocks. Placed as chunks generate; 0 turns them off.")
                                .defineInRange("clusterChance", CONFIG.doubleDefault(bedPaths[1]), 0.0, 1.0)};
            }
            BUILDER.pop();
        }
        BUILDER.pop();
    }

    /**
     * Chance that an exposed top of the bed ore {@code ore} gets a living specimen
     * ({@code worldgen.<ore>.specimenChance}); 0 for an ore without a bed.
     */
    public static double worldgenSpecimenChance(FarmsOre ore) {
        return bed(ore, 0);
    }

    /**
     * Chance that an exposed bed ore {@code ore} gets a crystal cluster nearby ({@code worldgen.<ore>.clusterChance});
     * 0 for an ore without a bed.
     */
    public static double worldgenClusterChance(FarmsOre ore) {
        return bed(ore, 1);
    }

    private static double bed(FarmsOre ore, int value) {
        DoubleSupplier[] values = BEDS[ore.index()];
        String[] paths = BED_PATHS[ore.index()];
        return values == null || paths == null ? 0.0 : loadedDouble(values[value], paths[value]);
    }

    /** Veins of {@code ore} per chunk ({@code worldgen.<ore>.veinsPerChunk}); 0 is none. */
    public static int worldgenVeins(FarmsOre ore) {
        return worldgen(ore, 0);
    }

    /** Blocks in one vein of {@code ore} ({@code worldgen.<ore>.veinSize}). */
    public static int worldgenVeinSize(FarmsOre ore) {
        return worldgen(ore, 1);
    }

    /** Lowest vein centre of {@code ore} ({@code worldgen.<ore>.minY}). */
    public static int worldgenMinY(FarmsOre ore) {
        return worldgen(ore, 2);
    }

    /** Highest vein centre of {@code ore} ({@code worldgen.<ore>.maxY}). */
    public static int worldgenMaxY(FarmsOre ore) {
        return worldgen(ore, 3);
    }

    private static int worldgen(FarmsOre ore, int value) {
        return loadedInt(WORLDGEN[ore.index()][value], WORLDGEN_PATHS[ore.index()][value]);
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

    /** Vials one vial recipe makes ({@code sampler.vialsPerCraft}); the preset default while none is loaded. */
    public static int samplerVialsPerCraft() {
        return loadedInt(SAMPLER_VIALS_PER_CRAFT, "sampler.vialsPerCraft");
    }

    /** Most blocks per side of a gel vat's cage ({@code vat.maxSize}). */
    public static int vatMaxSize() {
        return loadedInt(VAT_MAX_SIZE, "vat.maxSize");
    }

    /** The default of {@code vat.maxSize}, whatever this game's config says. */
    public static int vatMaxSizeDefault() {
        return CONFIG.intDefault("vat.maxSize");
    }

    /** Nucleotide gel the Gene Bridge's tank holds in mB ({@code breeding.tankCapacity}). */
    public static int breedingTankCapacity() {
        return loadedInt(BREEDING_TANK_CAPACITY, "breeding.tankCapacity");
    }

    /**
     * Nucleotide gel one offspring uses in mB ({@code breeding.gelPerOffspring}), at most
     * {@link #breedingTankCapacity}: a run the tank cannot hold would never start.
     */
    public static int breedingGelPerOffspring() {
        return Math.min(loadedInt(BREEDING_GEL, "breeding.gelPerOffspring"), breedingTankCapacity());
    }

    /** Ticks one offspring takes ({@code breeding.ticksPerOffspring}). */
    public static int breedingTicksPerOffspring() {
        return loadedInt(BREEDING_TICKS, "breeding.ticksPerOffspring");
    }

    /** MU the Gene Bridge draws each tick of a run ({@code breeding.muPerTick}). */
    public static int breedingMuPerTick() {
        return loadedInt(BREEDING_MU_PER_TICK, "breeding.muPerTick");
    }

    /** The breeding chances ({@code breeding.valueUpPercent} and the {@code breeding.trait*Percent} values). */
    public static Breeding.Chances breedingChances() {
        return new Breeding.Chances(loadedInt(BREEDING_VALUE_UP, "breeding.valueUpPercent"),
                loadedInt(BREEDING_TRAIT_BOTH, "breeding.traitBothPercent"),
                loadedInt(BREEDING_TRAIT_ONE, "breeding.traitOnePercent"),
                loadedInt(BREEDING_TRAIT_NEW, "breeding.traitNewPercent"));
    }

    /** The generation cap while {@code row} (1 to 3) is the highest open research row. */
    public static int breedingGenerationCap(int row) {
        int index = Math.max(1, Math.min(BREEDING_CAPS.length, row)) - 1;
        return loadedInt(BREEDING_CAPS[index], "breeding.generationCapTier" + (index + 1));
    }

    /** Most stalls one lab rolls ({@code limits.maxStallsPerLab}); 0 is no limit. */
    public static int limitsMaxStallsPerLab() {
        return loadedInt(LIMITS_MAX_STALLS, "limits.maxStallsPerLab");
    }

    /** Most soil rack plots one lab rolls ({@code limits.maxPlotsPerLab}); 0 is no limit. */
    public static int limitsMaxPlotsPerLab() {
        return loadedInt(LIMITS_MAX_PLOTS, "limits.maxPlotsPerLab");
    }

    /** Most gel vats one lab rolls ({@code limits.maxVatsPerLab}); 0 is no limit. */
    public static int limitsMaxVatsPerLab() {
        return loadedInt(LIMITS_MAX_VATS, "limits.maxVatsPerLab");
    }

    /** Shortest gel vat cycle in ticks ({@code limits.minCycleSeconds} x 20); 0 is no floor. */
    public static int limitsMinCycleTicks() {
        return loadedInt(LIMITS_MIN_CYCLE_SECONDS, "limits.minCycleSeconds") * 20;
    }

    /** What every successful cycle's kills are multiplied by ({@code limits.yieldMultiplier}). */
    public static double limitsYieldMultiplier() {
        return loadedDouble(LIMITS_YIELD_MULTIPLIER, "limits.yieldMultiplier");
    }

    /** Whether gel vat kills give experience ({@code limits.xpDrops}). */
    public static boolean limitsXpDrops() {
        return loadedBoolean(LIMITS_XP_DROPS, "limits.xpDrops");
    }

    /** Experience points one lab hub stores ({@code limits.xpCapacity}). */
    public static int limitsXpCapacity() {
        return loadedInt(LIMITS_XP_CAPACITY, "limits.xpCapacity");
    }

    /** Whether player-kill upgrades work ({@code limits.playerKillDrops}). */
    public static boolean limitsPlayerKillDrops() {
        return loadedBoolean(LIMITS_PLAYER_KILL_DROPS, "limits.playerKillDrops");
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

    /** Ticks one bio-forge smelt takes ({@code bioForge.smeltTicks}); the preset default while none is loaded. */
    public static int bioForgeSmeltTicks() {
        return loadedInt(BIO_FORGE_SMELT_TICKS, "bioForge.smeltTicks");
    }

    /**
     * Ticks one biomass burns in the bio-forge ({@code bioForge.biomassBurnTicks}); the preset default while none is
     * loaded.
     */
    public static int bioForgeBiomassBurnTicks() {
        return loadedInt(BIO_FORGE_BIOMASS_BURN_TICKS, "bioForge.biomassBurnTicks");
    }

    /** Ticks of one mineral vat cycle ({@code minerals.cycleTicks}); the preset default while none is loaded. */
    public static int mineralsCycleTicks() {
        return loadedInt(MINERALS_CYCLE_TICKS, "minerals.cycleTicks");
    }

    /** Nutrient in mB of one mineral vat cycle ({@code minerals.nutrientPerCycle}); the preset default while none. */
    public static long mineralsNutrientPerCycle() {
        return loadedOr(MINERALS_NUTRIENT_PER_CYCLE, "minerals.nutrientPerCycle");
    }

    /** MU of one mineral vat cycle ({@code minerals.muPerCycle}); the preset default while none is loaded. */
    public static long mineralsMuPerCycle() {
        return loadedOr(MINERALS_MU_PER_CYCLE, "minerals.muPerCycle");
    }

    /** Success chance in percent of a crystal seed's cycle ({@code minerals.crystalSuccessPercent}). */
    public static int mineralsCrystalSuccessPercent() {
        return loadedInt(MINERALS_CRYSTAL_SUCCESS_PERCENT, "minerals.crystalSuccessPercent");
    }

    /** Ticks of one crop plot cycle ({@code crops.cropCycleTicks}); the preset default while none is loaded. */
    public static int cropsCropCycleTicks() {
        return loadedInt(CROPS_CROP_CYCLE_TICKS, "crops.cropCycleTicks");
    }

    /** Ticks of one sapling plot cycle ({@code crops.treeCycleTicks}); the preset default while none is loaded. */
    public static int cropsTreeCycleTicks() {
        return loadedInt(CROPS_TREE_CYCLE_TICKS, "crops.treeCycleTicks");
    }

    /** Nutrient in mB of one plot cycle ({@code crops.nutrientPerCycle}); the preset default while none is loaded. */
    public static long cropsNutrientPerCycle() {
        return loadedOr(CROPS_NUTRIENT_PER_CYCLE, "crops.nutrientPerCycle");
    }

    /** MU of one plot cycle ({@code crops.muPerCycle}); the preset default while none is loaded. */
    public static long cropsMuPerCycle() {
        return loadedOr(CROPS_MU_PER_CYCLE, "crops.muPerCycle");
    }

    /** Most plots per soil rack ({@code crops.maxPlotsPerRack}); the preset default while none is loaded. */
    public static int cropsMaxPlotsPerRack() {
        return loadedInt(CROPS_MAX_PLOTS_PER_RACK, "crops.maxPlotsPerRack");
    }

    /** Most tray layers per soil rack ({@code crops.maxLayersPerRack}); the preset default while none is loaded. */
    public static int cropsMaxLayersPerRack() {
        return loadedInt(CROPS_MAX_LAYERS_PER_RACK, "crops.maxLayersPerRack");
    }

    /** Most zones per soil rack ({@code crops.maxZonesPerRack}); the preset default while none is loaded. */
    public static int cropsMaxZonesPerRack() {
        return loadedInt(CROPS_MAX_ZONES_PER_RACK, "crops.maxZonesPerRack");
    }

    /**
     * Widest aisle within one soil rack layer ({@code crops.maxAisleWidth}); the preset default while none is loaded.
     */
    public static int cropsMaxAisleWidth() {
        return loadedInt(CROPS_MAX_AISLE_WIDTH, "crops.maxAisleWidth");
    }

    /** Ticks of one stall cycle ({@code animals.cycleTicks}); the preset default while none is loaded. */
    public static int animalsCycleTicks() {
        return loadedInt(ANIMALS_CYCLE_TICKS, "animals.cycleTicks");
    }

    /**
     * Nutrient in mB of one stall cycle ({@code animals.nutrientPerCycle}); the preset default while none is loaded.
     */
    public static long animalsNutrientPerCycle() {
        return loadedOr(ANIMALS_NUTRIENT_PER_CYCLE, "animals.nutrientPerCycle");
    }

    /** MU of one stall cycle ({@code animals.muPerCycle}); the preset default while none is loaded. */
    public static long animalsMuPerCycle() {
        return loadedOr(ANIMALS_MU_PER_CYCLE, "animals.muPerCycle");
    }

    /** Most stalls per stall row ({@code animals.maxStallsPerRow}); the preset default while none is loaded. */
    public static int animalsMaxStallsPerRow() {
        return loadedInt(ANIMALS_MAX_STALLS_PER_ROW, "animals.maxStallsPerRow");
    }

    /** Most stall layers per stall row ({@code animals.maxLayersPerRow}); the preset default while none is loaded. */
    public static int animalsMaxLayersPerRow() {
        return loadedInt(ANIMALS_MAX_LAYERS_PER_ROW, "animals.maxLayersPerRow");
    }

    /** Most zones per stall row ({@code animals.maxZonesPerRow}); the preset default while none is loaded. */
    public static int animalsMaxZonesPerRow() {
        return loadedInt(ANIMALS_MAX_ZONES_PER_ROW, "animals.maxZonesPerRow");
    }

    /** Widest aisle within a stall row ({@code animals.maxAisleWidth}); the preset default while none is loaded. */
    public static int animalsMaxAisleWidth() {
        return loadedInt(ANIMALS_MAX_AISLE_WIDTH, "animals.maxAisleWidth");
    }

    /**
     * Capacity of each stall row output tank in mB ({@code animals.rowTankMb}); the preset default while none is
     * loaded.
     */
    public static int animalsRowTankMb() {
        return loadedInt(ANIMALS_ROW_TANK_MB, "animals.rowTankMb");
    }

    /** Capacity of each mixer tank in mB ({@code mixer.tankCapacity}); the preset default while none is loaded. */
    public static int mixerTankCapacity() {
        return loadedInt(MIXER_TANK_CAPACITY, "mixer.tankCapacity");
    }

    /** The mixer's numbers for nucleotide gel: the {@code mixer.gel*} values. */
    public static MixerNumbers mixerGelNumbers() {
        return new MixerNumbers(loadedInt(MIXER_GEL[0], "mixer.gelItemsPerRun"),
                loadedInt(MIXER_GEL[1], "mixer.gelWaterPerRun"), loadedInt(MIXER_GEL[2], "mixer.gelPerRun"),
                loadedInt(MIXER_GEL[3], "mixer.gelDurationTicks"), loadedInt(MIXER_GEL[4], "mixer.gelMuPerTick"));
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

    /**
     * Ticks between two rolls of a {@code danger} specimen ({@code rolls.cycleTicksI} to {@code V}); the preset default
     * while none is loaded.
     */
    public static int rollsCycleTicks(DangerClass danger) {
        return loadedInt(ROLLS_CYCLE_TICKS[danger.level() - 1], CYCLE_PATHS[danger.level() - 1]);
    }

    /**
     * A {@code danger} specimen's cost per roll in percent of the base cost ({@code rolls.costPercentI} to {@code V});
     * the preset default while none is loaded.
     */
    public static int rollsCostPercent(DangerClass danger) {
        return loadedInt(ROLLS_COST_PERCENT[danger.level() - 1], COST_PATHS[danger.level() - 1]);
    }

    /** Lowest danger score of class II ({@code danger.classIIScore}); the preset default while none is loaded. */
    public static int dangerClassIIScore() {
        return dangerScore(DangerClass.II);
    }

    /** Lowest danger score of class III ({@code danger.classIIIScore}); the preset default while none is loaded. */
    public static int dangerClassIIIScore() {
        return dangerScore(DangerClass.III);
    }

    /** Lowest danger score of class IV ({@code danger.classIVScore}); the preset default while none is loaded. */
    public static int dangerClassIVScore() {
        return dangerScore(DangerClass.IV);
    }

    /** Lowest danger score of class V ({@code danger.classVScore}); the preset default while none is loaded. */
    public static int dangerClassVScore() {
        return dangerScore(DangerClass.V);
    }

    /**
     * The class I success curve ({@code success.curve}), parsed once per change of the text; the preset default while
     * none is loaded or the text is not a table.
     */
    public static SuccessCurve successCurve() {
        String text = loadedString(SUCCESS_CURVE, "success.curve");
        ParsedCurve last = curve;
        if (last.text().equals(text) && last.curve() != null) {
            return last.curve();
        }
        SuccessCurve parsed = SuccessCurve.parse(text)
                .orElseGet(() -> SuccessCurve.parse(CONFIG.stringDefault("success.curve")).orElseThrow());
        curve = new ParsedCurve(text, parsed);
        return parsed;
    }

    /** The highest chance in percent ({@code success.maxPercent}); the preset default while none is loaded. */
    public static int successMaxPercent() {
        return loadedInt(SUCCESS_MAX_PERCENT, "success.maxPercent");
    }

    /**
     * A stability 1 {@code danger} specimen's chance in percent ({@code success.startII} to {@code V}); for class I the
     * curve's first point. The preset default while none is loaded.
     */
    public static int successStart(DangerClass danger) {
        if (danger == DangerClass.I) {
            return successCurve().basisPoints(1) / 100;
        }
        return loadedInt(SUCCESS_START[danger.level() - 1], START_PATHS[danger.level() - 1]);
    }

    /** A boosted cycle's speed in percent of the normal rate ({@code rates.boostSpeedPercent}). */
    public static int ratesBoostSpeedPercent() {
        return loadedInt(RATES_BOOST_SPEED, "rates.boostSpeedPercent");
    }

    /** A boosted cycle's nutrient in percent of a normal cycle's ({@code rates.boostNutrientPercent}). */
    public static int ratesBoostNutrientPercent() {
        return loadedInt(RATES_BOOST_NUTRIENT, "rates.boostNutrientPercent");
    }

    /** Tank fill in percent above which Auto boosts ({@code rates.autoBoostAbovePercent}). */
    public static int ratesAutoBoostAbovePercent() {
        return loadedInt(RATES_AUTO_BOOST_ABOVE, "rates.autoBoostAbovePercent");
    }

    /** Tank fill in percent below which Auto runs at the normal rate ({@code rates.autoNormalBelowPercent}). */
    public static int ratesAutoNormalBelowPercent() {
        return loadedInt(RATES_AUTO_NORMAL_BELOW, "rates.autoNormalBelowPercent");
    }

    /** The rate every vat runs at with the switch hidden ({@code rates.lockedMode}); {@link RateLock#OFF} for none. */
    public static RateLock ratesLockedMode() {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get("rates.lockedMode") instanceof String overridden) {
            return RateLock.valueOf(overridden.toUpperCase(Locale.ROOT));
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return RATES_LOCKED_MODE.get();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.enumDefault("rates.lockedMode", RateLock.class);
    }

    /** How research gates Farms ({@code research.mode}); the preset default while none is loaded. */
    public static ResearchSetting researchMode() {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get("research.mode") instanceof String overridden) {
            return ResearchSetting.valueOf(overridden.toUpperCase(Locale.ROOT));
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return RESEARCH_MODE.get();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.enumDefault("research.mode", ResearchSetting.class);
    }

    /** The multiplier of every research cost and target ({@code research.costMultiplier}). */
    public static double researchCostMultiplier() {
        return loadedDouble(RESEARCH_COST_MULTIPLIER, "research.costMultiplier");
    }

    /** Research points per successful cycle and danger class level ({@code research.pointsPerCycle}). */
    public static long researchPointsPerCycle() {
        return loadedOr(RESEARCH_POINTS_PER_CYCLE, "research.pointsPerCycle");
    }

    /** Research points for a team's first successful cycle of a mob ({@code research.firstCultureBonus}). */
    public static long researchFirstCultureBonus() {
        return loadedOr(RESEARCH_FIRST_CULTURE_BONUS, "research.firstCultureBonus");
    }

    /** Research points per successful mineral vat cycle and medium tier ({@code research.minerals.pointsPerCycle}). */
    public static long researchMineralsPointsPerCycle() {
        return loadedOr(RESEARCH_MINERALS_POINTS_PER_CYCLE, "research.minerals.pointsPerCycle");
    }

    /**
     * Research points for a team's first successful cycle of a mineral ({@code research.minerals.firstCultureBonus}).
     */
    public static long researchMineralsFirstCultureBonus() {
        return loadedOr(RESEARCH_MINERALS_FIRST_CULTURE_BONUS, "research.minerals.firstCultureBonus");
    }

    /**
     * Research points per successful soil rack plot cycle and medium tier ({@code research.crops.pointsPerCycle}); the
     * preset default while none is loaded.
     */
    public static long researchCropsPointsPerCycle() {
        return loadedOr(RESEARCH_CROPS_POINTS_PER_CYCLE, "research.crops.pointsPerCycle");
    }

    /**
     * Research points for a team's first successful cycle of a crop or sapling
     * ({@code research.crops.firstCultureBonus}); the preset default while none is loaded.
     */
    public static long researchCropsFirstCultureBonus() {
        return loadedOr(RESEARCH_CROPS_FIRST_CULTURE_BONUS, "research.crops.firstCultureBonus");
    }

    /**
     * Research points per successful stall cycle and medium tier ({@code research.animals.pointsPerCycle}); the preset
     * default while none is loaded.
     */
    public static long researchAnimalsPointsPerCycle() {
        return loadedOr(RESEARCH_ANIMALS_POINTS_PER_CYCLE, "research.animals.pointsPerCycle");
    }

    /**
     * Research points for a team's first successful cycle of an animal ({@code research.animals.firstCultureBonus});
     * the preset default while none is loaded.
     */
    public static long researchAnimalsFirstCultureBonus() {
        return loadedOr(RESEARCH_ANIMALS_FIRST_CULTURE_BONUS, "research.animals.firstCultureBonus");
    }

    /**
     * Makes every read of the config paths in {@code values} return the given value (an {@code Integer}, {@code Long}
     * or {@code String}, as the path declares) until {@link #clearTestOverrides()}, whatever the loaded file says; for
     * GameTest batches, so a config reload in the middle of a batch cannot reset their values. Server thread only.
     */
    @VisibleForTesting
    public static void setTestOverrides(Map<String, Object> values) {
        ConfigFile current = file;
        for (String path : values.keySet()) {
            if (current != null && !current.paths().contains(path)) {
                throw new IllegalArgumentException("No Farms config value " + path);
            }
        }
        testOverrides = Map.copyOf(values);
        changed();
    }

    /** Drops the values {@link #setTestOverrides} set; reads follow the loaded file again. */
    @VisibleForTesting
    public static void clearTestOverrides() {
        testOverrides = Map.of();
        changed();
    }

    /**
     * The highest danger class level (1 to 5) a lab cultures with {@code tier} medium ({@code danger.basicMaxClass},
     * {@code enrichedMaxClass}, {@code advancedMaxClass}); the preset default while none is loaded.
     */
    public static int mediumMaxClass(MediumTier tier) {
        int index = mediumIndex(tier);
        return loadedInt(MEDIUM_MAX_CLASS[index], MEDIUM_PATHS[index]);
    }

    /** The comment suffix of a class's number that is a placeholder until the balance pass (classes II to V). */
    private static String placeholder(DangerClass danger) {
        return danger == DangerClass.I ? "" : " Placeholder until the balance pass.";
    }

    private static int mediumIndex(MediumTier tier) {
        return switch (tier) {
            case BASIC -> 0;
            case ENRICHED -> 1;
            case ADVANCED -> 2;
        };
    }

    private static int dangerScore(DangerClass danger) {
        return loadedInt(DANGER_SCORES[danger.level() - 1], SCORE_PATHS[danger.level() - 1]);
    }

    /** {@code prefix + tier} for tiers 1 to {@code tiers}, by tier - 1. */
    private static String[] perTier(String prefix, int tiers) {
        String[] paths = new String[tiers];
        for (int tier = 1; tier <= tiers; tier++) {
            paths[tier - 1] = prefix + tier;
        }
        return paths;
    }

    /** {@code prefix + numeral + suffix} for each class, by {@link DangerClass#level()} - 1. */
    private static String[] perClass(String prefix, String suffix) {
        DangerClass[] classes = DangerClass.values();
        String[] paths = new String[classes.length];
        for (DangerClass danger : classes) {
            paths[danger.level() - 1] = prefix + danger.name() + suffix;
        }
        return paths;
    }

    private static String loadedString(Supplier<String> value, String path) {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get(path) instanceof String overridden) {
            return overridden;
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return value.get();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.stringDefault(path);
    }

    /**
     * Cycle speed of gel vat speed upgrade {@code tier} (1 to 5) in percent of the normal rate
     * ({@code upgrades.speedPercentTier<n>}).
     */
    public static int upgradesSpeedPercent(int tier) {
        return loadedInt(UPGRADES_SPEED[tier - 1], SPEED_PATHS[tier - 1]);
    }

    /** Kills per cycle of gel vat batch upgrade {@code tier} (1 to 4) ({@code upgrades.batchKillsTier<n>}). */
    public static int upgradesBatchKills(int tier) {
        return loadedInt(UPGRADES_BATCH[tier - 1], BATCH_PATHS[tier - 1]);
    }

    /**
     * Player-kill chance in percent per kill of one player-kill upgrade ({@code upgrades.playerKillPercent}, at most
     * {@link CycleNumbers#PLAYER_KILL_CAP}).
     */
    public static int upgradesPlayerKillPercent() {
        return loadedInt(UPGRADES_PLAYER_KILL, "upgrades.playerKillPercent");
    }

    /** When a gel vat kills its mob virtually ({@code drops.virtualKills}). */
    public static VirtualKills.Mode dropsVirtualKills() {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get("drops.virtualKills") instanceof String overridden) {
            return VirtualKills.Mode.valueOf(overridden.toUpperCase(Locale.ROOT));
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return DROPS_VIRTUAL_KILLS.get();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.enumDefault("drops.virtualKills", VirtualKills.Mode.class);
    }

    /** Cycle time at Growth 10 in percent of the base ({@code traits.growthPercentAt10}). */
    public static int traitsGrowthPercentAt10() {
        return loadedInt(TRAITS_GROWTH_AT_10, "traits.growthPercentAt10");
    }

    /** Nutrient and MU per cycle at Strength 10 in percent of the base ({@code traits.strengthPercentAt10}). */
    public static int traitsStrengthPercentAt10() {
        return loadedInt(TRAITS_STRENGTH_AT_10, "traits.strengthPercentAt10");
    }

    /** Bonus roll chance in percent per roll at Gain 10 ({@code traits.gainPercentAt10}). */
    public static int traitsGainPercentAt10() {
        return loadedInt(TRAITS_GAIN_AT_10, "traits.gainPercentAt10");
    }

    /** What Lucky multiplies a drop chance under 10 % by ({@code traits.luckyMultiplier}). */
    public static double traitsLuckyMultiplier() {
        return loadedDouble(TRAITS_LUCKY_MULTIPLIER, "traits.luckyMultiplier");
    }

    /** Every how many cycles a Frugal specimen uses no nutrient ({@code traits.frugalEvery}). */
    public static int traitsFrugalEvery() {
        return loadedInt(TRAITS_FRUGAL_EVERY, "traits.frugalEvery");
    }

    /** Cycle speed in percent of a Hardy specimen running dry ({@code traits.hardySpeedPercent}). */
    public static int traitsHardySpeedPercent() {
        return loadedInt(TRAITS_HARDY_SPEED, "traits.hardySpeedPercent");
    }

    /**
     * The chance in percent that a catalyst of {@code tier} (1 to 3) opens a conditional drop
     * ({@code boosters.catalystPercentI} to {@code III}); 0 for another tier.
     */
    public static int boostersCatalystPercent(int tier) {
        return switch (tier) {
            case 1 -> loadedInt(BOOSTERS_CATALYST_I, "boosters.catalystPercentI");
            case 2 -> loadedInt(BOOSTERS_CATALYST_II, "boosters.catalystPercentII");
            case 3 -> loadedInt(BOOSTERS_CATALYST_III, "boosters.catalystPercentIII");
            default -> 0;
        };
    }

    /** Successful cycles one catalyst lasts ({@code boosters.catalystCycles}). */
    public static int boostersCatalystCycles() {
        return loadedInt(BOOSTERS_CATALYST_CYCLES, "boosters.catalystCycles");
    }

    /** Yield bonus in percent per cluster member after the first ({@code clusters.bonusPercentPerBlock}). */
    public static int clustersBonusPercentPerBlock() {
        return loadedInt(CLUSTERS_BONUS_PER_BLOCK, "clusters.bonusPercentPerBlock");
    }

    /** Most yield bonus in percent of a cluster ({@code clusters.bonusMaxPercent}). */
    public static int clustersBonusMaxPercent() {
        return loadedInt(CLUSTERS_BONUS_MAX, "clusters.bonusMaxPercent");
    }

    private record ParsedCurve(String text, @Nullable SuccessCurve curve) {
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

    /**
     * Where the built-in presets and the declared values disagree; empty when they agree. Every key must be in every
     * built-in preset, not only in {@code standalone}.
     */
    public static List<String> presetProblems() {
        return CONFIG.presetProblems(path -> true);
    }

    /** Registers the file; called once from {@link MaxtechFarms#init()}. */
    public static void register() {
        ConfigFile registered = CONFIG.register();
        registered.onLoad(path -> changed());
        file = registered;
    }

    /**
     * Runs {@code listener} after every load or reload of the file and every change of the test overrides, on the
     * thread that made it (a config watcher thread for a reload), so it must hand server work to the server thread.
     */
    public static void onChange(Runnable listener) {
        CHANGE_LISTENERS.add(listener);
    }

    private static void changed() {
        GENERATION.incrementAndGet();
        for (Runnable listener : CHANGE_LISTENERS) {
            listener.run();
        }
    }

    /**
     * A number that changes whenever the values may have: on each load or reload of the file and each change of the
     * test overrides. Code that caches values derived from the config reads them again when it changes. Any thread.
     */
    public static int generation() {
        return GENERATION.get();
    }

    private static int loadedInt(IntSupplier value, String path) {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get(path) instanceof Integer overridden) {
            return overridden;
        }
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

    /** Test overrides may be a {@code Boolean} or the text {@code true} or {@code false}. */
    private static boolean loadedBoolean(BooleanSupplier value, String path) {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty()) {
            Object overridden = overrides.get(path);
            if (overridden instanceof Boolean flag) {
                return flag;
            }
            if (overridden instanceof String text) {
                return Boolean.parseBoolean(text);
            }
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return value.getAsBoolean();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.booleanDefault(path);
    }

    /** Test overrides may be a {@code Number} or its text. */
    private static double loadedDouble(DoubleSupplier value, String path) {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty()) {
            Object overridden = overrides.get(path);
            if (overridden instanceof Number number) {
                return number.doubleValue();
            }
            if (overridden instanceof String text) {
                return Double.parseDouble(text);
            }
        }
        ConfigFile current = file;
        if (current != null && current.isLoaded()) {
            try {
                return value.getAsDouble();
            } catch (IllegalStateException | NullPointerException e) {
                // Unloaded between isLoaded() and the read (ConfigFile#isLoaded); fall back to the default.
            }
        }
        return CONFIG.doubleDefault(path);
    }

    private static long loadedOr(LongSupplier value, String path) {
        Map<String, Object> overrides = testOverrides;
        if (!overrides.isEmpty() && overrides.get(path) instanceof Number overridden) {
            return overridden.longValue();
        }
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
