package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.Research;
import dev.silencebound.maxtech.storage.research.ResearchTeam;
import dev.silencebound.maxtech.storage.tool.wand.WandActions;
import dev.silencebound.maxtech.storage.tool.wand.WandContent;
import dev.silencebound.maxtech.storage.tool.wand.WandMode;
import dev.silencebound.maxtech.storage.tool.wand.WandShapes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jspecify.annotations.Nullable;

/**
 * The network builder's wand: each shape places exactly its size from the network, extend adds one layer to the clicked
 * surface, a short stock places only what the network has, replace puts the removed blocks into the network and leaves
 * unbreakable blocks and blocks with a block entity alone, undo returns placed blocks and restores replaced ones, and
 * an undo after the network's stock changed creates nothing. Two uses on blocks set the corners and build. The network:
 * a controller with a wireless mount, a cable and a test drive; the player has the Wireless research and stands at the
 * controller.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BuildersWandGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);
    /** Where the wand builds, away from the network and the player. */
    private static final BlockPos FROM = new BlockPos(12, 1, 10);
    /** A player whose oak plank placements the test's place event cancels. */
    private static @Nullable ServerPlayer refusedPlanks;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        for (WandMode mode : WandMode.values()) {
            if (mode.twoCorners() && mode != WandMode.REPLACE) {
                register("wand_shape_" + mode.getSerializedName(), helper -> shape(helper, mode));
            }
        }
        register("wand_extend_layer", BuildersWandGameTests::extend);
        register("wand_short_stock", BuildersWandGameTests::shortStock);
        register("wand_too_large", BuildersWandGameTests::tooLarge);
        register("wand_replace_returns_removed", BuildersWandGameTests::replace);
        register("wand_undo_returns_placed", BuildersWandGameTests::undo);
        register("wand_undo_after_stock_changed", BuildersWandGameTests::undoAfterStockChanged);
        register("wand_creative_replace_undo", BuildersWandGameTests::creativeReplaceUndo);
        register("wand_replace_not_allowed", BuildersWandGameTests::replaceNotAllowed);
        register("wand_use_two_corners", BuildersWandGameTests::useTwoCorners);
        register("wand_replace_placement_refused", BuildersWandGameTests::replacePlacementRefused);
    }

    private BuildersWandGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("builders_wand"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_42x4x27"), 200);
        }
    }

    @SubscribeEvent
    static void place(BlockEvent.EntityPlaceEvent event) {
        ServerPlayer refused = refusedPlanks;
        if (refused != null && event.getEntity() != null && event.getEntity().getUUID().equals(refused.getUUID())
                && event.getPlacedBlock().is(Blocks.OAK_PLANKS)) {
            event.setCanceled(true);
        }
    }

    /** Each two-corner shape between FROM and FROM + (3, 2, 2) places exactly its size, taken from the network. */
    private static void shape(GameTestHelper helper, WandMode mode) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 200);
            BlockPos a = helper.absolutePos(FROM);
            BlockPos b = helper.absolutePos(FROM.offset(3, 2, 2));
            WandActions.Result result = WandActions.build(player, wand(helper, Blocks.STONE), mode, a, b, Direction.UP);
            long size = WandShapes.size(mode, a, b);
            helper.assertValueEqual(result.outcome(), WandActions.Outcome.DONE, "outcome");
            helper.assertValueEqual((long) result.done(), size, "placed");
            helper.assertValueEqual((long) count(helper, Blocks.STONE), size, "stone in the world");
            helper.assertValueEqual(stored(network, Items.STONE), 200 - size, "taken from the network");
        });
    }

    /**
     * A 3 x 3 stone floor with a glass block on top of one corner: extend on the top face adds stone on the 8 free
     * cells above it, glass and the rest of the world untouched.
     */
    private static void extend(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 50);
            for (int x = 0; x < 3; x++) {
                for (int z = 0; z < 3; z++) {
                    helper.setBlock(FROM.offset(x, 0, z), Blocks.STONE);
                }
            }
            helper.setBlock(FROM.offset(2, 1, 2), Blocks.GLASS);
            WandActions.Result result = WandActions.extend(player, wand(helper, Blocks.DIRT), helper.absolutePos(FROM),
                    Direction.UP);
            helper.assertValueEqual(result.done(), 8, "placed");
            helper.assertValueEqual(count(helper, Blocks.STONE), 17, "stone in the world");
            helper.assertBlockPresent(Blocks.GLASS, FROM.offset(2, 1, 2));
            helper.assertValueEqual(stored(network, Items.STONE), 42L, "taken from the network");
        });
    }

    /** A box of 8 from a network with 5 stone places 5 and says the stock ran out; the network is empty after. */
    private static void shortStock(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 5);
            WandActions.Result result = WandActions.build(player, wand(helper, Blocks.STONE), WandMode.BOX,
                    helper.absolutePos(FROM), helper.absolutePos(FROM.offset(1, 1, 1)), Direction.UP);
            helper.assertValueEqual(result.outcome(), WandActions.Outcome.SHORT, "outcome");
            helper.assertValueEqual(result.done(), 5, "placed");
            helper.assertValueEqual(count(helper, Blocks.STONE), 5, "stone in the world");
            helper.assertValueEqual(stored(network, Items.STONE), 0L, "network emptied");
        });
    }

    /** A shape over {@code tools.wand.maxBlocks} is refused whole: nothing placed, nothing taken. */
    private static void tooLarge(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 64);
            BlockPos a = helper.absolutePos(FROM);
            BlockPos b = a.offset(WandActions.maxBlocks(), 0, 0);
            WandActions.Result result = WandActions.build(player, wand(helper, Blocks.STONE), WandMode.LINE, a, b,
                    Direction.UP);
            helper.assertValueEqual(result.outcome(), WandActions.Outcome.TOO_LARGE, "outcome");
            helper.assertValueEqual(stored(network, Items.STONE), 64L, "nothing taken");
            helper.assertValueEqual(count(helper, Blocks.STONE), 0, "nothing placed");
        });
    }

    /**
     * A row of three stone, a bedrock and a chest replaced with oak planks: the stone goes into the network and planks
     * stand in its place; bedrock and the chest stay and are counted as skipped.
     */
    private static void replace(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.OAK_PLANKS, 10);
            replaceRow(helper);
            WandActions.Result result = WandActions.replace(player, wand(helper, Blocks.OAK_PLANKS),
                    helper.absolutePos(FROM), helper.absolutePos(FROM.east(4)), Direction.UP);
            helper.assertValueEqual(result.done(), 3, "replaced");
            helper.assertValueEqual(result.skipped(), 2, "skipped");
            helper.assertValueEqual(stored(network, Items.STONE), 3L, "removed stone in the network");
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 7L, "planks taken");
            helper.assertValueEqual(count(helper, Blocks.OAK_PLANKS), 3, "planks in the world");
            helper.assertBlockPresent(Blocks.BEDROCK, FROM.east(3));
            helper.assertBlockPresent(Blocks.CHEST, FROM.east(4));
        });
    }

    /**
     * Undo of a line of 4 takes the blocks out of the world and returns all 4 to the network; a second undo has none.
     */
    private static void undo(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 10);
            ItemStack wand = wand(helper, Blocks.STONE);
            WandActions.build(player, wand, WandMode.LINE, helper.absolutePos(FROM), helper.absolutePos(FROM.east(3)),
                    Direction.UP);
            helper.assertValueEqual(stored(network, Items.STONE), 6L, "taken");
            WandActions.Result result = WandActions.undo(player, wand);
            helper.assertValueEqual(result.done(), 4, "taken back");
            helper.assertValueEqual(count(helper, Blocks.STONE), 0, "stone in the world");
            helper.assertValueEqual(stored(network, Items.STONE), 10L, "returned");
            helper.assertValueEqual(WandActions.undo(player, wand).outcome(), WandActions.Outcome.NOTHING,
                    "second undo");
        });
    }

    /**
     * Replace three stone with planks, take two of the stored stone out of the network and break one placed plank by
     * hand: undo returns the two planks that still stand, puts back the one stone the network still has, and creates no
     * stone or planks.
     */
    private static void undoAfterStockChanged(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.OAK_PLANKS, 3);
            for (int x = 0; x < 3; x++) {
                helper.setBlock(FROM.east(x), Blocks.STONE);
            }
            ItemStack wand = wand(helper, Blocks.OAK_PLANKS);
            WandActions.replace(player, wand, helper.absolutePos(FROM), helper.absolutePos(FROM.east(2)), Direction.UP);
            helper.assertValueEqual(stored(network, Items.STONE), 3L, "stone stored");
            try (Transaction transaction = Transaction.openRoot()) {
                helper.assertValueEqual(network.extract(StorageKeys.of(ItemKey.of(Items.STONE)), 2, transaction), 2L,
                        "stone taken out");
                transaction.commit();
            }
            helper.setBlock(FROM, Blocks.AIR);
            WandActions.Result result = WandActions.undo(player, wand);
            helper.assertValueEqual(result.done(), 2, "planks taken back");
            helper.assertValueEqual(result.restored(), 1, "stone restored");
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 2L, "planks returned");
            helper.assertValueEqual(stored(network, Items.STONE), 0L, "stone left in the network");
            helper.assertValueEqual(count(helper, Blocks.STONE), 1, "stone in the world");
            helper.assertValueEqual(count(helper, Blocks.OAK_PLANKS), 0, "planks in the world");
        });
    }

    /**
     * A creative player replaces three stone with planks and undoes it: the placement takes no planks and the undo puts
     * the stone back from the network, so the network ends with no stone and the planks it started with.
     */
    private static void creativeReplaceUndo(GameTestHelper helper) {
        run(helper, (player, network) -> {
            player.getAbilities().instabuild = true;
            seed(network, Items.OAK_PLANKS, 10);
            for (int x = 0; x < 3; x++) {
                helper.setBlock(FROM.east(x), Blocks.STONE);
            }
            ItemStack wand = wand(helper, Blocks.OAK_PLANKS);
            WandActions.replace(player, wand, helper.absolutePos(FROM), helper.absolutePos(FROM.east(2)), Direction.UP);
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 10L, "creative placement took no planks");
            helper.assertValueEqual(stored(network, Items.STONE), 3L, "removed stone stored");
            WandActions.Result result = WandActions.undo(player, wand);
            helper.assertValueEqual(result.restored(), 3, "stone restored");
            helper.assertValueEqual(stored(network, Items.STONE), 0L, "stone not duplicated");
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 10L, "planks unchanged");
            helper.assertValueEqual(count(helper, Blocks.STONE), 3, "stone in the world");
        });
    }

    /**
     * A player who may not build leaves the stone where it is and the network untouched (a cancelled break event is not
     * tested: the mock player has no connection for NeoForge's break-event rollback packets).
     */
    private static void replaceNotAllowed(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.OAK_PLANKS, 10);
            for (int x = 0; x < 3; x++) {
                helper.setBlock(FROM.east(x), Blocks.STONE);
            }
            ItemStack wand = wand(helper, Blocks.OAK_PLANKS);
            BlockPos a = helper.absolutePos(FROM);
            BlockPos b = helper.absolutePos(FROM.east(2));
            player.getAbilities().mayBuild = false;
            WandActions.Result noBuild = WandActions.replace(player, wand, a, b, Direction.UP);
            player.getAbilities().mayBuild = true;
            helper.assertValueEqual(noBuild.done(), 0, "replaced without mayBuild");
            helper.assertValueEqual(count(helper, Blocks.STONE), 3, "stone in the world");
            helper.assertValueEqual(stored(network, Items.STONE), 0L, "nothing stored");
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 10L, "planks untouched");
        });
    }

    /** Through the item: the first use sets the corner in front of the clicked face, the second builds the line. */
    private static void useTwoCorners(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.STONE, 10);
            helper.setBlock(FROM, Blocks.GLASS);
            helper.setBlock(FROM.east(3), Blocks.GLASS);
            ItemStack wand = wand(helper, Blocks.STONE);
            player.setItemInHand(InteractionHand.MAIN_HAND, wand);
            click(helper, player, FROM);
            helper.assertTrue(wand.has(WandContent.CORNER.get()), "first corner set");
            helper.assertValueEqual(count(helper, Blocks.STONE), 0, "nothing built yet");
            click(helper, player, FROM.east(3));
            helper.assertFalse(wand.has(WandContent.CORNER.get()), "corner used");
            helper.assertValueEqual(count(helper, Blocks.STONE), 4, "line on top of the glass");
            helper.assertBlockPresent(Blocks.STONE, FROM.above());
            helper.assertValueEqual(stored(network, Items.STONE), 6L, "taken");
        });
    }

    /**
     * Replacing three stone with planks the place event refuses after each stone came out: every stone is put back from
     * the network, so the world, the stone and the planks in the network end as they began.
     */
    private static void replacePlacementRefused(GameTestHelper helper) {
        run(helper, (player, network) -> {
            seed(network, Items.OAK_PLANKS, 10);
            for (int x = 0; x < 3; x++) {
                helper.setBlock(FROM.east(x), Blocks.STONE);
            }
            refusedPlanks = player;
            WandActions.Result result;
            try {
                result = WandActions.replace(player, wand(helper, Blocks.OAK_PLANKS), helper.absolutePos(FROM),
                        helper.absolutePos(FROM.east(2)), Direction.UP);
            } finally {
                refusedPlanks = null;
            }
            helper.assertValueEqual(result.done(), 0, "replaced");
            helper.assertValueEqual(result.skipped(), 3, "skipped");
            helper.assertValueEqual(count(helper, Blocks.STONE), 3, "stone put back");
            helper.assertValueEqual(stored(network, Items.STONE), 0L, "stone left in the network");
            helper.assertValueEqual(stored(network, Items.OAK_PLANKS), 10L, "planks back in the network");
        });
    }

    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos absolute = helper.absolutePos(pos);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute).add(0, 0.5, 0), Direction.UP, absolute, false)));
    }

    /** Three stone, a bedrock and a chest along X from FROM. */
    private static void replaceRow(GameTestHelper helper) {
        for (int x = 0; x < 3; x++) {
            helper.setBlock(FROM.east(x), Blocks.STONE);
        }
        helper.setBlock(FROM.east(3), Blocks.BEDROCK);
        helper.setBlock(FROM.east(4), Blocks.CHEST);
    }

    /** Builds the network, waits for it, then runs {@code test} with a researched player and the network. */
    private static void run(GameTestHelper helper, Test test) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "wand_builder"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive))
                .thenExecute(() -> test.run(player, NetworkGameTests.state(helper, CORE))).thenSucceed();
    }

    private interface Test {
        void run(ServerPlayer player, NetworkState network);
    }

    /** How many blocks of {@code block} stand in the build area (12..19, 1..3, 10..14). */
    private static int count(GameTestHelper helper, Block block) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(FROM, FROM.offset(7, 2, 4))) {
            if (helper.getBlockState(pos).is(block)) {
                count++;
            }
        }
        return count;
    }

    private static ItemStack wand(GameTestHelper helper, Block block) {
        ItemStack wand = new ItemStack(WandContent.BUILDERS_WAND.get());
        wand.set(ModDataComponents.WIRELESS_LINK.get(),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE)));
        wand.set(WandContent.BLOCK.get(), block);
        return wand;
    }

    private static void seed(NetworkState network, Item item, long count) {
        NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(item)), count);
    }

    private static long stored(NetworkState network, Item item) {
        return network.contents().amount(StorageKeys.of(ItemKey.of(item)));
    }

    private static TestStorage.TestDevice network(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(CORE.south()),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return NetworkGameTests.device(helper, CORE.south(2));
    }

    private static void ready(GameTestHelper helper, TestStorage.TestDevice drive) {
        ControllerBlockEntity core = NetworkGameTests.controllerEntity(helper, CORE);
        helper.assertValueEqual(core.services(NetworkService.WIRELESS_ACCESS), 1, "mount active");
        helper.assertTrue(drive.network() != null, "drive joined");
        NetworkGameTests.power(helper, CORE, 100_000);
    }

    /** Gives {@code player}'s team the Wireless research, makes it a survival builder and puts it at the core. */
    private static ServerPlayer researched(GameTestHelper helper, ServerPlayer player) {
        ServerLevel level = helper.getLevel();
        ResearchTeam team = Research.team(player, true);
        Research.addPoints(level.getServer(), team, 2000);
        for (String node : List.of("port_tier_2", "antennas", "wireless")) {
            helper.assertValueEqual(Research.spendPoints(level.getServer(), team, MaxtechStorage.id(node)),
                    Research.Result.DONE, node);
        }
        player.getAbilities().instabuild = false;
        player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
        return player;
    }
}
