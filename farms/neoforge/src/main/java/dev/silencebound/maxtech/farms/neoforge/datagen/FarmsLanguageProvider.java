package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.dev.Showcase;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatControllerBlock;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.farms.vat.VatReadings;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.LanguageProvider;

/** Farms' {@code en_us}: items, blocks, config screen, messages and tooltips. */
final class FarmsLanguageProvider extends LanguageProvider {
    FarmsLanguageProvider(PackOutput output) {
        super(output, MaxtechFarms.MOD_ID, "en_us");
    }

    @Override
    protected void addTranslations() {
        Showcase.translations().forEach(this::add);
        MaterialData.translations(this::add);
        BedData.translations(this::add);
        BioForgeData.translations(this::add);
        MineralVatData.translations(this::add);
        SoilRackData.translations(this::add);
        HarvestData.translations(this::add);
        AnimalData.translations(this::add);
        StallData.translations(this::add);
        BoosterData.translations(this::add);
        StallHologramData.translations(this::add);
        MaterialSwitchData.translations(this::add);
        BreedingData.translations(this::add);
        add("block.maxtech_farms.basic_medium", "Basic Medium");
        add("block.maxtech_farms.enriched_medium", "Enriched Medium");
        add("block.maxtech_farms.advanced_medium", "Advanced Medium");
        add("block.maxtech_farms.nucleotide_gel", "Nucleotide Gel");
        add("fluid_type.maxtech_farms.nucleotide_gel", "Nucleotide Gel");
        add("item.maxtech_farms.nucleotide_gel_bucket", "Nucleotide Gel Bucket");
        add("item.maxtech_farms.nucleotide_mix", "Nucleotide Mix");
        add("maxtech_farms.configuration.mixer.gelItemsPerRun", "Gel: nucleotide mix per run");
        add("maxtech_farms.configuration.mixer.gelItemsPerRun.tooltip", "Nucleotide mix one gel mixer run uses.");
        add("maxtech_farms.configuration.mixer.gelWaterPerRun", "Gel: water per run (mB)");
        add("maxtech_farms.configuration.mixer.gelWaterPerRun.tooltip",
                "Water one gel mixer run uses, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.gelPerRun", "Gel per run (mB)");
        add("maxtech_farms.configuration.mixer.gelPerRun.tooltip",
                "Nucleotide gel one gel mixer run makes, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.gelDurationTicks", "Gel run time (ticks)");
        add("maxtech_farms.configuration.mixer.gelDurationTicks.tooltip", "Ticks one gel mixer run takes.");
        add("maxtech_farms.configuration.mixer.gelMuPerTick", "Gel MU per tick");
        add("maxtech_farms.configuration.mixer.gelMuPerTick.tooltip", "MU the mixer draws each tick of a gel run.");
        add("block.maxtech_farms.fluid_port", "Lab Fluid Port");
        add("block.maxtech_farms.vat_cage", "Gel Vat Cage");
        add("block.maxtech_farms.vat_controller", "Gel Vat Controller");
        add(VatControllerBlock.PLACE_HINT_KEY,
                "One per vat: at the lower centre of one side of the cage, screen out; the vat faces that way");
        add(VatControllerBlock.SETTINGS_HINT_KEY, "Keeps its vat's drop filter and rate");
        add("block.maxtech_farms.lab_hub", "Lab Hub");
        add("block.maxtech_farms.lab_tube", "Lab Tube");
        add("block.maxtech_farms.mixer", "Mixer");
        add("block.maxtech_farms.experiment_bench", "Experiment Bench");
        add("container.maxtech_farms.experiment_bench", "Experiment Bench");
        add("gui.maxtech_farms.experiment_bench.tab.experiment", "Experiment");
        add("gui.maxtech_farms.experiment_bench.tab.research", "Research");
        add("gui.maxtech_farms.experiment_bench.pick_in_research", "Pick a bench cell in Research");
        add("gui.maxtech_farms.experiment_bench.clear", "Clear");
        add("gui.maxtech_farms.experiment_bench.inputs", "Inputs");
        add("gui.maxtech_farms.experiment_bench.needs", "Needs %s x %s");
        add("gui.maxtech_farms.experiment_bench.specimen", "Specimen");
        add("gui.maxtech_farms.experiment_bench.specimen.none", "None needed");
        add("gui.maxtech_farms.experiment_bench.specimen.any", "Any specimen");
        add("gui.maxtech_farms.experiment_bench.specimen.class_check", "%s+ specimen");
        add("gui.maxtech_farms.experiment_bench.specimen.stability", "Stability %s+");
        add("gui.maxtech_farms.experiment_bench.used_up", "Used up");
        add("gui.maxtech_farms.experiment_bench.from_hub", "From the hub");
        add("gui.maxtech_farms.experiment_bench.medium.check", "Medium: %s mB");
        add("gui.maxtech_farms.experiment_bench.energy", "Energy");
        add("gui.maxtech_farms.experiment_bench.energy.value", "%s MU");
        add("gui.maxtech_farms.experiment_bench.time", "Time");
        add("gui.maxtech_farms.experiment_bench.time.value", "%s s");
        add("gui.maxtech_farms.experiment_bench.start", "Start");
        add("gui.maxtech_farms.experiment_bench.inventory", "Inventory");
        add("gui.maxtech_farms.experiment_bench.status.pick", "Pick a bench cell");
        add("gui.maxtech_farms.experiment_bench.status.research_off", "Research is off: nothing to run");
        add("gui.maxtech_farms.experiment_bench.status.no_owner", "No owner: place the bench again");
        add("gui.maxtech_farms.experiment_bench.status.not_available", "Not available yet");
        add("gui.maxtech_farms.experiment_bench.status.complete", "Already researched");
        add("gui.maxtech_farms.experiment_bench.status.missing_inputs", "Inputs missing");
        add("gui.maxtech_farms.experiment_bench.status.no_specimen", "Needs a specimen");
        add("gui.maxtech_farms.experiment_bench.status.wrong_specimen", "Specimen does not fit");
        add("gui.maxtech_farms.experiment_bench.status.ready", "Ready");
        add("gui.maxtech_farms.experiment_bench.status.running", "Running");
        add("gui.maxtech_farms.experiment_bench.status.no_lab", "Paused: no lab hub");
        add("gui.maxtech_farms.experiment_bench.status.no_power", "Paused: no MU");
        add("gui.maxtech_farms.experiment_bench.status.no_medium", "Paused: no medium");
        add("gui.maxtech_farms.experiment_bench.status.waiting", "Paused: a required cell is missing");
        add("gui.maxtech_farms.experiment_bench.status.not_member", "Only the owner's team can start it");
        add("gui.maxtech_farms.experiment_bench.status.ended_complete", "Already researched: inputs returned");
        add("gui.maxtech_farms.experiment_bench.status.ended_changed", "The cell changed: inputs returned");
        add("container.maxtech_farms.mixer", "Mixer");
        add("recipe_category.maxtech_farms.mixer", "Mixing");
        add("fluid_type.maxtech_farms.basic_medium", "Basic Medium");
        add("fluid_type.maxtech_farms.enriched_medium", "Enriched Medium");
        add("fluid_type.maxtech_farms.advanced_medium", "Advanced Medium");
        add(VatReadings.PROGRESS_KEY, "Gel vat cycle progress (%)");
        add("gui.maxtech_farms.mixer.inventory", "Inventory");
        add("gui.maxtech_farms.sampler_screen.analysing", "analysing...");
        add("gui.maxtech_farms.sampler_screen.class_warning", "Above every medium");
        add("gui.maxtech_farms.sampler_screen.danger", "Danger: %s");
        add("gui.maxtech_farms.sampler_screen.distance", "%s m");
        add("gui.maxtech_farms.sampler_screen.error.boss", "BOSS");
        add("gui.maxtech_farms.sampler_screen.error.boss.detail", "Bosses cannot be sampled.");
        add("gui.maxtech_farms.sampler_screen.error.no_charge", "NO CHARGE");
        add("gui.maxtech_farms.sampler_screen.error.no_charge.detail",
                "Charge the sampler in a lab hub or an FE charger.");
        add("gui.maxtech_farms.sampler_screen.error.no_vial", "NO VIAL");
        add("gui.maxtech_farms.sampler_screen.error.no_vial.detail", "Craft vials from a glass bottle and a nugget.");
        add("gui.maxtech_farms.sampler_screen.error.not_samplable", "NOT SAMPLABLE");
        add("gui.maxtech_farms.sampler_screen.error.out_of_range", "OUT OF RANGE");
        add("gui.maxtech_farms.sampler_screen.error.out_of_range.detail", "Target is %s m away, range is %s m.");
        add("gui.maxtech_farms.sampler_screen.gain", "Gain");
        add("gui.maxtech_farms.sampler_screen.stability", "Stability");
        add("gui.maxtech_farms.sampler_screen.growth", "Growth");
        add("gui.maxtech_farms.sampler_screen.health", "%s / %s");
        add("gui.maxtech_farms.sampler_screen.hint", "HOLD %s TO SAMPLE");
        add("gui.maxtech_farms.sampler_screen.hp", "HP");
        add("gui.maxtech_farms.sampler_screen.in_range", "IN RANGE");
        add("gui.maxtech_farms.sampler_screen.keep_holding", "Keep holding");
        add("gui.maxtech_farms.sampler_screen.no_traits", "None");
        add("gui.maxtech_farms.sampler_screen.nothing_sampled", "Nothing was sampled.");
        add("gui.maxtech_farms.sampler_screen.of", "%s / %s");
        add("gui.maxtech_farms.sampler_screen.percent", "%s%%");
        add("gui.maxtech_farms.sampler_screen.sample_taken", "SAMPLE TAKEN");
        add("gui.maxtech_farms.sampler_screen.scanning", "SCANNING");
        add("gui.maxtech_farms.sampler_screen.species", "Species: %s");
        add("gui.maxtech_farms.sampler_screen.stored", "Specimen stored");
        add("gui.maxtech_farms.sampler_screen.stock", "Charge %s%%   Vials %s");
        add("gui.maxtech_farms.sampler_screen.strength", "Strength");
        add("gui.maxtech_farms.sampler_screen.summary", "Species: %s   Stability %s / %s");
        add("gui.maxtech_farms.sampler_screen.traits", "Traits");
        add("item.maxtech_farms.basic_medium_bucket", "Basic Medium Bucket");
        add("item.maxtech_farms.enriched_medium_bucket", "Enriched Medium Bucket");
        add("item.maxtech_farms.advanced_medium_bucket", "Advanced Medium Bucket");
        add("item.maxtech_farms.canister_large", "Large Canister");
        add("item.maxtech_farms.canister_medium", "Medium Canister");
        add("item.maxtech_farms.canister_small", "Small Canister");
        add("container.maxtech_farms.lab_hub", "Lab Hub");
        add("gui.maxtech_farms.lab_hub.inventory", "Inventory");
        add("gui.maxtech_farms.lab_hub.output", "Output");
        add("gui.maxtech_farms.lab_hub.sampler", "Sampler: %s%%");
        add("gui.maxtech_farms.lab_hub.status.no_power", "No fuel or power");
        add("gui.maxtech_farms.lab_hub.status.not_connected", "Not connected to lab tubes");
        add("gui.maxtech_farms.lab_hub.status.refused", "Inactive: another hub runs this lab");
        add("gui.maxtech_farms.lab_hub.status.running", "Running");
        add("gui.maxtech_farms.lab_hub.status.tank_empty", "Nutrient tank empty");
        add("container.maxtech_farms.gel_vat", "Gel Vat");
        add("gui.maxtech_farms.gel_vat.specimen", "Specimen");
        add("gui.maxtech_farms.gel_vat.upgrades", "Upgrades");
        add("gui.maxtech_farms.gel_vat.filter", "Drop filter");
        add("gui.maxtech_farms.gel_vat.inventory", "Inventory");
        add("gui.maxtech_farms.gel_vat.chance", "Success chance: %s%%");
        add("gui.maxtech_farms.gel_vat.cycle", "Cycle: %s s");
        add("gui.maxtech_farms.gel_vat.nutrient", "Nutrient: %s mB per cycle");
        add("gui.maxtech_farms.gel_vat.mu", "Energy: %s MU per cycle");
        add("gui.maxtech_farms.gel_vat.class.none", "Danger class: none");
        add("gui.maxtech_farms.gel_vat.class.i", "Danger class: I");
        add("gui.maxtech_farms.gel_vat.class.ii", "Danger class: II");
        add("gui.maxtech_farms.gel_vat.class.iii", "Danger class: III");
        add("gui.maxtech_farms.gel_vat.class.iv", "Danger class: IV");
        add("gui.maxtech_farms.gel_vat.class.v", "Danger class: V");
        add("gui.maxtech_farms.gel_vat.status.empty", "No specimen");
        add("gui.maxtech_farms.gel_vat.status.two_controllers", "Two controllers: a vat takes one");
        add("gui.maxtech_farms.gel_vat.status.controller_place",
                "Controller off place: lower centre of a side, screen out");
        add(GelVat.NEEDS_ONE_CONTROLLER_KEY, "Two controllers reach this cage: a vat takes one");
        add(GelVat.NEEDS_CONTROLLER_PLACE_KEY,
                "The controller goes at the lower centre of a side, its screen facing out");
        add(VatCage.NO_CONTROLLER_KEY, "This cage needs a gel vat controller at the lower centre of one side");
        add("gui.maxtech_farms.gel_vat.status.needs_shrink", "Mob too big: needs a shrink card");
        add("gui.maxtech_farms.gel_vat.status.wrong_size", "Cage is the wrong size for the mob");
        add("gui.maxtech_farms.gel_vat.need.size", "%s needs %s");
        add("gui.maxtech_farms.gel_vat.need.shrink", "%s is over %s blocks: needs a shrink card");
        add("gui.maxtech_farms.gel_vat.status.no_lab", "Not connected to a lab hub");
        add("gui.maxtech_farms.gel_vat.status.lab_full", "Lab full: the server limits vats per lab");
        add("gui.maxtech_farms.gel_vat.status.needs_research", "Needs class research");
        add("gui.maxtech_farms.gel_vat.status.no_medium", "No medium in the hub");
        add("gui.maxtech_farms.gel_vat.status.class_too_high", "Class too high for the hub's medium");
        add("gui.maxtech_farms.gel_vat.status.breeding", "Paused: a Gene Bridge breeds from it");
        add("gui.maxtech_farms.gel_vat.status.paused", "Paused: the hub's output is full");
        add("gui.maxtech_farms.gel_vat.status.running", "Culturing");
        add("gui.maxtech_farms.gel_vat.status.running_dry", "Running dry (Hardy)");
        add("gui.maxtech_farms.gel_vat.status.redstone_off", "Off by redstone");
        add(MachineTabs.HOLOGRAM_TAB_KEY, "Hologram");
        add(MachineTabs.HOLOGRAM_HEADER_KEY, "Shown in the world");
        add(MachineTabs.SHOW_KEY, "Show");
        add(MachineTabs.SHOW_KEY + ".hint", "A status panel over the machine");
        add(MachineTabs.MODE_KEY, "Mode");
        add(MachineTabs.SIDE_KEY, "Side");
        add(MachineTabs.SIDE_KEY + ".hint", "Left and right as seen facing the front");
        add(HologramMode.LOOKED_AT.translationKey(), "Looked at");
        add(HologramMode.LOOKED_AT.translationKey() + ".hint", "Lit while you look at it, about 1 s after");
        add(HologramMode.ALWAYS.translationKey(), "Always");
        add(HologramMode.ALWAYS.translationKey() + ".hint", "Lit all the time");
        add(PanelSide.FRONT.translationKey(), "Front");
        add(PanelSide.LEFT.translationKey(), "Left");
        add(PanelSide.RIGHT.translationKey(), "Right");
        add(PanelSide.BACK.translationKey(), "Back");
        add(MachineTabs.MACHINE_TAB_KEY, "Machine");
        add(MachineTabs.MACHINE_HEADER_KEY, "Machine");
        add(MachineTabs.REDSTONE_KEY, "Redstone");
        add(MachineTabs.OVERFLOW_KEY, "Extra pulses");
        add(MachineTabs.INSIDE_KEY, "Inside view");
        add(MachineTabs.INSIDE_KEY + ".hint", "Shows what grows inside; off saves frame time");
        add(VatPanelLines.CLASS_KEY, "%s · Gen %s");
        add(VatPanelLines.GROWTH_KEY, "Growth");
        add(VatPanelLines.GAIN_KEY, "Gain");
        add(VatPanelLines.STRENGTH_KEY, "Strength");
        add(VatPanelLines.CHANCE_KEY, "Chance %s%%");
        add(VatPanelLines.CYCLE_KEY, "Cycle %s s");
        add(VatPanelLines.KILLS_KEY, "%s kills/h");
        add("item.maxtech_farms.sampler", "Sampler");
        add("item.maxtech_farms.sampler_range_upgrade_1", "Sampler Range Upgrade I");
        add("item.maxtech_farms.sampler_range_upgrade_2", "Sampler Range Upgrade II");
        add("item.maxtech_farms.sampler_range_upgrade_3", "Sampler Range Upgrade III");
        add("item.maxtech_farms.sampler_speed_upgrade_1", "Sampler Speed Upgrade I");
        add("item.maxtech_farms.sampler_speed_upgrade_2", "Sampler Speed Upgrade II");
        add("item.maxtech_farms.sampler_speed_upgrade_3", "Sampler Speed Upgrade III");
        add("item.maxtech_farms.sampler_mineral_upgrade_1", "Sampler Mineral Upgrade");
        add("item.maxtech_farms.sampler_botany_upgrade_1", "Sampler Botany Upgrade");
        add("item.maxtech_farms.sampler_husbandry_upgrade_1", "Sampler Husbandry Upgrade");
        add("item.maxtech_farms.specimen", "Specimen");
        add("item.maxtech_farms.vial", "Vial");
        add("item.maxtech_farms.vat_speed_upgrade_1", "Gel Vat Speed Upgrade I");
        add("item.maxtech_farms.vat_speed_upgrade_2", "Gel Vat Speed Upgrade II");
        add("item.maxtech_farms.vat_speed_upgrade_3", "Gel Vat Speed Upgrade III");
        add("item.maxtech_farms.vat_speed_upgrade_4", "Gel Vat Speed Upgrade IV");
        add("item.maxtech_farms.vat_speed_upgrade_5", "Gel Vat Speed Upgrade V");
        add("item.maxtech_farms.vat_batch_upgrade_1", "Gel Vat Batch Upgrade I");
        add("item.maxtech_farms.vat_batch_upgrade_2", "Gel Vat Batch Upgrade II");
        add("item.maxtech_farms.vat_batch_upgrade_3", "Gel Vat Batch Upgrade III");
        add("item.maxtech_farms.vat_batch_upgrade_4", "Gel Vat Batch Upgrade IV");
        add("item.maxtech_farms.vat_player_kill_upgrade_1", "Gel Vat Player-Kill Upgrade");
        add("item.maxtech_farms.vat_shrink_upgrade_1", "Gel Vat Shrink Upgrade");
        add("item.maxtech_farms.specimen.named", "%s Specimen");
        add("itemGroup.maxtech_farms", "MaxTech Farms");
        add("maxtech_farms.configuration.vat", "Gel vats");
        add("maxtech_farms.configuration.vat.maxSize", "Most blocks per side");
        add("maxtech_farms.configuration.vat.maxSize.tooltip",
                "Most blocks a gel vat's cage has per side. A vat is the size of its mob, rounded up, its width to an odd number (1, 3, 5): the model's size for vanilla mobs whose model is bigger than their hitbox (Farms' entity type tags maxtech_farms:vat_size/<w>x<w>x<h>, a cow is 3x3x2), the hitbox for the rest. Packs size other mods' mobs by adding them to those tags. A mob bigger than this needs a shrink card in its vat, which shrinks it evenly until its largest side fits.");
        add("maxtech_farms.configuration.canister", "Canisters");
        add("maxtech_farms.configuration.canister.largeMb", "Large canister (mB)");
        add("maxtech_farms.configuration.canister.largeMb.tooltip", "Medium the large canister holds, in mB.");
        add("maxtech_farms.configuration.canister.mediumMb", "Medium canister (mB)");
        add("maxtech_farms.configuration.canister.mediumMb.tooltip", "Medium the medium canister holds, in mB.");
        add("maxtech_farms.configuration.canister.smallMb", "Small canister (mB)");
        add("maxtech_farms.configuration.canister.smallMb.tooltip", "Medium the small canister holds, in mB.");
        add("maxtech_farms.configuration.danger", "Danger classes");
        add("maxtech_farms.configuration.danger.classIIScore", "Class II from score");
        add("maxtech_farms.configuration.danger.classIIScore.tooltip",
                "Lowest danger score (health + 2 x attack + 3 x armour) of a class II mob; tags override it.");
        add("maxtech_farms.configuration.danger.classIIIScore", "Class III from score");
        add("maxtech_farms.configuration.danger.classIIIScore.tooltip",
                "Lowest danger score (health + 2 x attack + 3 x armour) of a class III mob; tags override it.");
        add("maxtech_farms.configuration.danger.classIVScore", "Class IV from score");
        add("maxtech_farms.configuration.danger.classIVScore.tooltip",
                "Lowest danger score (health + 2 x attack + 3 x armour) of a class IV mob; tags override it.");
        add("maxtech_farms.configuration.danger.classVScore", "Class V from score");
        add("maxtech_farms.configuration.danger.classVScore.tooltip",
                "Lowest danger score (health + 2 x attack + 3 x armour) of a class V mob; tags override it.");
        add("maxtech_farms.configuration.danger.basicMaxClass", "Basic medium: highest class");
        add("maxtech_farms.configuration.danger.basicMaxClass.tooltip",
                "Highest danger class (1 for I to 5 for V) a lab cultures with basic medium in its hub's tank.");
        add("maxtech_farms.configuration.danger.enrichedMaxClass", "Enriched medium: highest class");
        add("maxtech_farms.configuration.danger.enrichedMaxClass.tooltip",
                "Highest danger class (1 for I to 5 for V) a lab cultures with enriched medium in its hub's tank.");
        add("maxtech_farms.configuration.danger.advancedMaxClass", "Advanced medium: highest class");
        add("maxtech_farms.configuration.danger.advancedMaxClass.tooltip",
                "Highest danger class (1 for I to 5 for V) a lab cultures with advanced medium in its hub's tank.");
        add("maxtech_farms.configuration.hub", "Lab hub");
        add("maxtech_farms.configuration.hub.energyCapacity", "Energy capacity (MU)");
        add("maxtech_farms.configuration.hub.energyCapacity.tooltip", "MU the lab hub stores.");
        add("maxtech_farms.configuration.hub.fuelMuPerTick", "Fuel energy (MU per burn tick)");
        add("maxtech_farms.configuration.hub.fuelMuPerTick.tooltip",
                "MU the lab hub's fuel slot makes per tick of furnace burn time.");
        add("maxtech_farms.configuration.hub.samplerChargeMuPerTick", "Sampler charging (MU per tick)");
        add("maxtech_farms.configuration.hub.samplerChargeMuPerTick.tooltip",
                "MU per tick the lab hub moves from its store into its sampler.");
        add("maxtech_farms.configuration.hub.tankCapacity", "Tank capacity (mB)");
        add("maxtech_farms.configuration.hub.tankCapacity.tooltip", "Nutrient the lab hub's tank holds, in mB.");
        add("maxtech_farms.configuration.mixer", "Mixer");
        add("maxtech_farms.configuration.mixer.tankCapacity", "Tank capacity (mB)");
        add("maxtech_farms.configuration.mixer.boneMealPerRun", "Bone meal per run");
        add("maxtech_farms.configuration.mixer.boneMealPerRun.tooltip", "Bone meal one mixer run uses.");
        add("maxtech_farms.configuration.mixer.enrichedItemsPerRun", "Enriched additive per run");
        add("maxtech_farms.configuration.mixer.enrichedItemsPerRun.tooltip", "Additive one enriched mixer run uses.");
        add("maxtech_farms.configuration.mixer.enrichedWaterPerRun", "Enriched water per run (mB)");
        add("maxtech_farms.configuration.mixer.enrichedWaterPerRun.tooltip",
                "Water one enriched mixer run uses, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.enrichedMediumPerRun", "Enriched medium per run (mB)");
        add("maxtech_farms.configuration.mixer.enrichedMediumPerRun.tooltip",
                "Medium one enriched mixer run makes, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.enrichedDurationTicks", "Enriched run time (ticks)");
        add("maxtech_farms.configuration.mixer.enrichedDurationTicks.tooltip", "Ticks one enriched mixer run takes.");
        add("maxtech_farms.configuration.mixer.enrichedMuPerTick", "Enriched MU per tick");
        add("maxtech_farms.configuration.mixer.enrichedMuPerTick.tooltip",
                "MU the mixer draws each tick of a enriched run.");
        add("maxtech_farms.configuration.mixer.advancedItemsPerRun", "Advanced additive per run");
        add("maxtech_farms.configuration.mixer.advancedItemsPerRun.tooltip", "Additive one advanced mixer run uses.");
        add("maxtech_farms.configuration.mixer.advancedWaterPerRun", "Advanced water per run (mB)");
        add("maxtech_farms.configuration.mixer.advancedWaterPerRun.tooltip",
                "Water one advanced mixer run uses, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.advancedMediumPerRun", "Advanced medium per run (mB)");
        add("maxtech_farms.configuration.mixer.advancedMediumPerRun.tooltip",
                "Medium one advanced mixer run makes, in mB; at most the tank capacity.");
        add("maxtech_farms.configuration.mixer.advancedDurationTicks", "Advanced run time (ticks)");
        add("maxtech_farms.configuration.mixer.advancedDurationTicks.tooltip", "Ticks one advanced mixer run takes.");
        add("maxtech_farms.configuration.mixer.advancedMuPerTick", "Advanced MU per tick");
        add("maxtech_farms.configuration.mixer.advancedMuPerTick.tooltip",
                "MU the mixer draws each tick of a advanced run.");
        add("maxtech_farms.configuration.mixer.waterPerRun", "Water per run (mB)");
        add("maxtech_farms.configuration.mixer.waterPerRun.tooltip",
                "Water one mixer run uses, in mB; at most the tank capacity, or the mixer never runs.");
        add("maxtech_farms.configuration.mixer.mediumPerRun", "Medium per run (mB)");
        add("maxtech_farms.configuration.mixer.mediumPerRun.tooltip",
                "Medium one mixer run makes, in mB; at most the tank capacity, or the mixer never runs.");
        add("maxtech_farms.configuration.mixer.durationTicks", "Ticks per run");
        add("maxtech_farms.configuration.mixer.durationTicks.tooltip", "Ticks one mixer run takes.");
        add("maxtech_farms.configuration.mixer.muPerTick", "MU per tick");
        add("maxtech_farms.configuration.mixer.muPerTick.tooltip", "MU the mixer draws each tick of a run.");
        add("maxtech_farms.configuration.mixer.tankCapacity.tooltip",
                "Water and medium each of the mixer's two tanks hold, in mB.");
        add("maxtech_farms.configuration.preset", "Preset");
        add("maxtech_farms.configuration.preset.tooltip",
                "Default bundle for the values below: standalone, pack, custom, or the name of a JSON file in config/maxtech_farms/presets/. Values you edit are kept; untouched values follow the preset, also across mod updates. custom never changes any value.");
        add("maxtech_farms.configuration.sampler", "Sampler");
        add("maxtech_farms.configuration.sampler.capacityMu", "Capacity (MU)");
        add("maxtech_farms.configuration.sampler.capacityMu.tooltip", "MU a fully charged sampler holds.");
        add("maxtech_farms.configuration.sampler.rangeBonusTier1", "Range upgrade I (%)");
        add("maxtech_farms.configuration.sampler.rangeBonusTier1.tooltip",
                "Extra reach of range upgrade 1, in percent of the interaction range.");
        add("maxtech_farms.configuration.sampler.rangeBonusTier2", "Range upgrade II (%)");
        add("maxtech_farms.configuration.sampler.rangeBonusTier2.tooltip",
                "Extra reach of range upgrade 2, in percent of the interaction range.");
        add("maxtech_farms.configuration.sampler.rangeBonusTier3", "Range upgrade III (%)");
        add("maxtech_farms.configuration.sampler.rangeBonusTier3.tooltip",
                "Extra reach of range upgrade 3, in percent of the interaction range.");
        add("maxtech_farms.configuration.sampler.scanSpeedTier1", "Speed upgrade I (%)");
        add("maxtech_farms.configuration.sampler.scanSpeedTier1.tooltip",
                "Scan speed of speed upgrade 1, in percent; 200 scans in half the time.");
        add("maxtech_farms.configuration.sampler.scanSpeedTier2", "Speed upgrade II (%)");
        add("maxtech_farms.configuration.sampler.scanSpeedTier2.tooltip",
                "Scan speed of speed upgrade 2, in percent; 200 scans in half the time.");
        add("maxtech_farms.configuration.sampler.scanSpeedTier3", "Speed upgrade III (%)");
        add("maxtech_farms.configuration.sampler.scanSpeedTier3.tooltip",
                "Scan speed of speed upgrade 3, in percent; 200 scans in half the time.");
        add("maxtech_farms.configuration.sampler.screenOverlay", "Screen overlay");
        add("maxtech_farms.configuration.sampler.screenOverlay.tooltip",
                "Show scan information on the sampler's screen while it targets a mob.");
        add("maxtech_farms.configuration.sampler.muPerSample", "Cost per sample (MU)");
        add("maxtech_farms.configuration.sampler.muPerSample.tooltip", "MU the sampler spends on one sample.");
        add("maxtech_farms.configuration.stalls", "Stalls");
        add("maxtech_farms.configuration.stalls.animalDistance", "Animal draw distance (blocks)");
        add("maxtech_farms.configuration.stalls.animalDistance.tooltip",
                "How far in blocks a stall draws its live animal; further stalls show none.");
        add("maxtech_farms.configuration.stalls.animalsPerRow", "Animals drawn per row");
        add("maxtech_farms.configuration.stalls.animalsPerRow.tooltip",
                "Most live animals drawn per stall row, the nearest to the camera; 0 draws none.");
        add("maxtech_farms.configuration.rolls", "Rolls");
        add("maxtech_farms.configuration.rolls.cycleTicksI", "Cycle, class I (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicksI.tooltip", "Ticks between two rolls of a class I specimen.");
        add("maxtech_farms.configuration.rolls.cycleTicksII", "Cycle, class II (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicksII.tooltip",
                "Ticks between two rolls of a class II specimen. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.cycleTicksIII", "Cycle, class III (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicksIII.tooltip",
                "Ticks between two rolls of a class III specimen. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.cycleTicksIV", "Cycle, class IV (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicksIV.tooltip",
                "Ticks between two rolls of a class IV specimen. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.cycleTicksV", "Cycle, class V (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicksV.tooltip",
                "Ticks between two rolls of a class V specimen. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.costPercentI", "Cost, class I (%)");
        add("maxtech_farms.configuration.rolls.costPercentI.tooltip",
                "Nutrient and MU per roll of a class I specimen, in percent of the base cost.");
        add("maxtech_farms.configuration.rolls.costPercentII", "Cost, class II (%)");
        add("maxtech_farms.configuration.rolls.costPercentII.tooltip",
                "Nutrient and MU per roll of a class II specimen, in percent of the base cost. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.costPercentIII", "Cost, class III (%)");
        add("maxtech_farms.configuration.rolls.costPercentIII.tooltip",
                "Nutrient and MU per roll of a class III specimen, in percent of the base cost. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.costPercentIV", "Cost, class IV (%)");
        add("maxtech_farms.configuration.rolls.costPercentIV.tooltip",
                "Nutrient and MU per roll of a class IV specimen, in percent of the base cost. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.costPercentV", "Cost, class V (%)");
        add("maxtech_farms.configuration.rolls.costPercentV.tooltip",
                "Nutrient and MU per roll of a class V specimen, in percent of the base cost. Placeholder until the balance pass.");
        add("maxtech_farms.configuration.rolls.muPerRoll", "Energy per roll (MU)");
        add("maxtech_farms.configuration.rolls.muPerRoll.tooltip",
                "MU one roll of one specimen takes from the hub's store; scales with the output.");
        add("maxtech_farms.configuration.rolls.nutrientPerRoll", "Nutrient per roll (mB)");
        add("maxtech_farms.configuration.rolls.nutrientPerRoll.tooltip",
                "Nutrient one roll of one specimen takes from the hub's tank, in mB; scales with the output.");
        add("maxtech_farms.configuration.success", "Success chance");
        add("maxtech_farms.configuration.success.curve", "Curve (stability=percent)");
        add("maxtech_farms.configuration.success.curve.tooltip",
                "Chance a class I specimen's cycle succeeds, by stability: stability=percent pairs, linear between.");
        add("maxtech_farms.configuration.success.maxPercent", "Highest chance (%)");
        add("maxtech_farms.configuration.success.maxPercent.tooltip", "Highest chance in percent a cycle can have.");
        add("maxtech_farms.configuration.success.startII", "Start chance, class II (%)");
        add("maxtech_farms.configuration.success.startII.tooltip",
                "Chance in percent of a stability 1 class II specimen; the curve shifts by its distance to the curve's first point.");
        add("maxtech_farms.configuration.success.startIII", "Start chance, class III (%)");
        add("maxtech_farms.configuration.success.startIII.tooltip",
                "Chance in percent of a stability 1 class III specimen; the curve shifts by its distance to the curve's first point.");
        add("maxtech_farms.configuration.success.startIV", "Start chance, class IV (%)");
        add("maxtech_farms.configuration.success.startIV.tooltip",
                "Chance in percent of a stability 1 class IV specimen; the curve shifts by its distance to the curve's first point.");
        add("maxtech_farms.configuration.success.startV", "Start chance, class V (%)");
        add("maxtech_farms.configuration.success.startV.tooltip",
                "Chance in percent of a stability 1 class V specimen; the curve shifts by its distance to the curve's first point.");
        add("maxtech_farms.configuration.rates", "Rate modes");
        add("maxtech_farms.configuration.rates.boostSpeedPercent", "Boost speed (%)");
        add("maxtech_farms.configuration.rates.boostSpeedPercent.tooltip",
                "How fast a boosted gel vat cycles, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.rates.boostNutrientPercent", "Boost nutrient (%)");
        add("maxtech_farms.configuration.rates.boostNutrientPercent.tooltip",
                "Nutrient a boosted cycle takes, in percent of a normal cycle's; MU per cycle is unchanged.");
        add("maxtech_farms.configuration.rates.autoBoostAbovePercent", "Auto boosts above (% tank)");
        add("maxtech_farms.configuration.rates.autoBoostAbovePercent.tooltip",
                "Hub tank fill in percent above which a gel vat on Auto boosts.");
        add("maxtech_farms.configuration.rates.autoNormalBelowPercent", "Auto normal below (% tank)");
        add("maxtech_farms.configuration.rates.autoNormalBelowPercent.tooltip",
                "Hub tank fill in percent below which a gel vat on Auto runs at the normal rate; in between it keeps its last rate.");
        add("maxtech_farms.configuration.rates.lockedMode", "Locked rate");
        add("maxtech_farms.configuration.rates.lockedMode.tooltip",
                "Runs every gel vat at one rate and hides the rate switch: off (players choose), normal, boost or auto.");
        add("maxtech_farms.configuration.upgrades", "Gel vat upgrades");
        add("maxtech_farms.configuration.upgrades.speedPercentTier1", "Speed upgrade I (%)");
        add("maxtech_farms.configuration.upgrades.speedPercentTier1.tooltip",
                "Cycle speed of speed upgrade I, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.upgrades.speedPercentTier2", "Speed upgrade II (%)");
        add("maxtech_farms.configuration.upgrades.speedPercentTier2.tooltip",
                "Cycle speed of speed upgrade II, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.upgrades.speedPercentTier3", "Speed upgrade III (%)");
        add("maxtech_farms.configuration.upgrades.speedPercentTier3.tooltip",
                "Cycle speed of speed upgrade III, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.upgrades.speedPercentTier4", "Speed upgrade IV (%)");
        add("maxtech_farms.configuration.upgrades.speedPercentTier4.tooltip",
                "Cycle speed of speed upgrade IV, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.upgrades.speedPercentTier5", "Speed upgrade V (%)");
        add("maxtech_farms.configuration.upgrades.speedPercentTier5.tooltip",
                "Cycle speed of speed upgrade V, in percent of the normal rate; 200 halves the cycle time.");
        add("maxtech_farms.configuration.upgrades.batchKillsTier1", "Batch upgrade I (kills)");
        add("maxtech_farms.configuration.upgrades.batchKillsTier1.tooltip",
                "Kills per cycle of batch upgrade I; nutrient and MU per cycle scale with them.");
        add("maxtech_farms.configuration.upgrades.batchKillsTier2", "Batch upgrade II (kills)");
        add("maxtech_farms.configuration.upgrades.batchKillsTier2.tooltip",
                "Kills per cycle of batch upgrade II; nutrient and MU per cycle scale with them.");
        add("maxtech_farms.configuration.upgrades.batchKillsTier3", "Batch upgrade III (kills)");
        add("maxtech_farms.configuration.upgrades.batchKillsTier3.tooltip",
                "Kills per cycle of batch upgrade III; nutrient and MU per cycle scale with them.");
        add("maxtech_farms.configuration.upgrades.batchKillsTier4", "Batch upgrade IV (kills)");
        add("maxtech_farms.configuration.upgrades.batchKillsTier4.tooltip",
                "Kills per cycle of batch upgrade IV; nutrient and MU per cycle scale with them.");
        add("maxtech_farms.configuration.upgrades.playerKillPercent", "Player-kill upgrade (%)");
        add("maxtech_farms.configuration.upgrades.playerKillPercent.tooltip",
                "Chance in percent per kill that each player-kill drop (item tag maxtech_farms:player_kill_drops, skulls and heads by default) comes, per player-kill upgrade in a gel vat; the cards add up to at most 10. Drops that need something about the killer (a creeper's discs) need a catalyst instead.");
        add("maxtech_farms.configuration.drops", "Gel vat drops");
        add("maxtech_farms.configuration.drops.virtualKills", "Virtual kills");
        add("maxtech_farms.configuration.drops.virtualKills.tooltip",
                "When a gel vat kills its mob virtually to catch drops added in code: off, empty_tables (only mobs whose loot table is empty or missing) or every_roll. A virtual kill fires death and drop events that other mods see, and every_roll does it on every roll, which is slow.");
        add("maxtech_farms.configuration.traits", "Specimen values");
        add("maxtech_farms.configuration.traits.growthPercentAt10", "Growth 10: cycle time (%)");
        add("maxtech_farms.configuration.traits.growthPercentAt10.tooltip",
                "Cycle time of a specimen with Growth 10, in percent of the base; linear from 100 at Growth 1.");
        add("maxtech_farms.configuration.traits.strengthPercentAt10", "Strength 10: cost (%)");
        add("maxtech_farms.configuration.traits.strengthPercentAt10.tooltip",
                "Nutrient and MU per cycle of a specimen with Strength 10, in percent of the base; linear from 100 at Strength 1.");
        add("maxtech_farms.configuration.traits.gainPercentAt10", "Gain 10: bonus roll chance (%)");
        add("maxtech_farms.configuration.traits.gainPercentAt10.tooltip",
                "Chance in percent that each roll of a successful cycle of a specimen with Gain 10 rolls once more; linear from 0 at Gain 1.");
        add("maxtech_farms.configuration.traits.luckyMultiplier", "Lucky: rare drop multiplier");
        add("maxtech_farms.configuration.traits.luckyMultiplier.tooltip",
                "Lucky specimens roll drops whose chance is under 10 percent at this many times the chance.");
        add("maxtech_farms.configuration.traits.frugalEvery", "Frugal: free cycle every");
        add("maxtech_farms.configuration.traits.frugalEvery.tooltip",
                "One cycle in this many of a Frugal specimen uses no nutrient.");
        add("maxtech_farms.configuration.traits.hardySpeedPercent", "Hardy: dry speed (%)");
        add("maxtech_farms.configuration.traits.hardySpeedPercent.tooltip",
                "Speed in percent of a Hardy specimen's cycles while the hub's tank cannot pay its nutrient; such a cycle takes MU only.");
        add("maxtech_farms.configuration.boosters", "Boosters");
        add("maxtech_farms.configuration.boosters.catalystPercentI", "Catalyst I: killer drop chance (%)");
        add("maxtech_farms.configuration.boosters.catalystPercentI.tooltip",
                "Chance in percent that a drop needing a killer (a creeper's discs) rolls as if its killer condition held, with a catalyst I in the block's catalyst slot.");
        add("maxtech_farms.configuration.boosters.catalystPercentII", "Catalyst II: killer drop chance (%)");
        add("maxtech_farms.configuration.boosters.catalystPercentII.tooltip",
                "The same chance in percent with a catalyst II.");
        add("maxtech_farms.configuration.boosters.catalystPercentIII", "Catalyst III: killer drop chance (%)");
        add("maxtech_farms.configuration.boosters.catalystPercentIII.tooltip",
                "The same chance in percent with a catalyst III.");
        add("maxtech_farms.configuration.boosters.catalystCycles", "Catalyst: cycles it lasts");
        add("maxtech_farms.configuration.boosters.catalystCycles.tooltip",
                "Successful cycles one catalyst lasts, counting only cycles whose loot it opened something in; a used-up catalyst is gone.");
        add("maxtech_farms.configuration.clusters", "Clusters");
        add("maxtech_farms.configuration.clusters.bonusPercentPerBlock", "Cluster: yield bonus per vat (%)");
        add("maxtech_farms.configuration.clusters.bonusPercentPerBlock.tooltip",
                "Yield bonus in percent per mineral vat of a cluster after the first (touching mineral vats share their slots and one tube).");
        add("maxtech_farms.configuration.clusters.bonusMaxPercent", "Cluster: most yield bonus (%)");
        add("maxtech_farms.configuration.clusters.bonusMaxPercent.tooltip",
                "Most yield bonus in percent a cluster gives, however large.");
        add("gui.maxtech_farms.gel_vat.rate", "Rate: %s");
        add("gui.maxtech_farms.gel_vat.rate.normal", "Normal");
        add("gui.maxtech_farms.gel_vat.rate.normal.hint", "Standard speed and nutrient per cycle");
        add("gui.maxtech_farms.gel_vat.rate.boost", "Boost");
        add("gui.maxtech_farms.gel_vat.rate.boost.hint", "Faster cycles for more nutrient per cycle");
        add("gui.maxtech_farms.gel_vat.rate.auto", "Auto");
        add("gui.maxtech_farms.gel_vat.rate.auto.hint",
                "Boosts while the hub's tank is well filled, normal rate when it runs low");
        add("gui.maxtech_farms.gel_vat.card_needs_research", "Needs research");
        add("gui.maxtech_farms.gel_vat.locked_cards", "Needs research: %s upgrade(s)");
        add("gui.maxtech_farms.gel_vat.rate_note.boosting", "Boosting");
        add("gui.maxtech_farms.gel_vat.rate_note.boost_locked", "Boost needs research");
        add("gui.maxtech_farms.gel_vat.rate_note.auto_locked", "Auto needs research");
        String[] numerals = {"I", "II", "III"};
        String[][] columns = {{"speed", "Speed"}, {"output", "Output"}, {"containment", "Containment"},
                {"sampling", "Sampling"}};
        for (int row = 1; row <= numerals.length; row++) {
            for (String[] column : columns) {
                add("research.maxtech_farms.mobs/" + column[0] + "_" + row, column[1] + " " + numerals[row - 1]);
            }
            if (row > 1) {
                add("research.maxtech_farms.mobs/milestone_" + row, "Mob lab tier " + numerals[row - 1]);
            }
        }
        String[][] descriptions = {{"speed_1", "Speed upgrades I and II"}, {"speed_2", "Speed upgrades III and IV"},
                {"speed_3", "Speed upgrade V"}, {"output_1", "Lab hub, drop filter, Normal rate"},
                {"output_2", "Batch I and II, Boost and Auto, player-kill card"},
                {"output_3", "Batch III and IV, XP store"}, {"containment_1", "Danger classes I and II"},
                {"containment_2", "Danger class III"}, {"containment_3", "Danger classes IV and V"},
                {"sampling_1", "Sampler, range I"}, {"sampling_2", "Range II, scan speed I and II"},
                {"sampling_3", "Range III, scan speed III"}};
        for (String[] description : descriptions) {
            add("research.maxtech_farms.mobs/" + description[0] + ".desc", description[1]);
        }
        for (int row = 1; row <= numerals.length; row++) {
            for (String[] column : columns) {
                add("research.maxtech_farms.minerals/" + column[0] + "_" + row, column[1] + " " + numerals[row - 1]);
            }
            if (row > 1) {
                add("research.maxtech_farms.minerals/milestone_" + row, "Mineral lab tier " + numerals[row - 1]);
            }
        }
        String[][] minerals = {{"speed_1", "Speed upgrades I and II on mineral vats"},
                {"speed_2", "Speed upgrades III and IV on mineral vats"},
                {"speed_3", "Speed upgrade V on mineral vats"}, {"output_1", "Mineral vat, drop filter, Normal rate"},
                {"output_2", "Batch I and II, Boost and Auto on mineral vats"},
                {"output_3", "Batch III and IV on mineral vats, vitrium from void salt"},
                {"containment_1", "Overworld minerals (basic medium) and crystal seeds"},
                {"containment_2", "Nether minerals (enriched medium)"},
                {"containment_3", "End minerals (advanced medium)"}, {"sampling_1", "Sampler mineral upgrade"},
                {"sampling_2", "Scan speed I and II on mineral beds"},
                {"sampling_3", "Scan speed III on mineral beds"}};
        for (String[] description : minerals) {
            add("research.maxtech_farms.minerals/" + description[0] + ".desc", description[1]);
        }
        for (int row = 1; row <= numerals.length; row++) {
            for (String[] column : columns) {
                add("research.maxtech_farms.crops/" + column[0] + "_" + row, column[1] + " " + numerals[row - 1]);
            }
            if (row > 1) {
                add("research.maxtech_farms.crops/milestone_" + row, "Crop lab tier " + numerals[row - 1]);
            }
        }
        String[][] crops = {{"speed_1", "Speed upgrades I and II on soil racks"},
                {"speed_2", "Speed upgrades III and IV on soil racks"}, {"speed_3", "Speed upgrade V on soil racks"},
                {"output_1", "Soil rack, Normal rate"}, {"output_2", "Batch I and II, Boost and Auto on soil racks"},
                {"output_3", "Batch III and IV on soil racks"},
                {"containment_1", "Overworld crops and saplings (basic medium)"},
                {"containment_2", "Nether plants (enriched medium)"}, {"containment_3", "End plants (advanced medium)"},
                {"sampling_1", "Sampler botany upgrade"}, {"sampling_2", "Scan speed I and II on plants"},
                {"sampling_3", "Scan speed III on plants"}};
        for (String[] description : crops) {
            add("research.maxtech_farms.crops/" + description[0] + ".desc", description[1]);
        }
        String[][] animalColumns = {{"speed", "Speed"}, {"output", "Output"}, {"products", "Products"},
                {"sampling", "Sampling"}};
        for (int row = 1; row <= numerals.length; row++) {
            for (String[] column : animalColumns) {
                add("research.maxtech_farms.animals/" + column[0] + "_" + row, column[1] + " " + numerals[row - 1]);
            }
            if (row > 1) {
                add("research.maxtech_farms.animals/milestone_" + row, "Husbandry tier " + numerals[row - 1]);
            }
        }
        String[][] animals = {{"speed_1", "Speed upgrades I and II on stall rows"},
                {"speed_2", "Speed upgrades III and IV on stall rows"}, {"speed_3", "Speed upgrade V on stall rows"},
                {"output_1", "Stall row, Normal rate"},
                {"output_2", "Batch I and II, Boost and Auto on stall rows; Nether animals (enriched medium)"},
                {"output_3", "Batch III and IV on stall rows; End animals (advanced medium)"},
                {"products_1", "Shears card; eggs need no card"}, {"products_2", "Bucket and bowl cards"},
                {"products_3", "Bottle and brush cards"}, {"sampling_1", "Sampler husbandry upgrade"},
                {"sampling_2", "Scan speed I and II on animals"}, {"sampling_3", "Scan speed III on animals"}};
        for (String[] description : animals) {
            add("research.maxtech_farms.animals/" + description[0] + ".desc", description[1]);
        }
        add("gui.maxtech_farms.research.tab.mobs", "Mobs");
        add("gui.maxtech_farms.research.tab.minerals", "Minerals");
        add("gui.maxtech_farms.research.tab.crops", "Crops");
        add("gui.maxtech_farms.research.tab.animals", "Animals");
        add("gui.maxtech_farms.research.points", "Points %s");
        add("gui.maxtech_farms.research.waiting", "Waiting for the server");
        add("gui.maxtech_farms.research.no_owner", "No owner: place the bench again");
        add("gui.maxtech_farms.research.off", "Research is off: everything is open");
        add("gui.maxtech_farms.research.milestones", "Milestones only: cells in an open tier are free");
        add("gui.maxtech_farms.research.not_member", "Only the owner's team can research here");
        add("gui.maxtech_farms.research.empty", "No research cells");
        add("gui.maxtech_farms.research.column.speed", "Speed");
        add("gui.maxtech_farms.research.column.output", "Output");
        add("gui.maxtech_farms.research.column.containment", "Contain.");
        add("gui.maxtech_farms.research.column.products", "Products");
        add("gui.maxtech_farms.research.column.sampling", "Sampling");
        add("gui.maxtech_farms.research.hint", "Click a cell to use it");
        add("gui.maxtech_farms.research.toggle.simple", "Simple view");
        add("gui.maxtech_farms.research.toggle.grid", "Full grid");
        add("gui.maxtech_farms.research.recommended", "Recommended next");
        add("gui.maxtech_farms.research.nothing", "Nothing to research right now");
        add("gui.maxtech_farms.research.action.buy", "Research");
        add("gui.maxtech_farms.research.action.bench", "Experiment");
        add("gui.maxtech_farms.research.tier", "Tier %s");
        add("gui.maxtech_farms.research.tier.open", "Open");
        add("gui.maxtech_farms.research.tier.closed", "Closed");
        add("gui.maxtech_farms.research.cycles", "Cycles: %s / %s");
        add("gui.maxtech_farms.research.mobs", "Different mobs: %s / %s");
        add("gui.maxtech_farms.research.minerals", "Different minerals: %s / %s");
        add("gui.maxtech_farms.research.plants", "Different plants: %s / %s");
        add("gui.maxtech_farms.research.animals", "Different animals: %s / %s");
        add("gui.maxtech_farms.research.bench", "Bench");
        add("gui.maxtech_farms.research.bench.experiment", "Experiment at the bench");
        add("gui.maxtech_farms.research.bench.click", "Click to set it up");
        add("gui.maxtech_farms.research.done", "Researched");
        add("gui.maxtech_farms.research.done.off", "Open: research is off");
        add("gui.maxtech_farms.research.done.free", "Free: its tier is open");
        add("gui.maxtech_farms.research.cost", "%s points");
        add("gui.maxtech_farms.research.cost.click", "%s points: click to research");
        add("gui.maxtech_farms.research.cost.short", "%s points: the team has %s");
        add("gui.maxtech_farms.research.needs", "Needs %s");
        add("message.maxtech_farms.fluid_port.feeds", "Feeds the lab hub");
        add("message.maxtech_farms.gel_vat.refused", "Only mob specimens can be cultured in a gel vat");
        add("message.maxtech_farms.fluid_port.no_hub", "No lab hub on these lab tubes");
        add("message.maxtech_farms.sampler.boss", "Bosses can't be sampled");
        add("message.maxtech_farms.sampler.baby", "Too young to sample: wait until it is fully grown");
        add("message.maxtech_farms.sampler.no_charge", "The sampler needs charge");
        add("message.maxtech_farms.sampler.no_vial", "The sampler needs a vial in your inventory");
        add("message.maxtech_farms.sampler.range_locked", "Out of reach: the range upgrade needs research");
        add("message.maxtech_farms.sampler.player", "Players can't be sampled");
        add("message.maxtech_farms.sampler.no_mineral_upgrade", "The sampler needs the mineral upgrade");
        add("message.maxtech_farms.sampler.no_botany_upgrade", "The sampler needs the botany upgrade");
        add("specimen.maxtech_farms.danger_class.i", "Class I");
        add("specimen.maxtech_farms.danger_class.ii", "Class II");
        add("specimen.maxtech_farms.danger_class.iii", "Class III");
        add("specimen.maxtech_farms.danger_class.iv", "Class IV");
        add("specimen.maxtech_farms.danger_class.v", "Class V");
        add("specimen.maxtech_farms.kind.animal", "Animal");
        add("specimen.maxtech_farms.kind.crop", "Crop");
        add("specimen.maxtech_farms.kind.mineral", "Mineral");
        add("specimen.maxtech_farms.mineral.phosphorite", "Phosphorite");
        add("specimen.maxtech_farms.mineral.cinderite", "Cinderite");
        add("specimen.maxtech_farms.mineral.void_salt", "Void Salt");
        add("specimen.maxtech_farms.kind.mob", "Mob");
        add("specimen.maxtech_farms.kind.sapling", "Sapling");
        add("specimen.maxtech_farms.trait.frugal", "Frugal");
        add("specimen.maxtech_farms.trait.hardy", "Hardy");
        add("specimen.maxtech_farms.trait.lucky", "Lucky");
        add("tooltip.maxtech_farms.canister.empty", "Empty, holds %s mB");
        add("tooltip.maxtech_farms.canister.filled", "%s / %s mB %s");
        add("tooltip.maxtech_farms.sampler.charge", "Charge: %s / %s MU");
        add("tooltip.maxtech_farms.sampler.cost", "%s MU per sample");
        add("tooltip.maxtech_farms.sampler.none", "none");
        add("tooltip.maxtech_farms.sampler.range", "Range");
        add("tooltip.maxtech_farms.sampler.range_value", "+%s%%");
        add("tooltip.maxtech_farms.sampler.speed", "Scan speed");
        add("tooltip.maxtech_farms.sampler.speed_value", "x%s");
        add("tooltip.maxtech_farms.sampler.usage", "Hold use on a mob to take a specimen");
        add("tooltip.maxtech_farms.sampler.vial", "Uses one vial from your inventory per sample");
        add("tooltip.maxtech_farms.sampler.mineral", "Minerals");
        add("tooltip.maxtech_farms.sampler.mineral_value", "living specimens");
        add("tooltip.maxtech_farms.sampler.usage_mineral",
                "Hold use on a mob or a living mineral specimen to take a specimen");
        add("tooltip.maxtech_farms.sampler.botany", "Plants");
        add("tooltip.maxtech_farms.sampler.botany_value", "crops and saplings");
        add("tooltip.maxtech_farms.sampler.usage_botany", "Hold use on a mob, a crop or a sapling to take a specimen");
        add("tooltip.maxtech_farms.sampler.husbandry", "Animals");
        add("tooltip.maxtech_farms.sampler.husbandry_value", "livestock, pets and fish");
        add("tooltip.maxtech_farms.sampler.usage_husbandry", "Hold use on a mob or an animal to take a specimen");
        add("tooltip.maxtech_farms.sampler.usage_mineral_botany",
                "Hold use on a mob, a crop, a sapling or a living mineral specimen to take a specimen");
        add("tooltip.maxtech_farms.sampler.usage_mineral_husbandry",
                "Hold use on a mob, an animal or a living mineral specimen to take a specimen");
        add("tooltip.maxtech_farms.sampler.usage_botany_husbandry",
                "Hold use on a mob, an animal, a crop or a sapling to take a specimen");
        add("tooltip.maxtech_farms.sampler.usage_mineral_botany_husbandry",
                "Hold use on a mob, an animal, a crop, a sapling or a living mineral specimen to take a specimen");
        add("tooltip.maxtech_farms.upgrade.effect", "%s: %s");
        add("tooltip.maxtech_farms.upgrade.usage", "Craft with a sampler to upgrade it");
        add("tooltip.maxtech_farms.vat_upgrade.speed", "Cycle speed: x%s");
        add("tooltip.maxtech_farms.vat_upgrade.batch", "Kills per cycle: x%s, at the cost of as many");
        add("tooltip.maxtech_farms.vat_upgrade.player_kill", "Skulls and heads: %s%% per kill");
        add("tooltip.maxtech_farms.vat_upgrade.shrink", "Grows a mob too big for the cage shrunk to fit");
        add("tooltip.maxtech_farms.vat_upgrade.usage", "Goes into a gel vat; upgrades of a kind add up");
        add("tooltip.maxtech_farms.vat_upgrade.locked", "Locked");
        add("tooltip.maxtech_farms.vat_upgrade.needs_research", "Needs research: %s");
        add("tooltip.maxtech_farms.vat_upgrade.cell", "%s (%s)");
        add("tooltip.maxtech_farms.vat_upgrade.or", "%s / %s");
        add("tooltip.maxtech_farms.specimen.stability", "Stability");
        add("tooltip.maxtech_farms.specimen.growth", "Growth");
        add("tooltip.maxtech_farms.specimen.gain", "Gain");
        add("tooltip.maxtech_farms.specimen.strength", "Strength");
        add("tooltip.maxtech_farms.specimen.no_traits", "No traits");
        add("tooltip.maxtech_farms.specimen.bed.overworld", "Overworld bed");
        add("tooltip.maxtech_farms.specimen.bed.nether", "Nether bed");
        add("tooltip.maxtech_farms.specimen.bed.end", "End bed");
        add("tooltip.maxtech_farms.specimen.per_cycle", "Per cycle");
        add("tooltip.maxtech_farms.specimen.needs", "Needs");
        add("tooltip.maxtech_farms.specimen.class_researched", "%s researched");
    }
}
