package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallIdle;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallSize;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Stall rows (FM6 item 3a): a row forms from stalls across an aisle with one controller and follows broken blocks; a
 * cow's cycle yields its loot, and its milk only with the bucket card, as fluid into the row's tank or into an offered
 * bucket; a mooshroom's stew needs a bowl; a coloured sheep yields its colour, an old sheep specimen white; a stall
 * saved mid-cycle rolls at the saved time; stalls and the controller drop with their contents; a stall in a zone keeps
 * the zone's animal; full tanks pause the row and lose nothing; gel vats refuse new animal specimens but keep running
 * one they hold; the controller can stand in the aisle's mouth; its overflow is saved and dropped; empties and cards go
 * in by hand, in creative without leaving it, and a hopper adds one card per kind.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class StallRowGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation LARGE = MaxtechFarms.id("empty_9x7x9");
    /** Beside the lab tube at {@link RollGameTests#TUBE}. */
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos STALL = new BlockPos(4, 1, 1);
    private static final int CYCLE = 100;
    private static final String FAST = "success.curve;success.maxPercent;animals.cycleTicks";
    private static final String FAST_VALUES = "1=100;100;" + CYCLE;

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("stall_row_form_and_break", new Test(StallRowGameTests::formAndBreak, LARGE, "", "")),
            Map.entry("stall_row_cow_loot_without_card",
                    new Test(StallRowGameTests::cowWithoutCard, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_milk_as_fluid", new Test(StallRowGameTests::milkAsFluid, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_milk_into_bucket",
                    new Test(StallRowGameTests::milkIntoBucket, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_stew_needs_bowl",
                    new Test(StallRowGameTests::stewNeedsBowl, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_sheep_colour", new Test(StallRowGameTests::sheepColour, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_save_mid_cycle", new Test(StallRowGameTests::saveMidCycle, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_drop_keeps_contents",
                    new Test(StallRowGameTests::dropKeepsContents, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_zone_animal", new Test(StallRowGameTests::zoneAnimal, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_full_tank_pauses",
                    new Test(StallRowGameTests::fullTankPauses, SMALL, FAST + ";animals.rowTankMb",
                            FAST_VALUES + ";1000")),
            Map.entry("stall_row_vat_refuses_animal",
                    new Test(StallRowGameTests::vatRefusesAnimal, SMALL, FAST, FAST_VALUES)),
            Map.entry("stall_row_aisle_mouth", new Test(StallRowGameTests::aisleMouth, LARGE, "", "")),
            Map.entry("stall_row_overflow_saved_and_dropped",
                    new Test(StallRowGameTests::overflowSavedAndDropped, SMALL, FAST + ";animals.rowTankMb",
                            FAST_VALUES + ";1000")),
            Map.entry("stall_row_four_blocks", new Test(StallRowGameTests::fourBlocks, SMALL, "", "")),
            Map.entry("stall_row_big_stall_nine_blocks", new Test(StallRowGameTests::bigStallBlocks, SMALL, "", "")),
            Map.entry("stall_row_big_stall_need_room", new Test(StallRowGameTests::bigStallNeedsRoom, SMALL, "", "")),
            Map.entry("stall_row_mixed_row", new Test(StallRowGameTests::mixedRow, SMALL, "", "")),
            Map.entry("stall_row_specimen_refusal", new Test(StallRowGameTests::specimenRefusal, SMALL, "", "")),
            Map.entry("stall_row_refused_specimen_kept", new Test(StallRowGameTests::refusedKept, SMALL, "", "")),
            Map.entry("stall_row_four_blocks_need_room", new Test(StallRowGameTests::needsRoom, SMALL, "", "")),
            Map.entry("stall_row_idle_turns_head_only", new Test(StallRowGameTests::idleHeadOnly, SMALL, "", "")),
            Map.entry("stall_row_four_blocks_creative", new Test(StallRowGameTests::fourBlocksCreative, SMALL, "", "")),
            Map.entry("stall_row_use_survival", new Test(StallRowGameTests::useSurvival, SMALL, "", "")),
            Map.entry("stall_row_use_creative", new Test(StallRowGameTests::useCreative, SMALL, "", "")),
            Map.entry("stall_row_hopper_one_card_per_kind",
                    new Test(StallRowGameTests::hopperOneCardPerKind, SMALL, "", "")));

    private StallRowGameTests() {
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
                            new TestData<>(environment, test.getValue().structure(), 1200, 0, true)));
        }
    }

    /**
     * Two rows of three stalls across a one-block aisle with a controller at the end of one row form one row of six on
     * one layer; a broken stall leaves it, a broken controller ends it and a new one forms it again.
     */
    private static void formAndBreak(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, StallContent.CONTROLLER.get());
        for (int x = 2; x <= 4; x++) {
            place(helper, new BlockPos(x, 1, 1));
            place(helper, new BlockPos(x, 1, 3));
        }
        StallRowControllerBlockEntity row = controller(helper, controllerPos);
        helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "formed");
        helper.assertValueEqual(row.plots().size(), 6, "stalls on both sides of the aisle");
        helper.assertValueEqual(row.layers(), 1, "layers");
        helper.assertTrue(stall(helper, new BlockPos(4, 1, 3)).rack() == row, "a stall across the aisle joined");
        helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(3, 2, 3)), false);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 1, 3));
        helper.assertValueEqual(row.plots().size(), 5, "stalls after one broke by its roof");
        helper.getLevel().destroyBlock(helper.absolutePos(controllerPos), false);
        StallBlockEntity lone = stall(helper, new BlockPos(2, 1, 1));
        helper.assertTrue(lone.rack() == null, "a stall without a controller is in no row");
        lone.setSpecimen(animal(EntityType.COW, null));
        helper.assertValueEqual(StallStatus.of(lone), StallStatus.NO_ROW, "the status");
        helper.setBlock(controllerPos, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity again = controller(helper, controllerPos);
        helper.assertValueEqual(again.plots().size(), 5, "a new controller formed the row again");
        helper.assertTrue(lone.rack() == again, "the stall joined the new controller");
        helper.succeed();
    }

    /** A cow without cards yields its loot (beef, maybe leather) and no milk, at the cycle's price. */
    private static void cowWithoutCard(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(CYCLE / 2,
                        () -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "before the end"))
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    int beef = RollGameTests.count(hub, Items.BEEF);
                    helper.assertTrue(beef >= 1 && beef <= 3, "a cow's 1 to 3 beef, got " + beef);
                    helper.assertValueEqual(RollGameTests.count(hub, Items.MILK_BUCKET), 0, "no milk without a card");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub),
                            beef + RollGameTests.count(hub, Items.LEATHER), "beef and leather only");
                    helper.assertValueEqual(row.tank(0).amount() + row.tank(1).amount(), 0L, "no fluid");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.animalsNutrientPerCycle(), "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.animalsMuPerCycle(),
                            "MU left");
                }).thenSucceed();
    }

    /** With the bucket card and no buckets a cow's milk goes into the row's tank as 1000 mB of milk. */
    private static void milkAsFluid(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        helper.assertTrue(row.insertToolCard(card(ToolCardItem.Kind.BUCKET)), "the card went in");
        helper.assertFalse(row.insertToolCard(card(ToolCardItem.Kind.BUCKET)), "a second bucket card is refused");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(row.tank(0).amount(), 1000L, "1000 mB in the first tank");
                    helper.assertTrue(row.tank(0).resource().orElseThrow().fluid().isSame(NeoForgeMod.MILK.get()),
                            "of milk");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.MILK_BUCKET), 0, "no milk bucket");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "and the loot");
                    helper.assertTrue(row.slots().stack(StallRowControllerBlockEntity.CARD_FIRST)
                            .is(AnimalContent.card(ToolCardItem.Kind.BUCKET).get()), "the card stays");
                }).thenSucceed();
    }

    /** With the bucket card and two empty buckets in the input, one cycle fills one: a milk bucket, no fluid. */
    private static void milkIntoBucket(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        row.insertToolCard(card(ToolCardItem.Kind.BUCKET));
        ItemStack buckets = new ItemStack(Items.BUCKET, 2);
        helper.assertValueEqual(row.insertEmpties(buckets), 2, "two buckets went in");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.MILK_BUCKET), 1, "one milk bucket");
                    helper.assertValueEqual(row.available(Items.BUCKET), 1, "one bucket used");
                    helper.assertValueEqual(row.tank(0).amount() + row.tank(1).amount(), 0L, "no fluid");
                }).thenSucceed();
    }

    /** A mooshroom with the bowl card makes no stew and no fluid without a bowl; with one bowl it makes one stew. */
    private static void stewNeedsBowl(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.MOOSHROOM, null));
        row.insertToolCard(card(ToolCardItem.Kind.BOWL));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.MUSHROOM_STEW), 0, "no stew without a bowl");
                    helper.assertValueEqual(row.tank(0).amount() + row.tank(1).amount(), 0L, "no fluid");
                    helper.assertValueEqual(row.insertEmpties(new ItemStack(Items.BOWL)), 1, "a bowl went in");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "two"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.MUSHROOM_STEW), 1, "one stew");
                    helper.assertValueEqual(row.available(Items.BOWL), 0, "the bowl used");
                }).thenSucceed();
    }

    /**
     * A red sheep with the shears card yields red wool and no white; a sheep specimen without a colour, sampled before
     * colours were recorded, yields white.
     */
    private static void sheepColour(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.SHEEP, DyeColor.RED));
        row.insertToolCard(card(ToolCardItem.Kind.SHEARS));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertTrue(RollGameTests.count(hub, Items.RED_WOOL) >= 1, "red wool");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHITE_WOOL), 0, "no white wool");
                    stall(helper, STALL).take();
                    stall(helper, STALL).setSpecimen(animal(EntityType.SHEEP, null));
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "two"))
                .thenExecute(() -> helper.assertTrue(RollGameTests.count(hub, Items.WHITE_WOOL) >= 1,
                        "an old specimen's sheep is white"))
                .thenSucceed();
    }

    /** A stall saved and loaded mid-cycle keeps its next roll and rolls at the saved time. */
    private static void saveMidCycle(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        rowWith(helper, animal(EntityType.COW, null));
        long[] due = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(CYCLE / 2, () -> {
                    StallBlockEntity stall = stall(helper, STALL);
                    due[0] = stall.nextRoll();
                    helper.assertTrue(due[0] > helper.getLevel().getGameTime(), "mid-cycle");
                    StallBlockEntity loaded = reload(helper, stall);
                    helper.assertValueEqual(loaded.nextRoll(), due[0], "next roll after the load");
                    helper.assertValueEqual(loaded.placedAt(), stall.placedAt(), "place in the lab's order");
                    helper.assertFalse(loaded.specimen().isEmpty(), "the specimen after the load");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "rolled after the load"))
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now >= due[0] && now <= due[0] + 5,
                            "rolled at the saved time " + due[0] + ", now " + now);
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the roll's beef");
                    helper.assertValueEqual(lab(helper).specimenCount(), 1, "one stall in the lab");
                }).thenSucceed();
    }

    /**
     * A broken stall drops one item with its specimen; a broken controller one with its upgrade card, tool card,
     * empties, tank fluid and rate. Placed again by a player they hold the same and form the row again.
     */
    private static void dropKeepsContents(GameTestHelper helper) {
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.SHEEP, DyeColor.BLUE));
        ItemStack specimen = stall(helper, STALL).specimen().copy();
        ItemStack upgrade = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
        helper.assertTrue(row.insertCard(upgrade), "the upgrade went in");
        helper.assertTrue(row.insertToolCard(card(ToolCardItem.Kind.SHEARS)), "the tool card went in");
        helper.assertValueEqual(row.insertEmpties(new ItemStack(Items.BUCKET, 3)), 3, "the buckets went in");
        row.tank(1).set(FluidKey.of(NeoForgeMod.MILK.get()), 2500);
        row.setChosenRate(RateMode.BOOST);
        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(STALL.below(), Blocks.STONE);
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);
        ItemStack droppedStall = breakAndPickUp(helper, STALL);
        helper.assertBlockPresent(Blocks.AIR, STALL.above());
        ItemStack droppedController = breakAndPickUp(helper, CONTROLLER);
        helper.assertTrue(droppedStall.is(StallContent.STALL_ITEM.get()), "the stall dropped itself");
        helper.assertTrue(droppedController.is(StallContent.CONTROLLER_ITEM.get()), "the controller dropped itself");
        RollGameTests.use(helper, player, droppedController, CONTROLLER.below());
        RollGameTests.use(helper, player, droppedStall, STALL.below());
        StallBlockEntity placed = stall(helper, STALL);
        StallRowControllerBlockEntity placedRow = controller(helper, CONTROLLER);
        helper.assertTrue(ItemStack.isSameItemSameComponents(placed.specimen(), specimen), "the specimen");
        helper.assertTrue(ItemStack.isSameItemSameComponents(placedRow.slots().stack(0), upgrade), "the upgrade");
        helper.assertTrue(placedRow.slots().stack(StallRowControllerBlockEntity.CARD_FIRST)
                .is(AnimalContent.card(ToolCardItem.Kind.SHEARS).get()), "the tool card");
        helper.assertValueEqual(placedRow.available(Items.BUCKET), 3, "the buckets");
        helper.assertValueEqual(placedRow.tank(1).amount(), 2500L, "the milk");
        helper.assertValueEqual(placedRow.chosenRate(), RateMode.BOOST, "the rate");
        helper.assertValueEqual(placedRow.ownerRecord().owner(), player.getUUID(), "the placer owns it");
        helper.assertTrue(placedRow.isFormed() && placed.rack() == placedRow, "the placed stall is in the row");
        helper.assertFalse(StallBlock.isLower(helper.getBlockState(STALL.above())), "with its roof");
        helper.succeed();
    }

    /**
     * A stall with no specimen of its own in a zone holding a cow rolls the cow; taking it out of the zone leaves it
     * empty.
     */
    private static void zoneAnimal(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        place(helper, STALL);
        StallRowControllerBlockEntity row = controller(helper, CONTROLLER);
        int zone = row.createZone("Cows");
        helper.assertTrue(zone != RackZones.NONE, "a zone");
        row.zones().swapSpecimen(zone, animal(EntityType.COW, null));
        helper.assertTrue(row.assignZone(helper.absolutePos(STALL), zone), "the stall joined the zone");
        StallBlockEntity stall = stall(helper, STALL);
        helper.assertTrue(stall.specimen().isEmpty() && stall.hasPlant(), "the zone's cow, no own specimen");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the zone's cow's beef");
                    helper.assertTrue(row.unassignZone(helper.absolutePos(STALL)), "out of the zone");
                    helper.assertFalse(stall.hasPlant(), "empty again");
                }).thenSucceed();
    }

    /**
     * With both 1000 mB tanks full of water, a cycle's milk waits in the overflow and the row's stalls pause; draining
     * a tank lets the milk in, nothing lost, and the row rolls again.
     */
    private static void fullTankPauses(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 10_000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        row.insertToolCard(card(ToolCardItem.Kind.BUCKET));
        row.tank(0).set(FluidKey.of(Fluids.WATER), 1000);
        row.tank(1).set(FluidKey.of(Fluids.WATER), 1000);
        StallBlockEntity stall = stall(helper, STALL);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertTrue(row.isTankBlocked(), "the milk waits");
                    helper.assertValueEqual(row.fluidOverflow().get(0).getAmount(), 1000, "all of it");
                }).thenIdle(2 * CYCLE).thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "no roll while blocked");
                    helper.assertValueEqual(StallStatus.of(stall), StallStatus.TANK_FULL, "the status");
                    // Drained as a pipe would: through the capability's handler, in a transaction.
                    try (var transaction = dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction
                            .openRoot()) {
                        row.fluidHandler().extract(0,
                                dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource.of(Fluids.WATER), 1000,
                                transaction);
                        transaction.commit();
                    }
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "rolls again"))
                .thenExecute(() -> {
                    helper.assertValueEqual(row.tank(0).amount(), 1000L, "the waiting milk in the drained tank");
                    helper.assertTrue(row.tank(0).resource().orElseThrow().fluid().isSame(NeoForgeMod.MILK.get()),
                            "milk");
                    helper.assertValueEqual(row.fluidOverflow().get(0).getAmount(), 1000,
                            "the second cycle's milk waits, none lost");
                }).thenSucceed();
    }

    /**
     * Gel vats take no new animal specimens (a cow's mob specimen, sampled before stalls), while one already in a vat
     * keeps running; other mobs go in as before.
     */
    private static void vatRefusesAnimal(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        ItemStack cow = RollGameTests.specimen("cow");
        helper.assertFalse(GelVat.accepts(cow), "a cow's mob specimen is refused");
        helper.assertFalse(GelVat.accepts(animal(EntityType.COW, null)), "an animal specimen is refused");
        helper.assertTrue(GelVat.accepts(RollGameTests.specimen("zombie")), "a zombie goes in");
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "it runs"))
                .thenExecute(() -> {
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the cow's beef");
                    ItemStack taken = vat.take();
                    helper.assertFalse(vat.insert(taken), "taken out, it does not go back in");
                    helper.assertFalse(vat.slots().accepts(GelVat.SPECIMEN, taken), "nor through the slot");
                }).thenSucceed();
    }

    /**
     * Two rows of three stalls at z 1 and z 3 with the controller in the aisle's mouth at (1, 1, 2), diagonal to the
     * first stall of each row (E5, owner 2026-12-10), form one row of six; a controller one block further out, touching
     * nothing, forms none.
     */
    private static void aisleMouth(GameTestHelper helper) {
        for (int x = 2; x <= 4; x++) {
            place(helper, new BlockPos(x, 1, 1));
            place(helper, new BlockPos(x, 1, 3));
        }
        BlockPos apart = new BlockPos(0, 1, 2);
        helper.setBlock(apart, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity lone = controller(helper, apart);
        helper.assertValueEqual(lone.result(), RackScan.Result.NO_TRAYS, "a controller touching nothing");
        helper.setBlock(apart, Blocks.AIR);
        BlockPos mouth = new BlockPos(1, 1, 2);
        helper.setBlock(mouth, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity row = controller(helper, mouth);
        helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "formed from the aisle's mouth");
        helper.assertValueEqual(row.plots().size(), 6, "both rows");
        helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(2, 1, 1)), false);
        helper.assertValueEqual(row.plots().size(), 5, "a broken stall beside the mouth leaves the row");
        helper.succeed();
    }

    /**
     * Milk waiting in the overflow over two full tanks is saved with the controller and loaded back, and goes with the
     * controller's item when it breaks: placed again, the tanks and the overflow hold exactly what they held.
     */
    private static void overflowSavedAndDropped(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 10_000);
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        row.insertToolCard(card(ToolCardItem.Kind.BUCKET));
        row.tank(0).set(FluidKey.of(Fluids.WATER), 1000);
        row.tank(1).set(FluidKey.of(Fluids.LAVA), 1000);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(row.fluidOverflow().size(), 1, "the milk waits");
                    StallRowControllerBlockEntity loaded = reloadController(helper, row);
                    assertFluids(helper, loaded, "after the load");
                    helper.setBlock(CONTROLLER.below(), Blocks.STONE);
                    ItemStack dropped = breakAndPickUp(helper, CONTROLLER);
                    helper.assertTrue(dropped.is(StallContent.CONTROLLER_ITEM.get()), "the controller dropped itself");
                    RollGameTests.use(helper, RollGameTests.player(helper), dropped, CONTROLLER.below());
                    assertFluids(helper, controller(helper, CONTROLLER), "placed again");
                }).thenSucceed();
    }

    private static void assertFluids(GameTestHelper helper, StallRowControllerBlockEntity row, String when) {
        helper.assertValueEqual(row.tank(0).amount(), 1000L, "water " + when);
        helper.assertTrue(row.tank(0).resource().orElseThrow().fluid().isSame(Fluids.WATER), "water " + when);
        helper.assertValueEqual(row.tank(1).amount(), 1000L, "lava " + when);
        helper.assertValueEqual(row.fluidOverflow().size(), 1, "one waiting fluid " + when);
        helper.assertTrue(row.fluidOverflow().get(0).is(NeoForgeMod.MILK.get()), "milk " + when);
        helper.assertValueEqual(row.fluidOverflow().get(0).getAmount(), 1000, "all the milk " + when);
        helper.assertTrue(row.isTankBlocked(), "still paused " + when);
    }

    /**
     * In survival, using empties, a tool card and an upgrade card on the controller moves them in and out of the hand:
     * three buckets all go in, one of two bucket cards goes in and a second of the kind stays in the hand; sneaking
     * with an empty hand takes the empties back first.
     */
    private static void useSurvival(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity row = controller(helper, CONTROLLER);
        ServerPlayer player = RollGameTests.player(helper);
        RollGameTests.use(helper, player, new ItemStack(Items.BUCKET, 3), CONTROLLER);
        helper.assertTrue(player.getMainHandItem().isEmpty(), "all buckets left the hand");
        helper.assertValueEqual(row.available(Items.BUCKET), 3, "three buckets in the row");
        RollGameTests.use(helper, player, card(ToolCardItem.Kind.BUCKET).copyWithCount(2), CONTROLLER);
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "one card left the hand");
        RollGameTests.use(helper, player, player.getMainHandItem(), CONTROLLER);
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "a second card of the kind stays");
        RollGameTests.use(helper, player, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1), CONTROLLER);
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the upgrade left the hand");
        helper.assertTrue(row.slots().stack(0).getItem() instanceof VatUpgradeItem, "the upgrade in its slot");
        player.setShiftKeyDown(true);
        RollGameTests.use(helper, player, ItemStack.EMPTY, CONTROLLER);
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "the empties come back first");
        helper.assertValueEqual(player.getMainHandItem().getCount() + row.available(Items.BUCKET), 3, "no bucket lost");
        helper.succeed();
    }

    /** In creative, empties and cards go in without leaving the hand (owner 2026-12-10). */
    private static void useCreative(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity row = controller(helper, CONTROLLER);
        ServerPlayer player = RollGameTests.player(helper);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        RollGameTests.use(helper, player, new ItemStack(Items.BOWL, 3), CONTROLLER);
        helper.assertValueEqual(player.getMainHandItem().getCount(), 3, "the bowls stay in the hand");
        helper.assertValueEqual(row.available(Items.BOWL), 3, "three bowls in the row");
        RollGameTests.use(helper, player, card(ToolCardItem.Kind.BOWL), CONTROLLER);
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "the card stays in the hand");
        helper.assertTrue(row.slots().stack(StallRowControllerBlockEntity.CARD_FIRST)
                .is(AnimalContent.card(ToolCardItem.Kind.BOWL).get()), "and one is in the row");
        helper.succeed();
    }

    /**
     * A hopper or pipe (the controller's item capability) puts one card of a kind in; a second of that kind is refused,
     * in a later transaction and in the same one, while another kind and empties still go in.
     */
    private static void hopperOneCardPerKind(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallRowControllerBlockEntity row = controller(helper, CONTROLLER);
        var handler = helper.getLevel().getCapability(
                dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities.Item.BLOCK,
                helper.absolutePos(CONTROLLER), null);
        helper.assertTrue(handler != null, "the controller has an item handler");
        if (handler == null) {
            return;
        }
        var shears = dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource
                .of(AnimalContent.card(ToolCardItem.Kind.SHEARS).get());
        try (var transaction = dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert(shears, 2, transaction), 1, "one shears card in one transaction");
            transaction.commit();
        }
        try (var transaction = dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert(shears, 1, transaction), 0, "no second shears card later");
            var bowl = dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource
                    .of(AnimalContent.card(ToolCardItem.Kind.BOWL).get());
            helper.assertValueEqual(handler.insert(bowl, 1, transaction), 1, "a bowl card goes in");
            var bucket = dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource.of(Items.BUCKET);
            helper.assertValueEqual(handler.insert(bucket, 5, transaction), 5, "empties go in");
            transaction.commit();
        }
        int shearsCards = 0;
        for (int slot = StallRowControllerBlockEntity.CARD_FIRST; slot < StallRowControllerBlockEntity.INPUT_FIRST; slot++) {
            if (row.slots().stack(slot).is(AnimalContent.card(ToolCardItem.Kind.SHEARS).get())) {
                shearsCards++;
            }
        }
        helper.assertValueEqual(shearsCards, 1, "one shears card in the row");
        helper.assertValueEqual(row.available(Items.BUCKET), 5, "the buckets");
        helper.succeed();
    }

    // ---- helpers

    /** Saves the controller and loads it again as its chunk would; returns the new block entity. */
    private static StallRowControllerBlockEntity reloadController(GameTestHelper helper,
            StallRowControllerBlockEntity row) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = row.saveWithFullMetadata(level.registryAccess());
        row.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(row.getBlockPos(), row.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof StallRowControllerBlockEntity again)) {
            throw new GameTestAssertException("the controller did not load");
        }
        level.getChunkAt(row.getBlockPos()).setBlockEntity(again);
        again.onLoad();
        return again;
    }

    /** The stall at {@link #STALL} (facing north) has its four blocks: the lower front with the block entity. */
    private static void assertFourBlocks(GameTestHelper helper, boolean present) {
        BlockPos back = STALL.south();
        BlockPos[] parts = {STALL, STALL.above(), back, back.above()};
        for (BlockPos part : parts) {
            helper.assertTrue(helper.getBlockState(part).is(StallContent.STALL.get()) == present,
                    "the stall block at " + part + (present ? " is there" : " is gone"));
        }
        if (present) {
            BlockPos stall = helper.absolutePos(STALL);
            for (BlockPos part : parts) {
                BlockState state = helper.getBlockState(part);
                helper.assertTrue(StallBlock.stallPos(state, helper.absolutePos(part)).equals(stall),
                        "the stall's position from " + part);
            }
            helper.assertTrue(StallBlock.holdsEntity(helper.getBlockState(STALL)), "the lower front holds the entity");
            helper.assertFalse(StallBlock.holdsEntity(helper.getBlockState(back)), "not the back");
            helper.assertValueEqual(StallBlock.depth(helper.getBlockState(back)), 1, "the back block is marked");
        }
    }

    private static long stallItems(GameTestHelper helper) {
        return stallItems(helper, StallContent.STALL_ITEM.get());
    }

    private static long stallItems(GameTestHelper helper, Item item) {
        AABB around = new AABB(helper.absolutePos(STALL)).inflate(4);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).stream()
                .filter(drop -> drop.getItem().is(item)).mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    /**
     * A stall is four blocks (lower and upper, front and back), breaking any one of them breaks all and drops one
     * stall, with the row scan seeing only the front: the stall joins its row once.
     */
    private static void fourBlocks(GameTestHelper helper) {
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.COW, null));
        assertFourBlocks(helper, true);
        helper.assertTrue(row.isFormed() && stall(helper, STALL).rack() == row, "the stall is in the row");
        helper.assertValueEqual(row.plots().size(), 1, "one plot, not one per block");
        BlockPos[] parts = {STALL.south().above(), STALL.south(), STALL.above(), STALL};
        for (int i = 0; i < parts.length; i++) {
            helper.getLevel().destroyBlock(helper.absolutePos(parts[i]), true);
            assertFourBlocks(helper, false);
            helper.assertValueEqual(stallItems(helper), 1L, "one stall dropped, breaking " + parts[i]);
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(STALL)).inflate(4))
                    .forEach(ItemEntity::discard);
            if (i + 1 < parts.length) {
                place(helper, STALL);
                stall(helper, STALL).setSpecimen(animal(EntityType.COW, null));
            }
        }
        helper.succeed();
    }

    /**
     * The eighteen blocks of a big stall at {@link #STALL} (facing north), the front floor block first: three long,
     * three tall, and the second column to the west.
     */
    private static BlockPos[] bigParts() {
        BlockPos[] parts = new BlockPos[18];
        for (int side = 0; side < 2; side++) {
            for (int depth = 0; depth < 3; depth++) {
                for (int up = 0; up < 3; up++) {
                    parts[side * 9 + depth * 3 + up] = STALL.south(depth).above(up).west(side);
                }
            }
        }
        return parts;
    }

    /** A big stall is eighteen blocks (two wide) that break as one: one big stall dropped, whichever block breaks. */
    private static void bigStallBlocks(GameTestHelper helper) {
        BlockPos stall = helper.absolutePos(STALL);
        BlockPos[] parts = bigParts();
        for (int round = 0; round < parts.length; round++) {
            placeBig(helper, STALL);
            for (BlockPos part : parts) {
                BlockState state = helper.getBlockState(part);
                helper.assertTrue(state.is(StallContent.BIG_STALL.get()), "the big stall block at " + part);
                helper.assertTrue(StallBlock.stallPos(state, helper.absolutePos(part)).equals(stall),
                        "the stall's position from " + part);
                helper.assertTrue(StallBlock.holdsEntity(state) == part.equals(STALL), "only the front floor holds it");
                helper.assertValueEqual(StallBlock.side(state), part.getX() == STALL.getX() ? 0 : 1,
                        "the second column is to the west: " + part);
            }
            helper.assertValueEqual(StallBlock.sizeOf(helper.getBlockState(STALL)), StallSize.BIG, "its size");
            helper.assertValueEqual(StallSize.BIG.width(), 2, "two wide");
            stall(helper, STALL).setSpecimen(animal(EntityType.HORSE, null));
            helper.getLevel().destroyBlock(helper.absolutePos(parts[round]), true);
            for (BlockPos part : parts) {
                helper.assertBlockPresent(Blocks.AIR, part);
            }
            helper.assertValueEqual(stallItems(helper, StallContent.BIG_STALL_ITEM.get()), 1L,
                    "one big stall dropped, breaking " + parts[round]);
            helper.assertValueEqual(stallItems(helper, StallContent.STALL_ITEM.get()), 0L, "no normal stall");
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(stall).inflate(6))
                    .forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    /** A big stall is not placed while any block of its eighteen is taken, in the second column too. */
    private static void bigStallNeedsRoom(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        BlockPos floor = STALL.below();
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(STALL.south(2).above(2).west(), Blocks.STONE);
        RollGameTests.use(helper, player, new ItemStack(StallContent.BIG_STALL_ITEM.get()), floor);
        helper.assertBlockPresent(Blocks.AIR, STALL);
        helper.setBlock(STALL.south(2).above(2).west(), Blocks.AIR);
        RollGameTests.use(helper, player, new ItemStack(StallContent.BIG_STALL_ITEM.get()), floor);
        for (BlockPos part : bigParts()) {
            helper.assertTrue(helper.getBlockState(part).is(StallContent.BIG_STALL.get()), "placed with room: " + part);
        }
        helper.succeed();
    }

    /** A normal and a big stall in one row: both join, one plot each, the big one's upper blocks add none. */
    private static void mixedRow(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        place(helper, STALL);
        // The big stall's own block is two to the east; its second column, to the west of it, is next to the normal
        // one.
        BlockPos big = STALL.east(2);
        placeBig(helper, big);
        StallRowControllerBlockEntity row = controller(helper, CONTROLLER);
        helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "formed");
        helper.assertValueEqual(row.plots().size(), 2, "one plot per stall, the big one too");
        helper.assertTrue(stall(helper, STALL).rack() == row, "the normal stall joined");
        helper.assertTrue(stall(helper, big).rack() == row, "the big stall joined");
        helper.assertValueEqual(row.layers(), 1, "one layer");
        helper.succeed();
    }

    /**
     * The normal stall refuses an animal that needs the big stall and the big one takes it; an animal that fits no
     * stall is refused by both; a horse that got into a normal stall by other means shows its status.
     */
    private static void specimenRefusal(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        place(helper, STALL);
        RollGameTests.use(helper, player, animal(EntityType.HORSE, null), STALL);
        helper.assertTrue(stall(helper, STALL).specimen().isEmpty(), "the normal stall refuses the horse");
        helper.assertTrue(!player.getMainHandItem().isEmpty(), "and the horse stays in the hand");
        helper.assertValueEqual(StallBlockEntity.refusal(animal(EntityType.HORSE, null), StallSize.NORMAL),
                StallBlock.NEEDS_BIG_KEY, "the message names the big stall");
        RollGameTests.use(helper, player, animal(EntityType.COW, null), STALL);
        helper.assertTrue(!stall(helper, STALL).specimen().isEmpty(), "the normal stall takes a cow");
        helper.getLevel().destroyBlock(helper.absolutePos(STALL), false);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(STALL)).inflate(6))
                .forEach(ItemEntity::discard);
        placeBig(helper, STALL);
        for (EntityType<?> big : new EntityType<?>[]{EntityType.HORSE, EntityType.CAMEL, EntityType.LLAMA,
                EntityType.POLAR_BEAR, EntityType.PANDA}) {
            helper.assertTrue(StallBlockEntity.refusal(animal(big, null), StallSize.BIG) == null,
                    "the big stall takes " + big);
        }
        for (EntityType<?> big : new EntityType<?>[]{EntityType.HORSE, EntityType.POLAR_BEAR, EntityType.PANDA}) {
            RollGameTests.use(helper, player, animal(big, null), STALL);
            helper.assertTrue(!stall(helper, STALL).specimen().isEmpty(), "the big stall takes the " + big);
            stall(helper, STALL).take();
            helper.assertValueEqual(StallBlockEntity.refusal(animal(big, null), StallSize.NORMAL),
                    StallBlock.NEEDS_BIG_KEY, "the normal stall sends the " + big + " to the big one");
        }
        for (EntityType<?> none : new EntityType<?>[]{EntityType.SNIFFER, EntityType.TURTLE}) {
            RollGameTests.use(helper, player, animal(none, null), STALL);
            helper.assertTrue(stall(helper, STALL).specimen().isEmpty(), "the big stall refuses " + none);
            helper.assertValueEqual(StallBlockEntity.refusal(animal(none, null), StallSize.BIG), StallBlock.TOO_BIG_KEY,
                    "too big for any stall: " + none);
            helper.assertValueEqual(StallBlockEntity.refusal(animal(none, null), StallSize.NORMAL),
                    StallBlock.TOO_BIG_KEY, "and for the normal one: " + none);
        }
        helper.getLevel().destroyBlock(helper.absolutePos(STALL), false);
        for (BlockPos part : bigParts()) {
            helper.assertBlockPresent(Blocks.AIR, part);
        }
        helper.assertTrue(rowWith(helper, animal(EntityType.HORSE, null)).ensureFormed(), "the row formed");
        helper.assertValueEqual(StallStatus.of(stall(helper, STALL)), StallStatus.NEEDS_BIG_STALL,
                "a horse in a normal stall");
        helper.succeed();
    }

    /**
     * A horse a normal stall's size refuses (saved there, as when a big stall was replaced) is kept through a save and
     * a load with its refused status, and breaking the stall drops it.
     */
    private static void refusedKept(GameTestHelper helper) {
        StallRowControllerBlockEntity row = rowWith(helper, animal(EntityType.HORSE, null));
        StallBlockEntity stall = stall(helper, STALL);
        helper.assertFalse(stall.specimen().isEmpty(), "the horse is in the normal stall");
        StallBlockEntity loaded = reload(helper, stall);
        helper.assertTrue(row.ensureFormed(), "the row formed again");
        helper.assertFalse(loaded.specimen().isEmpty(), "the horse is still there after the load");
        helper.assertTrue(EntityType.HORSE.equals(loaded.animalType()), "it is still a horse");
        helper.assertValueEqual(StallStatus.of(loaded), StallStatus.NEEDS_BIG_STALL, "the refused status shows");
        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(STALL.below(), Blocks.STONE);
        ItemStack dropped = breakAndPickUp(helper, STALL);
        helper.assertTrue(dropped.is(StallContent.STALL_ITEM.get()), "the stall dropped itself");
        RollGameTests.use(helper, player, dropped, STALL.below());
        helper.assertTrue(EntityType.HORSE.equals(stall(helper, STALL).animalType()),
                "the dropped stall still holds the horse");
        helper.succeed();
    }

    /** A stall is not placed while a block of its four is taken, behind it too. */
    private static void needsRoom(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        BlockPos floor = STALL.below();
        helper.setBlock(floor, Blocks.STONE);
        for (BlockPos beside : new BlockPos[]{STALL.north(), STALL.south(), STALL.east(), STALL.west()}) {
            helper.setBlock(beside.above(), Blocks.STONE);
        }
        RollGameTests.use(helper, player, new ItemStack(StallContent.STALL_ITEM.get()), floor);
        helper.assertBlockPresent(Blocks.AIR, STALL);
        for (BlockPos beside : new BlockPos[]{STALL.north(), STALL.south(), STALL.east(), STALL.west()}) {
            helper.setBlock(beside.above(), Blocks.AIR);
        }
        RollGameTests.use(helper, player, new ItemStack(StallContent.STALL_ITEM.get()), floor);
        helper.assertTrue(helper.getBlockState(STALL).is(StallContent.STALL.get()), "placed with room");
        helper.assertTrue(helper.getBlockState(STALL.above()).is(StallContent.STALL.get()), "with its roof");
        int backs = 0;
        for (BlockPos beside : new BlockPos[]{STALL.north(), STALL.south(), STALL.east(), STALL.west()}) {
            BlockState state = helper.getBlockState(beside);
            if (state.is(StallContent.STALL.get())) {
                backs++;
                helper.assertValueEqual(StallBlock.depth(state), 1, "the block behind is the back");
                helper.assertTrue(helper.getBlockState(beside.above()).is(StallContent.STALL.get()), "and its roof");
            }
        }
        helper.assertValueEqual(backs, 1, "one back block");
        helper.succeed();
    }

    /** The idle moves turn the copy's head within 30 degrees and never its body, whatever the animal. */
    private static void idleHeadOnly(GameTestHelper helper) {
        for (EntityType<?> type : new EntityType<?>[]{EntityType.PIG, EntityType.CHICKEN, EntityType.HORSE}) {
            if (!(type.create(helper.getLevel()) instanceof net.minecraft.world.entity.LivingEntity living)) {
                throw new GameTestAssertException("no living " + type);
            }
            float widest = 0;
            for (float time = 0; time < 6000; time += 1.5F) {
                StallIdle.apply(living, time, 11, type.equals(EntityType.CHICKEN));
                helper.assertTrue(living.yBodyRot == 0F && living.yBodyRotO == 0F && living.getYRot() == 0F,
                        "the body keeps facing the aisle at " + time + " for " + type);
                helper.assertTrue(Math.abs(living.yHeadRot) <= StallIdle.TURN_DEGREES + 1e-3F,
                        "the head turn stays within the limit: " + living.yHeadRot);
                widest = Math.max(widest, Math.abs(living.yHeadRot));
            }
            helper.assertTrue(widest > 10F, "the head does turn for " + type);
        }
        helper.succeed();
    }

    /** A creative player breaking the back's roof takes the whole stall without a drop. */
    private static void fourBlocksCreative(GameTestHelper helper) {
        rowWith(helper, animal(EntityType.PIG, null));
        ServerPlayer player = RollGameTests.player(helper);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        player.gameMode.destroyBlock(helper.absolutePos(STALL.south().above()));
        assertFourBlocks(helper, false);
        helper.assertValueEqual(stallItems(helper), 0L, "no drop in creative");
        helper.succeed();
    }

    /** A stall with its other three blocks at {@code pos}, as a player's placing makes it. */
    static void place(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, StallContent.STALL.get());
        BlockPos at = helper.absolutePos(pos);
        StallBlock.placeRest(helper.getLevel(), at, helper.getLevel().getBlockState(at));
    }

    /** A big stall with its other eight blocks at {@code pos}, as a player's placing makes it. */
    static void placeBig(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, StallContent.BIG_STALL.get());
        BlockPos at = helper.absolutePos(pos);
        StallBlock.placeRest(helper.getLevel(), at, helper.getLevel().getBlockState(at));
    }

    /** A row of one stall at {@link #STALL} holding {@code specimen}, its controller beside the lab tube. */
    static StallRowControllerBlockEntity rowWith(GameTestHelper helper, ItemStack specimen) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        place(helper, STALL);
        stall(helper, STALL).setSpecimen(specimen);
        return controller(helper, CONTROLLER);
    }

    /** A fresh animal specimen of {@code type}, coloured {@code colour} (null for none). */
    static ItemStack animal(EntityType<?> type, @org.jspecify.annotations.Nullable DyeColor colour) {
        return SpecimenItem
                .of(Specimen.fresh(SpecimenKind.ANIMAL, BuiltInRegistries.ENTITY_TYPE.getKey(type)).withColour(colour));
    }

    static ItemStack card(ToolCardItem.Kind kind) {
        return new ItemStack(AnimalContent.card(kind).get());
    }

    static StallBlockEntity stall(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, StallBlockEntity.class);
    }

    static StallRowControllerBlockEntity controller(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, StallRowControllerBlockEntity.class);
    }

    private static LabNetwork lab(GameTestHelper helper) {
        return LabNetwork.at(helper.getLevel(), helper.absolutePos(RollGameTests.TUBE))
                .orElseThrow(() -> new GameTestAssertException("no lab network at the tube"));
    }

    /** Saves the stall and loads it again as its chunk would; returns the new block entity. */
    private static StallBlockEntity reload(GameTestHelper helper, StallBlockEntity stall) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = stall.saveWithFullMetadata(level.registryAccess());
        stall.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(stall.getBlockPos(), stall.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof StallBlockEntity again)) {
            throw new GameTestAssertException("the stall did not load");
        }
        level.getChunkAt(stall.getBlockPos()).setBlockEntity(again);
        again.onLoad();
        return again;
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
}
