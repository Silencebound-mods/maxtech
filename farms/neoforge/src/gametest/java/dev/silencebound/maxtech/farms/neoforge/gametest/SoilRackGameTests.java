package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import net.minecraft.world.level.chunk.LevelChunk;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The soil rack (FM5 item 3a; a tray is a two-block shelf unit since item 3f): placing a tray places its frame above
 * it, both halves break together and drop one tray; a rack forms from units with one controller, across aisles up to
 * {@code crops.maxAisleWidth} and on units stacked into layers, follows broken blocks, splits when a tray that joined
 * two parts breaks, and does not form over the config caps; a crop plot and a sapling plot yield their harvest after
 * one cycle at its price; a plant above the hub's medium tier idles with a status line; a plot saved mid-cycle rolls at
 * the saved time; trays and the controller drop with their contents and settings.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation LARGE = MaxtechFarms.id("empty_9x7x9");
    /** Beside the lab tube at {@link RollGameTests#TUBE}. */
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos TRAY = new BlockPos(4, 1, 1);
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";
    /** Short tree cycles, so a sapling plot rolls within the test. */
    private static final int TREE_TICKS = 100;

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("soil_rack_form_and_break", new Test(SoilRackGameTests::formAndBreak, LARGE, "", "")),
            Map.entry("soil_rack_split_by_tray", new Test(SoilRackGameTests::splitByTray, LARGE, "", "")),
            Map.entry("soil_rack_aisle_max_width", new Test(SoilRackGameTests::aisleMaxWidth, LARGE, "", "")),
            Map.entry("soil_rack_aisle_too_wide", new Test(SoilRackGameTests::aisleTooWide, LARGE, "", "")),
            Map.entry("soil_rack_stacked_units",
                    new Test(SoilRackGameTests::stackedUnits, LARGE, "crops.maxAisleWidth", "0")),
            Map.entry("soil_rack_unit_places_both", new Test(SoilRackGameTests::unitPlacesBoth, SMALL, "", "")),
            Map.entry("soil_rack_unit_placement_blocked",
                    new Test(SoilRackGameTests::unitPlacementBlocked, SMALL, "", "")),
            Map.entry("soil_rack_unit_frame_break_drops_one",
                    new Test(SoilRackGameTests::frameBreakDropsOne, SMALL, "", "")),
            Map.entry("soil_rack_unit_creative_break", new Test(SoilRackGameTests::creativeBreak, SMALL, "", "")),
            Map.entry("soil_rack_unit_piston_blocked", new Test(SoilRackGameTests::pistonBlocked, SMALL, "", "")),
            Map.entry("soil_rack_unit_lone_half_removed", new Test(SoilRackGameTests::loneHalfRemoved, SMALL, "", "")),
            Map.entry("soil_rack_unit_explosion_drops_one",
                    new Test(SoilRackGameTests::explosionDropsOne, SMALL, "", "")),
            Map.entry("soil_rack_unit_removed_drops_one", new Test(SoilRackGameTests::removedDropsOne, SMALL, "", "")),
            Map.entry("soil_rack_lone_tray", new Test(SoilRackGameTests::loneTray, LARGE, "", "")),
            Map.entry("soil_rack_over_cap",
                    new Test(SoilRackGameTests::overCap, LARGE, "crops.maxPlotsPerRack;crops.maxLayersPerRack", "2;1")),
            Map.entry("soil_rack_cycle_crop", new Test(SoilRackGameTests::cycleCrop, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_cycle_sapling",
                    new Test(SoilRackGameTests::cycleSapling, SMALL, SUCCEED + ";crops.treeCycleTicks",
                            SUCCEED_VALUES + ";" + TREE_TICKS)),
            Map.entry("soil_rack_medium_too_low",
                    new Test(SoilRackGameTests::mediumTooLow, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_save_mid_cycle",
                    new Test(SoilRackGameTests::saveMidCycle, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_drop_keeps_contents",
                    new Test(SoilRackGameTests::dropKeepsContents, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_raised_cap_forms",
                    new Test(SoilRackGameTests::raisedCapForms, SMALL, SUCCEED + ";crops.maxPlotsPerRack",
                            SUCCEED_VALUES + ";1")),
            Map.entry("soil_rack_moved_tray_leaves_lab",
                    new Test(SoilRackGameTests::movedTrayLeavesLab, SMALL, SUCCEED + ";crops.maxAisleWidth",
                            SUCCEED_VALUES + ";0")),
            Map.entry("soil_rack_research_gates",
                    new Test(SoilRackGameTests::researchGates, SMALL, SUCCEED + ";research.mode",
                            SUCCEED_VALUES + ";tree")),
            Map.entry("soil_rack_full_output_pauses",
                    new Test(SoilRackGameTests::fullOutputPauses, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_batch_card", new Test(SoilRackGameTests::batchCard, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_controller_reload",
                    new Test(SoilRackGameTests::controllerReload, SMALL, SUCCEED, SUCCEED_VALUES)),
            Map.entry("soil_rack_plots_limit", new Test(SoilRackGameTests::plotsLimit, SMALL,
                    "limits.maxPlotsPerLab;limits.maxVatsPerLab", "1;1")));

    private SoilRackGameTests() {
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
                            new TestData<>(environment, test.getValue().structure(), 3 * cropCycle() + 200, 0, true)));
        }
    }

    /**
     * Three trays beside a controller form a one-layer rack; a second tray layer two blocks up makes it two layers; a
     * broken tray leaves the rack, a broken controller ends it, and a new controller forms it again.
     */
    private static void formAndBreak(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        for (int x = 2; x <= 4; x++) {
            RackUnits.place(helper, new BlockPos(x, 1, 1));
        }
        SoilRackControllerBlockEntity controller = controller(helper, controllerPos);
        helper.assertValueEqual(controller.result(), RackScan.Result.FORMED, "one layer");
        helper.assertValueEqual(controller.plots().size(), 3, "plots");
        helper.assertValueEqual(controller.layers(), 1, "layers");
        for (int x = 2; x <= 4; x++) {
            RackUnits.place(helper, new BlockPos(x, 3, 1));
        }
        helper.assertValueEqual(controller.plots().size(), 6, "plots on two layers");
        helper.assertValueEqual(controller.layers(), 2, "layers");
        helper.assertTrue(tray(helper, new BlockPos(4, 3, 1)).rack() == controller, "an upper tray joined");
        helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(3, 3, 1)), false);
        helper.assertValueEqual(controller.plots().size(), 5, "plots after a tray broke");
        helper.getLevel().destroyBlock(helper.absolutePos(controllerPos), false);
        SoilTrayBlockEntity lower = tray(helper, new BlockPos(2, 1, 1));
        helper.assertTrue(lower.rack() == null, "a tray without a controller is in no rack");
        helper.assertValueEqual(PlotStatus.of(withPlant(lower, Blocks.WHEAT)), PlotStatus.NO_RACK, "the status");
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        SoilRackControllerBlockEntity again = controller(helper, controllerPos);
        helper.assertValueEqual(again.plots().size(), 5, "a new controller formed the rack again");
        helper.assertTrue(lower.rack() == again, "the tray joined the new controller");
        helper.succeed();
    }

    /**
     * Two controllers joined through a row with an aisle form nothing; breaking the tray beside the aisle widens it
     * past {@code crops.maxAisleWidth} and splits the row into two racks, one per controller. With one controller, the
     * tray placed back joins the far tray again and breaking it leaves the far tray out.
     */
    private static void splitByTray(GameTestHelper helper) {
        BlockPos first = new BlockPos(0, 1, 1);
        BlockPos second = new BlockPos(6, 1, 1);
        BlockPos middle = new BlockPos(2, 1, 1);
        BlockPos far = new BlockPos(5, 1, 1);
        helper.setBlock(first, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, new BlockPos(1, 1, 1));
        RackUnits.place(helper, middle);
        // An aisle at x 3 and 4.
        RackUnits.place(helper, far);
        SoilRackControllerBlockEntity a = controller(helper, first);
        helper.assertValueEqual(a.plots().size(), 3, "the aisle at x 3 and 4 is spanned");
        helper.setBlock(second, SoilRackContent.CONTROLLER.get());
        SoilRackControllerBlockEntity b = controller(helper, second);
        helper.assertValueEqual(a.result(), RackScan.Result.TWO_CONTROLLERS, "the first controller");
        helper.assertValueEqual(b.result(), RackScan.Result.TWO_CONTROLLERS, "the second controller");
        helper.assertTrue(tray(helper, middle).rack() == null, "no rack with two controllers");
        helper.getLevel().destroyBlock(helper.absolutePos(middle), false);
        helper.assertValueEqual(a.result(), RackScan.Result.FORMED, "the first rack after the split");
        helper.assertValueEqual(b.result(), RackScan.Result.FORMED, "the second rack after the split");
        helper.assertValueEqual(a.plots().size(), 1, "the first rack's plots");
        helper.assertValueEqual(b.plots().size(), 1, "the second rack's plots");
        helper.assertTrue(tray(helper, far).rack() == b, "the far tray is the second rack's");
        helper.getLevel().destroyBlock(helper.absolutePos(second), false);
        RackUnits.place(helper, middle);
        helper.assertValueEqual(a.plots().size(), 3, "one rack again");
        helper.getLevel().destroyBlock(helper.absolutePos(middle), false);
        helper.assertValueEqual(a.plots().size(), 1, "split off by the broken tray");
        helper.assertTrue(tray(helper, far).rack() == null, "the far tray is in no rack");
        helper.succeed();
    }

    /** Trays across an aisle of {@code crops.maxAisleWidth} (2) cells, along x and along z, form one rack. */
    private static void aisleMaxWidth(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, new BlockPos(2, 1, 1));
        RackUnits.place(helper, new BlockPos(5, 1, 1));
        RackUnits.place(helper, new BlockPos(5, 1, 4));
        SoilRackControllerBlockEntity controller = controller(helper, controllerPos);
        helper.assertValueEqual(controller.result(), RackScan.Result.FORMED, "formed");
        helper.assertValueEqual(controller.plots().size(), 3, "both aisles are spanned");
        helper.assertTrue(tray(helper, new BlockPos(5, 1, 4)).rack() == controller, "the tray across the z aisle");
        helper.succeed();
    }

    /**
     * An aisle one cell wider than {@code crops.maxAisleWidth} splits the trays into two racks: the far tray is in no
     * rack, and a controller beside it forms a second rack.
     */
    private static void aisleTooWide(GameTestHelper helper) {
        BlockPos firstPos = new BlockPos(1, 1, 1);
        BlockPos far = new BlockPos(6, 1, 1);
        helper.setBlock(firstPos, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, new BlockPos(2, 1, 1));
        RackUnits.place(helper, far);
        SoilRackControllerBlockEntity first = controller(helper, firstPos);
        helper.assertValueEqual(first.plots().size(), 1, "the aisle at x 3 to 5 is too wide");
        helper.assertTrue(tray(helper, far).rack() == null, "the far tray is in no rack");
        BlockPos secondPos = new BlockPos(7, 1, 1);
        helper.setBlock(secondPos, SoilRackContent.CONTROLLER.get());
        SoilRackControllerBlockEntity second = controller(helper, secondPos);
        helper.assertValueEqual(first.result(), RackScan.Result.FORMED, "the first rack");
        helper.assertValueEqual(second.result(), RackScan.Result.FORMED, "the second rack");
        helper.assertTrue(tray(helper, far).rack() == second, "the far tray is the second rack's");
        helper.succeed();
    }

    /**
     * Units stacked on units are the next layers (aisles off, so only the straight links count): the trays are the
     * plots, the frames are not; a unit standing one block off its neighbours does not form.
     */
    private static void stackedUnits(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        for (int y = 1; y <= 3; y += 2) {
            for (int x = 2; x <= 3; x++) {
                RackUnits.place(helper, new BlockPos(x, y, 1));
            }
        }
        SoilRackControllerBlockEntity controller = controller(helper, controllerPos);
        helper.assertValueEqual(controller.result(), RackScan.Result.FORMED, "formed");
        helper.assertValueEqual(controller.plots().size(), 4, "plots");
        helper.assertValueEqual(controller.layers(), 2, "layers");
        helper.assertTrue(tray(helper, new BlockPos(3, 3, 1)).rack() == controller, "the top layer joined");
        helper.assertTrue(controller.plotAt(helper.absolutePos(new BlockPos(2, 2, 1))) == null, "a frame is no plot");
        RackUnits.place(helper, new BlockPos(2, 5, 1));
        helper.assertValueEqual(controller.layers(), 3, "a third layer");
        RackUnits.place(helper, new BlockPos(4, 2, 1));
        helper.assertValueEqual(controller.result(), RackScan.Result.MISALIGNED, "a unit one block up");
        helper.succeed();
    }

    /** A player placing a tray places the unit: the tray, then its frame above it; one item is used. */
    private static void unitPlacesBoth(GameTestHelper helper) {
        ServerPlayer player = placer(helper);
        BlockPos pos = new BlockPos(2, 1, 1);
        helper.setBlock(pos.below(), Blocks.STONE);
        ItemStack stack = new ItemStack(SoilRackContent.SOIL_TRAY_ITEM.get(), 2);
        RollGameTests.use(helper, player, stack, pos.below());
        BlockState tray = helper.getBlockState(pos);
        BlockState frame = helper.getBlockState(pos.above());
        helper.assertTrue(tray.is(SoilRackContent.SOIL_TRAY.get()) && SoilTrayBlock.isLower(tray), "the tray");
        helper.assertTrue(frame.is(SoilRackContent.SOIL_TRAY.get()) && !SoilTrayBlock.isLower(frame), "the frame");
        helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(pos.above())) == null,
                "the frame has no block entity");
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "one tray used");
        // The next unit stacks on the frame's shelf.
        RollGameTests.use(helper, player, player.getMainHandItem(), pos.above());
        helper.assertTrue(SoilTrayBlock.isLower(helper.getBlockState(pos.above(2))), "a tray on the shelf");
        helper.assertFalse(SoilTrayBlock.isLower(helper.getBlockState(pos.above(3))), "with its frame");
        helper.succeed();
    }

    /** With the block above taken, placing a tray places nothing and keeps the item, as a door does. */
    private static void unitPlacementBlocked(GameTestHelper helper) {
        ServerPlayer player = placer(helper);
        BlockPos pos = new BlockPos(2, 1, 1);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos.above(), Blocks.STONE);
        RollGameTests.use(helper, player, new ItemStack(SoilRackContent.SOIL_TRAY_ITEM.get()), pos.below());
        helper.assertBlockPresent(Blocks.AIR, pos);
        helper.assertBlockPresent(Blocks.STONE, pos.above());
        helper.assertValueEqual(player.getMainHandItem().getCount(), 1, "the tray stays in hand");
        helper.succeed();
    }

    /**
     * A player breaking the frame breaks the whole unit: exactly one tray drops, carrying the plot's specimen, and
     * placed again it holds the specimen.
     */
    private static void frameBreakDropsOne(GameTestHelper helper) {
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        ItemStack specimen = plot.specimen().copy();
        ServerPlayer player = placer(helper);
        player.gameMode.destroyBlock(helper.absolutePos(TRAY.above()));
        helper.assertBlockPresent(Blocks.AIR, TRAY);
        helper.assertBlockPresent(Blocks.AIR, TRAY.above());
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(TRAY)).inflate(2));
        helper.assertValueEqual(drops.size(), 1, "dropped item entities");
        ItemStack dropped = drops.get(0).getItem().copy();
        drops.get(0).discard();
        helper.assertTrue(dropped.is(SoilRackContent.SOIL_TRAY_ITEM.get()) && dropped.getCount() == 1, "one tray");
        helper.setBlock(TRAY.below(), Blocks.STONE);
        RollGameTests.use(helper, player, dropped, TRAY.below());
        helper.assertTrue(ItemStack.isSameItemSameComponents(tray(helper, TRAY).specimen(), specimen),
                "the specimen came along");
        helper.succeed();
    }

    /** A creative player breaking either half of a unit with a specimen removes both and drops nothing. */
    private static void creativeBreak(GameTestHelper helper) {
        rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        BlockPos second = TRAY.east();
        withPlant(placeTray(helper, second), Blocks.WHEAT, SpecimenKind.CROP);
        ServerPlayer player = RollGameTests.player(helper);
        player.setGameMode(GameType.CREATIVE);
        player.gameMode.destroyBlock(helper.absolutePos(TRAY.above()));
        player.gameMode.destroyBlock(helper.absolutePos(second));
        for (BlockPos pos : new BlockPos[]{TRAY, TRAY.above(), second, second.above()}) {
            helper.assertBlockPresent(Blocks.AIR, pos);
        }
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(TRAY)).inflate(3));
        helper.assertValueEqual(drops.size(), 0, "dropped item entities");
        helper.succeed();
    }

    /**
     * A piston facing either half of a unit does not move it: both halves stay, nothing drops (a pushed frame would
     * leave its tray's drops behind as an orphan).
     */
    private static void pistonBlocked(GameTestHelper helper) {
        BlockPos lower = new BlockPos(3, 1, 1);
        BlockPos upper = new BlockPos(3, 1, 3);
        RackUnits.place(helper, lower);
        RackUnits.place(helper, upper);
        withPlant(tray(helper, upper), Blocks.WHEAT, SpecimenKind.CROP);
        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(2, 1, 1), piston);
        helper.setBlock(new BlockPos(2, 2, 3), piston);
        helper.setBlock(new BlockPos(2, 0, 1), Blocks.REDSTONE_BLOCK);
        helper.setBlock(new BlockPos(2, 3, 3), Blocks.REDSTONE_BLOCK);
        // A control: the same piston pushes a plain block, so the setup drives it.
        helper.setBlock(new BlockPos(2, 3, 0), piston);
        helper.setBlock(new BlockPos(3, 3, 0), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 4, 0), Blocks.REDSTONE_BLOCK);
        helper.startSequence().thenIdle(12).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(4, 3, 0));
            for (BlockPos unit : new BlockPos[]{lower, upper}) {
                helper.assertTrue(
                        SoilTrayBlock.isLower(helper.getBlockState(unit))
                                && helper.getBlockState(unit).is(SoilRackContent.SOIL_TRAY.get()),
                        "the tray stays at " + unit);
                helper.assertTrue(
                        !SoilTrayBlock.isLower(helper.getBlockState(unit.above()))
                                && helper.getBlockState(unit.above()).is(SoilRackContent.SOIL_TRAY.get()),
                        "the frame stays above " + unit);
                helper.assertBlockPresent(Blocks.AIR, unit.east());
                helper.assertBlockPresent(Blocks.AIR, unit.above().east());
            }
            helper.assertValueEqual(helper.getLevel()
                    .getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(lower)).inflate(6)).size(), 0,
                    "dropped item entities");
        }).thenSucceed();
    }

    /**
     * A half set by a command or a structure, with no partner, goes after a tick without a drop, whichever half it is.
     */
    private static void loneHalfRemoved(GameTestHelper helper) {
        BlockState tray = SoilRackContent.SOIL_TRAY.get().defaultBlockState();
        helper.setBlock(new BlockPos(2, 1, 1), tray);
        helper.setBlock(new BlockPos(4, 2, 1), tray.setValue(SoilTrayBlock.HALF, DoubleBlockHalf.UPPER));
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(2, 1, 1));
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 2, 1));
            helper.assertValueEqual(
                    helper.getLevel()
                            .getEntitiesOfClass(ItemEntity.class,
                                    new AABB(helper.absolutePos(new BlockPos(3, 1, 1))).inflate(6))
                            .size(),
                    0, "dropped item entities");
        }).thenSucceed();
    }

    /** An explosion takes both halves and drops exactly one tray, carrying the specimen. */
    private static void explosionDropsOne(GameTestHelper helper) {
        SoilTrayBlockEntity plot = withPlant(placeTray(helper, TRAY), Blocks.WHEAT, SpecimenKind.CROP);
        ItemStack specimen = plot.specimen().copy();
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(TRAY));
        helper.getLevel().explode(null, at.x, at.y, at.z, 4.0F, Level.ExplosionInteraction.TNT);
        helper.assertBlockPresent(Blocks.AIR, TRAY);
        helper.assertBlockPresent(Blocks.AIR, TRAY.above());
        // The blast may also break the test floor, whose drops are not ours.
        List<ItemEntity> trays = helper.getLevel()
                .getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(TRAY)).inflate(3)).stream()
                .filter(item -> item.getItem().is(SoilRackContent.SOIL_TRAY_ITEM.get())).toList();
        helper.assertValueEqual(trays.size(), 1, "dropped trays");
        ItemStack dropped = trays.get(0).getItem().copy();
        helper.assertValueEqual(dropped.getCount(), 1, "one tray");
        helper.setBlock(TRAY.below(), Blocks.STONE);
        RollGameTests.use(helper, placer(helper), dropped, TRAY.below());
        helper.assertTrue(ItemStack.isSameItemSameComponents(tray(helper, TRAY).specimen(), specimen),
                "the specimen came along");
        helper.succeed();
    }

    /** Anything but a player removing the frame (here the level's destroyBlock) drops exactly one tray. */
    private static void removedDropsOne(GameTestHelper helper) {
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        ItemStack specimen = plot.specimen().copy();
        helper.getLevel().destroyBlock(helper.absolutePos(TRAY.above()), true);
        helper.assertBlockPresent(Blocks.AIR, TRAY);
        helper.assertBlockPresent(Blocks.AIR, TRAY.above());
        ItemStack dropped = onlyDrop(helper, TRAY);
        helper.assertTrue(dropped.is(SoilRackContent.SOIL_TRAY_ITEM.get()) && dropped.getCount() == 1, "one tray");
        helper.setBlock(TRAY.below(), Blocks.STONE);
        RollGameTests.use(helper, placer(helper), dropped, TRAY.below());
        helper.assertTrue(ItemStack.isSameItemSameComponents(tray(helper, TRAY).specimen(), specimen),
                "the specimen came along");
        helper.succeed();
    }

    /** One tray beside a controller is the smallest rack. */
    private static void loneTray(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        SoilRackControllerBlockEntity controller = controller(helper, controllerPos);
        helper.assertValueEqual(controller.result(), RackScan.Result.NO_TRAYS, "a controller alone");
        RackUnits.place(helper, new BlockPos(1, 1, 2));
        helper.assertValueEqual(controller.result(), RackScan.Result.FORMED, "formed");
        helper.assertValueEqual(controller.plots().size(), 1, "one plot");
        helper.assertValueEqual(controller.layers(), 1, "one layer");
        helper.succeed();
    }

    /** With at most two plots and one layer: three trays, or two layers, do not form; within the caps they do. */
    private static void overCap(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        for (int x = 2; x <= 4; x++) {
            RackUnits.place(helper, new BlockPos(x, 1, 1));
        }
        SoilRackControllerBlockEntity controller = controller(helper, controllerPos);
        helper.assertValueEqual(controller.result(), RackScan.Result.TOO_MANY_PLOTS, "three plots over a cap of two");
        helper.assertValueEqual(controller.plots().size(), 0, "no plots");
        helper.assertTrue(tray(helper, new BlockPos(2, 1, 1)).rack() == null, "the trays are in no rack");
        helper.setBlock(new BlockPos(4, 1, 1), Blocks.AIR);
        helper.assertValueEqual(controller.result(), RackScan.Result.FORMED, "two plots");
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.AIR);
        RackUnits.place(helper, new BlockPos(2, 3, 1));
        helper.assertValueEqual(controller.result(), RackScan.Result.TOO_MANY_LAYERS, "two layers over a cap of one");
        helper.succeed();
    }

    /**
     * A wheat plot in a lab: after one crop cycle, not before, the hub holds the fully grown crop's loot (wheat, maybe
     * seeds), and the cycle cost exactly the configured nutrient and MU.
     */
    private static void cycleCrop(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(cropCycle() / 2, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls before the cycle ends");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), 0, "output before the cycle ends");
                    helper.assertValueEqual(PlotStatus.of(plot), PlotStatus.RUNNING, "the status");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHEAT), 1, "one wheat");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub),
                            1 + RollGameTests.count(hub, Items.WHEAT_SEEDS), "wheat and seeds only");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.cropsNutrientPerCycle(), "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.cropsMuPerCycle(),
                            "MU left");
                }).thenSucceed();
    }

    /** An oak sapling plot yields one whole oak after one tree cycle: logs, and nothing before the cycle ends. */
    private static void cycleSapling(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        rackWith(helper, Blocks.OAK_SAPLING, SpecimenKind.SAPLING);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(TREE_TICKS / 2,
                        () -> helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), 0, "nothing before"))
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    int logs = RollGameTests.count(hub, Items.OAK_LOG);
                    helper.assertTrue(logs >= 3, "a tree's oak logs, got " + logs);
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.cropsNutrientPerCycle(), "nutrient left");
                }).thenSucceed();
    }

    /**
     * Nether wart in basic medium idles: it says it needs enriched medium, pays nothing and rolls nothing over two
     * cycles, while a wheat plot beside it runs; in enriched medium the wart rolls.
     */
    private static void mediumTooLow(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        SoilTrayBlockEntity wart = rackWith(helper, Blocks.NETHER_WART, SpecimenKind.CROP);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(lab(helper).specimenCount() == 1, "joined"))
                .thenIdle(2 * cropCycle() + 5).thenExecute(() -> {
                    helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.NEEDS_ENRICHED, "wart in basic medium");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "cycles paid");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU");
                    helper.assertValueEqual(MineralVatGameTests.outputTotal(hub), 0, "output");
                    hub.storage().tank().set(FluidKey.of(NutrientFluids.of(MediumTier.ENRICHED).source().get()), 1000);
                })
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "the wart rolled in enriched medium"))
                .thenExecute(() -> helper.assertTrue(RollGameTests.count(hub, Items.NETHER_WART) >= 1, "nether wart"))
                .thenSucceed();
    }

    /** A plot saved mid-cycle and loaded again rolls at the saved time, once, and stays the rack's and the lab's. */
    private static void saveMidCycle(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        long[] due = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(cropCycle() / 2, () -> {
                    SoilTrayBlockEntity plot = tray(helper, TRAY);
                    due[0] = plot.nextRoll();
                    helper.assertTrue(due[0] > helper.getLevel().getGameTime(), "mid-cycle");
                    SoilTrayBlockEntity loaded = reload(helper, plot);
                    helper.assertValueEqual(loaded.nextRoll(), due[0], "next roll after the load");
                    helper.assertValueEqual(loaded.placedAt(), plot.placedAt(), "place in the lab's order");
                    helper.assertFalse(loaded.specimen().isEmpty(), "the specimen after the load");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "rolled after the load"))
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now >= due[0] && now <= due[0] + 5,
                            "rolled at the saved time " + due[0] + ", now " + now);
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHEAT), 1, "one roll's wheat");
                    helper.assertTrue(tray(helper, TRAY).rack() == controller(helper, CONTROLLER), "in the rack");
                    helper.assertValueEqual(lab(helper).specimenCount(), 1, "one plot in the lab");
                }).thenSucceed();
    }

    /**
     * A broken tray drops one item with its specimen and a broken controller one with its card and rate; placed again
     * by a player they hold the same, and the rack forms again with the placer as owner.
     */
    private static void dropKeepsContents(GameTestHelper helper) {
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        ItemStack specimen = plot.specimen().copy();
        SoilRackControllerBlockEntity controller = controller(helper, CONTROLLER);
        ItemStack card = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
        helper.assertTrue(controller.insertCard(card), "the card went in");
        controller.setChosenRate(RateMode.BOOST);
        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(TRAY.below(), Blocks.STONE);
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);
        ItemStack droppedTray = breakAndPickUp(helper, TRAY);
        helper.assertBlockPresent(Blocks.AIR, TRAY.above());
        ItemStack droppedController = breakAndPickUp(helper, CONTROLLER);
        helper.assertTrue(droppedTray.is(SoilRackContent.SOIL_TRAY_ITEM.get()), "the tray dropped itself");
        helper.assertTrue(droppedController.is(SoilRackContent.CONTROLLER_ITEM.get()), "the controller dropped itself");
        RollGameTests.use(helper, player, droppedController, CONTROLLER.below());
        RollGameTests.use(helper, player, droppedTray, TRAY.below());
        SoilTrayBlockEntity placed = tray(helper, TRAY);
        SoilRackControllerBlockEntity placedController = controller(helper, CONTROLLER);
        helper.assertTrue(ItemStack.isSameItemSameComponents(placed.specimen(), specimen), "the specimen");
        helper.assertTrue(ItemStack.isSameItemSameComponents(placedController.slots().stack(0), card), "the card");
        helper.assertValueEqual(placedController.chosenRate(), RateMode.BOOST, "the rate");
        helper.assertValueEqual(placedController.ownerRecord().owner(), player.getUUID(), "the placer owns it");
        helper.assertValueEqual(placed.nextRoll(), -1L, "a fresh cycle");
        helper.assertTrue(placedController.isFormed() && placed.rack() == placedController,
                "the placed tray is in the rack");
        helper.assertFalse(SoilTrayBlock.isLower(helper.getBlockState(TRAY.above())), "with its frame");
        helper.succeed();
    }

    /**
     * A rack over a plot cap of one stays unformed and out of the lab; raising the cap in the config forms it and the
     * lab takes and rolls its plots, with no block event.
     */
    private static void raisedCapForms(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        withPlant(placeTray(helper, TRAY.east()), Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = controller(helper, CONTROLLER);
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            helper.assertValueEqual(controller.result(), RackScan.Result.TOO_MANY_PLOTS, "two plots over a cap of one");
            helper.assertValueEqual(lab(helper).specimenCount(), 0, "no plots in the lab");
            Map<String, Object> raised = new HashMap<>(FarmsConfigEnvironment.BASE);
            raised.put("success.curve", "1=100");
            raised.put("success.maxPercent", 100);
            raised.put("crops.maxPlotsPerRack", 256);
            FarmsServerConfig.setTestOverrides(raised);
        }).thenWaitUntil(() -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "the lab took the plots"))
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "both rolled"))
                .thenSucceed();
    }

    /**
     * A tray that another rack takes leaves its old rack's lab: with aisles off, blocks written without block events
     * take away the tray that joined the plot to the lab's rack and join the plot to a second controller; when that
     * rack forms, the first lab looks again and drops the plot, so no two labs roll it.
     */
    private static void movedTrayLeavesLab(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        BlockPos link = new BlockPos(4, 1, 1);
        BlockPos far = new BlockPos(5, 1, 1);
        BlockPos gap = new BlockPos(5, 1, 2);
        BlockPos second = new BlockPos(5, 1, 3);
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        placeTray(helper, link);
        SoilTrayBlockEntity plot = withPlant(placeTray(helper, far), Blocks.WHEAT, SpecimenKind.CROP);
        helper.setBlock(second, SoilRackContent.CONTROLLER.get());
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "the plots joined the lab"))
                .thenExecute(() -> {
                    writeWithoutEvents(helper, link, Blocks.AIR);
                    writeWithoutEvents(helper, link.above(), Blocks.AIR);
                    // The block entity goes too, unnoticed, as when another mod moves blocks.
                    helper.getLevel().getChunkAt(helper.absolutePos(link)).getBlockEntities()
                            .remove(helper.absolutePos(link));
                    writeWithoutEvents(helper, gap, SoilRackContent.SOIL_TRAY.get());
                    writeWithoutEvents(helper, gap.above(), SoilRackContent.SOIL_TRAY.get().defaultBlockState()
                            .setValue(SoilTrayBlock.HALF, DoubleBlockHalf.UPPER));
                    SoilRackControllerBlockEntity other = controller(helper, second);
                    other.rescanNow();
                    helper.assertTrue(plot.rack() == other, "the second rack took the tray");
                }).thenWaitUntil(() -> helper.assertValueEqual(lab(helper).specimenCount(), 0, "the lab let it go"))
                .thenSucceed();
    }

    /** Sets a block in its chunk section directly, as a structure or another mod might: no block events. */
    private static void writeWithoutEvents(GameTestHelper helper, BlockPos pos, Block block) {
        writeWithoutEvents(helper, pos, block.defaultBlockState());
    }

    private static void writeWithoutEvents(GameTestHelper helper, BlockPos pos, BlockState state) {
        BlockPos at = helper.absolutePos(pos);
        LevelChunk chunk = helper.getLevel().getChunkAt(at);
        chunk.getSection(chunk.getSectionIndex(at.getY())).setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15,
                state);
    }

    /**
     * With research on and the owner's team lacking the Crops gates: a Nether plant idles with a research line in
     * enriched medium, a speed III and a batch I card count nothing and Boost runs Normal; once the team has them the
     * plot rolls, the cards count and the rack boosts.
     */
    private static void researchGates(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.ENRICHED, 4000, 50_000);
        SoilTrayBlockEntity wart = rackWith(helper, Blocks.NETHER_WART, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = controller(helper, CONTROLLER);
        UUID owner = UUID.randomUUID();
        controller.setOwner(GelVat.ownedBy(owner));
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        controller.setRateMode(RateMode.BOOST);
        helper.assertValueEqual(controller.chosenRate(), RateMode.NORMAL, "an unresearched rate is refused");
        controller.setChosenRate(RateMode.BOOST);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(lab(helper).specimenCount() == 1, "joined"))
                .thenIdle(2 * cropCycle() + 5).thenExecute(() -> {
                    helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.NEEDS_RESEARCH, "the status");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "cycles paid");
                    helper.assertValueEqual(hub.storage().tank().amount(), 4000L, "nutrient");
                    helper.assertValueEqual(controller.speedPercent(), 100, "speed of a locked card");
                    helper.assertValueEqual(controller.kills(), 1, "rolls of a locked card");
                    helper.assertValueEqual(controller.rateMode(), RateMode.NORMAL, "a locked rate runs Normal");
                    ResearchState team = Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner);
                    for (String cell : List.of("crops/containment_2", "crops/speed_2", "crops/output_2")) {
                        helper.assertValueEqual(Research.grant(team, MaxtechFarms.id(cell)), Research.Result.DONE,
                                "granting " + cell);
                    }
                }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "the wart rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(PlotStatus.of(wart), PlotStatus.RUNNING, "the status");
                    helper.assertTrue(controller.speedPercent() > 100, "the speed card counts");
                    helper.assertValueEqual(controller.kills(), 2, "the batch card counts");
                    helper.assertValueEqual(controller.rateMode(), RateMode.BOOST, "the rack boosts");
                }).thenSucceed();
    }

    /**
     * A full hub output pauses the rack: no cycle is paid over two cycles and the plot says so; taking stone out wakes
     * the lab and the plot rolls at once.
     */
    private static void fullOutputPauses(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).isPaused(), "the lab paused"))
                .thenIdle(2 * cropCycle() + 5).thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "cycles while paused");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient while paused");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU while paused");
                    helper.assertValueEqual(PlotStatus.of(plot), PlotStatus.PAUSED, "the status");
                    try (Transaction transaction = Transaction.openRoot()) {
                        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.OUTPUT_FIRST + 2; slot++) {
                            hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64, transaction);
                        }
                        transaction.commit();
                    }
                }).thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled once room opened");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHEAT), 1, "wheat in the freed slot");
                }).thenSucceed();
    }

    /** A batch I card rolls the harvest twice per cycle, for twice the nutrient and MU; only what moved counts. */
    private static void batchCard(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = controller(helper, CONTROLLER);
        controller.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        helper.assertValueEqual(controller.kills(), 2, "rolls per cycle");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.WHEAT), 2, "two rolls' wheat in the hub");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - 2 * FarmsServerConfig.cropsNutrientPerCycle(), "twice the nutrient");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - 2 * FarmsServerConfig.cropsMuPerCycle(),
                            "twice the MU");
                }).thenSucceed();
    }

    /**
     * A controller unloaded with its chunk lets its trays go; loaded again from its save it keeps its cards, rate and
     * owner, forms the rack again and the lab rolls the plot.
     */
    private static void controllerReload(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        SoilTrayBlockEntity plot = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = controller(helper, CONTROLLER);
        ItemStack card = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
        controller.insertCard(card);
        controller.setChosenRate(RateMode.BOOST);
        UUID owner = UUID.randomUUID();
        controller.setOwner(GelVat.ownedBy(owner));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(lab(helper).specimenCount(), 1, "the plot joined"))
                .thenExecute(() -> {
                    ServerLevel level = helper.getLevel();
                    CompoundTag saved = controller.saveWithFullMetadata(level.registryAccess());
                    controller.onChunkUnloaded();
                    helper.assertTrue(plot.rack() == null, "an unloaded controller lets its trays go");
                    helper.assertFalse(plot.isAlive(), "the plot does not roll without its controller");
                    BlockEntity loaded = BlockEntity.loadStatic(controller.getBlockPos(), controller.getBlockState(),
                            saved, level.registryAccess());
                    if (!(loaded instanceof SoilRackControllerBlockEntity again)) {
                        throw new GameTestAssertException("the controller did not load");
                    }
                    level.setBlockEntity(again);
                    again.onLoad();
                    helper.assertTrue(ItemStack.isSameItemSameComponents(again.slots().stack(0), card), "the card");
                    helper.assertValueEqual(again.chosenRate(), RateMode.BOOST, "the rate");
                    helper.assertValueEqual(again.ownerRecord().owner(), owner, "the owner");
                }).thenWaitUntil(() -> {
                    helper.assertTrue(plot.rack() == controller(helper, CONTROLLER), "the rack formed again");
                    helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "the plot rolled");
                }).thenSucceed();
    }

    /**
     * With at most one plot and one vat per lab: the older plot rolls, the newer one shows the lab full, and a mineral
     * vat placed after both still rolls, since vats and plots have their own limits.
     */
    private static void plotsLimit(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 4000, 50_000);
        SoilTrayBlockEntity older = rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilTrayBlockEntity newer = withPlant(placeTray(helper, TRAY.east()), Blocks.WHEAT, SpecimenKind.CROP);
        MineralVatBlockEntity vat = MineralVatGameTests.mineralVat(helper, RollGameTests.VAT_2, MineralBed.PHOSPHORITE);
        older.setPlacedAt(0);
        newer.setPlacedAt(1);
        vat.setPlacedAt(2);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(lab(helper).specimenCount(), 3, "both plots and the vat"))
                .thenExecute(() -> {
                    LabNetwork lab = lab(helper);
                    helper.assertFalse(lab.isOverVatLimit(older), "the older plot is within the plot limit");
                    helper.assertTrue(lab.isOverVatLimit(newer), "the newer plot is over it");
                    helper.assertFalse(lab.isOverVatLimit(vat), "the vat has its own limit");
                    helper.assertValueEqual(PlotStatus.of(newer), PlotStatus.LAB_FULL, "the newer plot's status");
                    long before = RollGameTests.rolls(helper).rolled();
                    long now = helper.getLevel().getGameTime();
                    RollGameTests.rolls(helper).setNextRolls(now);
                    RollGameTests.rolls(helper).runNow(now);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled() - before, 2L,
                            "one plot and the vat rolled");
                }).thenSucceed();
    }

    /** A survival player standing in a corner of the small structure, out of the way of what it places. */
    private static ServerPlayer placer(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 3))));
        return player;
    }

    private static SoilTrayBlockEntity placeTray(GameTestHelper helper, BlockPos pos) {
        RackUnits.place(helper, pos);
        return tray(helper, pos);
    }

    private static ItemStack breakAndPickUp(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
        return onlyDrop(helper, pos);
    }

    /** The single item entity near {@code pos}, which is removed. */
    private static ItemStack onlyDrop(GameTestHelper helper, BlockPos pos) {
        AABB around = new AABB(helper.absolutePos(pos)).inflate(1.5);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
        helper.assertValueEqual(drops.size(), 1, "dropped item entities at " + pos);
        ItemStack dropped = drops.get(0).getItem().copy();
        drops.get(0).discard();
        return dropped;
    }

    /** A rack of one tray at {@link #TRAY} with a controller at {@link #CONTROLLER} beside the lab tube. */
    static SoilTrayBlockEntity rackWith(GameTestHelper helper, Block plant, SpecimenKind kind) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        RackUnits.place(helper, TRAY);
        return withPlant(tray(helper, TRAY), plant, kind);
    }

    private static SoilTrayBlockEntity withPlant(SoilTrayBlockEntity tray, Block plant) {
        return withPlant(tray, plant, SpecimenKind.CROP);
    }

    static SoilTrayBlockEntity withPlant(SoilTrayBlockEntity tray, Block plant, SpecimenKind kind) {
        tray.setSpecimen(SpecimenItem.of(Specimen.fresh(kind, BuiltInRegistries.BLOCK.getKey(plant))));
        return tray;
    }

    static SoilTrayBlockEntity tray(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, SoilTrayBlockEntity.class);
    }

    static SoilRackControllerBlockEntity controller(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, SoilRackControllerBlockEntity.class);
    }

    private static LabNetwork lab(GameTestHelper helper) {
        return LabNetwork.at(helper.getLevel(), helper.absolutePos(RollGameTests.TUBE))
                .orElseThrow(() -> new GameTestAssertException("no lab network at the tube"));
    }

    /** Saves the tray and loads it again as its chunk would; returns the new block entity. */
    private static SoilTrayBlockEntity reload(GameTestHelper helper, SoilTrayBlockEntity tray) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = tray.saveWithFullMetadata(level.registryAccess());
        tray.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(tray.getBlockPos(), tray.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof SoilTrayBlockEntity again)) {
            throw new GameTestAssertException("the tray did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        return again;
    }

    static int cropCycle() {
        return FarmsServerConfig.cropsCropCycleTicks();
    }
}
