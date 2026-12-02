package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.display.DisplayHeldUpdate;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayTopUpdate;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import dev.silencebound.maxtech.storage.display.top.TopStored;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The second batch of display styles: the top items list that feeds the icon grid and the table (what it holds, that it
 * sends only to viewers and only changes, that the table's move counting runs only while watched, and its packet), and
 * the per-kind bytes of a cell that feed the stacked bar.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayStylesGameTests {
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> SAND = StorageKeys.of(ItemKey.of(Items.SAND));
    private static final String[] NAMES = {"display_styles_top_items", "display_styles_top_rates",
            "display_styles_cell_kinds", "display_styles_tag_held"};

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(NAMES[0], StorageTestEnvironment.clearing(DisplayStylesGameTests::topItems));
        StorageTests.function(NAMES[1], StorageTestEnvironment.clearing(DisplayStylesGameTests::topRates));
        StorageTests.function(NAMES[2], StorageTestEnvironment.clearing(DisplayStylesGameTests::cellKinds));
        StorageTests.function(NAMES[3], StorageTestEnvironment.clearing(DisplayStylesGameTests::tagHeld));
    }

    private DisplayStylesGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("display_styles"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 600);
        }
    }

    /** A creative-powered network with a device at x 2 and a panel at x 3 showing the top items in {@code mode}. */
    private static DisplayPanelBlockEntity panel(GameTestHelper helper, DisplayMode mode) {
        helper.setBlock(NetworkGameTests.at(1), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(3), Direction.NORTH);
        DisplayGameTests.rowCables(helper, Direction.SOUTH, 2, 3);
        panel.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TOP_ITEMS).withMode(mode));
        return panel;
    }

    private static TopItems sent(DisplayPanelBlockEntity panel) {
        TopItems top = panel.worker().sentTop();
        if (top == null) {
            throw new GameTestAssertException("no list has reached the viewer yet");
        }
        return top;
    }

    private static List<Item> heldOf(DisplayPanelBlockEntity panel) {
        List<Item> held = panel.worker().sentHeld();
        if (held == null) {
            throw new GameTestAssertException("no held list has reached the viewer yet");
        }
        return held;
    }

    private static void insert(DisplayPanelBlockEntity panel, StoredKey<?> key, long amount) {
        NetworkGameTests.insert(panel.network(), key, amount);
    }

    /**
     * The list holds the items stored most, largest first; nobody watching means no pass over the totals and nothing
     * sent; a viewer gets the list, a change reaches them, an unchanged list is not sent again, and a viewer who left
     * gets nothing.
     */
    private static void topItems(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = panel(helper, DisplayMode.GRID);
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "top_viewer");
        long chunk = ChunkPos.asLong(helper.absolutePos(NetworkGameTests.at(3)));
        int[] sends = new int[1];
        helper.startSequence().thenWaitUntil(
                () -> helper.assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen runs"))
                .thenExecute(() -> {
                    insert(panel, DIRT, 300);
                    insert(panel, COBBLE, 500);
                    insert(panel, STONE, 100);
                }).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().topSends(), 0, "sends without a viewer");
                    helper.assertValueEqual(
                            TopStored.of(NetworkGameTests.state(helper, NetworkGameTests.at(2))).passes(), 0,
                            "passes without a viewer");
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> {
                    TopItems top = sent(panel);
                    helper.assertValueEqual(top.entries().size(), 3, "items listed");
                    helper.assertValueEqual(top.entries().get(0).item(), Items.COBBLESTONE, "largest");
                    helper.assertValueEqual(top.entries().get(0).count(), 500L, "its count");
                    helper.assertValueEqual(top.entries().get(1).item(), Items.DIRT, "second");
                    helper.assertValueEqual(top.entries().get(2).item(), Items.STONE, "third");
                    helper.assertValueEqual(top.entries().get(0).perMinute(), 0L, "no rate for the grid");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DisplayTopUpdate update = new DisplayTopUpdate(BlockPos.ZERO, -1, top);
                    DisplayTopUpdate.STREAM_CODEC.encode(buffer, update);
                    helper.assertValueEqual(DisplayTopUpdate.STREAM_CODEC.decode(buffer), update, "decoded update");
                    sends[0] = panel.worker().topSends();
                }).thenIdle(100).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().topSends(), sends[0], "an unchanged list is sent again");
                    insert(panel, SAND, 900);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(panel.worker().topSends() > sends[0], "the change reached the viewer");
                    helper.assertValueEqual(sent(panel).entries().get(0).item(), Items.SAND, "new leader");
                    sends[0] = panel.worker().topSends();
                    DisplayViewers.unwatch(helper.getLevel(), viewer, chunk);
                }).thenExecute(() -> insert(panel, DIRT, 5000)).thenIdle(100).thenExecute(() -> helper
                        .assertValueEqual(panel.worker().topSends(), sends[0], "sends after the viewer left"))
                .thenSucceed();
    }

    /**
     * A tag count sends the tag's members the network holds to a viewer, only when a member goes to or from zero (more
     * of a held one changes nothing sent), never without a viewer, and never an item outside the tag.
     */
    private static void tagHeld(GameTestHelper helper) {
        helper.setBlock(NetworkGameTests.at(1), CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get());
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(3), Direction.NORTH);
        DisplayGameTests.rowCables(helper, Direction.SOUTH, 2, 3);
        panel.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TAG_COUNT).withTag(ItemTags.PLANKS));
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "held_viewer");
        long chunk = ChunkPos.asLong(helper.absolutePos(NetworkGameTests.at(3)));
        int[] sends = new int[1];
        helper.startSequence().thenWaitUntil(
                () -> helper.assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen runs"))
                .thenExecute(() -> {
                    insert(panel, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 10);
                    insert(panel, DIRT, 5);
                }).thenIdle(40).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().heldSends(), 0, "sends without a viewer");
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> {
                    List<Item> held = heldOf(panel);
                    helper.assertValueEqual(held, List.of(Items.OAK_PLANKS), "only the tag's held member");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DisplayHeldUpdate update = new DisplayHeldUpdate(BlockPos.ZERO, -1, held);
                    DisplayHeldUpdate.STREAM_CODEC.encode(buffer, update);
                    helper.assertValueEqual(DisplayHeldUpdate.STREAM_CODEC.decode(buffer), update, "decoded update");
                    sends[0] = panel.worker().heldSends();
                }).thenExecute(() -> insert(panel, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 500)).thenIdle(60)
                .thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().heldSends(), sends[0], "more of a held member is sent");
                    insert(panel, StorageKeys.of(ItemKey.of(Items.BIRCH_PLANKS)), 1);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(panel.worker().heldSends() > sends[0], "a new member reached the viewer");
                    helper.assertValueEqual(heldOf(panel).size(), 2, "both members");
                }).thenSucceed();
    }

    /**
     * The table counts item moves only while someone watches: the lease starts with the first viewer and ends when the
     * last leaves; a grid never starts it. Items stored while watched show as a positive rate.
     */
    private static void topRates(GameTestHelper helper) {
        DisplayPanelBlockEntity panel = panel(helper, DisplayMode.TABLE);
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "rates_viewer");
        long chunk = ChunkPos.asLong(helper.absolutePos(NetworkGameTests.at(3)));
        helper.startSequence().thenWaitUntil(
                () -> helper.assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen runs"))
                .thenExecute(() -> {
                    insert(panel, COBBLE, 10);
                    helper.assertTrue(!panel.worker().ratesLeased(), "counting moves with nobody watching");
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> helper.assertTrue(panel.worker().ratesLeased(), "counting starts when watched"))
                .thenExecute(() -> insert(panel, COBBLE, 600)).thenWaitUntil(() -> {
                    TopItems top = panel.worker().sentTop();
                    helper.assertTrue(top != null && !top.entries().isEmpty() && top.entries().get(0).perMinute() > 0,
                            "a stored item shows a rate");
                }).thenExecute(() -> DisplayViewers.unwatch(helper.getLevel(), viewer, chunk)).thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(!panel.worker().ratesLeased(), "counting stops when nobody watches");
                    panel.applyToWall(panel.settings().withMode(DisplayMode.GRID));
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenIdle(60).thenExecute(() -> {
                    helper.assertTrue(!panel.worker().ratesLeased(), "the grid counts moves");
                    DisplayViewers.unwatch(helper.getLevel(), viewer, chunk);
                }).thenSucceed();
    }

    /** A cell reports what its fluids use apart from the rest; a rolled-back store leaves the split unchanged. */
    private static void cellKinds(GameTestHelper helper) {
        CellStorage storage = new CellStorage();
        CellData fluidData = CellData.of(CellContent.FLUID_TYPE.id(),
                Collections.nCopies(1, CellContent.MEMORY_MODULE_1.get()));
        CellInventory fluid = storage.mount(storage.newId(), CellContent.FLUID_TYPE.get(), CellCasing.SMALL, fluidData,
                () -> {
                });
        CellData itemData = CellData.of(CellContent.ITEM_TYPE.id(),
                Collections.nCopies(1, CellContent.MEMORY_MODULE_1.get()));
        CellInventory items = storage.mount(storage.newId(), CellContent.ITEM_TYPE.get(), CellCasing.SMALL, itemData,
                () -> {
                });
        if (fluid == null || items == null) {
            throw new GameTestAssertException("cells not mounted");
        }
        helper.assertValueEqual(fluid.fluidBytes(), 0L, "empty fluid cell");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertTrue(fluid.insert(StorageKeys.of(FluidKey.of(Fluids.WATER)), 5000, transaction) > 0,
                    "water stored");
            helper.assertTrue(fluid.fluidBytes() > 0, "fluid bytes while open");
            // Not committed: rolled back.
        }
        helper.assertValueEqual(fluid.fluidBytes(), 0L, "fluid bytes after the rollback");
        helper.assertValueEqual(fluid.usedBytes(), 0L, "used bytes after the rollback");
        try (Transaction transaction = Transaction.openRoot()) {
            fluid.insert(StorageKeys.of(FluidKey.of(Fluids.WATER)), 5000, transaction);
            items.insert(COBBLE, 100, transaction);
            transaction.commit();
        }
        helper.assertTrue(fluid.fluidBytes() > 0, "fluid bytes after the commit");
        helper.assertValueEqual(fluid.fluidBytes(), fluid.usedBytes(), "a fluid cell's bytes are all fluid");
        helper.assertTrue(items.usedBytes() > 0, "item bytes");
        helper.assertValueEqual(items.fluidBytes(), 0L, "an item cell has no fluid bytes");
        helper.assertValueEqual(items.keptBytes(), 0L, "nothing kept");
        helper.succeed();
    }
}
