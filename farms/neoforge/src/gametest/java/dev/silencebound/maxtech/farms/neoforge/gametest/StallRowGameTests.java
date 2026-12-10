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
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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
 * one they hold.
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
                    new Test(StallRowGameTests::vatRefusesAnimal, SMALL, FAST, FAST_VALUES)));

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

    // ---- helpers

    /** A stall with its roof at {@code pos}, as a player's placing makes it. */
    static void place(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, StallContent.STALL.get());
        BlockPos at = helper.absolutePos(pos);
        StallBlock.placeRoof(helper.getLevel(), at, helper.getLevel().getBlockState(at));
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
