package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.mineral.CrystalContent;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatMedium;
import dev.silencebound.maxtech.farms.mineral.MineralVatMineral;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Cultured crystals (FM4 item 9, owner 2026-12-07): a crystal seed in a mineral vat stays and grows one crystal a
 * cycle, only the one of the tank's tier (basic dull, enriched clear, advanced radiant); it rolls in the same pass as a
 * gel vat; a save mid-cycle keeps seed and cycle; the crystals carry their {@code c:gems} tags and stay on in vanilla
 * mode.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class CrystalGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos VAT = RollGameTests.VAT;
    /** The mineral vat beside a gel vat: the tube's side no gel vat uses. */
    private static final BlockPos BESIDE_GEL = new BlockPos(2, 1, 0);
    private static final String SUCCEED = "success.curve;success.maxPercent;minerals.crystalSuccessPercent";
    private static final String SUCCEED_VALUES = "1=100;100;100";
    /** A specimen curve that never succeeds, beside a seed chance that always does. */
    private static final String CURVE_FAILS_VALUES = "1=0;100;100";
    /** Same cycles for both kinds, so a gel vat and the seed fall due in the same pass. */
    private static final String SAME_CYCLES = SUCCEED + ";rolls.cycleTicksI;minerals.cycleTicks";
    private static final String SAME_CYCLES_VALUES = SUCCEED_VALUES + ";400;400";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("crystal_grows_basic",
            new Test(helper -> grows(helper, MediumTier.BASIC), SUCCEED, SUCCEED_VALUES), "crystal_grows_enriched",
            new Test(helper -> grows(helper, MediumTier.ENRICHED), SUCCEED, SUCCEED_VALUES), "crystal_grows_advanced",
            new Test(helper -> grows(helper, MediumTier.ADVANCED), SUCCEED, SUCCEED_VALUES), "crystal_seed_with_mobs",
            new Test(CrystalGameTests::withMobs, SAME_CYCLES, SAME_CYCLES_VALUES), "crystal_seed_save_load",
            new Test(CrystalGameTests::saveLoad, SUCCEED, SUCCEED_VALUES), "crystal_tags",
            new Test(CrystalGameTests::tags, SUCCEED, SUCCEED_VALUES), "crystal_seed_fixed_chance",
            new Test(CrystalGameTests::fixedChance, SUCCEED, CURVE_FAILS_VALUES));

    private CrystalGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 3 * MineralVatGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * One cycle on {@code tier} medium gives exactly one of its crystal and none of the others; the seed stays, and the
     * screen, the panel and the block show the seed growing that crystal.
     */
    private static void grows(GameTestHelper helper, MediumTier tier) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, tier, 1000, 5000);
        MineralVatBlockEntity vat = seedVat(helper, VAT);
        Item crystal = CrystalContent.of(tier).get();
        ResourceLocation crystalId = BuiltInRegistries.ITEM.getKey(crystal);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, crystal), 1, "the tier's crystal");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), 1, "nothing else in the output");
                    helper.assertTrue(vat.specimen().is(BedContent.CRYSTAL_SEED.get()), "the seed stays");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.mineralsNutrientPerCycle(), "nutrient left");
                    helper.assertValueEqual(MineralVatStatus.of(vat), MineralVatStatus.RUNNING, "the status");
                    helper.assertValueEqual(MineralVatMineral.of(vat), MineralVatMineral.CRYSTAL_SEED,
                            "the mineral line");
                    helper.assertValueEqual(MineralVatMedium.of(vat), switch (tier) {
                        case BASIC -> MineralVatMedium.SEED_BASIC;
                        case ENRICHED -> MineralVatMedium.SEED_ENRICHED;
                        case ADVANCED -> MineralVatMedium.SEED_ADVANCED;
                    }, "the medium line");
                    helper.assertValueEqual(vat.stability(), Specimen.MIN_VALUE, "a seed's stability");
                    helper.assertValueEqual(vat.mineral().orElse(null), MineralCultures.CRYSTAL_SEED,
                            "the seed is its own mineral");
                    helper.assertValueEqual(vat.panel().mineral(), crystalId, "the panel shows the crystal");
                    CompoundTag tag = vat.getUpdateTag(helper.getLevel().registryAccess());
                    helper.assertValueEqual(tag.getString("shown"), crystalId.toString(), "the block shows it");
                }).thenSucceed();
    }

    /**
     * A cow vat and a crystal seed start their cycles in the same pass and roll in the same pass: the first pass that
     * rolls rolls both and puts beef and a dull crystal into the hub.
     */
    private static void withMobs(GameTestHelper helper) {
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        seedVat(helper, BESIDE_GEL);
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() > 0, "a pass rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "both in the first pass");
                    helper.assertValueEqual(RollGameTests.count(hub, CrystalContent.DULL_CRYSTAL.get()), 1,
                            "the seed's dull crystal");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the cow's beef");
                }).thenSucceed();
    }

    /**
     * A seed's chance is {@code minerals.crystalSuccessPercent}, not the specimen curve (owner 2026-12-07): with a
     * curve that never succeeds and a seed chance of 100 %, the first cycle still grows a crystal, and the panel shows
     * 100 %.
     */
    private static void fixedChance(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = seedVat(helper, VAT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, CrystalContent.DULL_CRYSTAL.get()), 1,
                            "the seed's crystal despite the curve");
                    helper.assertValueEqual(vat.panel().chancePercent(), 100, "the panel's chance");
                }).thenSucceed();
    }

    /** A save mid-cycle keeps the seed and the cycle: after the load it rolls once, at the saved time. */
    private static void saveLoad(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 1000, 5000);
        seedVat(helper, VAT);
        long[] due = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(MineralVatGameTests.cycle() / 2, () -> {
                    MineralVatBlockEntity vat = MineralVatGameTests.vat(helper, VAT);
                    due[0] = vat.nextRoll();
                    helper.assertTrue(due[0] > helper.getLevel().getGameTime(), "mid-cycle");
                    MineralVatBlockEntity loaded = MineralVatGameTests.reload(helper, vat);
                    helper.assertValueEqual(loaded.nextRoll(), due[0], "next roll after the load");
                    helper.assertTrue(loaded.specimen().is(BedContent.CRYSTAL_SEED.get()), "the seed after the load");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "rolled after the load"))
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now >= due[0] && now <= due[0] + 5,
                            "rolled at the saved time " + due[0] + ", now " + now);
                    helper.assertValueEqual(RollGameTests.count(hub, CrystalContent.CLEAR_CRYSTAL.get()), 1,
                            "one roll's clear crystal");
                }).thenSucceed();
    }

    /** Each crystal is in {@code c:gems/<name>} and {@code c:gems}, and none is turned off in vanilla mode. */
    private static void tags(GameTestHelper helper) {
        for (MediumTier tier : MediumTier.values()) {
            ItemStack crystal = new ItemStack(CrystalContent.of(tier).get());
            String name = CrystalContent.of(tier).id().getPath();
            helper.assertValueEqual(CrystalContent.tag(tier).location().toString(), "c:gems/" + name, "the tag id");
            helper.assertTrue(crystal.is(CrystalContent.tag(tier)), name + " in its c:gems tag");
            helper.assertTrue(crystal.is(Tags.Items.GEMS), name + " in c:gems");
            helper.assertFalse(MaterialSwitch.turnedOff(crystal.getItem(), MaterialMode.VANILLA),
                    name + " stays on in vanilla mode");
        }
        helper.assertTrue(MineralVatBlockEntity.accepts(new ItemStack(BedContent.CRYSTAL_SEED.get())),
                "the vat takes a seed");
        helper.assertFalse(MineralVatBlockEntity.accepts(new ItemStack(CrystalContent.DULL_CRYSTAL.get())),
                "the vat refuses a crystal");
        helper.succeed();
    }

    private static MineralVatBlockEntity seedVat(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, MineralVatContent.MINERAL_VAT.get());
        MineralVatBlockEntity vat = MineralVatGameTests.vat(helper, pos);
        helper.assertTrue(vat.insert(new ItemStack(BedContent.CRYSTAL_SEED.get(), 3)), "the seed goes in");
        return vat;
    }

    private static LabNetwork lab(GameTestHelper helper) {
        LabNetwork lab = LabNetwork.at(helper.getLevel(), helper.absolutePos(RollGameTests.TUBE)).orElse(null);
        if (lab == null) {
            throw new GameTestAssertException("no lab network at the tube");
        }
        return lab;
    }
}
