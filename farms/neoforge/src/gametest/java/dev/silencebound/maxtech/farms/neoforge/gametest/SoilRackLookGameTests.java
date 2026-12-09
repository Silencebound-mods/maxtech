package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackCatwalkBlock;
import dev.silencebound.maxtech.farms.rack.RackLadderBlock;
import dev.silencebound.maxtech.farms.rack.RackPostBlock;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlock;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The soil rack's look (FM5 item 3b): trays and posts join their neighbours in their block states, the plot's lamp and
 * the controller's follow what the plot does and what the client is sent to draw its plant, and the catwalk and ladder
 * drop, can be walked on and climbed.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackLookGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("soil_rack_look_joins",
            new Test(SoilRackLookGameTests::joins, "", ""), "soil_rack_look_lamps",
            new Test(SoilRackLookGameTests::lamps, SUCCEED, SUCCEED_VALUES), "soil_rack_look_full_lamp",
            new Test(SoilRackLookGameTests::fullLamp, SUCCEED, SUCCEED_VALUES), "soil_rack_look_catwalk",
            new Test(SoilRackLookGameTests::catwalk, "", ""), "soil_rack_look_ladder",
            new Test(SoilRackLookGameTests::ladder, "", ""));

    private SoilRackLookGameTests() {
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
                            new TestData<>(environment, SMALL, 3 * SoilRackGameTests.cropCycle() + 200, 0, true)));
        }
    }

    /**
     * A tray's sides open towards the rack parts beside it, its corner uprights stand once a post is above it, the
     * post's uprights stand over a rack part below it, and the controller's lamp is off until a rack forms and breaks
     * off with it.
     */
    private static void joins(GameTestHelper helper) {
        BlockPos controllerPos = new BlockPos(1, 1, 1);
        helper.setBlock(controllerPos, SoilRackContent.CONTROLLER.get());
        helper.setBlock(new BlockPos(2, 1, 1), SoilRackContent.SOIL_TRAY.get());
        helper.setBlock(new BlockPos(3, 1, 1), SoilRackContent.SOIL_TRAY.get());
        BlockState first = state(helper, new BlockPos(2, 1, 1));
        BlockState second = state(helper, new BlockPos(3, 1, 1));
        helper.assertTrue(first.getValue(SoilTrayBlock.WEST) && first.getValue(SoilTrayBlock.EAST),
                "the first tray joins the controller and the second tray");
        helper.assertFalse(first.getValue(SoilTrayBlock.NORTH) || first.getValue(SoilTrayBlock.SOUTH),
                "nothing north or south of it");
        helper.assertTrue(second.getValue(SoilTrayBlock.WEST) && !second.getValue(SoilTrayBlock.EAST),
                "the second tray joins on its west side only");
        helper.assertFalse(first.getValue(SoilTrayBlock.NORTH_WEST), "no upright without a post above");
        helper.assertValueEqual(state(helper, controllerPos).getValue(SoilRackControllerBlock.LAMP), PlotLamp.OFF,
                "the controller before anyone asked for its rack");
        helper.assertTrue(SoilRackGameTests.controller(helper, controllerPos).isFormed(), "the rack formed");
        helper.assertValueEqual(state(helper, controllerPos).getValue(SoilRackControllerBlock.LAMP), PlotLamp.IDLE,
                "a formed rack with nothing growing");
        helper.setBlock(new BlockPos(2, 2, 1), SoilRackContent.RACK_POST.get());
        BlockState post = state(helper, new BlockPos(2, 2, 1));
        helper.assertTrue(post.getValue(RackPostBlock.NORTH_WEST) && post.getValue(RackPostBlock.SOUTH_EAST),
                "the post stands uprights over a tray");
        first = state(helper, new BlockPos(2, 1, 1));
        helper.assertTrue(first.getValue(SoilTrayBlock.NORTH_WEST) && first.getValue(SoilTrayBlock.SOUTH_WEST),
                "the tray stands uprights under the post");
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.AIR);
        post = state(helper, new BlockPos(2, 2, 1));
        helper.assertFalse(post.getValue(RackPostBlock.NORTH_WEST), "a post over nothing hangs no uprights");
        helper.assertFalse(state(helper, new BlockPos(3, 1, 1)).getValue(SoilTrayBlock.WEST),
                "the second tray's west side closes again");
        helper.setBlock(controllerPos, Blocks.AIR);
        helper.succeed();
    }

    /**
     * A growing wheat plot shows the mint lamp on the tray and the controller, and its update tag carries the plant and
     * a growth that has advanced by mid-cycle; taking the plant out puts the tray's lamp out and the controller's to
     * idle.
     */
    private static void lamps(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        SoilTrayBlockEntity plot = SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        BlockPos trayPos = new BlockPos(4, 1, 1);
        BlockPos controllerPos = new BlockPos(3, 1, 1);
        helper.assertValueEqual(plot.lamp(), PlotLamp.IDLE, "a plant with no lab yet");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(SoilRackGameTests.cropCycle() / 2, () -> {
                    helper.assertValueEqual(state(helper, trayPos).getValue(SoilTrayBlock.LAMP), PlotLamp.RUN,
                            "the tray's lamp");
                    helper.assertValueEqual(state(helper, controllerPos).getValue(SoilRackControllerBlock.LAMP),
                            PlotLamp.RUN, "the controller's lamp");
                    var tag = plot.getUpdateTag(helper.getLevel().registryAccess());
                    helper.assertValueEqual(tag.getString("plant"), "minecraft:wheat", "the plant in the update tag");
                    float progress = plot.shownProgress((double) helper.getLevel().getGameTime());
                    helper.assertTrue(progress > 0.2F && progress < 0.8F, "halfway through the cycle, got " + progress);
                    plot.setSpecimen(ItemStack.EMPTY);
                    helper.assertValueEqual(state(helper, trayPos).getValue(SoilTrayBlock.LAMP), PlotLamp.OFF,
                            "the empty tray's lamp");
                    helper.assertValueEqual(state(helper, controllerPos).getValue(SoilRackControllerBlock.LAMP),
                            PlotLamp.IDLE, "the controller's lamp with nothing growing");
                    helper.assertTrue(plot.shownPlant() == null, "no plant to draw");
                }).thenSucceed();
    }

    /** A full hub output pauses the plot: the lamps turn amber and the plant is drawn fully grown. */
    private static void fullLamp(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        SoilTrayBlockEntity plot = SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(plot.lamp(), PlotLamp.FULL, "the tray's lamp"))
                .thenExecute(() -> {
                    helper.assertValueEqual(state(helper, new BlockPos(3, 1, 1)).getValue(SoilRackControllerBlock.LAMP),
                            PlotLamp.FULL, "the controller's lamp");
                    helper.assertValueEqual(plot.shownProgress(0), 1F, "a grown plant");
                }).thenSucceed();
    }

    /**
     * A catwalk drops itself, has a plate three pixels high to walk on and a railing 1.5 blocks high on the sides that
     * join nothing, none on a side with a catwalk or a rack part; an entity dropped on it stands on the plate.
     */
    private static void catwalk(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 2, 2);
        helper.setBlock(at, SoilRackContent.RACK_CATWALK.get());
        BlockState alone = state(helper, at);
        BlockPos absolute = helper.absolutePos(at);
        double top = alone.getCollisionShape(helper.getLevel(), absolute, CollisionContext.empty())
                .max(Direction.Axis.Y);
        helper.assertValueEqual(top, 1.5, "the railing stops entities at 1.5 blocks");
        helper.setBlock(at.east(), SoilRackContent.RACK_CATWALK.get());
        helper.setBlock(at.west(), SoilRackContent.SOIL_TRAY.get());
        BlockState joined = state(helper, at);
        helper.assertTrue(joined.getValue(RackCatwalkBlock.EAST) && joined.getValue(RackCatwalkBlock.WEST),
                "joins the catwalk and the tray beside it");
        helper.assertFalse(joined.getValue(RackCatwalkBlock.NORTH) || joined.getValue(RackCatwalkBlock.SOUTH),
                "open to the north and south");
        Chicken chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, new Vec3(2.5, 4.0, 2.5));
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            double plate = absolute.getY() + 3.0 / 16.0;
            helper.assertTrue(chicken.onGround() && Math.abs(chicken.getY() - plate) < 0.05,
                    "the chicken stands on the plate at " + plate + ", at " + chicken.getY());
            helper.setBlock(at.east(), Blocks.AIR);
            helper.assertFalse(state(helper, at).getValue(RackCatwalkBlock.EAST), "the railing returns");
            ItemStack dropped = breakAndPickUp(helper, at);
            helper.assertTrue(dropped.is(SoilRackContent.RACK_CATWALK_ITEM.get()), "the catwalk drops itself");
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(MaxtechFarms.id("rack_catwalk")).isPresent(),
                    "the recipe");
        }).thenSucceed();
    }

    /**
     * A ladder drops itself, is climbable ({@code minecraft:climbable}) and its slab stands on the side it is placed
     * against.
     */
    private static void ladder(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at,
                SoilRackContent.RACK_LADDER.get().defaultBlockState().setValue(RackLadderBlock.FACING, Direction.EAST));
        BlockState state = state(helper, at);
        helper.assertTrue(state.is(BlockTags.CLIMBABLE), "climbable");
        var shape = state.getShape(helper.getLevel(), helper.absolutePos(at));
        helper.assertValueEqual(shape.max(Direction.Axis.X), 3.0 / 16.0, "the slab is against the west edge");
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(2.5, 1.0, 2.5));
        helper.assertTrue(pig.onClimbable(), "an entity in the ladder's block climbs");
        ItemStack dropped = breakAndPickUp(helper, at);
        helper.assertTrue(dropped.is(SoilRackContent.RACK_LADDER_ITEM.get()), "the ladder drops itself");
        helper.succeed();
    }

    private static BlockState state(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos);
    }

    private static ItemStack breakAndPickUp(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(pos)).inflate(1.5));
        helper.assertValueEqual(drops.size(), 1, "dropped item entities at " + pos);
        ItemStack dropped = drops.get(0).getItem().copy();
        drops.get(0).discard();
        return dropped;
    }
}
