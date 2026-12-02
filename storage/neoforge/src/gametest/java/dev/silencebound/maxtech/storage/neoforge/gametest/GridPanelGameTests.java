package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.board.BoardContent;
import dev.silencebound.maxtech.storage.board.BoardData;
import dev.silencebound.maxtech.storage.board.BoardMenu;
import dev.silencebound.maxtech.storage.board.BoardService;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.mail.MailData;
import dev.silencebound.maxtech.storage.mail.ServiceBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The network grid on the request board (B09 item 30): the board shows its network to a player with view access only,
 * posts a request for an item picked on its grid with nothing held, and fulfils it as before. The pattern terminal's
 * grid tests went with the terminal.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class GridPanelGameTests {
    private static final String[] NAMES = {"grid_panel_board_post", "grid_panel_board_fulfil",
            "grid_panel_board_revoked"};
    private static final StoredKey<ItemKey> DIAMOND = StorageKeys.of(ItemKey.of(Items.DIAMOND));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], GridPanelGameTests::boardPost);
        register(NAMES[1], GridPanelGameTests::boardFulfil);
        register(NAMES[2], GridPanelGameTests::boardRevoked);
    }

    private GridPanelGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("grid_panel"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 300);
        }
    }

    private static int count(ServerPlayer player) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            total += player.getInventory().getItem(i).getCount();
        }
        return total;
    }

    /** A controller, a test drive and a request board owned by {@code owner}; the board's position. */
    private static BlockPos boardNetwork(GameTestHelper helper, ServerPlayer owner) {
        BlockPos core = new BlockPos(5, 1, 5);
        helper.setBlock(core, ControllerContent.CONTROLLER.get());
        TestStorage.TestDevice device = NetworkGameTests.device(helper, core.north());
        BlockPos boardPos = core.east();
        helper.setBlock(boardPos, BoardContent.REQUEST_BOARD.get());
        OwnerRecord record = OwnerRecord.of(owner);
        board(helper, boardPos).setOwner(record);
        NetworkGameTests.controllerEntity(helper, core).setOwner(record);
        device.setOwner(record);
        NetworkGameTests.power(helper, core, 50_000);
        return boardPos;
    }

    private static ServiceBlockEntity board(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, ServiceBlockEntity.class);
    }

    private static NetworkState boardNet(GameTestHelper helper, BlockPos pos) {
        NetworkState network = board(helper, pos).network();
        if (network == null) {
            throw new GameTestAssertException("the board has no network");
        }
        return network;
    }

    private static ServerPlayer boardPlayer(GameTestHelper helper, String name, BlockPos boardPos) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(),
                name + helper.getLevel().getRandom().nextInt(100_000));
        player.setPos(helper.absoluteVec(boardPos.above().getCenter()));
        return player;
    }

    private static List<BoardData.Request> requests(GameTestHelper helper, ServiceBlockEntity board) {
        return BoardData.get(helper.getLevel().getServer())
                .requests(BoardService.team(helper.getLevel().getServer(), board));
    }

    /**
     * The owner's board menu lists the network (a dump goes out and the menu watches it); a stranger's lists nothing.
     * An item picked on the grid is posted with an empty hand: 16 diamonds wanted, nothing taken from the network or
     * the player; a second action in the same tick and an amount out of range are refused.
     */
    private static void boardPost(GameTestHelper helper) {
        ServerPlayer owner = boardPlayer(helper, "gbown_", BlockPos.ZERO);
        BlockPos boardPos = boardNetwork(helper, owner);
        owner.setPos(helper.absoluteVec(boardPos.above().getCenter()));
        ServerPlayer stranger = boardPlayer(helper, "gbstr_", boardPos);
        helper.startSequence().thenWaitUntil(() -> boardNet(helper, boardPos)).thenExecute(() -> {
            NetworkState network = boardNet(helper, boardPos);
            NetworkGameTests.insert(network, DIAMOND, 5);
            ServiceBlockEntity board = board(helper, boardPos);
            int[] dumps = {0};
            BoardMenu menu = BoardMenu.server(3, owner, board, update -> dumps[0]++);
            menu.broadcastChanges();
            helper.assertTrue(menu.watched() == network, "the owner's grid watches the network");
            helper.assertTrue(dumps[0] > 0, "the contents went out");
            BoardMenu other = BoardMenu.server(4, stranger, board);
            other.broadcastChanges();
            helper.assertTrue(other.watched() == null, "a stranger sees nothing");

            helper.assertTrue(owner.getMainHandItem().isEmpty(), "nothing held");
            helper.assertTrue(menu.post(owner, (ItemKey) DIAMOND.key(), 1), "posted from the grid");
            helper.assertFalse(menu.post(owner, (ItemKey) DIAMOND.key(), 1), "one action per tick");
            List<BoardData.Request> requests = requests(helper, board);
            helper.assertValueEqual(requests.size(), 1, "one request");
            helper.assertTrue(requests.get(0).item().is(Items.DIAMOND), "for diamonds");
            helper.assertValueEqual(requests.get(0).wanted(), 16, "16 wanted");
            helper.assertValueEqual(network.contents().amount(DIAMOND), 5L, "nothing taken from the network");
            helper.assertValueEqual(count(owner), 0, "nothing taken from the player");
        }).thenIdle(1).thenExecute(() -> {
            BoardMenu menu = BoardMenu.server(5, owner, board(helper, boardPos));
            helper.assertFalse(menu.post(owner, (ItemKey) DIAMOND.key(), BoardMenu.POST_COUNT),
                    "an amount out of range");
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.assertValueEqual(BoardService.post(owner, board(helper, boardPos), 1), BoardService.NOTHING_HELD_KEY,
                    "the held-item path is unchanged");
        }).thenSucceed();
    }

    /** A request posted from the grid is fulfilled from the board's menu as before: five diamonds go to the inbox. */
    private static void boardFulfil(GameTestHelper helper) {
        ServerPlayer owner = boardPlayer(helper, "gfown_", BlockPos.ZERO);
        BlockPos boardPos = boardNetwork(helper, owner);
        owner.setPos(helper.absoluteVec(boardPos.above().getCenter()));
        BoardMenu[] menu = new BoardMenu[1];
        helper.startSequence().thenWaitUntil(() -> boardNet(helper, boardPos)).thenExecute(() -> {
            NetworkGameTests.insert(boardNet(helper, boardPos), DIAMOND, 5);
            menu[0] = BoardMenu.server(3, owner, board(helper, boardPos));
            helper.assertTrue(menu[0].post(owner, (ItemKey) DIAMOND.key(), 1), "posted from the grid");
        }).thenIdle(1).thenExecute(() -> {
            ServiceBlockEntity board = board(helper, boardPos);
            int id = requests(helper, board).get(0).id();
            helper.assertTrue(menu[0].clickMenuButton(owner, BoardMenu.FULFIL + id), "fulfil clicked");
            helper.assertValueEqual(boardNet(helper, boardPos).contents().amount(DIAMOND), 0L, "all five taken");
            helper.assertValueEqual(MailData.get(helper.getLevel().getServer()).size(owner.getUUID()), 1,
                    "one stack mailed");
            helper.assertValueEqual(requests(helper, board).get(0).remaining(), 11, "11 still wanted");
        }).thenSucceed();
    }

    /**
     * A trusted player posts from the grid and with a held item; once the owner takes the trust back, with the screen
     * still open, neither path posts and the board keeps one request each.
     */
    private static void boardRevoked(GameTestHelper helper) {
        ServerPlayer owner = boardPlayer(helper, "grown_", BlockPos.ZERO);
        BlockPos core = new BlockPos(5, 1, 5);
        helper.setBlock(core, ControllerContent.CONTROLLER.get());
        TestStorage.TestDevice device = NetworkGameTests.device(helper, core.north());
        BlockPos boardPos = core.east();
        helper.setBlock(boardPos, BoardContent.REQUEST_BOARD.get());
        ServerPlayer guest = boardPlayer(helper, "grguest_", boardPos);
        OwnerRecord trusting = OwnerRecord.of(owner).withTrusted(guest.getUUID());
        board(helper, boardPos).setOwner(trusting);
        NetworkGameTests.controllerEntity(helper, core).setOwner(trusting);
        device.setOwner(trusting);
        NetworkGameTests.power(helper, core, 50_000);
        BoardMenu[] menu = new BoardMenu[1];
        helper.startSequence().thenWaitUntil(() -> boardNet(helper, boardPos)).thenExecute(() -> {
            menu[0] = BoardMenu.server(3, guest, board(helper, boardPos));
            helper.assertTrue(menu[0].post(guest, (ItemKey) DIAMOND.key(), 0), "the trusted guest posts from the grid");
            guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
            helper.assertValueEqual(BoardService.post(guest, board(helper, boardPos), 1), BoardService.POSTED_KEY,
                    "and with a held item");
            helper.assertValueEqual(requests(helper, board(helper, boardPos)).size(), 2, "two requests");
            OwnerRecord revoked = OwnerRecord.of(owner);
            board(helper, boardPos).setOwner(revoked);
            NetworkGameTests.controllerEntity(helper, core).setOwner(revoked);
            device.setOwner(revoked);
        }).thenIdle(1).thenExecute(() -> {
            ServiceBlockEntity board = board(helper, boardPos);
            menu[0].post(guest, (ItemKey) DIAMOND.key(), 0);
            helper.assertValueEqual(BoardService.post(guest, board, 1), BoardService.POST_DENIED_KEY,
                    "the held item is refused");
            helper.assertValueEqual(requests(helper, board).size(), 2, "no request after the trust went");
        }).thenSucceed();
    }
}
