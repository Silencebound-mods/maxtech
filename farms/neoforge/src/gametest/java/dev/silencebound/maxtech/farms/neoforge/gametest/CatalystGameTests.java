package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.BoosterNote;
import dev.silencebound.maxtech.farms.booster.CatalystItem;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.farms.forge.BioForgeBlockEntity;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Catalysts and booster slots (FM7 item 5a): a creeper's discs, which need a skeleton's kill, drop in a gel vat only
 * with a catalyst, at its tier's chance (III certain, I at 25 % or what the config says); a catalyst lasts so many
 * successful cycles that it opened drops in, then it is gone and the discs stop; failed cycles and loot without such
 * drops do not wear it. The booster slots drop and save with their block, an older save loads with them empty, and a
 * stall row's catalyst opens the drops of every stall in the row (the test pack gives ocelots a diamond behind a
 * skeleton's kill). Passes are run directly, as in {@link DropTierGameTests}.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class CatalystGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    /** Free rolls that always succeed, as in {@link DropTierGameTests}, and catalysts that do not wear out. */
    private static final String VAT = "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;"
            + "danger.basicMaxClass;boosters.catalystCycles";
    private static final String VAT_VALUES = "1=100;100;0;0;5;100000";
    /** Kills per cycle of batch upgrade IV, the preset's 16. */
    private static final int KILLS = 16;
    /** The stall row beside the lab tube, as in {@link StallRowGameTests}. */
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos STALL = new BlockPos(4, 1, 1);
    private static final String STALLS = "success.curve;success.maxPercent;boosters.catalystCycles";
    private static final String STALL_VALUES = "1=100;100;100000";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("catalyst_tier_iii_opens_discs",
                    new Test(CatalystGameTests::tierThreeOpensDiscs, VAT, VAT_VALUES)),
            Map.entry("catalyst_research_gates_tier_iii",
                    new Test(CatalystGameTests::researchGatesTierThree, VAT + ";research.mode", VAT_VALUES + ";tree")),
            Map.entry("catalyst_tier_i_quarter", new Test(CatalystGameTests::tierOneQuarter, VAT, VAT_VALUES)),
            Map.entry("catalyst_tier_i_config_certain",
                    new Test(CatalystGameTests::tierOneConfigCertain, VAT + ";boosters.catalystPercentI",
                            VAT_VALUES + ";100")),
            Map.entry("catalyst_used_up_stops",
                    new Test(CatalystGameTests::usedUpStops, VAT, VAT_VALUES.replace(";100000", ";3"))),
            Map.entry("catalyst_failed_cycles_no_wear",
                    new Test(CatalystGameTests::failedCyclesNoWear, VAT, VAT_VALUES.replace("1=100", "1=0,10=100"))),
            Map.entry("catalyst_nothing_to_open_no_wear",
                    new Test(CatalystGameTests::nothingToOpenNoWear, VAT, VAT_VALUES)),
            Map.entry("catalyst_gel_vat_drops", new Test(CatalystGameTests::gelVatDrops, "", "")),
            Map.entry("catalyst_mineral_vat_keeps", new Test(CatalystGameTests::mineralVatKeeps, "", "")),
            Map.entry("catalyst_row_controller_keeps", new Test(CatalystGameTests::rowControllerKeeps, "", "")),
            Map.entry("catalyst_save_and_load", new Test(CatalystGameTests::saveAndLoad, "", "")),
            Map.entry("catalyst_old_save_empty_boosters", new Test(CatalystGameTests::oldSaveEmptyBoosters, "", "")),
            Map.entry("catalyst_row_shared", new Test(CatalystGameTests::rowShared, STALLS, STALL_VALUES)),
            Map.entry("catalyst_forge_i", new Test(CatalystGameTests::forgeOne, "", "")),
            Map.entry("catalyst_forge_ii_keeps_wear",
                    new Test(helper -> forgeUpgrade(helper, 1, new ItemStack(BioForgeContent.BIO_BRONZE_INGOT.get()),
                            BoosterContent.CATALYST_II.get()), "", "")),
            Map.entry("catalyst_forge_iii_void_alloy",
                    new Test(helper -> forgeUpgrade(helper, 2, new ItemStack(BioForgeContent.VOID_ALLOY_INGOT.get()),
                            BoosterContent.CATALYST_III.get()), "", "")),
            Map.entry("catalyst_forge_iii_verdant_steel",
                    new Test(helper -> forgeUpgrade(helper, 2, new ItemStack(BioForgeContent.VERDANT_STEEL_INGOT.get()),
                            BoosterContent.CATALYST_III.get()), "", "")));

    private CatalystGameTests() {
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
                            new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    // ---- what a catalyst opens

    /**
     * A catalyst III opens every disc: 5 cycles of 16 kills give 80, and the creeper vat beside it without a catalyst
     * gives none. The screen line says the catalyst opens drops; the catalyst counts the 5 cycles.
     */
    private static void tierThreeOpensDiscs(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVat boosted = creeper(helper, RollGameTests.VAT, 3);
        creeper(helper, RollGameTests.VAT_2, 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(BoosterNote.of(boosted.catalystTier(), boosted.catalystOpens()), BoosterNote.OPENS,
                    "the screen line");
            Map<Item, Integer> drops = DropTierGameTests.passes(helper, hub, 5);
            helper.assertValueEqual(discs(drops), 5 * KILLS, "discs of 5 cycles at 100 %, none from the other vat");
            helper.assertTrue(drops.getOrDefault(Items.GUNPOWDER, 0) > 0, "gunpowder still rolls");
            helper.assertValueEqual(CatalystItem.uses(boosted.slots().stack(GelVat.CATALYST)), 5, "cycles counted");
        });
    }

    /**
     * With research on, a catalyst III in a vat of a team without Output III opens nothing and takes no wear; a once
     * any tab's Output III is done the catalyst III opens every disc.
     */
    private static void researchGatesTierThree(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        UUID team = UUID.randomUUID();
        GelVat gated = creeper(helper, RollGameTests.VAT, 3);
        gated.setOwner(GelVat.ownedBy(team));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 3)), 0,
                    "no discs from an unresearched catalyst III");
            helper.assertValueEqual(CatalystItem.uses(gated.slots().stack(GelVat.CATALYST)), 0, "no wear");
            helper.assertValueEqual(
                    Research.grant(Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, team),
                            MaxtechFarms.id("crops/output_3")),
                    Research.Result.DONE, "granting crops/output_3");
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 3)), 3 * gated.kills(),
                    "discs once researched");
            helper.assertValueEqual(CatalystItem.uses(gated.slots().stack(GelVat.CATALYST)), 3, "wear counted");
        });
    }

    /** A catalyst I opens a quarter: 40 cycles of 16 kills give about 160 discs (standard deviation 11). */
    private static void tierOneQuarter(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        creeper(helper, RollGameTests.VAT, 1);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            int discs = discs(DropTierGameTests.passes(helper, hub, 40));
            helper.assertTrue(discs >= 110 && discs <= 210, "discs in 640 kills at 25 %, got " + discs);
        });
    }

    /** With {@code boosters.catalystPercentI} at 100, a catalyst I opens every disc. */
    private static void tierOneConfigCertain(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        creeper(helper, RollGameTests.VAT, 1);
        DropTierGameTests.whenRolling(helper, hub, () -> helper
                .assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 4)), 4 * KILLS, "discs at 100 %"));
    }

    /**
     * A catalyst lasting 3 cycles opens 3 cycles' discs, wears a cycle each (the bar shows), and is gone after the
     * third; the next cycles give no discs.
     */
    private static void usedUpStops(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVat vat = creeper(helper, RollGameTests.VAT, 3);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 2)), 2 * KILLS, "two cycles' discs");
            ItemStack worn = vat.slots().stack(GelVat.CATALYST);
            helper.assertValueEqual(CatalystItem.uses(worn), 2, "two cycles used");
            helper.assertTrue(worn.isBarVisible(), "the bar shows the wear");
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 1)), KILLS, "the last cycle's discs");
            helper.assertTrue(vat.slots().stack(GelVat.CATALYST).isEmpty(), "the used-up catalyst is gone");
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 3)), 0, "no discs without it");
        });
    }

    /**
     * Cycles that fail (a stability 1 specimen at 0 %) pay but roll nothing: that vat's catalyst is not worn and gives
     * no disc. The stability 10 vat beside it succeeds every cycle (100 %) and its catalyst wears once per cycle.
     */
    private static void failedCyclesNoWear(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVat failing = creeper(helper, RollGameTests.VAT, 3);
        GelVat succeeding = creeper(helper, RollGameTests.VAT_2, 3);
        succeeding.setSpecimen(SpecimenItem.of(new Specimen(SpecimenKind.MOB,
                ResourceLocation.withDefaultNamespace("creeper"), 10, 1, 1, 1, Set.of())));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            long before = RollGameTests.rolls(helper).rolled();
            helper.assertValueEqual(discs(DropTierGameTests.passes(helper, hub, 5)), 5 * KILLS,
                    "discs of the succeeding vat only");
            helper.assertTrue(RollGameTests.rolls(helper).rolled() >= before + 10, "both vats' cycles ran");
            helper.assertValueEqual(CatalystItem.uses(failing.slots().stack(GelVat.CATALYST)), 0,
                    "no wear from failed cycles");
            helper.assertValueEqual(CatalystItem.uses(succeeding.slots().stack(GelVat.CATALYST)), 5,
                    "one wear per successful cycle");
        });
    }

    /**
     * A cow's loot has nothing a catalyst opens: its cycles succeed and leave the catalyst as it was, and the screen
     * line says so.
     */
    private static void nothingToOpenNoWear(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVat cow = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        cow.slots().set(GelVat.CATALYST, catalyst(3, 0));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(BoosterNote.of(cow.catalystTier(), cow.catalystOpens()), BoosterNote.NOTHING,
                    "the screen line");
            helper.assertTrue(DropTierGameTests.passes(helper, hub, 5).getOrDefault(Items.BEEF, 0) > 0, "beef rolls");
            helper.assertValueEqual(CatalystItem.uses(cow.slots().stack(GelVat.CATALYST)), 0, "no wear");
        });
    }

    // ---- slots drop, save and load

    /** A broken gel vat controller drops its catalyst with its wear, and its climate slot takes no other item. */
    private static void gelVatDrops(GameTestHelper helper) {
        GelVat vat = RollGameTests.cage(helper, RollGameTests.VAT, 1, 1, 1, -1);
        ItemStack catalyst = catalyst(2, 7);
        vat.slots().set(GelVat.CATALYST, catalyst.copy());
        helper.assertFalse(vat.slots().accepts(GelVat.CLIMATE, catalyst), "the climate slot takes no catalyst");
        helper.assertFalse(vat.slots().accepts(GelVat.CATALYST, new ItemStack(Items.DIAMOND)), "nor a diamond");
        helper.getLevel().destroyBlock(helper.absolutePos(RollGameTests.VAT), true);
        AABB around = new AABB(helper.absolutePos(RollGameTests.VAT)).inflate(3);
        List<ItemEntity> found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around,
                entity -> ItemStack.isSameItemSameComponents(entity.getItem(), catalyst));
        helper.assertValueEqual(found.size(), 1, "the worn catalyst dropped");
        helper.succeed();
    }

    /** A mineral vat drops itself with its catalyst; placed again it holds it. */
    private static void mineralVatKeeps(GameTestHelper helper) {
        MineralVatBlockEntity vat = MineralVatGameTests.mineralVat(helper, RollGameTests.VAT, MineralBed.CINDERITE);
        ItemStack catalyst = catalyst(1, 3);
        vat.slots().set(MineralVatBlockEntity.CATALYST, catalyst.copy());
        ItemStack dropped = breakAndPickUp(helper, RollGameTests.VAT);
        helper.assertTrue(dropped.is(MineralVatContent.MINERAL_VAT_ITEM.get()), "the vat dropped itself");
        helper.setBlock(RollGameTests.VAT.below(), Blocks.STONE);
        RollGameTests.use(helper, RollGameTests.player(helper), dropped, RollGameTests.VAT.below());
        MineralVatBlockEntity placed = MineralVatGameTests.vat(helper, RollGameTests.VAT);
        helper.assertTrue(
                ItemStack.isSameItemSameComponents(placed.slots().stack(MineralVatBlockEntity.CATALYST), catalyst),
                "the catalyst came back");
        helper.succeed();
    }

    /** A stall row's controller drops itself with its catalyst; placed again it holds it. */
    private static void rowControllerKeeps(GameTestHelper helper) {
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(net.minecraft.world.entity.EntityType.COW, null));
        ItemStack catalyst = catalyst(3, 11);
        row.slots().set(row.catalystSlot(), catalyst.copy());
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);
        ItemStack dropped = breakAndPickUp(helper, CONTROLLER);
        helper.assertTrue(dropped.is(StallContent.CONTROLLER_ITEM.get()), "the controller dropped itself");
        RollGameTests.use(helper, RollGameTests.player(helper), dropped, CONTROLLER.below());
        StallRowControllerBlockEntity placed = StallRowGameTests.controller(helper, CONTROLLER);
        helper.assertTrue(ItemStack.isSameItemSameComponents(placed.slots().stack(placed.catalystSlot()), catalyst),
                "the catalyst came back");
        helper.succeed();
    }

    /** Save and load keep a worn catalyst in a gel vat, a mineral vat and a stall row's controller. */
    private static void saveAndLoad(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT_2, "creeper");
        ItemStack worn = catalyst(2, 9);
        vat.slots().set(GelVat.CATALYST, worn.copy());
        GelVat loaded = RollGameTests.reload(helper, vat);
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.slots().stack(GelVat.CATALYST), worn),
                "the gel vat's catalyst");
        helper.assertValueEqual(CatalystItem.uses(loaded.slots().stack(GelVat.CATALYST)), 9, "its wear");

        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(net.minecraft.world.entity.EntityType.COW, null));
        row.slots().set(row.catalystSlot(), worn.copy());
        StallRowControllerBlockEntity reloadedRow = reload(helper, row, StallRowControllerBlockEntity.class);
        helper.assertTrue(
                ItemStack.isSameItemSameComponents(reloadedRow.slots().stack(reloadedRow.catalystSlot()), worn),
                "the row's catalyst");

        BlockPos mineralAt = new BlockPos(1, 1, 3);
        MineralVatBlockEntity mineral = MineralVatGameTests.mineralVat(helper, mineralAt, MineralBed.PHOSPHORITE);
        mineral.slots().set(MineralVatBlockEntity.CATALYST, worn.copy());
        MineralVatBlockEntity reloadedMineral = MineralVatGameTests.reload(helper, mineral);
        helper.assertTrue(
                ItemStack.isSameItemSameComponents(reloadedMineral.slots().stack(MineralVatBlockEntity.CATALYST), worn),
                "the mineral vat's catalyst");
        helper.succeed();
    }

    /**
     * A save from before the booster slots (five slots, the last upgrade in slot 4) loads with its upgrade where it
     * was, both booster slots empty and nothing left over.
     */
    private static void oldSaveEmptyBoosters(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "creeper");
        ItemStack upgrade = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
        vat.slots().set(4, upgrade.copy());
        vat.slots().set(GelVat.CATALYST, catalyst(3, 0));
        GelVat loaded = RollGameTests.reload(helper, vat, state -> {
            // What an older Farms saved: slots 0 to 4 only.
            ListTag items = state.getCompound("items").getList("items", Tag.TAG_COMPOUND);
            items.removeIf(entry -> ((CompoundTag) entry).getInt("slot") > 4);
        });
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.slots().stack(4), upgrade),
                "the old last upgrade slot");
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.specimen(), RollGameTests.specimen("creeper")),
                "the specimen");
        helper.assertTrue(loaded.slots().stack(GelVat.CATALYST).isEmpty(), "an empty catalyst slot");
        helper.assertTrue(loaded.slots().stack(GelVat.CLIMATE).isEmpty(), "an empty climate slot");
        helper.assertTrue(loaded.slots().overflow().isEmpty(), "nothing left over");
        helper.succeed();
    }

    // ---- a row's shared slot

    /**
     * Two ocelot stalls in one row with a catalyst III in the controller: every success of either stall opens its
     * diamond, and each wears the one catalyst.
     */
    private static void rowShared(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1_000_000, 10_000_000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(net.minecraft.world.entity.EntityType.OCELOT, null));
        StallRowGameTests.place(helper, STALL.east());
        StallBlockEntity second = StallRowGameTests.stall(helper, STALL.east());
        second.setSpecimen(StallRowGameTests.animal(net.minecraft.world.entity.EntityType.OCELOT, null));
        row.slots().set(row.catalystSlot(), catalyst(3, 0));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(row.plots().size(), 2, "two stalls in the row");
            helper.assertTrue(row.catalystOpens(), "the row's catalyst opens the ocelots' drop");
            int diamonds = DropTierGameTests.passes(helper, hub, 3).getOrDefault(Items.DIAMOND, 0);
            helper.assertValueEqual(diamonds, 6, "a diamond per cycle of each stall");
            helper.assertValueEqual(CatalystItem.uses(row.slots().stack(row.catalystSlot())), 6,
                    "both stalls wear the one catalyst");
        });
    }

    // ---- bio-forge recipes

    /** Biomass and a bucket of nucleotide gel make a new catalyst I, and the empty bucket comes back. */
    private static void forgeOne(GameTestHelper helper) {
        BioForgeBlockEntity forge = BioForgeGameTests.forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(BioForgeContent.BIOMASS.get()));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(NutrientFluids.GEL_BUCKET.get()));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertFalse(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "a result"))
                .thenExecute(() -> {
                    ItemStack result = forge.slots().stack(BioForgeBlockEntity.RESULT);
                    helper.assertTrue(ItemStack.isSameItemSameComponents(result, catalyst(1, 0)), "a new catalyst I");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).is(Items.BUCKET),
                            "the bucket came back");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(), "biomass used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).isEmpty(), "gel used");
                }).thenSucceed();
    }

    /** A worn catalyst of {@code tier} and {@code alloy} make the next tier, {@code next}, with the same spent uses. */
    private static void forgeUpgrade(GameTestHelper helper, int tier, ItemStack alloy, Item next) {
        BioForgeBlockEntity forge = BioForgeGameTests.forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, catalyst(tier, 20));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, alloy);
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertFalse(forge.slots().stack(BioForgeBlockEntity.RESULT).isEmpty(), "a result"))
                .thenExecute(() -> {
                    ItemStack result = forge.slots().stack(BioForgeBlockEntity.RESULT);
                    helper.assertTrue(result.is(next), "the next tier, got " + result);
                    helper.assertValueEqual(CatalystItem.uses(result), 20, "the spent uses carried over");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST).isEmpty(),
                            "the old catalyst used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.INPUT_FIRST + 1).isEmpty(),
                            "the alloy used");
                    helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.BYPRODUCT).isEmpty(), "no byproduct");
                }).thenSucceed();
    }

    // ---- helpers

    /** A creeper vat with batch upgrade IV and a new catalyst of {@code tier} (0 for none). */
    private static GelVat creeper(GameTestHelper helper, BlockPos pos, int tier) {
        GelVat vat = DropTierGameTests.vat(helper, pos, "creeper", 0);
        if (tier > 0) {
            vat.slots().set(GelVat.CATALYST, catalyst(tier, 0));
        }
        return vat;
    }

    /** A catalyst of {@code tier} used for {@code uses} cycles. */
    static ItemStack catalyst(int tier, int uses) {
        ItemStack stack = new ItemStack(BoosterContent.catalysts().get(tier - 1).get());
        if (uses > 0) {
            stack.set(BoosterContent.CATALYST_USES.get(), uses);
        }
        return stack;
    }

    private static int discs(Map<Item, Integer> drops) {
        int discs = 0;
        for (Map.Entry<Item, Integer> drop : drops.entrySet()) {
            if (drop.getKey().builtInRegistryHolder().is(net.minecraft.tags.ItemTags.CREEPER_DROP_MUSIC_DISCS)) {
                discs += drop.getValue();
            }
        }
        return discs;
    }

    private static ItemStack breakAndPickUp(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
        AABB around = new AABB(helper.absolutePos(pos)).inflate(1.5);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
        helper.assertValueEqual(drops.size(), 1, "dropped item entities at " + pos);
        ItemStack dropped = drops.get(0).getItem().copy();
        drops.get(0).discard();
        return dropped;
    }

    /** Saves {@code entity} and loads it again as its chunk would; returns the new block entity. */
    private static <T extends BlockEntity> T reload(GameTestHelper helper, T entity, Class<T> type) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = entity.saveWithFullMetadata(level.registryAccess());
        entity.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(entity.getBlockPos(), entity.getBlockState(), saved,
                level.registryAccess());
        if (!type.isInstance(loaded)) {
            throw new GameTestAssertException("the block entity did not load");
        }
        T again = type.cast(loaded);
        level.getChunkAt(entity.getBlockPos()).setBlockEntity(again);
        again.onLoad();
        return again;
    }
}
