package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.direwolf20.buildinggadgets2.setup.Registration;
import com.direwolf20.buildinggadgets2.util.BuildingUtils;
import com.direwolf20.buildinggadgets2.util.datatypes.StatePos;
import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.energy.FeBuffer;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.DimensionBridge;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.neoforge.compat.buildinggadgets.BuildingGadgetsCompat;
import dev.silencebound.maxtech.storage.neoforge.compat.constructionwand.ConstructionWandCompat;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.Research;
import dev.silencebound.maxtech.storage.research.ResearchTeam;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import nadiendev.constructionwand.ConstructionWand;
import nadiendev.constructionwand.containers.ContainerTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Builder and tool compat: a carried pocket uplink gives Building Gadgets 2 and Construction Wands its network's block
 * items. In CI the gadget's side runs through the uplink's item handler, read the way the gadget reads it (look for a
 * slot with enough, simulate, place, take); with {@code -PwithBuildingGadgets=true} the real gadget builds from it, and
 * with {@code -PwithConstructionWand=true} the wand's own container dispatch takes from it (both nightly only).
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BuilderToolGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final List<String> PER_UNIT_NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);
    /** MU per item in the partial energy test, so the buffer can pay for some items of a take and not all. */
    private static final long PER_UNIT = 2;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("builder_uplink_takes_placed_count", BuilderToolGameTests::takesPlacedCount);
        register("builder_uplink_out_of_reach", BuilderToolGameTests::outOfReach);
        register("builder_uplink_simulated_take_changes_nothing", BuilderToolGameTests::simulatedTake);
        register("builder_uplink_bridge_surcharge", BuilderToolGameTests::bridgeSurcharge);
        register("builder_uplink_finds_holder", BuilderToolGameTests::findsHolder);
        register("builder_uplink_caller_check", BuilderToolGameTests::callerCheck);
        PER_UNIT_NAMES.add("builder_uplink_partial_energy");
        StorageTests.function("builder_uplink_partial_energy",
                StorageTestEnvironment.clearing(BuilderToolGameTests::partialEnergy));
        if (ModList.get().isLoaded(BuildingGadgetsCompat.MOD_ID)) {
            register("builder_gadget_builds_from_uplink", helper -> WithGadgets.builds(helper));
            register("builder_gadget_out_of_reach", helper -> WithGadgets.outOfReach(helper));
        } else {
            register("builder_uplink_no_handler_without_gadgets", BuilderToolGameTests::noHandlerWithoutGadgets);
        }
        if (ModList.get().isLoaded(ConstructionWandCompat.MOD_ID)) {
            register("builder_wand_uplink_takes", helper -> WithWand.takes(helper));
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
        Holder<TestEnvironmentDefinition<?>> perUnit = event.registerEnvironment(
                MaxtechStorage.id("builder_tools_per_unit"),
                new StorageTestEnvironment("network.energy.perUnit", Long.toString(PER_UNIT), false));
        for (String name : PER_UNIT_NAMES) {
            StorageTests.test(event, perUnit, name, STRUCTURE, 200);
        }
    }

    /**
     * Three gadget placements from a network of 10 stone take exactly 3; the handler lists only block items without an
     * item handler of their own (no diamond, no shulker box), refuses inserts, and hands out copies.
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
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 7L,
                    "stone left");
            IItemHandler handler = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertValueEqual(handler.getSlots(), 1, "only stone listed");
            handler.getStackInSlot(0).shrink(5);
            helper.assertValueEqual(handler.getStackInSlot(0).getCount(), 7, "stone shown, a copy each time");
            helper.assertValueEqual(BuildingGadgetsCompat.handler(uplink, stack -> player).getStackInSlot(0).getCount(),
                    7, "stone shown to the next handler");
            helper.assertValueEqual(handler.getSlotLimit(0), 7, "limit is the count");
            ItemStack back = new ItemStack(Items.STONE, 4);
            helper.assertValueEqual(handler.insertItem(0, back, false).getCount(), 4, "insert refused");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 7L,
                    "nothing inserted");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.DIAMOND))), 5L,
                    "diamonds kept");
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
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 10L,
                    "nothing taken");
        }).thenSucceed();
    }

    /** The gadget's check before a placement, a simulated take, moves no item and spends no energy. */
    private static void simulatedTake(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_refused"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            long energy = network.storedEnergy();
            IItemHandler check = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertTrue(gadgetTake(check, Items.STONE, true), "simulated take");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 10L,
                    "stone kept");
            helper.assertValueEqual(network.storedEnergy(), energy, "energy kept");
        }).thenSucceed();
    }

    /**
     * With energy for 3 items at {@link #PER_UNIT} MU each, the handler shows 3 of the 10 stone, and a take of 5 takes
     * exactly those 3: what it shows is what a take delivers. Then it shows nothing.
     */
    private static void partialEnergy(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        ServerPlayer player = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_low"));
        helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
            helper.assertValueEqual(StorageServerConfig.ENERGY_PER_UNIT.getAsLong(), PER_UNIT, "MU per item");
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            FeBuffer buffer = NetworkGameTests.controllerEntity(helper, CORE).buffer();
            buffer.load(StorageServerConfig.ENERGY_PER_OPERATION.getAsLong() + 3 * PER_UNIT);
            IItemHandler handler = BuildingGadgetsCompat.handler(uplink, stack -> player);
            helper.assertValueEqual(handler.getStackInSlot(0).getCount(), 3, "shown as far as the energy pays");
            ItemStack taken = handler.extractItem(0, 5, false);
            helper.assertValueEqual(taken.getCount(), 3, "taken");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 7L,
                    "stone left");
            helper.assertValueEqual(buffer.stored(), 0L, "energy spent");
            helper.assertValueEqual(BuildingGadgetsCompat.handler(uplink, stack -> player).getSlots(), 0,
                    "nothing shown without energy");
        }).thenSucceed();
    }

    /**
     * Carried in the nether with a dimension bridge on the network: a simulated take pays nothing, a real one pays the
     * home cost plus the bridge's surcharge exactly once, and a buffer that pays the take but not the surcharge shows
     * nothing.
     */
    private static void bridgeSurcharge(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        if (nether == null) {
            throw new GameTestAssertException("no nether");
        }
        TestStorage.TestDevice drive = network(helper);
        helper.setBlock(CORE.west(), ExpansionContent.DIMENSION_BRIDGE.get());
        ServerPlayer home = researched(helper, NetworkGameTests.player(helper.getLevel(), "gadget_home"));
        ServerPlayer away = researched(helper, NetworkGameTests.player(nether, "gadget_away"));
        helper.startSequence().thenWaitUntil(() -> {
            ready(helper, drive);
            helper.assertValueEqual(
                    NetworkGameTests.controllerEntity(helper, CORE).services(NetworkService.DIMENSION_BRIDGE), 1,
                    "bridge active");
        }).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            store(network, Items.STONE, 10);
            ItemStack uplink = uplink(helper);
            FeBuffer buffer = NetworkGameTests.controllerEntity(helper, CORE).buffer();
            long surcharge = DimensionBridge.surcharge();
            helper.assertTrue(surcharge > 0, "surcharge configured");

            long before = buffer.stored();
            helper.assertTrue(gadgetTake(BuildingGadgetsCompat.handler(uplink, stack -> home), Items.STONE, false),
                    "taken at home");
            long homeCost = before - buffer.stored();

            before = buffer.stored();
            helper.assertTrue(gadgetTake(BuildingGadgetsCompat.handler(uplink, stack -> away), Items.STONE, true),
                    "simulated from the nether");
            helper.assertValueEqual(buffer.stored(), before, "simulate pays nothing");
            helper.assertTrue(gadgetTake(BuildingGadgetsCompat.handler(uplink, stack -> away), Items.STONE, false),
                    "taken from the nether");
            helper.assertValueEqual(before - buffer.stored(), homeCost + surcharge, "home cost and surcharge once");

            buffer.load(homeCost + surcharge - 1);
            helper.assertValueEqual(BuildingGadgetsCompat.handler(uplink, stack -> away).getSlots(), 0,
                    "no surcharge, nothing shown");
            helper.assertValueEqual(buffer.stored(), homeCost + surcharge - 1, "nothing paid");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 8L,
                    "stone left");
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
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 9L,
                    "stone left");
        }).thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player)).thenSucceed();
    }

    /** The caller check sees this class among its callers and no gadget code. */
    private static void callerCheck(GameTestHelper helper) {
        helper.assertTrue(BuildingGadgetsCompat.calledFrom("dev.silencebound.maxtech.storage.neoforge.gametest."),
                "test code calls");
        helper.assertFalse(BuildingGadgetsCompat.calledFrom(BuildingGadgetsCompat.GADGET_PACKAGE), "no gadget calls");
        helper.succeed();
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
            network.insert(StorageKeys.of(ItemKey.of(item)), count, transaction);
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

    /** The gadget's calls, in a class of their own so nothing loads the gadget's classes without it. */
    private static final class WithGadgets {
        /** Where the gadget builds: four blocks along X, the third already glass. */
        private static final BlockPos FROM = new BlockPos(10, 1, 10);

        private WithGadgets() {
        }

        /**
         * A survival player on the player list carrying a bound uplink and a charged building gadget builds four stone
         * from a network of 10: the gadget places three, skips the glass, and the network loses exactly three. Other
         * callers see no item handler on the uplink.
         */
        static void builds(GameTestHelper helper) {
            TestStorage.TestDevice drive = network(helper);
            ServerPlayer player = researched(helper, survivalPlayer(helper));
            helper.setBlock(FROM.east(2), Blocks.GLASS);
            long[] before = new long[1];
            helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
                player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
                NetworkState network = NetworkGameTests.state(helper, CORE);
                store(network, Items.STONE, 10);
                ItemStack uplink = uplink(helper);
                player.getInventory().setItem(9, uplink);
                helper.assertTrue(uplink.getCapability(Capabilities.ItemHandler.ITEM) == null,
                        "no item handler for other callers");
                ItemStack gadget = new ItemStack(Registration.Building_Gadget.get());
                IEnergyStorage energy = gadget.getCapability(Capabilities.EnergyStorage.ITEM);
                if (energy != null) {
                    energy.receiveEnergy(Integer.MAX_VALUE, false);
                }
                player.getInventory().setItem(0, gadget);
                player.getInventory().selected = 0;
                ArrayList<StatePos> blocks = new ArrayList<>();
                for (int x = 0; x < 4; x++) {
                    blocks.add(new StatePos(Blocks.STONE.defaultBlockState(), new BlockPos(x, 0, 0)));
                }
                before[0] = network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE)));
                BuildingUtils.build(helper.getLevel(), player, blocks, helper.absolutePos(FROM), gadget, true);
            }).thenIdle(40).thenExecute(() -> {
                NetworkState network = NetworkGameTests.state(helper, CORE);
                helper.assertValueEqual(before[0] - network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))),
                        3L, "taken for the placed blocks");
                helper.assertBlockPresent(Blocks.GLASS, FROM.east(2));
                helper.assertFalse(helper.getBlockState(FROM).isAir(), "first block placed");
            }).thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player)).thenSucceed();
        }

        /** The gadget's own take finds nothing through an uplink out of range, and the network keeps its stone. */
        static void outOfReach(GameTestHelper helper) {
            TestStorage.TestDevice drive = network(helper);
            ServerPlayer player = researched(helper, survivalPlayer(helper));
            helper.startSequence().thenWaitUntil(() -> ready(helper, drive)).thenExecute(() -> {
                NetworkState network = NetworkGameTests.state(helper, CORE);
                store(network, Items.STONE, 10);
                player.getInventory().setItem(9, uplink(helper));
                player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)));
                helper.assertTrue(BuildingUtils.removeStacksFromInventory(player, List.of(new ItemStack(Items.STONE)),
                        false, null, null), "taken in range");
                player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
                helper.assertFalse(BuildingUtils.removeStacksFromInventory(player, List.of(new ItemStack(Items.STONE)),
                        false, null, null), "nothing out of range");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 9L,
                        "stone left");
            }).thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player)).thenSucceed();
        }

        /**
         * A player on the player list in survival: the shim's mock player is creative, and the gadget takes nothing
         * from creative players. Its connection allows the payloads mods send on login without asking.
         */
        private static ServerPlayer survivalPlayer(GameTestHelper helper) {
            CommonListenerCookie cookie = CommonListenerCookie
                    .createInitial(new GameProfile(UUID.randomUUID(), "gadget-builder"), false);
            ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                    cookie.gameProfile(), cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            ChannelAttributes.getOrCreateAdHocChannels(connection)
                    .add(ResourceLocation.fromNamespaceAndPath("jade", "server_ping_v1"));
            helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            // The game test server's default game mode is creative.
            player.setGameMode(GameType.SURVIVAL);
            return player;
        }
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
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 7L,
                        "stone after 3");
                helper.assertValueEqual(wand.useItems(player, new ContainerTrace(player), stone, uplink, 9), 2,
                        "short take");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 0L,
                        "stone after all");
                store(network, Items.STONE, 5);
                player.setPos(Vec3.atCenterOf(helper.absolutePos(CORE)).add(80, 0, 0));
                helper.assertValueEqual(wand.useItems(player, new ContainerTrace(player), stone, uplink, 1), 1,
                        "out of range");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.STONE))), 5L,
                        "nothing taken");
            }).thenSucceed();
        }
    }
}
