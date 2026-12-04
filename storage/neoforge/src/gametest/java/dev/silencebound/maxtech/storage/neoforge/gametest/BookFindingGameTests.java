package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.book.PreferencePayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBooks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Finding recipes in the Recipe Book (finding design): the search tags, the "all machines" switch, grouping by output
 * with the preferred machines first and the page that carries it; preferred machines set over the payload, checked on
 * the server and saved with the book. Layout as {@link BookTabGameTests}: a furnace faced by the interface.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookFindingGameTests {
    private static final String[] NAMES = {"book_find_view", "book_find_prefs", "book_find_signature"};
    /** In a batch of its own: it puts a reloaded file of books in place of the server's. */
    private static final String OLD_SAVE = "book_find_old_save";
    private static final WorkerType BLAST = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("blast_furnace")));
    private static final WorkerType STONECUTTER = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("stonecutter")));
    /** The test pack's copy of {@code minecraft:green_dye} (smelting cactus). */
    private static final ResourceLocation TWIN = ResourceLocation.fromNamespaceAndPath("maxtech_test",
            "green_dye_twin");

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], BookFindingGameTests::view);
        register(NAMES[1], BookFindingGameTests::prefs);
        register(NAMES[2], BookFindingGameTests::signature);
        register(OLD_SAVE, BookFindingGameTests::oldSave);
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
        Holder<TestEnvironmentDefinition<?>> alone = event.registerEnvironment(MaxtechStorage.id("book_find_save"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, alone, OLD_SAVE, MaxtechStorage.id("empty_16x12x16"), 400);
    }

    private static BookList.View query(String text) {
        return BookList.View.ALL.withQuery(text);
    }

    /** Whether one of {@code row}'s inputs is an item whose id contains {@code text}. */
    private static boolean takes(BookList.Row row, String text) {
        for (StoredKey<?> input : row.picked()) {
            if (input.key() instanceof ItemKey item
                    && BuiltInRegistries.ITEM.getKey(item.item()).getPath().contains(text)) {
                return true;
            }
        }
        return false;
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
                    // An input term matches part of an id, as in JEI: Create's crushed raw iron counts too.
                    for (BookList.Row row : raw) {
                        helper.assertTrue(takes(row, "raw_iron"), "every row takes raw iron: " + row.recipe());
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
                    // With Create its crushed raw iron's blasting can come first: the variants of one machine keep
                    // the order they came in.
                    helper.assertValueEqual(first.sources(), List.of(first.row().recipe().orElseThrow().getNamespace()),
                            "its source mod");

                    helper.assertTrue(!BookList.shown(network, query("<#iron_ores >iron_ingot")).isEmpty(),
                            "<#: a tag of an input");
                    helper.assertTrue(BookList.shown(network, query("<#c:ingots >iron_ingot")).isEmpty(),
                            "<#: no input of the furnace's iron ingots is an ingot");
                    helper.assertTrue(!BookList.shown(network, query(">#c:ingots <raw_iron")).isEmpty(),
                            ">#: a tag of an output");
                    helper.assertTrue(BookList.shown(network, query(">#c:ores <raw_iron")).isEmpty(),
                            ">#: an ingot is no ore");
                    List<BookList.Row> twin = BookList.shown(network, query("@maxtech_test"));
                    helper.assertValueEqual(twin.size(), 1, "@: the test pack's one furnace recipe");
                    helper.assertValueEqual(twin.getFirst().recipe(), Optional.of(TWIN), "@: its id");
                    helper.assertTrue(!BookList.shown(network, query("@furnace >green_dye")).isEmpty(),
                            "@: the machine's id");
                    helper.assertTrue(BookList.shown(network, query("@nosuchmod")).isEmpty(), "@: an unknown mod");
                    List<BookList.Row> spaced = BookList.shown(network,
                            query("machine:\"blast furnace\"").withAllMachines(true));
                    helper.assertTrue(!spaced.isEmpty(), "a machine by its id with spaces");
                    for (BookList.Row row : spaced) {
                        helper.assertValueEqual(row.worker(), BLAST, "only the blast furnace");
                    }

                    // The test pack's twin of minecraft:green_dye collapses with it into one variant.
                    var dye = BookList.groups(BookList.shown(network, query(">green_dye")), BookPreferences.NONE);
                    helper.assertValueEqual(dye.size(), 1, "one group: the green dye");
                    helper.assertValueEqual(dye.getFirst().variants().size(), 1, "the two furnace recipes are one");
                    helper.assertValueEqual(dye.getFirst().variants().getFirst().sources(),
                            List.of("maxtech_test", "minecraft"), "naming both sources");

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
                }).thenIdle(1).thenExecute(() -> {
                    // One page request per player and tick.
                    BookTabGameTests.open(helper, players[1], new ArrayList<>(), 82);
                    BookList.View dyeView = query(">green_dye").withGrouped(true);
                    DetectPayloads.Page dyePage = DetectPayloads.ask(new DetectPayloads.Ask(81, 0, dyeView),
                            players[0]);
                    helper.assertTrue(
                            dyePage != null && dyePage.entries().size() == 1
                                    && dyePage.entries().getFirst().sources()
                                            .equals(List.of("maxtech_test", "minecraft")),
                            "the grouped page sends the collapsed variant once");

                }).thenIdle(1).thenExecute(() -> {
                    NetworkState network = BookTabGameTests.network(helper);
                    // Everything every machine makes, grouped: the page stays within its entry and byte budgets.
                    BookList.View everything = BookList.View.START.withAllMachines(true);
                    DetectPayloads.Page big = DetectPayloads.ask(new DetectPayloads.Ask(81, 0, everything), players[0]);
                    if (big == null) {
                        throw new GameTestAssertException("no page of everything");
                    }
                    helper.assertTrue(big.groups().size() == BookList.GROUP_PAGE_SIZE, "a full page of groups");
                    int builds = BookList.indexBuilds();
                    helper.assertTrue(big.entries().size() <= DetectPayloads.MAX_GROUPED_ENTRIES,
                            "at most the grouped entry budget: " + big.entries().size());
                    RegistryFriendlyByteBuf sized = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    DetectPayloads.Page.CODEC.encode(sized, big);
                    helper.assertTrue(sized.writerIndex() <= DetectPayloads.MAX_PAGE_BYTES, "within the byte budget");
                    helper.assertTrue(DetectPayloads.ask(new DetectPayloads.Ask(82, 1, everything), players[1]) != null,
                            "the second page");
                    helper.assertValueEqual(BookList.indexBuilds(), builds, "paging reads the kept index");

                    // A recipe of a machine the network lacks may be switched on; it stays marked.
                    BookList.Row blast = BookList.shown(network, query("machine:blast_furnace").withAllMachines(true))
                            .getFirst();
                    helper.assertValueEqual(BookList.toggle(network, blast.bookId(), true),
                            DetectedRecipes.Toggle.ENABLED, "switched on");
                    helper.assertTrue(BookList.indexBuilds() == builds, "nothing rebuilt before it is asked");
                    BookList.Row held = null;
                    for (BookList.Row row : BookList.shown(network, query("machine:blast_furnace"))) {
                        if (row.bookId().equals(blast.bookId())) {
                            held = row;
                        }
                    }
                    helper.assertTrue(BookList.indexBuilds() > builds, "the book changed: indexed again");
                    helper.assertTrue(
                            held != null && held.inBook() && held.enabled() && held.reason() == DetectReason.NO_WORKER,
                            "in the book, on, marked no worker: " + held);
                }).thenSucceed();
    }

    /** A furnace row of {@code mod}'s recipe, the rest as given; the key placed in each input is its exact key. */
    private static BookList.Row row(String mod, Recipe.Mode mode, List<PatternInput> inputs,
            List<PatternOutput> outputs) {
        List<StoredKey<?>> picked = new ArrayList<>();
        for (PatternInput input : inputs) {
            picked.add(((PatternIngredient.Exact) input.ingredient()).key());
        }
        return new BookList.Row(UUID.randomUUID(), mode,
                Optional.of(ResourceLocation.fromNamespaceAndPath(mod, "green_dye")),
                Optional.of(ResourceLocation.withDefaultNamespace("smelting")), BookTabGameTests.FURNACES, inputs,
                picked, outputs, Recipe.Source.DETECTED, false, false, 0, null, true);
    }

    private static PatternInput input(StoredKey<?> key, long amount, Optional<Direction> face, boolean returned) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, face, returned);
    }

    /**
     * The real grouping signature ({@link BookList#groups}) on real rows: two mods' recipes that are the same collapse
     * into one variant naming both; one that differs in an input's amount, components, fluid, face or return, in the
     * mode or in the outputs stays a variant of its own.
     */
    private static void signature(GameTestHelper helper) {
        StoredKey<?> cactus = StorageKeys.of(ItemKey.of(Items.CACTUS));
        StoredKey<?> named = StorageKeys.of(ItemKey.of(Items.CACTUS,
                DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Spiky")).build()));
        StoredKey<?> water = StorageKeys.of(FluidKey.of(Fluids.WATER));
        StoredKey<?> dye = StorageKeys.of(ItemKey.of(Items.GREEN_DYE));
        List<PatternOutput> one = List.of(new PatternOutput(dye, 1, 1f));
        List<PatternInput> plain = List.of(input(cactus, 1, Optional.empty(), false));
        BookList.Row a = row("moda", Recipe.Mode.PROCESSING, plain, one);
        BookList.Row b = row("modb", Recipe.Mode.PROCESSING, List.of(input(cactus, 1, Optional.empty(), false)),
                List.of(new PatternOutput(dye, 1, 1f)));
        List<BookList.Row> apart = List.of(
                row("amount", Recipe.Mode.PROCESSING, List.of(input(cactus, 2, Optional.empty(), false)), one),
                row("components", Recipe.Mode.PROCESSING, List.of(input(named, 1, Optional.empty(), false)), one),
                row("fluid", Recipe.Mode.PROCESSING,
                        List.of(input(cactus, 1, Optional.empty(), false), input(water, 250, Optional.empty(), false)),
                        one),
                row("face", Recipe.Mode.PROCESSING, List.of(input(cactus, 1, Optional.of(Direction.UP), false)), one),
                row("returned", Recipe.Mode.PROCESSING, List.of(input(cactus, 1, Optional.empty(), true)), one),
                row("mode", Recipe.Mode.CRAFTING, plain, one),
                row("outputs", Recipe.Mode.PROCESSING, plain, List.of(new PatternOutput(dye, 2, 1f))));
        List<BookList.Row> rows = new ArrayList<>(List.of(a, b));
        rows.addAll(apart);
        var groups = BookList.groups(rows, BookPreferences.NONE);
        helper.assertValueEqual(groups.size(), 1, "one output, one group");
        var variants = groups.getFirst().variants();
        helper.assertValueEqual(variants.size(), 1 + apart.size(), "the same two collapse, the others stay apart");
        helper.assertValueEqual(variants.getFirst().sources(), List.of("moda", "modb"), "the collapsed one names both");
        for (int i = 0; i < apart.size(); i++) {
            helper.assertValueEqual(variants.get(i + 1).row(), apart.get(i), "apart: " + apart.get(i).recipe());
        }
        helper.succeed();
    }

    /**
     * A book saved before preferences existed (its entry without {@code preferences}) loads through the shard's saved
     * data type with its recipes and the default preferences, and the network's list reads it.
     */
    private static void oldSave(GameTestHelper helper) {
        BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    LibraryCoreBlockEntity core = BookTabGameTests.core(helper);
                    Recipe recipe = BookTabGameTests.manual(StorageKeys.of(ItemKey.of(Items.STICK)), 4, 0);
                    helper.assertValueEqual(core.add(recipe), RecipeBook.AddResult.ADDED, "a recipe in the book");
                    core.book()
                            .setPreferences(BookPreferences.NONE
                                    .with(BookPreferences.SMELTING, Optional.of(List.of(BookTabGameTests.FURNACES)))
                                    .orElseThrow());
                    UUID library = core.libraryId();
                    int index = RecipeBooks.shardOf(library);
                    MinecraftServer server = helper.getLevel().getServer();
                    CompoundTag saved = RecipeBooks.shard(server, index).save(new CompoundTag(),
                            helper.getLevel().registryAccess());
                    helper.assertTrue(strip(saved, "preferences") > 0, "the save had preferences to take out");

                    RecipeBooks.Shard loaded = RecipeBooks.shardType(index).factory().deserializer().apply(saved,
                            helper.getLevel().registryAccess());
                    helper.assertTrue(loaded != null && !loaded.keepsUnreadableFile(), "the old save loads");
                    SavedDataType.set(server.overworld().getDataStorage(), RecipeBooks.shardType(index), loaded);
                    RecipeBook book = core.book();
                    helper.assertTrue(loaded != null && book == loaded.books().get(library),
                            "the library reads the loaded book");
                    BookTabGameTests.is(helper, book.get(recipe.id()).orElse(null), recipe, "its recipe");
                    helper.assertTrue(book.preferences().isEmpty(), "no preferences: the defaults");
                    NetworkState network = BookTabGameTests.network(helper);
                    helper.assertValueEqual(BookList.preferences(network).rank(BookPreferences.SMELTING, BLAST), 0,
                            "the default smelting list");
                    boolean listed = false;
                    for (BookList.Row row : BookList.shown(network, BookList.View.START)) {
                        listed |= row.bookId().equals(recipe.id());
                    }
                    helper.assertTrue(listed, "the network's list shows it");
                }).thenSucceed();
    }

    /** Takes {@code key} out of every compound in {@code tag}; how many it took out. */
    private static int strip(Tag tag, String key) {
        int taken = 0;
        if (tag instanceof CompoundTag compound) {
            if (compound.contains(key)) {
                compound.remove(key);
                taken++;
            }
            for (String name : compound.getAllKeys()) {
                taken += strip(Objects.requireNonNull(compound.get(name)), key);
            }
        } else if (tag instanceof ListTag list) {
            for (Tag element : list) {
                taken += strip(element, key);
            }
        }
        return taken;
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
