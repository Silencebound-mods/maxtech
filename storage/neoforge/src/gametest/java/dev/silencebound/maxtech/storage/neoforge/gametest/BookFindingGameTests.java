package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.book.PreferencePayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBooks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Finding recipes in the Recipe Book (finding design): the search tags, the "all machines" switch, grouping by output
 * with the preferred machines first and the page that carries it; preferred machines set over the payload, checked on
 * the server and saved with the book. Layout as {@link BookTabGameTests}: a furnace faced by the interface.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookFindingGameTests {
    private static final String[] NAMES = {"book_find_view", "book_find_prefs"};
    private static final WorkerType BLAST = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("blast_furnace")));
    private static final WorkerType STONECUTTER = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("stonecutter")));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], BookFindingGameTests::view);
        register(NAMES[1], BookFindingGameTests::prefs);
    }

    private BookFindingGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("book_find"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static BookList.View query(String text) {
        return BookList.View.ALL.withQuery(text);
    }

    /**
     * Search tags pick outputs, inputs, machines, mods and tags; without "all machines" only the furnace the interface
     * faces lists recipes, with it the blast furnace too, greyed; grouped, the iron ingot is one entry whose preferred
     * machine comes first, and the grouped page survives its codec with inputs for the tooltip.
     */
    private static void view(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    NetworkState network = BookTabGameTests.network(helper);
                    List<BookList.Row> raw = BookList.shown(network, query(">iron_ingot <raw_iron"));
                    helper.assertTrue(!raw.isEmpty(), "smelting raw iron found");
                    for (BookList.Row row : raw) {
                        helper.assertTrue(row.recipe().map(id -> id.getPath().contains("raw_iron")).orElse(false),
                                "every row takes raw iron: " + row.recipe());
                    }
                    helper.assertTrue(BookList.shown(network, query("<iron_ingot >raw_iron")).isEmpty(),
                            "nothing smelts an ingot into raw iron");
                    helper.assertValueEqual(BookList.shown(network, query("out:iron_ingot in:raw_iron")).size(),
                            raw.size(), "the long forms find the same");
                    helper.assertValueEqual(BookList.shown(network, query("@minecraft >iron_ingot <raw_iron")).size(),
                            raw.size(), "every one is a minecraft recipe");
                    helper.assertTrue(!BookList.shown(network, query("#c:ingots <raw_iron")).isEmpty(),
                            "the output's c:ingots tag");
                    helper.assertTrue(BookList.shown(network, query("machine:blast")).isEmpty(),
                            "no blast furnace on the network");
                    List<BookList.Row> blasting = BookList.shown(network,
                            query("machine:blast_furnace").withAllMachines(true));
                    helper.assertTrue(!blasting.isEmpty(), "all machines lists the blast furnace");
                    for (BookList.Row row : blasting) {
                        helper.assertValueEqual(row.reason(), DetectReason.NO_WORKER, "greyed, no worker");
                    }

                    List<BookList.Row> both = BookList.shown(network,
                            query(">iron_ingot <raw_iron").withAllMachines(true));
                    var groups = BookList.groups(both, BookPreferences.NONE);
                    helper.assertValueEqual(groups.size(), 1, "one group: the iron ingot");
                    var first = groups.getFirst().variants().getFirst();
                    helper.assertValueEqual(first.row().worker(), BLAST, "the blast furnace is preferred");
                    helper.assertValueEqual(first.rank(), 0, "first in the smelting list");
                    helper.assertValueEqual(first.sources(), List.of("minecraft"), "its source mod");

                    BookTabGameTests.open(helper, players[0], sent, 81);
                    DetectPayloads.Page page = DetectPayloads.ask(
                            new DetectPayloads.Ask(81, 0,
                                    query(">iron_ingot <raw_iron").withAllMachines(true).withGrouped(true)),
                            players[0]);
                    if (page == null) {
                        throw new GameTestAssertException("no grouped page");
                    }
                    helper.assertValueEqual(page.total(), 1, "one group in all");
                    helper.assertValueEqual(page.groups().size(), 1, "one group on the page");
                    helper.assertValueEqual(page.groups().getFirst().shown(), page.entries().size(),
                            "the group's variants are the entries");
                    helper.assertValueEqual(page.entries().getFirst().rank(), 0, "the preferred one first");
                    helper.assertValueEqual(page.row(0), page.entries(), "row 0 is the group's variants");
                    helper.assertValueEqual(page.row(1), List.of(), "nothing past the last group");
                    helper.assertTrue(!page.entries().getFirst().inputs().isEmpty(), "inputs for the tooltip");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DetectPayloads.Page.CODEC.encode(buffer, page);
                    helper.assertValueEqual(DetectPayloads.Page.CODEC.decode(buffer), page, "the same page");
                }).thenSucceed();
    }

    /**
     * The owner sets the smelting list and it is saved with the book; a view-only player, an unknown category, a
     * machine of another category, a second change in one tick and a too long list are refused; a reset brings the
     * default back.
     */
    private static void prefs(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> toOwner = new ArrayList<>();
        List<CustomPacketPayload> toViewer = new ArrayList<>();
        WorkerType furnace = BookTabGameTests.FURNACES;
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], toOwner, 91);
                    PreferencePayloads.Lists lists = PreferencePayloads.ask(new PreferencePayloads.Ask(91), players[0]);
                    if (lists == null) {
                        throw new GameTestAssertException("no lists for the owner");
                    }
                    helper.assertTrue(lists.canEdit(), "the owner may change them");
                    PreferencePayloads.Category smelting = lists.categories().stream()
                            .filter(category -> category.id().equals(BookPreferences.SMELTING)).findFirst()
                            .orElseThrow(() -> new GameTestAssertException("no smelting category"));
                    helper.assertValueEqual(smelting.order(), List.of(BLAST, furnace), "the default list");
                    helper.assertTrue(PreferencePayloads.set(new PreferencePayloads.Change(91, BookPreferences.SMELTING,
                            Optional.of(List.of(furnace, BLAST))), players[0]), "the owner sets the list");
                    helper.assertFalse(PreferencePayloads.set(
                            new PreferencePayloads.Change(91, BookPreferences.SMELTING, Optional.of(List.of(BLAST))),
                            players[0]), "a second change in one tick");
                    helper.assertValueEqual(book(helper).preferences().list(BookPreferences.SMELTING),
                            List.of(furnace, BLAST), "set");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertFalse(PreferencePayloads.set(new PreferencePayloads.Change(91,
                            ResourceLocation.fromNamespaceAndPath("pack", "nothing"), Optional.of(List.of())),
                            players[0]), "an unknown category");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertFalse(PreferencePayloads.set(new PreferencePayloads.Change(91,
                            BookPreferences.SMELTING, Optional.of(List.of(STONECUTTER))), players[0]),
                            "a machine of another category");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertFalse(
                            PreferencePayloads.set(new PreferencePayloads.Change(91, BookPreferences.SMELTING,
                                    Optional.of(List.of(WorkerType.crafter()))), players[0]),
                            "the Crafter is no machine");
                }).thenIdle(1).thenExecute(() -> {
                    List<WorkerType> tooLong = new ArrayList<>();
                    for (int i = 0; i <= BookPreferences.MAX_LIST; i++) {
                        tooLong.add(i % 2 == 0 ? furnace : BLAST);
                    }
                    helper.assertFalse(PreferencePayloads.set(
                            new PreferencePayloads.Change(91, BookPreferences.SMELTING, Optional.of(tooLong)),
                            players[0]), "a too long list");
                    BookTabGameTests.open(helper, players[1], toViewer, 92);
                    helper.assertFalse(PreferencePayloads.set(
                            new PreferencePayloads.Change(92, BookPreferences.SMELTING, Optional.of(List.of(BLAST))),
                            players[1]), "the viewer's change");
                    PreferencePayloads.Lists seen = PreferencePayloads.ask(new PreferencePayloads.Ask(92), players[1]);
                    helper.assertTrue(seen != null && !seen.canEdit(), "the viewer sees them, view only");
                    helper.assertValueEqual(book(helper).preferences().list(BookPreferences.SMELTING),
                            List.of(furnace, BLAST), "unchanged by the refused ones");

                    UUID library = BookTabGameTests.core(helper).libraryId();
                    int index = RecipeBooks.shardOf(library);
                    RegistryOps<Tag> ops = helper.getLevel().registryAccess()
                            .createSerializationContext(NbtOps.INSTANCE);
                    Tag saved = RecipeBooks.shardType(index).codec()
                            .encodeStart(ops, RecipeBooks.shard(helper.getLevel().getServer(), index)).getOrThrow();
                    RecipeBook loaded = RecipeBooks.shardType(index).codec().parse(ops, saved).getOrThrow().books()
                            .get(library);
                    helper.assertTrue(loaded != null
                            && loaded.preferences().list(BookPreferences.SMELTING).equals(List.of(furnace, BLAST)),
                            "saved and loaded with the book");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertTrue(PreferencePayloads.set(
                            new PreferencePayloads.Change(91, BookPreferences.SMELTING, Optional.empty()), players[0]),
                            "reset");
                    helper.assertTrue(book(helper).preferences().isEmpty(), "back to the default");
                }).thenSucceed();
    }

    private static RecipeBook book(GameTestHelper helper) {
        return BookTabGameTests.core(helper).book();
    }
}
