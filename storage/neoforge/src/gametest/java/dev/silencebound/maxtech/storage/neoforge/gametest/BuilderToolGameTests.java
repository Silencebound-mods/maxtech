package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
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
import dev.silencebound.maxtech.storage.neoforge.compat.buildinggadgets.BuildingGadgetsCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.constructionwand.ConstructionWandCompat;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.Research;
import dev.silencebound.maxtech.storage.research.ResearchTeam;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import nadiendev.constructionwand.ConstructionWand;
import nadiendev.constructionwand.containers.ContainerTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Builder and tool compat: a carried pocket uplink gives Building Gadgets 2 and Construction Wands its network's block
 * items. The gadget's side runs in CI through the uplink's item handler, read the way the gadget reads it (look for a
 * slot with enough, simulate, place, take); the wand's side only with {@code -PwithConstructionWand=true}, through the
 * wand's own container dispatch.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BuilderToolGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("builder_uplink_takes_placed_count", BuilderToolGameTests::takesPlacedCount);
        register("builder_uplink_out_of_reach", BuilderToolGameTests::outOfReach);
        register("builder_uplink_failed_placement", BuilderToolGameTests::failedPlacement);
        register("builder_uplink_finds_holder", BuilderToolGameTests::findsHolder);
        if (!ModList.get().isLoaded(BuildingGadgetsCompat.MOD_ID)) {
            register("builder_uplink_no_handler_without_gadgets", BuilderToolGameTests::noHandlerWithoutGadgets);
        }
        if (ModList.get().isLoaded(ConstructionWandCompat.MOD_ID)) {
            register("constructionwand_uplink_takes", helper -> WithWand.takes(helper));
        }
    }

    private BuilderToolGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("builder_tools"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    /**
     * Three gadget placements from a network of 10 stone take exactly 3; the handler lists only block items without an
     * item handler of their own (no diamond, no shulker box) and refuses inserts.
     */
    private static void takesPlacedCount(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_owner"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            store(network, Items.DIAMOND, 5);
            store(network, Items.SHULKER_BOX, 2);
            ItemStack uplink = uplink(helper);
            for (int i = 0; i < 3; i++) {
                IItemHandler check = BuildingGadgetsCompat.handler(uplink, stack -> player);
                helper.assertTrue(gadgetTake(check, Items.STONE, true), "simulated take " + i);
                IItemHandler take = BuildingGadgetsCompat.handler(uplink, stack -> player);
                helper.assertTrue(gadgetTake(take, Items.STONE, false), "take " + i);
            }
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 7L, "stone left");
            IItemHandler handler = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertValueEqual(handler.getSlots(), 1, "only stone listed");
            helper.assertValueEqual(handler.getStackInSlot(0).getCount(), 7, "stone shown");
            helper.assertValueEqual(handler.getSlotLimit(0), 7, "limit is the count");
            ItemStack back = new ItemStack(Items.STONE, 4);
            helper.assertValueEqual(handler.insertItem(0, back, false).getCount(), 4, "insert refused");
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 7L, "nothing inserted");
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.DIAMOND)), 5L, "diamonds kept");
        }).thenSucceed();
    }

    /** Out of wireless range, unbound, or on a network without energy, the handler lists nothing and takes nothing. */
    private static void outOfReach(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_far"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            IItemHandler unbound = BuildingGadgetsCompat.handler(new ItemStack(UplinkContent.POCKET_UPLINK.get()),
                    stack -> player);
            helper.assertValueEqual(unbound.getSlots(), 0, "unbound slots");

            player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
            IItemHandler far = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertValueEqual(far.getSlots(), 0, "out of range slots");
            helper.assertTrue(far.extractItem(0, 1, false).isEmpty(), "out of range take");

            player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
            NetworkGameTests.controllerEntity(helper, CORE).buffer().load(0);
            IItemHandler unpowered = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertValueEqual(unpowered.getSlots(), 0, "unpowered slots");
            helper.assertFalse(gadgetTake(unpowered, Items.STONE, false), "unpowered take");
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 10L, "nothing taken");
        }).thenSucceed();
    }

    /** A placement the world refuses after the gadget's simulated take leaves the network as it was. */
    private static void failedPlacement(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_refused"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            long energy = network.storedEnergy();
            IItemHandler check = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertTrue(gadgetTake(check, Items.STONE, true), "simulated take");
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 10L, "stone kept");
            helper.assertValueEqual(network.storedEnergy(), energy, "energy kept");
        }).thenSucceed();
    }

    /** The real holder lookup finds the online player carrying the very uplink, not one carrying an equal copy. */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel is the way to put a player on the player list
    private static void findsHolder(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, GameTestHelpers.makeMockServerPlayerInLevel(helper));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            player.getInventory().setItem(9, uplink);
            helper.assertTrue(gadgetTake(BuildingGadgetsCompat.handler(uplink), Items.STONE, false), "carried take");
            helper.assertValueEqual(BuildingGadgetsCompat.handler(uplink.copy()).getSlots(), 0, "copy finds nobody");
            helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 9L, "stone left");
        }).thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player)).thenSucceed();
    }

    /** Without Building Gadgets the uplink has no item handler, so no mod reads the network through it. */
    private static void noHandlerWithoutGadgets(GameTestHelper helper) {
        ItemStack uplink = uplink(helper);
        helper.assertTrue(uplink.getCapability(Capabilities.ItemHandler.ITEM) == null, "no item handler");
        helper.succeed();
    }

    /**
     * One block's take the way Building Gadgets 2 does it ({@code BuildingUtils.checkHandlerForItems}): the first slot
     * of the same item showing at least one, then {@code extractItem} on it; true when the gadget would count it found.
     * With {@code simulate} it is the check before placing, without it the take after.
     */
    private static boolean gadgetTake(IItemHandler handler, Item item, boolean simulate) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.is(item) && stack.getCount() >= 1) {
                ItemStack taken = handler.extractItem(slot, 1, simulate);
                return taken.is(item) && taken.getCount() == 1;
            }
        }
        return false;
    }

    private static void store(NetworkState network, Item item, int count) {
        try (Transaction transaction = Transaction.openRoot()) {
            network.insert(ItemKey.of(item), count, transaction);
            transaction.commit();
        }
    }

    private static ItemStack uplink(GameTestHelper helper) {
        ItemStack uplink = new ItemStack(UplinkContent.POCKET_UPLINK.get());
        uplink.set(ModDataComponents.WIRELESS_LINK.get(),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE)));
        return uplink;
    }

    /** A core with a wireless access mount and a cabled test drive; returns the drive. */
    private static TestStorage.TestDevice network(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(CORE.south()),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return NetworkGameTests.device(helper, CORE.south(2));
    }

    // Networks are compared by identity.
    @SuppressWarnings("ReferenceEquality")
    private static void ready(GameTestHelper helper, TestStorage.TestDevice drive) {
        ControllerBlockEntity core = NetworkGameTests.controllerEntity(helper, CORE);
        helper.assertValueEqual(core.services(NetworkService.WIRELESS_ACCESS), 1, "mount active");
        helper.assertTrue(drive.network() == NetworkGameTests.state(helper, CORE), "drive joined");
        NetworkGameTests.power(helper, CORE, 100_000);
    }

    /** Gives {@code player}'s team the Wireless research and puts the player at the core. */
    private static <P extends ServerPlayer> P researched(GameTestHelper helper, P player) {
        ServerLevel level = helper.getLevel();
        ResearchTeam team = Research.team(player, true);
        Research.addPoints(level.getServer(), team, 2000);
        for (String node : List.of("port_tier_2", "antennas", "wireless")) {
            helper.assertValueEqual(Research.spendPoints(level.getServer(), team, MaxtechStorage.id(node)),
                    Research.Result.DONE, node);
        }
        player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
        return player;
    }

    /** The wand's calls, in a class of their own so nothing loads the wand's classes without it. */
    private static final class WithWand {
        private WithWand() {
        }

        /**
         * Through the wand's own dispatch: the uplink counts the network's stone, a take of 3 takes exactly 3, a take
         * of more than there is takes what there is, and out of range it takes nothing.
         */
        static void takes(GameTestHelper helper) {
            TestStorage.TestDevice drive = network(helper);
            ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "wand_owner"));
            helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
                NetworkState network = NetworkGameTests.state(helper, CORE);
                store(network, Items.STONE, 10);
                ItemStack uplink = uplink(helper);
                ItemStack stone = new ItemStack(Items.STONE);
                var wand = ConstructionWand.instance.containerManager;
                helper.assertTrue(wand.hasHandler(player, stone, uplink), "uplink is a container");
                helper.assertValueEqual(wand.countItems(player, new ContainerTrace(player), stone, uplink), 10,
                        "count");
                helper.assertValueEqual(wand.useItems(player, new ContainerTrace(player), stone, uplink, 3), 0,
                        "3 taken");
                helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 7L, "stone after 3");
                helper.assertValueEqual(wand.useItems(player, new ContainerTrace(player), stone, uplink, 9), 2,
                        "short take");
                helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 0L, "stone after all");
                store(network, Items.STONE, 5);
                player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
                helper.assertValueEqual(wand.useItems(player, new ContainerTrace(player), stone, uplink, 1), 1,
                        "out of range");
                helper.assertValueEqual(network.contents().amount(ItemKey.of(Items.STONE)), 5L, "nothing taken");
            }).thenSucceed();
        }
    }
}
