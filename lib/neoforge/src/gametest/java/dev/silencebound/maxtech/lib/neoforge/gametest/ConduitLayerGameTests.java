package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.facade.Facades;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerItem;
import dev.silencebound.maxtech.lib.tool.layer.LastRun;
import dev.silencebound.maxtech.lib.tool.layer.LayerPlan;
import dev.silencebound.maxtech.lib.tool.layer.LayerPlanner;
import dev.silencebound.maxtech.lib.tool.layer.LayerRuns;
import dev.silencebound.maxtech.lib.tool.layer.LayerSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jspecify.annotations.Nullable;

/**
 * Lib's cable layer with an addon's conduit (the api test's glass tube) and pieces from the player's inventory: the
 * three path modes, piece counts and the refusal when short, the click flow, undo, picking up a connected run, deep
 * runs (dug blocks kept and put back, break events honoured) and covered runs (the ground block as the facade).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ConduitLayerGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_42x4x27");
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();
    /** A player whose block breaks the test's break event cancels, as a claim mod would. */
    private static @Nullable ServerPlayer protectedPlayer;
    /** A player whose block placements the test's place event cancels. */
    private static @Nullable ServerPlayer protectedPlacer;

    static {
        register("conduit_layer_paths", ConduitLayerGameTests::paths);
        register("conduit_layer_lays_and_counts", ConduitLayerGameTests::laysAndCounts);
        register("conduit_layer_undo", ConduitLayerGameTests::undo);
        register("conduit_layer_pick_up", ConduitLayerGameTests::pickUp);
        register("conduit_layer_deep", ConduitLayerGameTests::deep);
        register("conduit_layer_covered", ConduitLayerGameTests::covered);
        register("conduit_layer_undo_changed", ConduitLayerGameTests::undoChanged);
        register("conduit_layer_undo_refused", ConduitLayerGameTests::undoRefused);
        register("conduit_layer_place_refused", ConduitLayerGameTests::placeRefused);
        register("conduit_layer_diggable", ConduitLayerGameTests::diggable);
    }

    private ConduitLayerGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> test);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("conduit_layer"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    @SubscribeEvent
    static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        ServerPlayer guarded = protectedPlacer;
        if (guarded != null && event.getEntity() != null && event.getEntity().getUUID().equals(guarded.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void breakBlock(BlockEvent.BreakEvent event) {
        ServerPlayer guarded = protectedPlayer;
        if (guarded != null && event.getPlayer().getUUID().equals(guarded.getUUID())) {
            event.setCanceled(true);
        }
    }

    /**
     * A wall at x = 5 (z 0..3) on a stone floor: straight stops at the wall, shortest goes round it in 13 cells, and
     * between two points three above the floor shortest flies straight (10 cells) while follow-wall drops to the floor
     * and back (14 cells).
     */
    private static void paths(GameTestHelper helper) {
        floor(helper, 0, 0, 20, 8);
        for (int z = 0; z <= 3; z++) {
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(5, y, z), Blocks.STONE);
            }
        }
        ConduitType tube = tube();
        int max = ConduitLayerItem.maxLength();
        LayerSettings settings = LayerSettings.DEFAULT;
        BlockPos from = helper.absolutePos(new BlockPos(1, 1, 2));
        BlockPos to = helper.absolutePos(new BlockPos(9, 1, 2));
        LayerPlan straight = LayerPlanner.lay(helper.getLevel(), from, to,
                settings.withPath(LayerSettings.PathMode.STRAIGHT), tube, max);
        helper.assertValueEqual(straight.problem(), LayerPlan.Problem.BLOCKED, "straight into the wall");
        helper.assertTrue(Objects.equals(straight.at(), helper.absolutePos(new BlockPos(5, 1, 2))), "blocked at");
        LayerPlan around = LayerPlanner.lay(helper.getLevel(), from, to, settings, tube, max);
        helper.assertTrue(around.ok(), "shortest found a way: " + around.problem());
        helper.assertValueEqual(around.cells().size(), 13, "shortest cells");
        helper.assertValueEqual(around.pieces(), 13, "shortest pieces");

        BlockPos high = helper.absolutePos(new BlockPos(1, 2, 6));
        BlockPos highEnd = helper.absolutePos(new BlockPos(10, 2, 6));
        LayerPlan flying = LayerPlanner.lay(helper.getLevel(), high, highEnd, settings, tube, max);
        helper.assertValueEqual(flying.cells().size(), 10, "shortest through the air");
        LayerPlan hugging = LayerPlanner.lay(helper.getLevel(), high, highEnd,
                settings.withPath(LayerSettings.PathMode.FOLLOW_WALL), tube, max);
        helper.assertTrue(hugging.ok(), "follow-wall found a way");
        helper.assertValueEqual(hugging.cells().size(), 12, "follow-wall cells");
        int floorY = helper.absolutePos(new BlockPos(0, 1, 0)).getY();
        int onFloor = 0;
        for (LayerPlan.Cell cell : hugging.cells()) {
            onFloor += cell.pos().getY() == floorY ? 1 : 0;
        }
        helper.assertValueEqual(onFloor, 10, "cells along the floor");
        helper.succeed();
    }

    /**
     * Through the clicks: a use sets the start, a second the end (nothing laid yet), and a third on the end lays. The
     * run (1..6, 1, 10) passes a tube already at x = 3, so it needs 5 pieces; with 4 in the inventory it is refused and
     * nothing changes, with 6 it lays and leaves 1.
     */
    private static void laysAndCounts(GameTestHelper helper) {
        floor(helper, 0, 9, 8, 11);
        Conduits.place(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 10)), tube());
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            player.getInventory().setItem(1, new ItemStack(piece, 4));
            click(helper, player, new BlockPos(1, 0, 10));
            click(helper, player, new BlockPos(6, 0, 10));
            helper.assertTrue(layer.has(ConduitLayerContent.END.get()), "end set");
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 1, 10));
            LayerPlan plan = ConduitLayerItem.plan(helper.getLevel(), layer, helper.absolutePos(new BlockPos(1, 1, 10)),
                    helper.absolutePos(new BlockPos(6, 1, 10)));
            helper.assertValueEqual(plan.cells().size(), 6, "run cells");
            helper.assertValueEqual(plan.pieces(), 5, "pieces, the tube already there not counted");

            click(helper, player, new BlockPos(6, 0, 10));
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 1, 10));
            helper.assertValueEqual(count(player, piece), 4, "nothing taken when short");
            helper.assertTrue(layer.has(ConduitLayerContent.END.get()), "run still pending after a refusal");

            player.getInventory().setItem(2, new ItemStack(piece, 2));
            click(helper, player, new BlockPos(6, 0, 10));
            for (int x = 1; x <= 6; x++) {
                assertTube(helper, new BlockPos(x, 1, 10));
            }
            helper.assertValueEqual(count(player, piece), 1, "pieces left");
            helper.assertTrue(!layer.has(ConduitLayerContent.START.get()), "start dropped after laying");
            LastRun run = Objects.requireNonNull(layer.get(ConduitLayerContent.LAST_RUN.get()), "last run");
            helper.assertValueEqual(run.cells().size(), 5, "last run cells");
        });
        helper.succeed();
    }

    /** A laid run of 4 taken back: the cells are empty again and the 4 pieces are back; a second undo has nothing. */
    private static void undo(GameTestHelper helper) {
        floor(helper, 0, 9, 8, 11);
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            player.getInventory().setItem(1, new ItemStack(piece, 4));
            LayerRuns.Result laid = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(new BlockPos(1, 1, 10)), helper.absolutePos(new BlockPos(4, 1, 10)));
            helper.assertValueEqual(laid.outcome(), LayerRuns.Outcome.DONE, "laid");
            helper.assertValueEqual(count(player, piece), 0, "all pieces used");
            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.outcome(), LayerRuns.Outcome.DONE, "undone");
            helper.assertValueEqual(undone.count(), 4, "cells taken back");
            for (int x = 1; x <= 4; x++) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 10));
            }
            helper.assertValueEqual(count(player, piece), 4, "pieces back");
            helper.assertTrue(!layer.has(ConduitLayerContent.LAST_RUN.get()), "last run cleared");
            helper.assertValueEqual(LayerRuns.undo(player, layer).outcome(), LayerRuns.Outcome.NO_RUN, "second undo");
        });
        helper.succeed();
    }

    /**
     * A line of tubes (1..6, 1, 14) with a branch at x = 3: picking up from x = 1 to x = 6 takes the line's 6 tubes and
     * leaves the branch; ends that are not connected are refused.
     */
    private static void pickUp(GameTestHelper helper) {
        floor(helper, 0, 13, 10, 18);
        for (int x = 1; x <= 6; x++) {
            Conduits.place(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 14)), tube());
        }
        Conduits.place(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 15)), tube());
        Conduits.place(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 16)), tube());
        Conduits.place(helper.getLevel(), helper.absolutePos(new BlockPos(8, 1, 16)), tube());
        withPlayer(helper, (player, layer) -> {
            layer.set(ConduitLayerContent.SETTINGS.get(),
                    LayerSettings.DEFAULT.withAction(LayerSettings.Action.PICK_UP));
            LayerPlan apart = ConduitLayerItem.plan(helper.getLevel(), layer,
                    helper.absolutePos(new BlockPos(3, 1, 16)), helper.absolutePos(new BlockPos(8, 1, 16)));
            helper.assertValueEqual(apart.problem(), LayerPlan.Problem.NOT_CONNECTED, "unconnected ends");
            LayerRuns.Result picked = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(new BlockPos(1, 1, 14)), helper.absolutePos(new BlockPos(6, 1, 14)));
            helper.assertValueEqual(picked.outcome(), LayerRuns.Outcome.DONE, "picked up");
            helper.assertValueEqual(picked.count(), 6, "tubes picked up");
            for (int x = 1; x <= 6; x++) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 14));
            }
            assertTube(helper, new BlockPos(3, 1, 15));
            assertTube(helper, new BlockPos(3, 1, 16));
            helper.assertValueEqual(count(player, tubeItem()), 6, "pieces returned");
        });
        helper.succeed();
    }

    /**
     * Ground of stone up to y = 2, ends on it at y = 3, one block deep: the run goes down at x = 1, along y = 2 and up
     * at x = 6, digging 6 stone, which drop as mined: 6 cobblestone. A player whose break event is cancelled lays only
     * the first free cell and digs nothing. Undo returns the pieces and puts no block back, not even with stone in the
     * inventory.
     */
    private static void deep(GameTestHelper helper) {
        ground(helper, 18, 20, 2);
        BlockPos from = helper.absolutePos(new BlockPos(1, 3, 19));
        BlockPos to = helper.absolutePos(new BlockPos(6, 3, 19));
        LayerSettings deep = LayerSettings.DEFAULT.withRoute(LayerSettings.Route.DEEP)
                .withDepth(LayerSettings.Depth.ONE);
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            layer.set(ConduitLayerContent.SETTINGS.get(), deep);
            player.getInventory().setItem(1, new ItemStack(piece, 8));
            LayerPlan plan = ConduitLayerItem.plan(helper.getLevel(), layer, from, to);
            helper.assertTrue(plan.ok(), "deep plan: " + plan.problem());
            helper.assertValueEqual(plan.cells().size(), 8, "deep cells");
            helper.assertValueEqual(plan.dug(), 6, "dug cells");

            protectedPlayer = player;
            LayerRuns.Result refused;
            try {
                refused = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND, from, to);
            } finally {
                protectedPlayer = null;
            }
            helper.assertValueEqual(refused.outcome(), LayerRuns.Outcome.BLOCKED, "break event refused");
            helper.assertTrue(Objects.equals(refused.at(), helper.absolutePos(new BlockPos(1, 2, 19))), "stopped at");
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(1, 2, 19));
            helper.assertValueEqual(count(player, Items.STONE), 0, "nothing dug");
            helper.assertValueEqual(count(player, piece), 7, "unused pieces returned");
            LayerRuns.undo(player, layer);
            helper.assertValueEqual(count(player, piece), 8, "first piece back");

            LayerRuns.Result laid = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND, from, to);
            helper.assertValueEqual(laid.outcome(), LayerRuns.Outcome.DONE, "deep run laid");
            for (int x = 1; x <= 6; x++) {
                assertTube(helper, new BlockPos(x, 2, 19));
            }
            assertTube(helper, new BlockPos(1, 3, 19));
            assertTube(helper, new BlockPos(6, 3, 19));
            helper.assertValueEqual(count(player, Items.COBBLESTONE), 6, "dug stone drops cobblestone");
            helper.assertValueEqual(count(player, Items.STONE), 0, "no stone dug out whole");
            helper.assertValueEqual(count(player, piece), 0, "pieces used");

            player.getInventory().setItem(2, new ItemStack(Items.STONE, 3));
            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.outcome(), LayerRuns.Outcome.DONE, "deep undo");
            helper.assertValueEqual(undone.count(), 8, "cells taken back");
            for (int x = 1; x <= 6; x++) {
                helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 2, 19));
            }
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 3, 19));
            helper.assertValueEqual(count(player, Items.STONE), 3, "no stone taken to put back");
            helper.assertValueEqual(count(player, Items.COBBLESTONE), 6, "cobblestone kept");
            helper.assertValueEqual(count(player, piece), 8, "pieces back");
        });
        helper.succeed();
    }

    /**
     * Ground of stone up to y = 1, raised to y = 2 at x = 5 and 6: a covered run from above x = 1 to above x = 6 runs
     * in the top stone, climbing inside column 5, and every conduit wears stone as its facade; nothing is dug into the
     * inventory. With the first cell's facade swapped for dirt, undo puts the stone back everywhere else and hands the
     * dirt facade out.
     */
    private static void covered(GameTestHelper helper) {
        ground(helper, 22, 24, 1);
        helper.setBlock(new BlockPos(5, 2, 23), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 2, 23), Blocks.STONE);
        BlockPos from = helper.absolutePos(new BlockPos(1, 2, 23));
        BlockPos to = helper.absolutePos(new BlockPos(6, 3, 23));
        List<BlockPos> run = List.of(new BlockPos(1, 1, 23), new BlockPos(2, 1, 23), new BlockPos(3, 1, 23),
                new BlockPos(4, 1, 23), new BlockPos(5, 1, 23), new BlockPos(5, 2, 23), new BlockPos(6, 2, 23));
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            layer.set(ConduitLayerContent.SETTINGS.get(), LayerSettings.DEFAULT.withRoute(LayerSettings.Route.COVERED)
                    .withPath(LayerSettings.PathMode.STRAIGHT));
            player.getInventory().setItem(1, new ItemStack(piece, 7));
            LayerPlan plan = ConduitLayerItem.plan(helper.getLevel(), layer, from, to);
            helper.assertTrue(plan.ok(), "covered plan: " + plan.problem());
            List<BlockPos> cells = new ArrayList<>();
            List<BlockPos> expected = new ArrayList<>();
            for (LayerPlan.Cell cell : plan.cells()) {
                cells.add(cell.pos());
                helper.assertValueEqual(cell.step(), LayerPlan.Step.COVER, "step at " + cell.pos());
            }
            for (BlockPos pos : run) {
                expected.add(helper.absolutePos(pos));
            }
            helper.assertValueEqual(cells, expected, "covered cells");

            LayerRuns.Result laid = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND, from, to);
            helper.assertValueEqual(laid.outcome(), LayerRuns.Outcome.DONE, "covered run laid");
            for (BlockPos pos : run) {
                ConduitBlockEntity conduit = assertTube(helper, pos);
                helper.assertTrue(Objects.equals(conduit.facade(), Blocks.STONE.defaultBlockState()),
                        "stone facade at " + pos);
            }
            helper.assertValueEqual(count(player, Items.STONE), 0, "covered stone is not handed out");
            helper.assertValueEqual(count(player, piece), 0, "pieces used");

            BlockPos swapped = helper.absolutePos(run.get(0));
            ConduitBlockEntity first = assertTube(helper, run.get(0));
            Facades.remove(helper.getLevel(), swapped, first);
            helper.assertTrue(Facades.set(helper.getLevel(), swapped, first, Blocks.DIRT.defaultBlockState()), "swap");
            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.outcome(), LayerRuns.Outcome.DONE, "covered undo");
            helper.assertValueEqual(undone.count(), 7, "cells taken back");
            helper.assertBlockPresent(Blocks.AIR, run.get(0));
            for (BlockPos pos : run.subList(1, run.size())) {
                helper.assertBlockPresent(Blocks.STONE, pos);
            }
            helper.assertValueEqual(count(player, Facades.stack(Blocks.DIRT.defaultBlockState()).getItem()), 1,
                    "dirt facade handed out");
            helper.assertValueEqual(count(player, piece), 7, "pieces back");
        });
        helper.succeed();
    }

    /** A run of 4 with one tube broken by hand since: undo takes back the other 3 and gives no extra piece. */
    private static void undoChanged(GameTestHelper helper) {
        floor(helper, 0, 9, 8, 11);
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            player.getInventory().setItem(1, new ItemStack(piece, 4));
            ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(new BlockPos(1, 1, 10)), helper.absolutePos(new BlockPos(4, 1, 10)));
            helper.setBlock(new BlockPos(2, 1, 10), Blocks.AIR);
            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.outcome(), LayerRuns.Outcome.DONE, "undone");
            helper.assertValueEqual(undone.count(), 3, "cells taken back");
            helper.assertValueEqual(count(player, piece), 3, "pieces back, none for the broken tube");
        });
        helper.succeed();
    }

    /**
     * An undo the break event refuses changes nothing and keeps the run as the last run; a later undo the event allows
     * takes it all back.
     */
    private static void undoRefused(GameTestHelper helper) {
        floor(helper, 0, 9, 8, 11);
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            player.getInventory().setItem(1, new ItemStack(piece, 4));
            ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                    helper.absolutePos(new BlockPos(1, 1, 10)), helper.absolutePos(new BlockPos(4, 1, 10)));
            protectedPlayer = player;
            LayerRuns.Result refused;
            try {
                refused = LayerRuns.undo(player, layer);
            } finally {
                protectedPlayer = null;
            }
            helper.assertValueEqual(refused.outcome(), LayerRuns.Outcome.BLOCKED, "refused undo");
            helper.assertValueEqual(refused.count(), 0, "cells taken back when refused");
            assertTube(helper, new BlockPos(1, 1, 10));
            LastRun kept = Objects.requireNonNull(layer.get(ConduitLayerContent.LAST_RUN.get()), "last run kept");
            helper.assertValueEqual(kept.cells().size(), 4, "cells kept for a retry");
            LayerRuns.Result undone = LayerRuns.undo(player, layer);
            helper.assertValueEqual(undone.count(), 4, "retried undo");
            helper.assertValueEqual(count(player, piece), 4, "pieces back");
            helper.assertTrue(!layer.has(ConduitLayerContent.LAST_RUN.get()), "last run cleared");
        });
        helper.succeed();
    }

    /**
     * A covered run whose first placement the place event cancels stops there: the stone taken out for it is back,
     * every piece returns and nothing is dug out or kept as the last run.
     */
    private static void placeRefused(GameTestHelper helper) {
        ground(helper, 22, 24, 1);
        withPlayer(helper, (player, layer) -> {
            Item piece = tubeItem();
            layer.set(ConduitLayerContent.SETTINGS.get(), LayerSettings.DEFAULT.withRoute(LayerSettings.Route.COVERED)
                    .withPath(LayerSettings.PathMode.STRAIGHT));
            player.getInventory().setItem(1, new ItemStack(piece, 4));
            protectedPlacer = player;
            LayerRuns.Result refused;
            try {
                refused = ConduitLayerItem.confirm(player, layer, InteractionHand.MAIN_HAND,
                        helper.absolutePos(new BlockPos(1, 2, 23)), helper.absolutePos(new BlockPos(4, 2, 23)));
            } finally {
                protectedPlacer = null;
            }
            helper.assertValueEqual(refused.outcome(), LayerRuns.Outcome.BLOCKED, "place event refused");
            helper.assertValueEqual(refused.count(), 0, "cells laid");
            for (int x = 1; x <= 4; x++) {
                helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, 1, 23));
            }
            helper.assertValueEqual(count(player, piece), 4, "pieces returned");
            helper.assertValueEqual(count(player, Items.STONE) + count(player, Items.COBBLESTONE), 0, "nothing dug");
            helper.assertTrue(!layer.has(ConduitLayerContent.LAST_RUN.get()), "no last run");
        });
        helper.succeed();
    }

    /**
     * Stone and a retracted piston may be dug; bedrock, a chest, water and every part of a block of several (door, tall
     * plant, bed, extended piston and its head) may not.
     */
    private static void diggable(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(20, 1, 20));
        helper.assertTrue(LayerPlanner.diggable(helper.getLevel(), pos, Blocks.STONE.defaultBlockState()), "stone");
        helper.assertTrue(LayerPlanner.diggable(helper.getLevel(), pos, Blocks.PISTON.defaultBlockState()),
                "retracted piston");
        List<BlockState> refused = List.of(Blocks.BEDROCK.defaultBlockState(), Blocks.CHEST.defaultBlockState(),
                Blocks.WATER.defaultBlockState(), Blocks.OAK_DOOR.defaultBlockState(),
                Blocks.SUNFLOWER.defaultBlockState(), Blocks.RED_BED.defaultBlockState(),
                Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.EXTENDED, true),
                Blocks.PISTON_HEAD.defaultBlockState());
        for (BlockState state : refused) {
            helper.assertFalse(LayerPlanner.diggable(helper.getLevel(), pos, state), "diggable: " + state);
        }
        helper.succeed();
    }

    /** A player at the structure's corner, far above the runs, holding a layer that lays the glass tube. */
    private static void withPlayer(GameTestHelper helper, BiConsumer<ServerPlayer, ItemStack> body) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try {
            player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(0, 3, 0))).add(0, 20, 0));
            ItemStack layer = new ItemStack(ConduitLayerContent.CONDUIT_LAYER.get());
            ConduitLayerItem.pick(layer, tube(), null);
            player.getInventory().setItem(0, layer);
            player.getInventory().selected = 0;
            body.accept(player, player.getInventory().getItem(0));
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** A use of the held layer on the top face of {@code pos}. */
    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos absolute = helper.absolutePos(pos);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(absolute).add(0, 0.5, 0), Direction.UP, absolute,
                false);
        ItemStack layer = player.getMainHandItem();
        layer.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    /** Stone at y = 0 over x {@code fromX..toX}, z {@code fromZ..toZ}. */
    private static void floor(GameTestHelper helper, int fromX, int fromZ, int toX, int toZ) {
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    /** Stone from y = 0 to {@code top} over x 0..10 and z {@code fromZ..toZ}. */
    private static void ground(GameTestHelper helper, int fromZ, int toZ, int top) {
        for (int x = 0; x <= 10; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                for (int y = 0; y <= top; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
    }

    private static ConduitType tube() {
        return ConduitApiGameTests.GLASS_TUBE.type().get();
    }

    private static Item tubeItem() {
        return ConduitApiGameTests.GLASS_TUBE.item().get();
    }

    private static ConduitBlockEntity assertTube(GameTestHelper helper, BlockPos pos) {
        ConduitBlockEntity conduit = GameTestHelpers.getBlockEntity(helper, pos, ConduitBlockEntity.class);
        if (!conduit.type().equals(tube())) {
            throw new GameTestAssertException("not a glass tube at " + pos);
        }
        return conduit;
    }

    private static int count(ServerPlayer player, Item item) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            count += stack.is(item) ? stack.getCount() : 0;
        }
        return count;
    }
}
