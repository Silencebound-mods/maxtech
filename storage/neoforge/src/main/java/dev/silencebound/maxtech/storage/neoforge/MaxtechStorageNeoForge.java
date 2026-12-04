package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.neoforge.compat.ae2.Ae2Compat;
import dev.silencebound.maxtech.storage.neoforge.compat.actuallyadditions.ActuallyAdditionsDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.ae2.Ae2Lang;
import dev.silencebound.maxtech.storage.neoforge.compat.arsnouveau.SourceCellContent;
import dev.silencebound.maxtech.storage.neoforge.compat.computercraft.CcStorage;
import dev.silencebound.maxtech.storage.neoforge.compat.computercraft.ComputerCraftCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.create.CreateCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.create.CreateDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkContent;
import dev.silencebound.maxtech.storage.neoforge.compat.curios.CuriosCarriedSource;
import dev.silencebound.maxtech.storage.neoforge.compat.curios.CuriosGoggles;
import dev.silencebound.maxtech.storage.neoforge.compat.curios.CuriosSlots;
import dev.silencebound.maxtech.storage.neoforge.compat.ftbquests.FtbQuestsCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.ftbquests.FtbQuestsLang;
import dev.silencebound.maxtech.storage.neoforge.compat.enderio.EnderIoDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.farmersdelight.FarmersDelightDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.immersiveengineering.ImmersiveEngineeringDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.industrialforegoing.IndustrialForegoingDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.MekanismDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.modernindustrialization.ModernIndustrializationDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.mysticalagriculture.MysticalAgricultureDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.oritech.OritechDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.pneumaticcraft.PneumaticCraftDetect;
import dev.silencebound.maxtech.storage.neoforge.compat.polymorph.PolymorphCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.refinedstorage.RefinedStorageCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.thaumaturge.EssentiaCellContent;
import dev.silencebound.maxtech.storage.showcase.StorageShowcase;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

@Mod(MaxtechStorage.MOD_ID)
public final class MaxtechStorageNeoForge {
    public MaxtechStorageNeoForge(IEventBus modBus) {
        MaxtechStorage.init();
        StockLinkContent.init();
        ChemicalCellContent.init();
        SourceCellContent.init();
        EssentiaCellContent.init();
        WorldDeviceEvents.install();
        GuideTaskSetup.init();
        if (ModList.get().isLoaded(CuriosSlots.MOD_ID)) {
            CuriosCarriedSource.install();
            CuriosGoggles.install();
        }
        if (ModList.get().isLoaded(Ae2Lang.MOD_ID)) {
            Ae2Compat.install();
        }
        if (ModList.get().isLoaded(CcStorage.MOD_ID)) {
            ComputerCraftCompat.install(modBus);
        }
        if (ModList.get().isLoaded(StockLinkContent.CREATE)) {
            CreateCompat.install(modBus);
            CreateDetect.register();
        }
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            MekanismDetect.register();
        }
        if (ModList.get().isLoaded(FtbQuestsLang.MOD_ID)) {
            FtbQuestsCompat.install();
        }
        if (ModList.get().isLoaded(FarmersDelightDetect.MOD_ID)) {
            FarmersDelightDetect.register();
        }
        if (ModList.get().isLoaded(IndustrialForegoingDetect.MOD_ID)) {
            IndustrialForegoingDetect.register();
        }
        if (ModList.get().isLoaded(PneumaticCraftDetect.MOD_ID)) {
            PneumaticCraftDetect.register();
        }
        if (ModList.get().isLoaded(EnderIoDetect.MOD_ID)) {
            EnderIoDetect.register();
        }
        if (ModList.get().isLoaded(OritechDetect.MOD_ID)) {
            OritechDetect.register();
        }
        if (ModList.get().isLoaded(ActuallyAdditionsDetect.MOD_ID)) {
            ActuallyAdditionsDetect.register();
        }
        if (ModList.get().isLoaded(ImmersiveEngineeringDetect.MOD_ID)) {
            ImmersiveEngineeringDetect.register();
        }
        if (ModList.get().isLoaded(MysticalAgricultureDetect.MOD_ID)) {
            MysticalAgricultureDetect.register();
        }
        if (ModList.get().isLoaded(ModernIndustrializationDetect.MOD_ID)) {
            ModernIndustrializationDetect.register();
        }
        RefinedStorageCompat.init();
        PolymorphCompat.install(ModList.get().isLoaded(PolymorphCompat.MOD_ID));
        StorageShowcase.register();
    }
}
