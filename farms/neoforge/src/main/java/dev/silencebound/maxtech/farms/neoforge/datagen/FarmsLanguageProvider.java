package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.LanguageProvider;

/** Farms' {@code en_us}: items, blocks, config screen, messages and tooltips. */
final class FarmsLanguageProvider extends LanguageProvider {
    FarmsLanguageProvider(PackOutput output) {
        super(output, MaxtechFarms.MOD_ID, "en_us");
    }

    @Override
    protected void addTranslations() {
        add("block.maxtech_farms.basic_medium", "Basic Medium");
        add("block.maxtech_farms.fluid_port", "Lab Fluid Port");
        add("block.maxtech_farms.gel_vat", "Gel Vat");
        add("block.maxtech_farms.lab_hub", "Lab Hub");
        add("block.maxtech_farms.lab_tube", "Lab Tube");
        add("block.maxtech_farms.mixer", "Mixer");
        add("container.maxtech_farms.mixer", "Mixer");
        add("recipe_category.maxtech_farms.mixer", "Mixing");
        add("fluid_type.maxtech_farms.basic_medium", "Basic Medium");
        add("gui.maxtech_farms.mixer.inventory", "Inventory");
        add("item.maxtech_farms.basic_medium_bucket", "Basic Medium Bucket");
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
        add("item.maxtech_farms.sampler", "Sampler");
        add("item.maxtech_farms.specimen", "Specimen");
        add("item.maxtech_farms.specimen.named", "%s Specimen");
        add("itemGroup.maxtech_farms", "MaxTech Farms");
        add("maxtech_farms.configuration.canister", "Canisters");
        add("maxtech_farms.configuration.canister.largeMb", "Large canister (mB)");
        add("maxtech_farms.configuration.canister.largeMb.tooltip", "Medium the large canister holds, in mB.");
        add("maxtech_farms.configuration.canister.mediumMb", "Medium canister (mB)");
        add("maxtech_farms.configuration.canister.mediumMb.tooltip", "Medium the medium canister holds, in mB.");
        add("maxtech_farms.configuration.canister.smallMb", "Small canister (mB)");
        add("maxtech_farms.configuration.canister.smallMb.tooltip", "Medium the small canister holds, in mB.");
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
        add("maxtech_farms.configuration.sampler.muPerSample", "Cost per sample (MU)");
        add("maxtech_farms.configuration.sampler.muPerSample.tooltip", "MU the sampler spends on one sample.");
        add("maxtech_farms.configuration.rolls", "Rolls");
        add("maxtech_farms.configuration.rolls.cycleTicks", "Cycle (ticks)");
        add("maxtech_farms.configuration.rolls.cycleTicks.tooltip",
                "Ticks between a lab's batched rolls of its specimens.");
        add("maxtech_farms.configuration.rolls.muPerRoll", "Energy per roll (MU)");
        add("maxtech_farms.configuration.rolls.muPerRoll.tooltip",
                "MU one roll of one specimen takes from the hub's store; scales with the output.");
        add("maxtech_farms.configuration.rolls.nutrientPerRoll", "Nutrient per roll (mB)");
        add("maxtech_farms.configuration.rolls.nutrientPerRoll.tooltip",
                "Nutrient one roll of one specimen takes from the hub's tank, in mB; scales with the output.");
        add("message.maxtech_farms.fluid_port.feeds", "Feeds the lab hub");
        add("message.maxtech_farms.gel_vat.empty", "No specimen in the gel vat");
        add("message.maxtech_farms.gel_vat.no_lab", "Not connected to a lab hub");
        add("message.maxtech_farms.gel_vat.paused", "Culturing %s: paused, the hub's output is full");
        add("message.maxtech_farms.gel_vat.refused", "Only mob specimens can be cultured in a gel vat");
        add("message.maxtech_farms.gel_vat.running", "Culturing %s");
        add("message.maxtech_farms.fluid_port.no_hub", "No lab hub on these lab tubes");
        add("message.maxtech_farms.sampler.boss", "Bosses can't be sampled");
        add("message.maxtech_farms.sampler.no_charge", "The sampler needs charge");
        add("message.maxtech_farms.sampler.player", "Players can't be sampled");
        add("specimen.maxtech_farms.kind.animal", "Animal");
        add("specimen.maxtech_farms.kind.crop", "Crop");
        add("specimen.maxtech_farms.kind.mineral", "Mineral");
        add("specimen.maxtech_farms.kind.mob", "Mob");
        add("specimen.maxtech_farms.kind.sapling", "Sapling");
        add("specimen.maxtech_farms.trait.frugal", "Frugal");
        add("specimen.maxtech_farms.trait.hardy", "Hardy");
        add("specimen.maxtech_farms.trait.lucky", "Lucky");
        add("tooltip.maxtech_farms.canister.empty", "Empty, holds %s mB");
        add("tooltip.maxtech_farms.canister.filled", "%s / %s mB %s");
        add("tooltip.maxtech_farms.sampler.charge", "Charge: %s / %s MU");
        add("tooltip.maxtech_farms.sampler.cost", "%s MU per sample");
        add("tooltip.maxtech_farms.sampler.usage", "Hold use on a mob to take a specimen");
        add("tooltip.maxtech_farms.specimen.generation", "Generation %s");
        add("tooltip.maxtech_farms.specimen.kind", "%s: %s");
        add("tooltip.maxtech_farms.specimen.no_traits", "none");
        add("tooltip.maxtech_farms.specimen.traits", "Traits: %s");
        add("tooltip.maxtech_farms.specimen.values", "Growth %s, Gain %s, Strength %s");
    }
}
