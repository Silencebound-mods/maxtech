package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.highlight.HighlightRequest;
import dev.silencebound.maxtech.lib.highlight.Highlights;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.ItemLocator;
import dev.silencebound.maxtech.storage.terminal.LocatePayloads;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalBlock;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The terminal's locate action (M7C item 4): it names every block holding an item with the amount and, for a drive, the
 * cell slot, largest first, and outlines those blocks on the Locate channel; a player without access to the network
 * gets nothing. Layout along x at y = 1, z = 1: controller, a drive with two cells, a test device; the terminal hangs
 * off the test device's south side.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class TerminalLocateGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final String[] NAMES = {"terminal_locate_places", "terminal_locate_refused",
            "terminal_locate_unloaded"};
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], TerminalLocateGameTests::places);
        register(NAMES[1], TerminalLocateGameTests::refused);
        register(NAMES[2], TerminalLocateGameTests::unloaded);
    }

    private TerminalLocateGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("terminal_locate"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /** The network: returns the terminal; the drive at x 2 gets two cells, the test device sits at x 3. */
    private static TerminalBlockEntity network(GameTestHelper helper, DriveBlockEntity[] drive) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 10_000);
        drive[0] = CellGameTests.drive(helper, NetworkGameTests.at(2));
        drive[0].insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 1));
        drive[0].insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 1));
        NetworkGameTests.device(helper, NetworkGameTests.at(3));
        BlockPos terminal = NetworkGameTests.at(3).south();
        BlockState state = TerminalContent.TERMINAL.get().defaultBlockState().setValue(TerminalBlock.FACING,
                Direction.SOUTH);
        helper.setBlock(terminal, state);
        return GameTestHelpers.getBlockEntity(helper, terminal, TerminalBlockEntity.class);
    }

    private static NetworkState net(TerminalBlockEntity terminal) {
        NetworkState network = terminal.network();
        if (network == null) {
            throw new GameTestAssertException("Terminal has no network");
        }
        return network;
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), name);
        player.setPos(helper.absoluteVec(NetworkGameTests.at(3).above().getCenter()));
        return player;
    }

    /** Fills the drive's second cell and the test device with cobblestone, 30 and 50. */
    private static void fill(GameTestHelper helper, DriveBlockEntity drive) {
        try (Transaction transaction = Transaction.openRoot()) {
            CellGameTests.mounted(helper, drive, 1).insert(COBBLE, 30, transaction);
            transaction.commit();
        }
        GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3), TestStorage.TestDevice.class).provider
                .setDirect(COBBLE, 50);
    }

    private static boolean outlined(GameTestHelper helper, HighlightRequest request, BlockPos relative) {
        BlockPos pos = helper.absolutePos(relative);
        for (int i = 0; i < request.boxCount(); i++) {
            if (Math.floor(request.box(i, 0) + 0.01) == pos.getX() && Math.floor(request.box(i, 1) + 0.01) == pos.getY()
                    && Math.floor(request.box(i, 2) + 0.01) == pos.getZ()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Locate lists the test device (50) before the drive's second cell (30) and outlines both through walls on the
     * Locate channel; the result lists the total and each place; a second press within the rate limit does nothing.
     */
    private static void places(GameTestHelper helper) {
        DriveBlockEntity[] drive = new DriveBlockEntity[1];
        TerminalBlockEntity terminal = network(helper, drive);
        ServerPlayer player = player(helper, "locate_user");
        helper.startSequence().thenWaitUntil(() -> {
            CellGameTests.mounted(helper, drive[0], 1);
            net(terminal);
        }).thenExecute(() -> fill(helper, drive[0])).thenExecute(() -> {
            NetworkState network = net(terminal);
            List<ItemLocator.Place> places = ItemLocator.places(network, COBBLE);
            helper.assertValueEqual(places.size(), 2, "two places");
            helper.assertValueEqual(places.get(0).pos(), helper.absolutePos(NetworkGameTests.at(3)), "device first");
            helper.assertValueEqual(places.get(0).amount(), 50L, "device amount");
            helper.assertValueEqual(places.get(0).slot(), -1, "a device has no slot");
            helper.assertValueEqual(places.get(1).pos(), helper.absolutePos(NetworkGameTests.at(2)), "then the drive");
            helper.assertValueEqual(places.get(1).amount(), 30L, "cell amount");
            helper.assertValueEqual(places.get(1).slot(), 1, "the second cell");
            helper.assertTrue(ItemLocator.places(network, StorageKeys.of(ItemKey.of(Items.DIRT))).isEmpty(),
                    "dirt is nowhere");
            LocatePayloads.Result result = ItemLocator.result(7, places, Component.literal("Cobblestone"));
            helper.assertValueEqual(result.containerId(), 7, "the menu it answers");
            helper.assertValueEqual(result.total(), 80L, "the total is 80");
            helper.assertValueEqual(result.places(), 2, "two places");
            helper.assertValueEqual(result.rows().size(), 2, "a row for each");
            helper.assertValueEqual(result.outlines().size(), 2, "an outline for each");
            helper.assertTrue(ItemLocator.title(result).getContents() instanceof TranslatableContents found
                    && found.getKey().equals(ItemLocator.FOUND_KEY) && "80".equals(String.valueOf(found.getArgs()[1])),
                    "the title has the total");
            helper.assertTrue(ItemLocator.line(result.rows().get(1)).getContents() instanceof TranslatableContents cell
                    && cell.getKey().equals(ItemLocator.CELL_LINE_KEY) && "2".equals(String.valueOf(cell.getArgs()[2])),
                    "the drive's row names cell 2");

            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
            });
            int id = network.contents().keyId(COBBLE);
            List<HighlightRequest> sent = new ArrayList<>();
            Highlights.setObserver((to, request) -> {
                if (to.getUUID().equals(player.getUUID())) {
                    sent.add(request);
                }
            });
            try {
                helper.assertTrue(TerminalGameTests.click(menu, player, TerminalAction.Kind.LOCATE, id), "located");
                helper.assertFalse(TerminalGameTests.click(menu, player, TerminalAction.Kind.LOCATE, id),
                        "rate limited");
            } finally {
                Highlights.setObserver(null);
            }
            helper.assertValueEqual(sent.size(), 1, "one highlight");
            HighlightRequest request = sent.get(0);
            helper.assertValueEqual(request.channel(), Highlights.LOCATE, "the Locate channel");
            helper.assertTrue(request.throughWalls(), "through walls");
            helper.assertValueEqual(request.boxCount(), 2, "two outlines");
            helper.assertTrue(outlined(helper, request, NetworkGameTests.at(3)), "the device is outlined");
            helper.assertTrue(outlined(helper, request, NetworkGameTests.at(2)), "the drive is outlined");
        }).thenSucceed();
    }

    /** A player the owner has not let in locates nothing and gets no outline. */
    private static void refused(GameTestHelper helper) {
        DriveBlockEntity[] drive = new DriveBlockEntity[1];
        TerminalBlockEntity terminal = network(helper, drive);
        ServerPlayer owner = player(helper, "locate_owner");
        ServerPlayer stranger = player(helper, "locate_stranger");
        BlockPos controller = NetworkGameTests.at(1);
        BlockState state = helper.getBlockState(controller);
        state.getBlock().setPlacedBy(helper.getLevel(), helper.absolutePos(controller), state, owner,
                new ItemStack(ControllerContent.CONTROLLER.item().get()));
        helper.startSequence().thenWaitUntil(() -> {
            CellGameTests.mounted(helper, drive[0], 1);
            helper.assertTrue(net(terminal).owner().isOwner(owner.getUUID()), "owner");
        }).thenExecute(() -> fill(helper, drive[0])).thenExecute(() -> {
            NetworkState network = net(terminal);
            int id = network.contents().keyId(COBBLE);
            TerminalMenu menu = TerminalMenu.server(1, stranger.getInventory(), terminal, update -> {
            });
            List<HighlightRequest> sent = new ArrayList<>();
            Highlights.setObserver((to, request) -> sent.add(request));
            try {
                helper.assertFalse(TerminalGameTests.click(menu, stranger, TerminalAction.Kind.LOCATE, id), "refused");
            } finally {
                Highlights.setObserver(null);
            }
            helper.assertTrue(sent.isEmpty(), "no outline for the stranger");
        }).thenSucceed();
    }

    /**
     * Devices in chunks that are not loaded are not listed, and looking never loads one: a device at a far position
     * (never placed, so its chunk does not exist) is not loaded, a placed one is, and one taken out of its chunk is
     * not; a place whose device left its chunk drops out of the list.
     */
    private static void unloaded(GameTestHelper helper) {
        DriveBlockEntity[] drive = new DriveBlockEntity[1];
        TerminalBlockEntity terminal = network(helper, drive);
        helper.startSequence().thenWaitUntil(() -> {
            CellGameTests.mounted(helper, drive[0], 1);
            net(terminal);
        }).thenExecute(() -> fill(helper, drive[0])).thenExecute(() -> {
            NetworkState network = net(terminal);
            helper.assertValueEqual(ItemLocator.places(network, COBBLE).size(), 2, "both listed while loaded");
            BlockPos far = helper.absolutePos(NetworkGameTests.at(3)).offset(200_000, 0, 200_000);
            TestStorage.TestDevice faraway = new TestStorage.TestDevice(far,
                    helper.getLevel().getBlockState(helper.absolutePos(NetworkGameTests.at(3))));
            faraway.setLevel(helper.getLevel());
            helper.assertFalse(ItemLocator.loaded(faraway), "a device in an unloaded chunk is not loaded");
            helper.assertFalse(helper.getLevel().hasChunkAt(far), "and asking did not load its chunk");
            helper.assertTrue(ItemLocator.loaded(drive[0]), "a placed drive is loaded");
            BlockPos absolute = helper.absolutePos(NetworkGameTests.at(3));
            helper.getLevel().getChunkAt(absolute).removeBlockEntity(absolute);
            List<ItemLocator.Place> places = ItemLocator.places(network, COBBLE);
            helper.assertValueEqual(places.size(), 1, "only the loaded drive");
            helper.assertValueEqual(places.get(0).pos(), helper.absolutePos(NetworkGameTests.at(2)), "the drive");
            helper.assertValueEqual(places.get(0).amount(), 30L, "its amount");
        }).thenSucceed();
    }
}
