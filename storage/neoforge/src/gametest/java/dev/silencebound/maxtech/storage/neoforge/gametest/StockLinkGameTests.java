package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllPackets;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagingRequest;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlockEntity;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkBlockEntity;
import dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkContent;
import dev.silencebound.maxtech.storage.neoforge.compat.create.StockLinkView;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities.ItemHandler;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.apache.commons.lang3.mutable.MutableBoolean;

/**
 * The network stock link. Layout along x at y = 1, z = 1: a powered controller at x = 1, a test drive at x = 2, the
 * stock link at x = 3 and, with Create, a packager at x = 4 facing east, away from the link. The {@code stock_link_*}
 * tests run in every suite; the {@code create_*} ones register only with Create loaded ({@code -PwithCreate=true}), and
 * only {@link WithCreate} names Create's classes, so the class loads without Create.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class StockLinkGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final StoredKey<ItemKey> GOLD = StorageKeys.of(ItemKey.of(Items.GOLD_INGOT));
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final long POWER = 100_000;
    /** FE of one operation at the default config: 4 per operation, nothing per item. */
    private static final long ONE_OPERATION_FE = 4;
    private static final BlockPos LINK = NetworkGameTests.at(3);
    private static final BlockPos PACKAGER = NetworkGameTests.at(4);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("stock_link_view_matches_network", StockLinkGameTests::viewMatchesNetwork);
        if (ModList.get().isLoaded(StockLinkContent.CREATE)) {
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, WithCreate::allowPayloads);
            register("create_stock_summary_matches_network", helper -> WithCreate.summary(helper));
            register("create_order_takes_exact_items", helper -> WithCreate.order(helper));
            register("create_order_unpowered_moves_nothing", helper -> WithCreate.unpowered(helper));
            register("create_package_unpacks_into_network", helper -> WithCreate.unpack(helper));
            register("create_package_unpack_all_or_nothing", helper -> WithCreate.unpackAllOrNothing(helper));
            register("create_two_links_count_once", helper -> WithCreate.twoLinksCountOnce(helper));
            register("create_depot_into_port", helper -> WithCreate.depotIntoPort(helper));
        } else {
            register("stock_link_inert_without_create", StockLinkGameTests::inertWithoutCreate);
        }
    }

    private StockLinkGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("stock_link"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /** A controller with {@code power} FE, a test drive and the stock link; returns the link. */
    private static StockLinkBlockEntity setUp(GameTestHelper helper, long power) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        if (power > 0) {
            NetworkGameTests.power(helper, controller, power);
        }
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(LINK, StockLinkContent.STOCK_LINK.get());
        return GameTestHelpers.getBlockEntity(helper, LINK, StockLinkBlockEntity.class);
    }

    private static long amount(GameTestHelper helper, StoredKey<?> key) {
        return NetworkGameTests.state(helper, NetworkGameTests.at(1)).contents().amount(key);
    }

    private static void fill(GameTestHelper helper) {
        NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
        NetworkGameTests.insert(network, IRON, 1000);
        NetworkGameTests.insert(network, GOLD, 5);
    }

    /** The slot showing {@code item}, or -1. */
    private static int slotOf(StockLinkView view, ItemResource item) {
        for (int i = 0; i < view.size(); i++) {
            if (view.getResource(i).equals(item)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * One slot per item with the network's whole total; an extract takes exactly what it moved, a rolled-back one
     * leaves the network as it was, and a slot refuses another item than the one it shows.
     */
    private static void viewMatchesNetwork(GameTestHelper helper) {
        StockLinkBlockEntity link = setUp(helper, POWER);
        StockLinkView view = link.view();
        ItemResource iron = ItemResource.of(Items.IRON_INGOT);
        helper.startSequence().thenWaitUntil(() -> NetworkGameTests.state(helper, LINK)).thenExecute(() -> fill(helper))
                .thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(view.size(), 3, "two items and the free slot");
                    int slot = slotOf(view, iron);
                    helper.assertTrue(slot >= 0, "iron is shown");
                    helper.assertValueEqual(view.getAmountAsLong(slot), 1000L, "iron shown as the network's total");
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(view.extract(slot, iron, 64, transaction), 64, "simulated take");
                    }
                    helper.assertValueEqual(amount(helper, IRON), 1000L, "a rolled-back take changes nothing");
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(view.extract(slot, ItemResource.of(Items.GOLD_INGOT), 5, transaction),
                                0, "a slot gives only its own item");
                        helper.assertValueEqual(view.extract(slot, iron, 40, transaction), 40, "taken");
                        transaction.commit();
                    }
                    helper.assertValueEqual(amount(helper, IRON), 960L, "the network lost exactly what was taken");
                    helper.assertValueEqual(view.getAmountAsLong(slot), 960L, "the slot shows it in the same tick");
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(view.insert(ItemResource.of(Items.COBBLESTONE), 7, transaction), 7,
                                "insert");
                        transaction.commit();
                    }
                    helper.assertValueEqual(amount(helper, COBBLE), 7L, "inserted into the network");
                }).thenSucceed();
    }

    /** Without Create the link gives no item handler on any side and its recipe does not load. */
    private static void inertWithoutCreate(GameTestHelper helper) {
        setUp(helper, POWER);
        helper.startSequence().thenWaitUntil(() -> NetworkGameTests.state(helper, LINK)).thenExecute(() -> {
            BlockPos pos = helper.absolutePos(LINK);
            for (Direction side : Direction.values()) {
                helper.assertTrue(helper.getLevel().getCapability(Capabilities.Item.BLOCK, pos, side) == null,
                        "no item handler on " + side);
                helper.assertTrue(helper.getLevel().getCapability(ItemHandler.BLOCK, pos, side) == null,
                        "no IItemHandler on " + side);
            }
            helper.assertTrue(
                    helper.getLevel().getRecipeManager().byKey(MaxtechStorage.id("network_stock_link")).isEmpty(),
                    "the recipe needs Create");
        }).thenSucceed();
    }

    /** Everything that names Create's classes; loaded only with Create. */
    private static final class WithCreate {
        private WithCreate() {
        }

        /**
         * Lets the GameTests' mock players take Create's payloads: Create sends some to every player (on login, and its
         * server speed every few ticks) without asking whether the client listens, and NeoForge 21.1 throws for a
         * connection that never negotiated them, which stops the whole GameTest server.
         */
        static void allowPayloads(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player
                    && "test-mock-player".equals(player.getGameProfile().getName())) {
                var channels = ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection());
                for (AllPackets packet : AllPackets.values()) {
                    channels.add(packet.getType().id());
                }
            }
        }

        /** A packager at x = 4 facing east, so it reads the link at x = 3. */
        private static PackagerBlockEntity packager(GameTestHelper helper) {
            helper.setBlock(PACKAGER,
                    AllBlocks.PACKAGER.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
            return GameTestHelpers.getBlockEntity(helper, PACKAGER, PackagerBlockEntity.class);
        }

        private static void ready(GameTestHelper helper, PackagerBlockEntity packager) {
            NetworkGameTests.state(helper, LINK);
            helper.assertTrue(packager.targetInventory.hasInventory(), "the packager found the link");
        }

        private static PackagingRequest request(ItemStack item, int count) {
            return PackagingRequest.create(item, count, "", 0, new MutableBoolean(true), 0, 1, null);
        }

        private static int packed(ItemStack box, ItemStack item) {
            IItemHandler contents = PackageItem.getContents(box);
            int total = 0;
            for (int i = 0; i < contents.getSlots(); i++) {
                ItemStack stack = contents.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    check(ItemStack.isSameItemSameComponents(stack, item), "only the ordered item is packed");
                    total += stack.getCount();
                }
            }
            return total;
        }

        private static void check(boolean condition, String message) {
            if (!condition) {
                throw new GameTestAssertException(message);
            }
        }

        /**
         * Create's stock summary through the packager counts what the network counts, beyond a stack; a hopper's side
         * of the link gets no handler.
         */
        static void summary(GameTestHelper helper) {
            setUp(helper, POWER);
            PackagerBlockEntity packager = packager(helper);
            helper.startSequence().thenWaitUntil(() -> ready(helper, packager)).thenExecute(() -> fill(helper))
                    .thenIdle(1).thenExecute(() -> {
                        InventorySummary summary = packager.getAvailableItems();
                        helper.assertValueEqual((long) summary.getCountOf(new ItemStack(Items.IRON_INGOT)),
                                amount(helper, IRON), "iron in the summary");
                        helper.assertValueEqual((long) summary.getCountOf(new ItemStack(Items.GOLD_INGOT)),
                                amount(helper, GOLD), "gold in the summary");
                        helper.assertTrue(helper.getLevel().getCapability(ItemHandler.BLOCK, helper.absolutePos(LINK),
                                Direction.UP) == null, "no handler for anything but a facing packager");
                    }).thenSucceed();
        }

        /**
         * An order of 200 iron, more than a stack from one slot, leaves as one package of exactly 100 iron; the network
         * loses exactly that.
         */
        static void order(GameTestHelper helper) {
            setUp(helper, POWER);
            PackagerBlockEntity packager = packager(helper);
            helper.startSequence().thenWaitUntil(() -> ready(helper, packager)).thenExecute(() -> fill(helper))
                    .thenIdle(1).thenExecute(() -> {
                        List<PackagingRequest> requests = new ArrayList<>(
                                List.of(request(new ItemStack(Items.IRON_INGOT), 200)));
                        packager.attemptToSend(requests);
                        ItemStack box = packager.heldBox;
                        helper.assertTrue(PackageItem.isPackage(box), "a package came out");
                        helper.assertValueEqual(packed(box, new ItemStack(Items.IRON_INGOT)), 200, "iron packed");
                        helper.assertValueEqual(amount(helper, IRON), 800L, "iron left in the network");
                        helper.assertValueEqual(amount(helper, GOLD), 5L, "gold untouched");
                    }).thenSucceed();
        }

        /** Empties the network's energy, so it refuses every operation. */
        private static void drain(GameTestHelper helper) {
            var buffer = NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).buffer();
            helper.assertTrue(buffer.tryConsume(buffer.stored()), "drained");
        }

        private static ItemStack box(ItemStack... stacks) {
            ItemStackHandler contents = new ItemStackHandler(9);
            for (int i = 0; i < stacks.length; i++) {
                contents.setStackInSlot(i, stacks[i]);
            }
            return PackageItem.containing(contents);
        }

        /**
         * With no energy the network refuses every take and every insert: an order makes no package, an arriving
         * package stays packed, and the network keeps exactly what it had.
         */
        static void unpowered(GameTestHelper helper) {
            setUp(helper, POWER);
            PackagerBlockEntity packager = packager(helper);
            helper.startSequence().thenWaitUntil(() -> ready(helper, packager)).thenExecute(() -> {
                fill(helper);
                drain(helper);
            }).thenIdle(1).thenExecute(() -> {
                List<PackagingRequest> requests = new ArrayList<>(
                        List.of(request(new ItemStack(Items.IRON_INGOT), 10)));
                packager.attemptToSend(requests);
                helper.assertTrue(packager.heldBox.isEmpty() && packager.queuedExitingPackages.isEmpty(),
                        "no package without energy");
                helper.assertFalse(packager.unwrapBox(box(new ItemStack(Items.GOLD_INGOT, 20)), true),
                        "a package does not unpack without energy (simulated)");
                helper.assertFalse(packager.unwrapBox(box(new ItemStack(Items.GOLD_INGOT, 20)), false),
                        "a package does not unpack without energy");
                helper.assertValueEqual(amount(helper, IRON), 1000L, "the network keeps its iron");
                helper.assertValueEqual(amount(helper, GOLD), 5L, "and gains no gold");
            }).thenSucceed();
        }

        /** A package arriving at the packager unpacks into the network, every item of it. */
        static void unpack(GameTestHelper helper) {
            setUp(helper, POWER);
            PackagerBlockEntity packager = packager(helper);
            helper.startSequence().thenWaitUntil(() -> ready(helper, packager)).thenExecute(() -> fill(helper))
                    .thenIdle(1).thenExecute(() -> {
                        helper.assertTrue(packager.unwrapBox(box(new ItemStack(Items.GOLD_INGOT, 20),
                                new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COBBLESTONE, 3)), false),
                                "unpacked");
                        helper.assertValueEqual(amount(helper, GOLD), 25L, "gold");
                        helper.assertValueEqual(amount(helper, IRON), 1064L, "iron");
                        helper.assertValueEqual(amount(helper, COBBLE), 3L, "cobblestone");
                    }).thenSucceed();
        }

        /**
         * Energy for one operation only: the package's first stack goes in, its second is refused, so the whole package
         * stays packed and the first stack's insert is rolled back.
         */
        static void unpackAllOrNothing(GameTestHelper helper) {
            StockLinkBlockEntity link = setUp(helper, POWER);
            PackagerBlockEntity packager = packager(helper);
            helper.startSequence().thenWaitUntil(() -> ready(helper, packager)).thenExecute(() -> fill(helper))
                    .thenIdle(1).thenExecute(() -> {
                        var buffer = NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).buffer();
                        helper.assertTrue(buffer.tryConsume(buffer.stored() - ONE_OPERATION_FE), "drained to one op");
                        try (Transaction transaction = Transaction.openRoot()) {
                            helper.assertValueEqual(
                                    link.view().insert(ItemResource.of(Items.GOLD_INGOT), 20, transaction), 20,
                                    "the first stack alone fits");
                            helper.assertValueEqual(
                                    link.view().insert(ItemResource.of(Items.COBBLESTONE), 3, transaction), 0,
                                    "the second is refused");
                        }
                        helper.assertFalse(packager.unwrapBox(
                                box(new ItemStack(Items.GOLD_INGOT, 20), new ItemStack(Items.COBBLESTONE, 3)), false),
                                "the package stays packed");
                        helper.assertValueEqual(amount(helper, GOLD), 5L, "no gold went in");
                        helper.assertValueEqual(amount(helper, COBBLE), 0L, "no cobblestone went in");
                    }).thenSucceed();
        }

        /**
         * Two stock links on one network, each with a packager and a Create stock link on one frequency: the
         * frequency's summary counts the network once.
         */
        static void twoLinksCountOnce(GameTestHelper helper) {
            setUp(helper, POWER);
            PackagerBlockEntity first = packager(helper);
            BlockPos secondLink = LINK.south();
            BlockPos secondPackager = PACKAGER.south();
            helper.setBlock(secondLink, StockLinkContent.STOCK_LINK.get());
            helper.setBlock(secondPackager,
                    AllBlocks.PACKAGER.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
            PackagerBlockEntity second = GameTestHelpers.getBlockEntity(helper, secondPackager,
                    PackagerBlockEntity.class);
            UUID frequency = UUID.randomUUID();
            PackagerLinkBlockEntity[] links = {createLink(helper, PACKAGER.above(), frequency),
                    createLink(helper, secondPackager.above(), frequency)};
            helper.startSequence().thenWaitUntil(() -> {
                ready(helper, first);
                ready(helper, second);
                NetworkGameTests.state(helper, secondLink);
            }).thenExecute(() -> fill(helper)).thenIdle(1).thenExecute(() -> {
                for (PackagerLinkBlockEntity createLink : links) {
                    createLink.behaviour.freqId = frequency;
                    LogisticallyLinkedBehaviour.keepAlive(createLink.behaviour);
                }
                helper.assertValueEqual(LogisticallyLinkedBehaviour.getAllPresent(frequency, false).size(), 2,
                        "both Create links on the frequency");
                InventorySummary summary = LogisticsManager.getSummaryOfNetwork(frequency, true);
                helper.assertValueEqual((long) summary.getCountOf(new ItemStack(Items.IRON_INGOT)),
                        amount(helper, IRON), "iron counted once");
            }).thenSucceed();
        }

        /** A Create stock link on top of the packager below {@code pos}. */
        private static PackagerLinkBlockEntity createLink(GameTestHelper helper, BlockPos pos, UUID frequency) {
            helper.setBlock(pos, AllBlocks.STOCK_LINK.get().defaultBlockState()
                    .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
            PackagerLinkBlockEntity link = GameTestHelpers.getBlockEntity(helper, pos, PackagerLinkBlockEntity.class);
            link.behaviour.freqId = frequency;
            return link;
        }

        /** A Create depot in front of an import port: the port pulls its items in through the capability. */
        static void depotIntoPort(GameTestHelper helper) {
            BlockPos controller = NetworkGameTests.controller(helper, 1);
            NetworkGameTests.power(helper, controller, POWER);
            NetworkGameTests.device(helper, NetworkGameTests.at(2));
            helper.setBlock(LINK, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST)
                    .setValue(PortBlock.MODE, PortMode.IMPORT));
            helper.setBlock(PACKAGER, AllBlocks.DEPOT.get());
            DepotBlockEntity depot = GameTestHelpers.getBlockEntity(helper, PACKAGER, DepotBlockEntity.class);
            depot.setHeldItem(new ItemStack(Items.COBBLESTONE, 32));
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertValueEqual(amount(helper, COBBLE), 32L, "cobblestone in the network");
                helper.assertTrue(depot.getHeldItem().isEmpty(), "the depot is empty");
            }).thenSucceed();
        }
    }
}
