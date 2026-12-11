package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.BridgeHalf;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlock;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import dev.silencebound.maxtech.lib.api.info.BlockInfoProvider;
import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * Gene Bridge cells in soil racks and stall rows (FM7 item 4, M2): a bridge placed between two plots becomes a
 * two-block cell that joins the rack without counting as a plot or taking a zone; it breeds the two plots beside it
 * along the row (trays, stalls, a normal and a big stall) on the MU of its rack's lab without a tube of its own, with
 * the plots paused; one plot beside it or different targets refuse; a run survives a save; breaking either half drops
 * one bridge with its gel.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BridgeCellGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation LARGE = MaxtechFarms.id("empty_9x7x9");
    /** Beside the lab tube at {@link RollGameTests#TUBE}. */
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos FIRST = new BlockPos(4, 1, 1);
    private static final BlockPos BRIDGE = new BlockPos(5, 1, 1);
    private static final BlockPos SECOND = new BlockPos(6, 1, 1);
    private static final int TICKS = 100;
    private static final String OPTIONS = "breeding.ticksPerOffspring;breeding.muPerTick";
    private static final String VALUES = TICKS + ";10";

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("soil_rack_bridge_cell_forms",
                    new Test(BridgeCellGameTests::cellForms, SMALL, OPTIONS + ";crops.maxPlotsPerRack", VALUES + ";2")),
            Map.entry("stall_row_bridge_cell_at_row_end",
                    new Test(BridgeCellGameTests::rowEnd, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_two_trays", new Test(BridgeCellGameTests::twoTrays, SMALL,
                    OPTIONS + ";success.curve;success.maxPercent;crops.cropCycleTicks", VALUES + ";1=100;100;20")),
            Map.entry("breeding_cell_two_stalls",
                    new Test(BridgeCellGameTests::twoStalls, SMALL,
                            OPTIONS + ";animals.maxStallsPerRow;limits.maxStallsPerLab", VALUES + ";2;2")),
            Map.entry("breeding_cell_big_stall", new Test(BridgeCellGameTests::bigStall, LARGE, OPTIONS, VALUES)),
            Map.entry("breeding_cell_different_targets",
                    new Test(BridgeCellGameTests::differentTargets, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_save_mid_run", new Test(BridgeCellGameTests::saveMidRun, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_break_drops_one",
                    new Test(BridgeCellGameTests::breakDropsOne, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_break_lower_drops_one",
                    new Test(BridgeCellGameTests::breakLowerDropsOne, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_zone_specimen",
                    new Test(BridgeCellGameTests::zoneSpecimen, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_loads_before_plots",
                    new Test(BridgeCellGameTests::loadsBeforePlots, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_info", new Test(BridgeCellGameTests::info, SMALL, OPTIONS, VALUES)),
            Map.entry("breeding_cell_rack_unforms_mid_run",
                    new Test(BridgeCellGameTests::unformsMidRun, SMALL, OPTIONS, VALUES)));

    private BridgeCellGameTests() {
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
                            new TestData<>(environment, test.getValue().structure(), 6 * TICKS + 200, 0, true)));
        }
    }

    /**
     * A player places the bridge between two trays: it becomes a two-block cell, the rack forms with it under a plot
     * cap of two, and neither the plot list nor a zone takes the cell.
     */
    private static void cellForms(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, FIRST);
        RackUnits.place(helper, SECOND);
        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(BRIDGE.below(), Blocks.STONE);
        RollGameTests.use(helper, player, new ItemStack(BreedingContent.GENE_BRIDGE_ITEM.get()), BRIDGE.below());
        assertCell(helper, BRIDGE);
        SoilRackControllerBlockEntity rack = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.assertValueEqual(rack.result(), RackScan.Result.FORMED, "formed with the cell under a cap of two");
        helper.assertValueEqual(rack.plots().size(), 2, "the cell is no plot");
        helper.assertValueEqual(rack.bridges().size(), 1, "the rack has the cell");
        helper.assertTrue(rack.plotAt(helper.absolutePos(BRIDGE)) == null, "no plot at the cell");
        int zone = rack.createZone("Wheat");
        helper.assertTrue(zone != RackZones.NONE, "a zone was made");
        // The same layer, one zone: the trays take it, the cell between them does not (and no plot is there to take).
        helper.assertTrue(rack.assignZone(helper.absolutePos(FIRST), zone), "the first tray takes the zone");
        helper.assertFalse(rack.assignZone(helper.absolutePos(BRIDGE), zone), "the cell takes no zone");
        helper.assertFalse(rack.assignZone(helper.absolutePos(BRIDGE.above()), zone), "nor its upper half");
        helper.assertTrue(rack.assignZone(helper.absolutePos(SECOND), zone), "the second tray takes the zone");
        helper.assertValueEqual(rack.zoneAt(helper.absolutePos(BRIDGE)), RackZones.NONE, "the cell is in no zone");
        helper.assertValueEqual(rack.zones().plotCount(zone), 2, "plots in the zone");
        // Without plots beside it a bridge is the one-block bridge.
        BlockPos alone = new BlockPos(1, 1, 3);
        helper.setBlock(alone.below(), Blocks.STONE);
        RollGameTests.use(helper, player, new ItemStack(BreedingContent.GENE_BRIDGE_ITEM.get()), alone.below());
        helper.assertValueEqual(helper.getBlockState(alone).getValue(GeneBridgeBlock.HALF), BridgeHalf.SINGLE,
                "a bridge away from plots");
        helper.assertBlockPresent(Blocks.AIR, alone.above());
        helper.succeed();
    }

    /**
     * A cell at the row's end, with one stall beside it: the row forms, the cell says it needs a plot on both sides and
     * the stall is not held.
     */
    private static void rowEnd(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 100_000);
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallRowGameTests.place(helper, FIRST);
        StallBlockEntity stall = StallRowGameTests.stall(helper, FIRST);
        stall.setSpecimen(StallRowGameTests.animal(EntityType.COW, null));
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        StallRowControllerBlockEntity row = StallRowGameTests.controller(helper, CONTROLLER);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "the row forms");
            helper.assertValueEqual(row.bridges().size(), 1, "with the cell");
            helper.assertValueEqual(bridge.status(), BridgeStatus.NEEDS_PLOTS, "the cell's status");
            helper.assertFalse(bridge.isRunning(), "no run");
            helper.assertFalse(stall.bridgeHold().held(), "the stall runs");
            helper.assertFalse(bridge.task().isQueued(), "the cell sleeps");
        }).thenSucceed();
    }

    /**
     * Two wheat trays of generations 2 and 3 breed one offspring of generation 4 through the cell between them, on the
     * MU of the rack's lab (the cell touches no tube); both trays are paused while it runs and run again after.
     */
    private static void twoTrays(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        SoilTrayBlockEntity one = tray(helper, FIRST, Blocks.WHEAT, 2);
        SoilTrayBlockEntity other = tray(helper, SECOND, Blocks.WHEAT, 3);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        long[] mu = new long[1];
        long[] rolled = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(one.bridgeHold().held() && other.bridgeHold().held(), "both trays held");
                    helper.assertValueEqual(PlotStatus.of(one), PlotStatus.BREEDING, "the tray's status");
                    helper.assertTrue(bridge.lab().isPresent(), "the cell is on the rack's lab");
                    mu[0] = hub.energy().stored();
                    rolled[0] = RollGameTests.rolls(helper).rolled();
                })
                .thenExecuteAfter(TICKS / 2,
                        () -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), rolled[0],
                                "held trays roll nothing over two of their cycles"))
                .thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
                    helper.assertTrue(
                            child != null && child.stability() == 4 && child.kind() == SpecimenKind.CROP
                                    && child.target().equals(BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT)),
                            "a wheat offspring of generation 4");
                    helper.assertTrue(hub.energy().stored() < mu[0], "MU from the rack's hub");
                    helper.assertValueEqual(bridge.gel().amount(), 1000L - FarmsServerConfig.breedingGelPerOffspring(),
                            "one offspring's gel");
                    helper.assertFalse(one.bridgeHold().held() || other.bridgeHold().held(), "the trays run again");
                }).thenSucceed();
    }

    /**
     * Two cows in stalls of one row breed through the cell between them, with the stalls paused. The row's and the
     * lab's stall limits are exactly two, so the row only forms, and both stalls only roll, while the cell counts for
     * no stall.
     */
    private static void twoStalls(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallBlockEntity one = stall(helper, FIRST, false);
        StallBlockEntity other = stall(helper, SECOND, false);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        StallRowControllerBlockEntity row = StallRowGameTests.controller(helper, CONTROLLER);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(FarmsServerConfig.animalsMaxStallsPerRow(), 2,
                            "the row limit is the count");
                    helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "the row forms with the cell");
                    helper.assertValueEqual(row.plots().size(), 2, "the cell is no stall");
                    helper.assertTrue(one.bridgeHold().held() && other.bridgeHold().held(), "both stalls held");
                    helper.assertValueEqual(StallStatus.of(other), StallStatus.BREEDING, "the stall's status");
                }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    assertCow(helper, bridge);
                    helper.assertFalse(one.bridgeHold().held() || other.bridgeHold().held(), "the stalls run again");
                }).thenSucceed();
    }

    /** A cell between a normal stall and the second column of a big one breeds the two: same target is the rule. */
    private static void bigStall(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        StallBlockEntity normal = stall(helper, FIRST, false);
        // The big stall's own column is east of its second one, which touches the cell.
        StallBlockEntity big = stall(helper, SECOND.east(), true);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecuteAfter(2,
                        () -> helper.assertTrue(normal.bridgeHold().held() && big.bridgeHold().held(),
                                "both stalls held"))
                .thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> assertCow(helper, bridge)).thenSucceed();
    }

    /** Wheat beside carrots: the cell refuses and holds neither tray. */
    private static void differentTargets(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        SoilTrayBlockEntity one = tray(helper, FIRST, Blocks.WHEAT, 1);
        SoilTrayBlockEntity other = tray(helper, SECOND, Blocks.CARROTS, 1);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.DIFFERENT_TARGETS, "the status");
            helper.assertFalse(bridge.isRunning(), "no run");
            helper.assertFalse(one.bridgeHold().held() || other.bridgeHold().held(), "the trays run");
            helper.assertValueEqual(bridge.gel().amount(), 1000L, "no gel paid");
            // Now both wheat: the tray's change wakes the sleeping cell, which breeds.
            withPlant(other, Blocks.WHEAT, 1);
        }).thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "the change woke the cell")).thenSucceed();
    }

    /** A cell and a tray saved and loaded mid-run: the cell keeps its progress, holds the trays again and finishes. */
    private static void saveMidRun(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        SoilTrayBlockEntity one = tray(helper, FIRST, Blocks.WHEAT, 1);
        tray(helper, SECOND, Blocks.WHEAT, 1);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        GeneBridgeBlockEntity[] loaded = new GeneBridgeBlockEntity[1];
        SoilTrayBlockEntity[] loadedTray = new SoilTrayBlockEntity[1];
        int[] progress = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() >= TICKS / 2, "mid-run"))
                .thenExecute(() -> loadedTray[0] = reload(helper, one, SoilTrayBlockEntity.class))
                // The cell loads on its own, after its rack formed again with the loaded tray.
                .thenExecuteAfter(5, () -> {
                    progress[0] = bridge.progress();
                    loaded[0] = reload(helper, bridge, GeneBridgeBlockEntity.class);
                    helper.assertTrue(loaded[0].isRunning(), "still running after the load");
                    helper.assertValueEqual(loaded[0].progress(), progress[0], "progress after the load");
                }).thenExecuteAfter(GeneBridgeBlockEntity.STEP + 2, () -> {
                    helper.assertTrue(loadedTray[0].bridgeHold().held(), "the loaded cell holds the loaded tray");
                    helper.assertTrue(loaded[0].lab().isPresent(), "the loaded cell is on the lab again");
                }).thenWaitUntil(() -> helper.assertValueEqual(loaded[0].offspringMade(), 1L, "the run finished"))
                .thenExecute(() -> helper.assertValueEqual(loaded[0].gel().amount(),
                        1000L - FarmsServerConfig.breedingGelPerOffspring(), "one offspring's gel in all"))
                .thenSucceed();
    }

    /**
     * A player breaking a cell's upper half breaks both and drops one bridge with its gel; placed again beside the
     * trays it is a cell with the same gel. In creative the upper half takes the lower with it and drops the bridge
     * once, as it holds gel.
     */
    private static void breakDropsOne(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, FIRST);
        RackUnits.place(helper, SECOND);
        cell(helper, BRIDGE, 1000);
        ServerPlayer player = RollGameTests.player(helper);
        player.gameMode.destroyBlock(helper.absolutePos(BRIDGE.above()));
        helper.assertBlockPresent(Blocks.AIR, BRIDGE);
        helper.assertBlockPresent(Blocks.AIR, BRIDGE.above());
        ItemStack dropped = onlyDrop(helper);
        helper.assertTrue(dropped.is(BreedingContent.GENE_BRIDGE_ITEM.get()) && dropped.getCount() == 1, "one bridge");
        helper.setBlock(BRIDGE.below(), Blocks.STONE);
        RollGameTests.use(helper, player, dropped, BRIDGE.below());
        assertCell(helper, BRIDGE);
        GeneBridgeBlockEntity placed = GameTestHelpers.getBlockEntity(helper, BRIDGE, GeneBridgeBlockEntity.class);
        helper.assertValueEqual(placed.gel().amount(), 1000L, "its gel");
        player.setGameMode(GameType.CREATIVE);
        player.gameMode.destroyBlock(helper.absolutePos(BRIDGE.above()));
        helper.assertBlockPresent(Blocks.AIR, BRIDGE);
        helper.assertBlockPresent(Blocks.AIR, BRIDGE.above());
        ItemStack again = onlyDrop(helper);
        helper.assertTrue(again.is(BreedingContent.GENE_BRIDGE_ITEM.get()) && again.getCount() == 1,
                "one bridge in creative");
        helper.succeed();
    }

    /**
     * A survival player breaking a cell's lower half breaks both halves and drops one bridge, which holds the gel (the
     * upper half's loot must not drop a second one).
     */
    private static void breakLowerDropsOne(GameTestHelper helper) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, FIRST);
        RackUnits.place(helper, SECOND);
        cell(helper, BRIDGE, 1000);
        ServerPlayer player = RollGameTests.player(helper);
        player.gameMode.destroyBlock(helper.absolutePos(BRIDGE));
        helper.assertBlockPresent(Blocks.AIR, BRIDGE);
        helper.assertBlockPresent(Blocks.AIR, BRIDGE.above());
        ItemStack dropped = onlyDrop(helper);
        helper.assertTrue(dropped.is(BreedingContent.GENE_BRIDGE_ITEM.get()) && dropped.getCount() == 1, "one bridge");
        helper.setBlock(BRIDGE.below(), Blocks.STONE);
        RollGameTests.use(helper, player, dropped, BRIDGE.below());
        assertCell(helper, BRIDGE);
        helper.assertValueEqual(
                GameTestHelpers.getBlockEntity(helper, BRIDGE, GeneBridgeBlockEntity.class).gel().amount(), 1000L,
                "the dropped bridge kept its gel");
        helper.succeed();
    }

    /**
     * Two empty trays painted into a wheat zone breed through the cell: the parents are the zone's specimen, not the
     * trays' own (they have none). A tray with an own carrot specimen then wins over its zone and the cell refuses.
     */
    private static void zoneSpecimen(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, FIRST);
        RackUnits.place(helper, SECOND);
        SoilTrayBlockEntity one = SoilRackGameTests.tray(helper, FIRST);
        SoilTrayBlockEntity other = SoilRackGameTests.tray(helper, SECOND);
        SoilRackControllerBlockEntity rack = SoilRackGameTests.controller(helper, CONTROLLER);
        int zone = rack.createZone("Wheat");
        rack.zones().swapSpecimen(zone, SpecimenItem.of(new Specimen(SpecimenKind.CROP,
                BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT), 2, 1, 1, 1, EnumSet.noneOf(SpecimenTrait.class))));
        helper.assertTrue(rack.assignZone(helper.absolutePos(FIRST), zone), "the first tray joined the zone");
        helper.assertTrue(rack.assignZone(helper.absolutePos(SECOND), zone), "the second tray joined the zone");
        helper.assertTrue(one.specimen().isEmpty() && other.specimen().isEmpty(),
                "the trays hold nothing of their own");
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
                    helper.assertTrue(
                            child != null && child.stability() == 3 && child.kind() == SpecimenKind.CROP
                                    && child.target().equals(BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT)),
                            "a wheat offspring of generation 3 from the zone's specimen");
                    // The output slot is full now, so the cell waits; an own specimen of another crop makes it refuse.
                    withPlant(other, Blocks.CARROTS, 1);
                    bridge.slots().set(GeneBridgeBlockEntity.OUTPUT, ItemStack.EMPTY);
                }).thenIdle(5).thenExecute(() -> helper.assertValueEqual(bridge.status(),
                        BridgeStatus.DIFFERENT_TARGETS, "an own specimen wins over the zone's"))
                .thenSucceed();
    }

    /**
     * A cell that loaded before its plots (chunk order: the cell's chunk first) joins the rack when the plots and the
     * controller arrive, takes the rack's lab and breeds.
     */
    private static void loadsBeforePlots(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            helper.assertFalse(bridge.isRunning(), "no run without plots");
            helper.assertValueEqual(bridge.status(), BridgeStatus.NEEDS_PLOTS, "the cell waits for plots");
            helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
            // Placed without neighbour updates, as chunk loading does: nothing tells the cell's block.
            quietTray(helper, FIRST);
            quietTray(helper, SECOND);
        }).thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "the cell took the plots that came after it"))
                .thenExecute(() -> helper.assertTrue(bridge.lab().isPresent(), "on the rack's lab"))
                .thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenSucceed();
    }

    /**
     * The rack's controller breaks mid-run: the cell stops (no progress, trays released) and loses neither the gel it
     * paid nor the run; with the controller back it finishes with exactly one offspring and no second payment.
     */
    private static void unformsMidRun(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        SoilTrayBlockEntity one = tray(helper, FIRST, Blocks.WHEAT, 1);
        SoilTrayBlockEntity other = tray(helper, SECOND, Blocks.WHEAT, 1);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        long paid = 1000L - FarmsServerConfig.breedingGelPerOffspring();
        int[] progress = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() >= TICKS / 4, "a quarter in"))
                .thenExecute(() -> helper.setBlock(CONTROLLER, Blocks.AIR))
                .thenExecuteAfter(GeneBridgeBlockEntity.STEP * 2, () -> {
                    helper.assertValueEqual(bridge.status(), BridgeStatus.NEEDS_PLOTS, "the cell lost its rack");
                    helper.assertTrue(bridge.isRunning(), "the run is kept");
                    helper.assertFalse(one.bridgeHold().held() || other.bridgeHold().held(), "the trays are free");
                    helper.assertValueEqual(bridge.gel().amount(), paid, "the paid gel is kept");
                    progress[0] = bridge.progress();
                    helper.assertTrue(progress[0] < TICKS, "not finished");
                }).thenExecuteAfter(GeneBridgeBlockEntity.STEP * 3, () -> {
                    helper.assertValueEqual(bridge.progress(), progress[0], "the run stands still");
                    helper.assertValueEqual(bridge.offspringMade(), 0L, "no offspring");
                    helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
                }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "the run finished"))
                .thenExecute(() -> {
                    helper.assertValueEqual(bridge.gel().amount(), paid, "one offspring's gel in all");
                    helper.assertFalse(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT).isEmpty(), "the offspring");
                }).thenSucceed();
    }

    /**
     * The overlay's lines (Lib's block info capability, found at either half of a cell): the status first, the run's
     * progress and the gel bar in the brief, the parents only in the full detail; the one-block bridge answers too.
     */
    private static void info(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, 100_000);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        tray(helper, FIRST, Blocks.WHEAT, 1);
        tray(helper, SECOND, Blocks.WHEAT, 1);
        GeneBridgeBlockEntity bridge = cell(helper, BRIDGE, 1000);
        BlockPos lower = helper.absolutePos(BRIDGE);
        BlockCapability<BlockInfoProvider, @Nullable Direction> capability = BlockCapability
                .createSided(BlockInfoProvider.BLOCK_CAPABILITY, BlockInfoProvider.class);
        helper.assertTrue(helper.getLevel().getCapability(capability, lower, null) == bridge, "the lower half answers");
        helper.assertTrue(helper.getLevel().getCapability(capability, lower.above(), null) == bridge,
                "the upper half answers for the lower");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() > 0, "a run is going"))
                .thenExecute(() -> {
                    List<String> brief = lines(helper, bridge, BlockInfoRequest.Detail.BRIEF);
                    helper.assertValueEqual(brief.size(), 3, "status, progress and gel in the brief: " + brief);
                    helper.assertTrue(brief.get(0).contains(BridgeStatus.RUNNING.translationKey()), "the status first");
                    helper.assertTrue(brief.get(1).contains(GeneBridgeBlockEntity.INFO_PROGRESS_KEY), "the progress");
                    helper.assertTrue(brief.get(2).contains(GeneBridgeBlockEntity.INFO_GEL_KEY), "the gel");
                    List<String> full = lines(helper, bridge, BlockInfoRequest.Detail.FULL);
                    helper.assertValueEqual(full.size(), 4, "the parents in the full detail: " + full);
                    helper.assertTrue(full.get(3).contains(GeneBridgeBlockEntity.INFO_PARENTS_KEY), "the parents");
                }).thenSucceed();
    }

    private static List<String> lines(GameTestHelper helper, GeneBridgeBlockEntity bridge,
            BlockInfoRequest.Detail detail) {
        List<String> out = new ArrayList<>();
        bridge.addInfo(new BlockInfoRequest(helper.getLevel(), bridge.getBlockPos(), null, null, detail),
                line -> out.add(line.toString()));
        return out;
    }

    // ---- helpers

    private static void assertCell(GameTestHelper helper, BlockPos pos) {
        BlockState lower = helper.getBlockState(pos);
        BlockState upper = helper.getBlockState(pos.above());
        helper.assertTrue(
                lower.is(BreedingContent.GENE_BRIDGE.get()) && lower.getValue(GeneBridgeBlock.HALF) == BridgeHalf.LOWER,
                "the cell's lower half");
        helper.assertTrue(upper.is(BreedingContent.GENE_BRIDGE.get()) && GeneBridgeBlock.isUpper(upper),
                "the cell's upper half");
        helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(pos.above())) == null,
                "the upper half has no block entity");
    }

    private static void assertCow(GameTestHelper helper, GeneBridgeBlockEntity bridge) {
        Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
        helper.assertTrue(
                child != null && child.kind() == SpecimenKind.ANIMAL && child.stability() == 2
                        && child.target().equals(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.COW)),
                "a cow offspring of generation 2");
    }

    /** A cell with both halves at {@code pos}, as a player's placing makes it, holding {@code gel} mB. */
    private static GeneBridgeBlockEntity cell(GameTestHelper helper, BlockPos pos, long gel) {
        BlockState lower = BreedingContent.GENE_BRIDGE.get().defaultBlockState().setValue(GeneBridgeBlock.HALF,
                BridgeHalf.LOWER);
        helper.setBlock(pos, lower);
        GeneBridgeBlock.placeTop(helper.getLevel(), helper.absolutePos(pos), lower);
        GeneBridgeBlockEntity bridge = GameTestHelpers.getBlockEntity(helper, pos, GeneBridgeBlockEntity.class);
        bridge.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), gel);
        return bridge;
    }

    private static SoilTrayBlockEntity tray(GameTestHelper helper, BlockPos pos, Block plant, int generation) {
        RackUnits.place(helper, pos);
        SoilTrayBlockEntity tray = SoilRackGameTests.tray(helper, pos);
        withPlant(tray, plant, generation);
        return tray;
    }

    /** A unit with a wheat tray at {@code pos}, set without neighbour updates. */
    private static void quietTray(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(pos);
        level.setBlock(at, SoilRackContent.SOIL_TRAY.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        SoilTrayBlock.placeFrame(level, at, level.getBlockState(at));
        withPlant(SoilRackGameTests.tray(helper, pos), Blocks.WHEAT, 1);
    }

    private static void withPlant(SoilTrayBlockEntity tray, Block plant, int generation) {
        tray.setSpecimen(SpecimenItem.of(new Specimen(SpecimenKind.CROP, BuiltInRegistries.BLOCK.getKey(plant),
                generation, 1, 1, 1, EnumSet.noneOf(SpecimenTrait.class))));
    }

    private static StallBlockEntity stall(GameTestHelper helper, BlockPos pos, boolean big) {
        if (big) {
            StallRowGameTests.placeBig(helper, pos);
        } else {
            StallRowGameTests.place(helper, pos);
        }
        StallBlockEntity stall = StallRowGameTests.stall(helper, pos);
        stall.setSpecimen(StallRowGameTests.animal(EntityType.COW, null));
        return stall;
    }

    private static ItemStack onlyDrop(GameTestHelper helper) {
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(BRIDGE)).inflate(2));
        helper.assertValueEqual(drops.size(), 1, "dropped item entities");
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
