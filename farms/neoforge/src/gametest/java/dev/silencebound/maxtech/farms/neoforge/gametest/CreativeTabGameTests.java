package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.mineral.CrystalContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.farms.registry.FarmsCreativeTab;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Farms' own creative tab lists its items in order, and the vanilla tabs no longer list any of them. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class CreativeTabGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final String NAME = "creative_tab_lists_farms";

    private CreativeTabGameTests() {
    }

    /** The test function, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(NAME), () -> CreativeTabGameTests::listsFarms);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("creative_tab"));
        event.registerTest(MaxtechFarms.id(NAME),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(NAME)),
                        new TestData<>(environment, STRUCTURE, 20, 0, true)));
    }

    private static void listsFarms(GameTestHelper helper) {
        List<Item> farms = items(helper, FarmsCreativeTab.FARMS.get());
        List<Item> expected = new ArrayList<>(List.of(FarmsContent.LAB_HUB_ITEM.get(),
                FarmsContent.FLUID_PORT_ITEM.get(), LabTubes.TUBE.item().get(), FarmsContent.VAT_CAGE_ITEM.get(),
                FarmsContent.VAT_CONTROLLER_ITEM.get(), FarmsContent.MIXER_ITEM.get(),
                FarmsContent.EXPERIMENT_BENCH_ITEM.get(), BreedingContent.GENE_BRIDGE_ITEM.get(),
                FarmsContent.CANISTER_SMALL.get(), FarmsContent.CANISTER_MEDIUM.get(),
                FarmsContent.CANISTER_LARGE.get(), NutrientFluids.BASIC_BUCKET.get(),
                NutrientFluids.ENRICHED_BUCKET.get(), NutrientFluids.ADVANCED_BUCKET.get(),
                NutrientFluids.GEL_BUCKET.get(), NutrientFluids.NUCLEOTIDE_MIX.get(), FarmsContent.SAMPLER.get(),
                FarmsContent.VIAL.get(), FarmsContent.upgrade(SamplerUpgrades.Kind.RANGE, 1).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.RANGE, 2).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.RANGE, 3).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.SPEED, 1).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.SPEED, 2).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.SPEED, 3).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.MINERAL, 1).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.BOTANY, 1).get(),
                FarmsContent.upgrade(SamplerUpgrades.Kind.HUSBANDRY, 1).get()));
        for (VatUpgradeItem.Kind kind : VatUpgradeItem.Kind.values()) {
            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                expected.add(FarmsContent.vatUpgrade(kind, tier).get());
            }
        }
        for (RegistryEntry<Item, ? extends Item> material : MaterialContent.items()) {
            expected.add(material.get());
        }
        for (RegistryEntry<Item, ? extends Item> bed : BedContent.items()) {
            expected.add(bed.get());
        }
        expected.add(MineralVatContent.MINERAL_VAT_ITEM.get());
        expected.add(SoilRackContent.SOIL_TRAY_ITEM.get());
        expected.add(SoilRackContent.CONTROLLER_ITEM.get());
        expected.add(SoilRackContent.RACK_CATWALK_ITEM.get());
        expected.add(SoilRackContent.RACK_LADDER_ITEM.get());
        expected.add(SoilRackContent.ZONE_TOOL.get());
        expected.add(StallContent.STALL_ITEM.get());
        expected.add(StallContent.BIG_STALL_ITEM.get());
        expected.add(StallContent.CONTROLLER_ITEM.get());
        for (var crystal : CrystalContent.items()) {
            expected.add(crystal.get());
        }
        for (RegistryEntry<Item, ? extends Item> forge : BioForgeContent.items()) {
            expected.add(forge.get());
        }
        for (RegistryEntry<Item, ToolCardItem> card : AnimalContent.cards()) {
            expected.add(card.get());
        }
        for (RegistryEntry<Item, CatalystItem> catalyst : BoosterContent.catalysts()) {
            expected.add(catalyst.get());
        }
        expected.add(BoosterContent.CLIMATE_CARD.get());
        helper.assertValueEqual(farms, expected, "Farms tab");
        for (ResourceKey<CreativeModeTab> key : List.of(CreativeModeTabs.FUNCTIONAL_BLOCKS,
                CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            List<Item> vanilla = items(helper, BuiltInRegistries.CREATIVE_MODE_TAB.getOrThrow(key));
            for (Item item : expected) {
                helper.assertFalse(vanilla.contains(item), item + " in " + key.location());
            }
        }
        helper.succeed();
    }

    private static List<Item> items(GameTestHelper helper, CreativeModeTab tab) {
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), false,
                helper.getLevel().registryAccess()));
        List<Item> items = new ArrayList<>();
        for (ItemStack stack : tab.getDisplayItems()) {
            items.add(stack.getItem());
        }
        return items;
    }
}
