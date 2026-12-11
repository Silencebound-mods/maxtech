package dev.silencebound.maxtech.farms;

import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.config.FarmsClientConfig;
import dev.silencebound.maxtech.farms.config.FarmsCommonConfig;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialWorldgen;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.mixer.MixerMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.mineral.CrystalContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowMenu;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.farms.mineral.MineralVatMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeRecipes;
import dev.silencebound.maxtech.farms.mixer.MixerRecipes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.registry.FarmsCreativeTab;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.farms.vat.VatReadings;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;

public final class MaxtechFarms {
    public static final String MOD_ID = "maxtech_farms";

    private MaxtechFarms() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Called once from the loader entrypoint during mod construction. */
    public static void init() {
        FarmsServerConfig.register();
        FarmsClientConfig.register();
        FarmsCommonConfig.register();
        FarmsResearch.init();
        FarmsContent.init();
        MaterialContent.init();
        BedContent.init();
        BioForgeContent.init();
        MineralVatContent.init();
        SoilRackContent.init();
        CrystalContent.init();
        AnimalContent.init();
        BoosterContent.init();
        StallContent.init();
        BreedingContent.init();
        MaterialWorldgen.init();
        NutrientFluids.init();
        MixerRecipes.init();
        BioForgeRecipes.init();
        LabTubes.init();
        FarmsCreativeTab.init();
        HubMenu.MENU.register(Registrars.create(MOD_ID, Registries.MENU));
        MixerMenu.MENU.register(Registrars.create(MOD_ID, Registries.MENU));
        BioForgeMenu.MENU.register(Registrars.create(MOD_ID, Registries.MENU));
        VatMenu.register(Registrars.create(MOD_ID, Registries.MENU));
        MineralVatMenu.register(Registrars.create(MOD_ID, Registries.MENU));
        VatReadings.init();
        MobDrops.init();
        SoilRackMenu.init();
        StallRowMenu.init();
        MultiblockPreviews.register(VatCage.TYPE, VatCage.PREVIEW);
    }
}
