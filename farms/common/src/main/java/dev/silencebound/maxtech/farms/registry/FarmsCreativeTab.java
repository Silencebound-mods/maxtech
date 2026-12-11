package dev.silencebound.maxtech.farms.registry;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.mineral.CrystalContent;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Farms' creative tab (PRD 8.2: one tab per mod), the only tab that lists Farms' items. Specimens are left out: a
 * specimen without data is no real item, and so are the items the material switch turns off
 * ({@link MaterialSwitch#turnedOff}).
 */
public final class FarmsCreativeTab {
    public static final String TITLE_KEY = "itemGroup." + MaxtechFarms.MOD_ID;

    private static final Registrar<CreativeModeTab> TABS = Registrars.create(MaxtechFarms.MOD_ID,
            Registries.CREATIVE_MODE_TAB);

    public static final RegistryEntry<CreativeModeTab, CreativeModeTab> FARMS = TABS.register("farms",
            () -> CreativeModeTab.builder().title(Component.translatable(TITLE_KEY))
                    .icon(() -> new ItemStack(FarmsContent.LAB_HUB_ITEM.get())).displayItems((parameters, output) -> {
                        output.accept(FarmsContent.LAB_HUB_ITEM.get());
                        output.accept(FarmsContent.FLUID_PORT_ITEM.get());
                        output.accept(LabTubes.TUBE.item().get());
                        output.accept(FarmsContent.VAT_CAGE_ITEM.get());
                        output.accept(FarmsContent.VAT_CONTROLLER_ITEM.get());
                        output.accept(FarmsContent.MIXER_ITEM.get());
                        output.accept(FarmsContent.EXPERIMENT_BENCH_ITEM.get());
                        output.accept(BreedingContent.GENE_BRIDGE_ITEM.get());
                        output.accept(FarmsContent.CANISTER_SMALL.get());
                        output.accept(FarmsContent.CANISTER_MEDIUM.get());
                        output.accept(FarmsContent.CANISTER_LARGE.get());
                        output.accept(NutrientFluids.BASIC_BUCKET.get());
                        output.accept(NutrientFluids.ENRICHED_BUCKET.get());
                        output.accept(NutrientFluids.ADVANCED_BUCKET.get());
                        output.accept(NutrientFluids.GEL_BUCKET.get());
                        output.accept(NutrientFluids.NUCLEOTIDE_MIX.get());
                        output.accept(FarmsContent.SAMPLER.get());
                        output.accept(FarmsContent.VIAL.get());
                        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
                            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                                output.accept(FarmsContent.upgrade(kind, tier).get());
                            }
                        }
                        for (VatUpgradeItem.Kind kind : VatUpgradeItem.Kind.values()) {
                            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                                output.accept(FarmsContent.vatUpgrade(kind, tier).get());
                            }
                        }
                        for (RegistryEntry<Item, ? extends Item> material : MaterialContent.items()) {
                            if (!MaterialSwitch.turnedOff(material.get())) {
                                output.accept(material.get());
                            }
                        }
                        for (RegistryEntry<Item, ? extends Item> bed : BedContent.items()) {
                            if (!MaterialSwitch.turnedOff(bed.get())) {
                                output.accept(bed.get());
                            }
                        }
                        output.accept(MineralVatContent.MINERAL_VAT_ITEM.get());
                        output.accept(SoilRackContent.SOIL_TRAY_ITEM.get());
                        output.accept(SoilRackContent.CONTROLLER_ITEM.get());
                        output.accept(SoilRackContent.RACK_CATWALK_ITEM.get());
                        output.accept(SoilRackContent.RACK_LADDER_ITEM.get());
                        output.accept(SoilRackContent.ZONE_TOOL.get());
                        output.accept(StallContent.STALL_ITEM.get());
                        output.accept(StallContent.BIG_STALL_ITEM.get());
                        output.accept(StallContent.CONTROLLER_ITEM.get());
                        for (RegistryEntry<Item, Item> crystal : CrystalContent.items()) {
                            output.accept(crystal.get());
                        }
                        for (RegistryEntry<Item, ? extends Item> forge : BioForgeContent.items()) {
                            if (!MaterialSwitch.turnedOff(forge.get())) {
                                output.accept(forge.get());
                            }
                        }
                        for (RegistryEntry<Item, ToolCardItem> card : AnimalContent.cards()) {
                            output.accept(card.get());
                        }
                        for (RegistryEntry<Item, ? extends Item> catalyst : BoosterContent.catalysts()) {
                            output.accept(catalyst.get());
                        }
                        output.accept(BoosterContent.CLIMATE_CARD.get());
                    }).build());

    private FarmsCreativeTab() {
    }

    /** Loads the class so the tab registers during mod construction; called from {@link MaxtechFarms#init()}. */
    public static void init() {
    }
}
