package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book tab's server side (batch C): one list of manual and detected recipes, filtered, sorted, limited to a
 * worker and searched; the payload handlers check the menu, the rate per kind (a toggle in the tick of an ask goes
 * through), access (view-only players see but change nothing) and ranges; a full book refuses enabling; detection is
 * read once per network until something changes; pages survive their codec. Layout: a powered, secured controller at x
 * = 1, a terminal at x = 2, the library core at x = 3 with a shelf south of it, an interface at x = 4 and a furnace at
 * x = 5.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookTabGameTests {
    private static final String[] NAMES = {"book_tab_list", "book_tab_handlers", "book_tab_full", "book_tab_payload"};
    private static final StoredKey<ItemKey> PLANKS = item(Items.OAK_PLANKS);
    private static final StoredKey<ItemKey> STICK = item(Items.STICK);
    private static final StoredKey<ItemKey> TORCH = item(Items.TORCH);
    private static final ResourceLocation RAW_SMELTING = ResourceLocation
            .withDefaultNamespace("iron_ingot_from_smelting_raw_iron");
    private static final WorkerType FURNACES = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("furnace")));
    private static final UUID RAW = DetectedRecipe.bookId(RAW_SMELTING, FURNACES);
    private static final BlockPos TERMINAL = NetworkGameTests.at(2);
    private static final BlockPos CORE = NetworkGameTests.at(3);
    private static final BlockPos IFACE = NetworkGameTests.at(4);
    private static final BlockPos FACED = NetworkGameTests.at(5);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], BookTabGameTests::list);
        register(NAMES[1], BookTabGameTests::handlers);
        register(NAMES[2], BookTabGameTests::full);
        register(NAMES[3], BookTabGameTests::payload);
    }

    private BookTabGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("book_tab"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /** Like {@code assertValueEqual}, but a null result fails the test instead of the server. */
    private static void is(GameTestHelper helper, @Nullable Object actual, Object expected, String what) {
        helper.assertTrue(Objects.equals(actual, expected), what + ": " + actual);
    }

    private static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** Owner and a view-only player on a secured network with a terminal, a library, an interface and a furnace. */
    private static ServerPlayer[] setUp(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "book_owner");
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "book_viewer");
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.controllerEntity(helper, controller).setOwner(OwnerRecord.of(owner));
        ControllerClusterGameTests.expansion(helper, controller.above(), ExpansionContent.SECURITY_MODULE);
        NetworkGameTests.controllerEntity(helper, controller).setSecurity(SecuritySettings.DEFAULT
                .withPlayer(viewer.getUUID(), viewer.getGameProfile().getName(), AccessLevel.VIEW));
        helper.setBlock(TERMINAL, TerminalContent.TERMINAL.get());
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FACED, Blocks.FURNACE);
        BlockPos at = helper.absolutePos(TERMINAL);
        for (ServerPlayer player : List.of(owner, viewer)) {
            player.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        }
        return new ServerPlayer[]{owner, viewer};
    }

    /** Waits until the library serves the network with memory ({@code memory}) and the interface saw the furnace. */
    private static void ready(GameTestHelper helper, Item memory) {
        LibraryCoreBlockEntity core = core(helper);
        helper.assertTrue(core.formed() && core.inCharge(), "the library serves the network");
        if (core.capacity() == 0) {
            GameTestHelpers.getBlockEntity(helper, CORE.south(), LibraryShelfBlockEntity.class)
                    .insert(new ItemStack(memory));
        }
        helper.assertTrue(core.capacity() > 0, "memory counted");
        helper.assertTrue(network(helper).recipes().facedBlocks().contains(Blocks.FURNACE), "the interface looked");
        helper.assertTrue(network(helper) == GameTestHelpers.getBlockEntity(helper, TERMINAL, TerminalBlockEntity.class)
                .deviceLink().network(), "one network");
    }

    private static LibraryCoreBlockEntity core(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, CORE, LibraryCoreBlockEntity.class);
    }

    private static NetworkState network(GameTestHelper helper) {
        NetworkState network = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class).deviceLink()
                .network();
        if (network == null) {
            throw new GameTestAssertException("the interface is in no network");
        }
        return network;
    }

    /** A Crafter recipe making {@code amount} of {@code output} from planks, at {@code priority}. */
    private static Recipe manual(StoredKey<ItemKey> output, long amount, int priority) {
        return new Recipe(UUID.randomUUID(), Recipe.Mode.CRAFTING,
                List.of(new PatternInput(new PatternIngredient.Exact(PLANKS), 1, Optional.empty(), false)),
                List.of(PLANKS), List.of(new PatternOutput(output, amount, 1f)), Optional.empty(), Optional.empty(),
                WorkerType.crafter(), priority, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
    }

    private static TerminalMenu open(GameTestHelper helper, ServerPlayer player, List<CustomPacketPayload> sent,
            int containerId) {
        TerminalMenu menu = TerminalMenu.server(containerId, player.getInventory(),
                GameTestHelpers.getBlockEntity(helper, TERMINAL, TerminalBlockEntity.class), update -> {
                }, sent::add);
        player.containerMenu = menu;
        return menu;
    }

    private static List<BookList.Row> all(NetworkState network, BookList.View view) {
        List<BookList.Row> rows = new ArrayList<>();
        BookList.Page first = BookList.page(network, 0, view);
        for (int page = 0; page < first.pages(); page++) {
            rows.addAll(BookList.page(network, page, view).rows());
        }
        return rows;
    }

    private static BookList.View view(String query, BookList.Filter filter, BookList.Sort sort,
            Optional<WorkerType> worker) {
        return new BookList.View(query, filter, sort, worker);
    }

    /**
     * Manual and detected recipes share one list; the enabled and detected filters, the worker filter, the priority
     * sort and the search pick the right rows; detection is not read again between requests.
     */
    private static void list(GameTestHelper helper) {
        setUp(helper);
        helper.startSequence().thenWaitUntil(() -> ready(helper, LibraryContent.MEMORY_4.get())).thenExecute(() -> {
            NetworkState network = network(helper);
            Recipe sticks = manual(STICK, 4, 0);
            Recipe torches = manual(TORCH, 1, 5);
            helper.assertValueEqual(core(helper).add(sticks), RecipeBook.AddResult.ADDED, "sticks added");
            helper.assertValueEqual(core(helper).add(torches), RecipeBook.AddResult.ADDED, "torches added");
            DetectedRecipes.rows(network);
            int builds = DetectedRecipes.builds();
            List<BookList.Row> rows = all(network, BookList.View.ALL);
            helper.assertValueEqual(DetectedRecipes.builds(), builds, "detection kept between requests");
            helper.assertTrue(rows.size() > 2, "manual and detected rows: " + rows.size());
            helper.assertTrue(rows.stream().anyMatch(row -> row.bookId().equals(RAW) && !row.inBook()),
                    "the furnace's recipe, greyed");
            helper.assertTrue(rows.stream().anyMatch(
                    row -> row.bookId().equals(sticks.id()) && row.enabled() && row.source() == Recipe.Source.MANUAL),
                    "the manual recipe, enabled");
            List<BookList.Row> enabled = all(network,
                    view("", BookList.Filter.ENABLED, BookList.Sort.NAME, Optional.empty()));
            helper.assertValueEqual(enabled.size(), 2, "only the two enabled recipes");
            List<BookList.Row> detected = all(network,
                    view("", BookList.Filter.DETECTED, BookList.Sort.NAME, Optional.empty()));
            helper.assertValueEqual(detected.size(), rows.size() - 2, "every detected recipe, no manual one");
            List<BookList.Row> crafter = all(network,
                    view("", BookList.Filter.ALL, BookList.Sort.PRIORITY, Optional.of(WorkerType.crafter())));
            helper.assertValueEqual(crafter.size(), 2, "only Crafter recipes");
            helper.assertValueEqual(crafter.getFirst().bookId(), torches.id(), "highest priority first");
            List<BookList.Row> found = all(network,
                    view("STICK", BookList.Filter.ALL, BookList.Sort.NAME, Optional.empty()));
            helper.assertTrue(found.stream().anyMatch(row -> row.bookId().equals(sticks.id())), "search finds it");
            helper.assertTrue(found.size() < rows.size(), "search narrows the list");
            helper.assertValueEqual(
                    BookList.page(network, 0,
                            view("", BookList.Filter.ALL, BookList.Sort.NAME,
                                    Optional.of(new WorkerType.Machine(new WorkerType.Target.Group("none")))))
                            .total(),
                    0, "a worker with no recipes lists none");
        }).thenSucceed();
    }

    /**
     * The handlers answer only the open menu, let a toggle through in the tick of an ask but not a second toggle,
     * refuse a view-only player's changes and an out-of-range priority, and switch a manual recipe off in place.
     */
    private static void handlers(GameTestHelper helper) {
        ServerPlayer[] players = setUp(helper);
        List<CustomPacketPayload> toOwner = new ArrayList<>();
        List<CustomPacketPayload> toViewer = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> ready(helper, LibraryContent.MEMORY_4.get())).thenExecute(() -> {
            Recipe sticks = manual(STICK, 4, 0);
            core(helper).add(sticks);
            TerminalMenu mine = open(helper, players[0], toOwner, 61);
            BookList.View all = BookList.View.ALL;
            helper.assertTrue(DetectPayloads.ask(new DetectPayloads.Ask(62, 0, all), players[0]) == null,
                    "another container's ask finds no session");
            DetectPayloads.Page page = DetectPayloads.ask(new DetectPayloads.Ask(61, 0, all), players[0]);
            if (page == null) {
                throw new GameTestAssertException("no page for the owner");
            }
            helper.assertTrue(page.canEdit(), "the owner's page, editable");
            helper.assertValueEqual(page.library().state(), BookList.State.READY, "the book takes changes");
            is(helper, DetectPayloads.toggle(new DetectPayloads.Toggle(61, RAW, true, 0, all), players[0]),
                    DetectedRecipes.Toggle.ENABLED, "a toggle in the tick of the ask goes through");
            helper.assertTrue(core(helper).book().get(RAW).isPresent(), "in the book");
            helper.assertTrue(toOwner.stream().anyMatch(sent -> sent instanceof DetectPayloads.Toggled),
                    "the result was sent");
            helper.assertTrue(DetectPayloads.toggle(new DetectPayloads.Toggle(61, sticks.id(), false, 0, all),
                    players[0]) == null, "a second toggle in one tick is dropped");
            helper.assertFalse(DetectPayloads.priority(new DetectPayloads.Priority(61, RAW, 1000, 0, all), players[0]),
                    "a priority past 999");
            helper.assertValueEqual(core(helper).book().get(RAW).orElseThrow().priority(), 0, "unchanged");
            helper.assertTrue(mine.containerId == 61, "the owner's menu");
        }).thenIdle(1).thenExecute(() -> {
            BookList.View all = BookList.View.ALL;
            Recipe sticks = null;
            for (Recipe held : core(helper).book().recipes()) {
                if (held.source() == Recipe.Source.MANUAL) {
                    sticks = held;
                }
            }
            if (sticks == null) {
                throw new GameTestAssertException("the manual recipe is gone");
            }
            helper.assertTrue(DetectPayloads.priority(new DetectPayloads.Priority(61, RAW, -7, 0, all), players[0]),
                    "a priority in range");
            helper.assertValueEqual(core(helper).book().get(RAW).orElseThrow().priority(), -7, "set");
            is(helper, DetectPayloads.toggle(new DetectPayloads.Toggle(61, sticks.id(), false, 0, all), players[0]),
                    DetectedRecipes.Toggle.DISABLED, "the manual recipe switched off");
            helper.assertTrue(core(helper).book().get(sticks.id()).map(held -> !held.enabled()).orElse(false),
                    "kept in the book, off");

            open(helper, players[1], toViewer, 71);
            DetectPayloads.Page seen = DetectPayloads.ask(new DetectPayloads.Ask(71, 0, all), players[1]);
            helper.assertTrue(seen != null && !seen.canEdit(), "the viewer sees the list, view only");
            helper.assertTrue(
                    DetectPayloads.toggle(new DetectPayloads.Toggle(71, RAW, false, 0, all), players[1]) == null,
                    "the viewer's toggle is refused");
            helper.assertTrue(core(helper).book().get(RAW).isPresent(), "still in the book");
            helper.assertFalse(DetectPayloads.priority(new DetectPayloads.Priority(71, RAW, 3, 0, all), players[1]),
                    "the viewer's priority is refused");
            helper.assertValueEqual(core(helper).book().get(RAW).orElseThrow().priority(), -7, "unchanged");
        }).thenSucceed();
    }

    /** A book at its capacity refuses enabling a detected recipe, and the page says it is full. */
    private static void full(GameTestHelper helper) {
        ServerPlayer[] players = setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> ready(helper, LibraryContent.MEMORY_1.get())).thenExecute(() -> {
            int capacity = core(helper).capacity();
            for (int i = 0; i < capacity; i++) {
                helper.assertValueEqual(core(helper).add(manual(STICK, 1 + i, 0)), RecipeBook.AddResult.ADDED,
                        "filled");
            }
            open(helper, players[0], sent, 81);
            BookList.View all = BookList.View.ALL;
            is(helper, DetectPayloads.toggle(new DetectPayloads.Toggle(81, RAW, true, 0, all), players[0]),
                    DetectedRecipes.Toggle.FULL, "a full book refuses");
            helper.assertTrue(core(helper).book().get(RAW).isEmpty(), "not added");
            DetectPayloads.Page page = null;
            for (CustomPacketPayload payload : sent) {
                if (payload instanceof DetectPayloads.Page answer) {
                    page = answer;
                }
            }
            if (page == null) {
                throw new GameTestAssertException("the page did not come again");
            }
            helper.assertValueEqual(page.library(), new BookList.Library(BookList.State.FULL, capacity, capacity),
                    "the page says full");
        }).thenSucceed();
    }

    /** A page and the client's requests go through their codecs and back unchanged. */
    private static void payload(GameTestHelper helper) {
        ServerPlayer[] players = setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> ready(helper, LibraryContent.MEMORY_4.get())).thenExecute(() -> {
            core(helper).add(manual(STICK, 4, 3));
            open(helper, players[0], sent, 91);
            BookList.View view = view("iron", BookList.Filter.ALL, BookList.Sort.WORKER, Optional.of(FURNACES));
            DetectPayloads.Page page = DetectPayloads.ask(new DetectPayloads.Ask(91, 0, view), players[0]);
            helper.assertTrue(page != null && !page.entries().isEmpty(), "a page with rows");
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            DetectPayloads.Page.CODEC.encode(buffer, page);
            helper.assertValueEqual(DetectPayloads.Page.CODEC.decode(buffer), page, "the same page");
            DetectPayloads.Ask ask = new DetectPayloads.Ask(91, 2, view);
            DetectPayloads.Ask.CODEC.encode(buffer, ask);
            helper.assertValueEqual(DetectPayloads.Ask.CODEC.decode(buffer), ask, "the same ask");
            DetectPayloads.Toggle toggle = new DetectPayloads.Toggle(91, RAW, true, 1, view);
            DetectPayloads.Toggle.CODEC.encode(buffer, toggle);
            helper.assertValueEqual(DetectPayloads.Toggle.CODEC.decode(buffer), toggle, "the same toggle");
            DetectPayloads.Priority priority = new DetectPayloads.Priority(91, RAW, -999, 0, BookList.View.ALL);
            DetectPayloads.Priority.CODEC.encode(buffer, priority);
            helper.assertValueEqual(DetectPayloads.Priority.CODEC.decode(buffer), priority, "the same priority");
            buffer.release();
        }).thenSucceed();
    }
}
