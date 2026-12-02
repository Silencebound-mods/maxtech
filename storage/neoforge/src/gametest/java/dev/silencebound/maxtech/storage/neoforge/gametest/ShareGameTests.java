package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.share.LibraryCoreMenu;
import dev.silencebound.maxtech.storage.crafting.share.RecipeData;
import dev.silencebound.maxtech.storage.crafting.share.RecipeDataItem;
import dev.silencebound.maxtech.storage.crafting.share.RecipeDataRef;
import dev.silencebound.maxtech.storage.crafting.share.RecipeDataStore;
import dev.silencebound.maxtech.storage.crafting.share.RecipeShare;
import dev.silencebound.maxtech.storage.crafting.share.ShareContent;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Sharing recipes (batch D, commit 2): the Recipe Book tab's selection (one recipe, all a view shows, detected recipes
 * left out), "Copy selected" and "Import" at the library core's menu (round trip with switches and priorities,
 * duplicates skipped, a full book giving a partial import, view-only players refused) and the recipe data's codecs
 * refusing oversize or malformed data. Layout as {@link BookTabGameTests}.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ShareGameTests {
    private static final String[] NAMES = {"share_round_trip", "share_duplicates", "share_full", "share_refused",
            "share_view_only", "share_select_all", "share_large", "share_missing", "share_entries", "share_slot",
            "share_slot_closed"};
    private static final StoredKey<ItemKey> PLANKS = item(Items.OAK_PLANKS);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], ShareGameTests::roundTrip);
        register(NAMES[1], ShareGameTests::duplicates);
        register(NAMES[2], ShareGameTests::full);
        register(NAMES[3], ShareGameTests::refused);
        register(NAMES[4], ShareGameTests::viewOnly);
        register(NAMES[5], ShareGameTests::selectAll);
        register(NAMES[6], ShareGameTests::large);
        register(NAMES[7], ShareGameTests::missing);
        register(NAMES[8], ShareGameTests::entries);
        register(NAMES[9], ShareGameTests::slot);
        register(NAMES[10], ShareGameTests::slotClosed);
    }

    private ShareGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("share"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** A furnace recipe making {@code output} from planks, as {@code source}, switched {@code enabled}. */
    private static Recipe recipe(Item output, int priority, boolean enabled, Recipe.Source source) {
        return new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(PLANKS), 1, Optional.empty(), false)),
                List.of(PLANKS), List.of(new PatternOutput(item(output), 1, 1f)), Optional.empty(), Optional.empty(),
                BookTabGameTests.FURNACES, priority, enabled, source, Recipe.Substitutes.NONE, Map.of());
    }

    private static RecipeDataStore store(GameTestHelper helper) {
        return RecipeDataStore.get(helper.getLevel().getServer());
    }

    /** A Recipe Data item whose new entry holds {@code recipes}. */
    private static ItemStack dataItem(GameTestHelper helper, List<Recipe> recipes) {
        ItemStack stack = new ItemStack(ShareContent.RECIPE_DATA.get());
        UUID id = UUID.randomUUID();
        store(helper).write(id, new RecipeData(recipes));
        RecipeDataItem.write(stack, new RecipeDataRef(id, recipes.size(), List.of()));
        return stack;
    }

    /** The recipes {@code stack}'s entry holds; empty for a blank item or a missing entry. */
    private static RecipeData entry(GameTestHelper helper, ItemStack stack) {
        return RecipeDataItem.ref(stack).flatMap(ref -> store(helper).peek(ref.id())).orElse(RecipeData.EMPTY);
    }

    private static UUID refId(ItemStack stack) {
        return RecipeDataItem.ref(stack).map(RecipeDataRef::id)
                .orElseThrow(() -> new GameTestAssertException("no entry id on the item"));
    }

    private static LibraryCoreMenu coreMenu(GameTestHelper helper, ServerPlayer player, int id, ItemStack data) {
        LibraryCoreMenu menu = LibraryCoreMenu.server(id, player.getInventory(), BookTabGameTests.core(helper));
        menu.dataSlot().set(data);
        player.containerMenu = menu;
        menu.broadcastChanges();
        return menu;
    }

    private static RecipeShare.Result press(LibraryCoreMenu menu, ServerPlayer player, int button) {
        menu.clickMenuButton(player, button);
        return menu.lastResult();
    }

    private static void select(GameTestHelper helper, ServerPlayer player, int containerId, Recipe recipe) {
        BookTabGameTests.is(helper,
                DetectPayloads.select(
                        new DetectPayloads.Select(containerId, Optional.of(recipe.id()), true, 0, BookList.View.ALL),
                        player),
                1, "selected");
    }

    /**
     * Selected manual and recorded recipes copy onto the item (a detected one cannot be selected); after they left the
     * book, importing brings them back with their switches and priorities.
     */
    private static void roundTrip(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        LibraryCoreMenu[] coreMenu = new LibraryCoreMenu[1];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RecipeSelection.clear();
                    Recipe sticks = recipe(Items.STICK, 7, false, Recipe.Source.MANUAL);
                    Recipe torches = recipe(Items.TORCH, -3, true, Recipe.Source.RECORDED);
                    Recipe other = recipe(Items.LADDER, 0, true, Recipe.Source.MANUAL);
                    for (Recipe recipe : List.of(sticks, torches, other)) {
                        BookTabGameTests.core(helper).add(recipe);
                    }
                    BookTabGameTests.open(helper, players[0], sent, 41);
                    select(helper, players[0], 41, sticks);
                }).thenIdle(1).thenExecute(() -> {
                    Recipe sticks = byOutput(helper, Items.STICK);
                    Recipe torches = byOutput(helper, Items.TORCH);
                    select(helper, players[0], 41, torches);
                    BookTabGameTests.is(helper,
                            RecipeSelection.set(players[0].getUUID(), BookTabGameTests.core(helper).libraryId(),
                                    BookTabGameTests.core(helper).book(), BookTabGameTests.RAW, true),
                            false, "a detected recipe is not selectable");
                    ItemStack data = new ItemStack(ShareContent.RECIPE_DATA.get());
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 42, data);
                    coreMenu[0] = menu;
                    helper.assertValueEqual(menu.selected(), 2, "two selected");
                    RecipeShare.Result copied = press(menu, players[0], LibraryCoreMenu.COPY);
                    helper.assertValueEqual(copied, new RecipeShare.Result(RecipeShare.Outcome.COPIED, 2, 0, 0),
                            "copied");
                    RecipeData held = entry(helper, menu.dataSlot().getItem());
                    helper.assertValueEqual(held.recipes(), List.of(sticks, torches), "both, in the book's order");
                    RecipeDataRef ref = RecipeDataItem.ref(menu.dataSlot().getItem()).orElseThrow();
                    helper.assertValueEqual(ref.count(), 2, "the item's summary counts two");
                    helper.assertValueEqual(ref.preview().size(), 2, "and names their outputs");
                    BookTabGameTests.core(helper).remove(sticks.id());
                    BookTabGameTests.core(helper).remove(torches.id());
                    RecipeShare.Result imported = press(menu, players[0], LibraryCoreMenu.IMPORT);
                    helper.assertValueEqual(imported, new RecipeShare.Result(RecipeShare.Outcome.IMPORTED, 2, 0, 0),
                            "imported");
                    RecipeBook book = BookTabGameTests.core(helper).book();
                    helper.assertValueEqual(book.get(sticks.id()), Optional.of(sticks), "off, priority 7, back");
                    helper.assertValueEqual(book.get(torches.id()), Optional.of(torches), "recorded, back");
                    helper.assertValueEqual(entry(helper, menu.dataSlot().getItem()).size(), 2,
                            "the item keeps its recipes");
                }).thenIdle(1).thenExecute(() -> {
                    // Copying again replaces what the item held; the selection is made back at the terminal.
                    BookTabGameTests.open(helper, players[0], sent, 41);
                    select(helper, players[0], 41, byOutput(helper, Items.LADDER));
                }).thenIdle(1).thenExecute(() -> {
                    DetectPayloads.select(new DetectPayloads.Select(41, Optional.of(byOutput(helper, Items.STICK).id()),
                            false, 0, BookList.View.ALL), players[0]);
                }).thenIdle(1).thenExecute(() -> {
                    LibraryCoreMenu menu = coreMenu[0];
                    players[0].containerMenu = menu;
                    UUID id = refId(menu.dataSlot().getItem());
                    int entries = store(helper).size();
                    press(menu, players[0], LibraryCoreMenu.COPY);
                    helper.assertValueEqual(entry(helper, menu.dataSlot().getItem()).recipes(),
                            List.of(byOutput(helper, Items.LADDER), byOutput(helper, Items.TORCH)),
                            "overwritten: ladder and torches, in the book's order");
                    helper.assertValueEqual(refId(menu.dataSlot().getItem()), id, "the same entry, reused");
                    helper.assertValueEqual(store(helper).size(), entries, "no second entry");
                }).thenSucceed();
    }

    private static Recipe byOutput(GameTestHelper helper, Item output) {
        for (Recipe recipe : BookTabGameTests.core(helper).book().recipes()) {
            if (recipe.outputs().getFirst().key().equals(item(output))) {
                return recipe;
            }
        }
        throw new GameTestAssertException("no recipe for " + output);
    }

    /** Importing recipes the book holds already skips them all; new ones on the same item still come in. */
    private static void duplicates(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recipe held = recipe(Items.STICK, 0, true, Recipe.Source.MANUAL);
                    Recipe fresh = recipe(Items.TORCH, 0, true, Recipe.Source.MANUAL);
                    BookTabGameTests.core(helper).add(held);
                    ItemStack data = dataItem(helper, List.of(held, fresh));
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 51, data);
                    helper.assertValueEqual(menu.itemRecipes(), 2, "two on the item");
                    helper.assertValueEqual(menu.held(), 1, "one held already");
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT),
                            new RecipeShare.Result(RecipeShare.Outcome.IMPORTED, 1, 1, 0), "one in, one skipped");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 2, "no second copy");
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT),
                            new RecipeShare.Result(RecipeShare.Outcome.IMPORTED, 0, 2, 0), "all skipped");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 2, "unchanged");
                }).thenSucceed();
    }

    /** A book with room for one more takes one recipe of three and says the rest did not fit. */
    private static void full(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_1.get()))
                .thenExecute(() -> {
                    int capacity = BookTabGameTests.core(helper).capacity();
                    for (int i = 0; i < capacity - 1; i++) {
                        BookTabGameTests.core(helper).add(recipe(Items.STICK, i, true, Recipe.Source.MANUAL));
                    }
                    ItemStack data = dataItem(helper,
                            List.of(recipe(Items.TORCH, 0, true, Recipe.Source.MANUAL),
                                    recipe(Items.LADDER, 0, true, Recipe.Source.MANUAL),
                                    recipe(Items.CHEST, 0, true, Recipe.Source.MANUAL)));
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 52, data);
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT),
                            new RecipeShare.Result(RecipeShare.Outcome.FULL, 1, 0, 2), "one fits, two left");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), capacity, "full");
                }).thenSucceed();
    }

    /**
     * Recipe data refuses more than 2,048 recipes, an id twice, a detected recipe and a priority out of range; the
     * store's file reads back what it held. A blank item imports nothing, and a slot without recipe data copies
     * nothing.
     */
    private static void refused(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recipe one = recipe(Items.STICK, 0, true, Recipe.Source.MANUAL);
                    List<Recipe> oversize = new ArrayList<>();
                    for (int i = 0; i <= RecipeData.MAX_RECIPES; i++) {
                        oversize.add(recipe(Items.STICK, 0, true, Recipe.Source.MANUAL));
                    }
                    helper.assertTrue(RecipeData.problem(oversize) != null, "2,049 recipes refused");
                    helper.assertTrue(RecipeData.problem(oversize.subList(0, RecipeData.MAX_RECIPES)) == null,
                            "2,048 recipes taken");
                    helper.assertTrue(RecipeData.problem(List.of(one, one)) != null, "an id twice refused");
                    helper.assertTrue(
                            RecipeData.problem(List.of(recipe(Items.STICK, 0, true, Recipe.Source.DETECTED))) != null,
                            "a detected recipe refused");
                    helper.assertTrue(
                            RecipeData.problem(List.of(recipe(Items.STICK, 5000, true, Recipe.Source.MANUAL))) != null,
                            "a priority out of range refused");

                    RegistryOps<Tag> ops = helper.getLevel().registryAccess()
                            .createSerializationContext(NbtOps.INSTANCE);
                    ItemStack written = dataItem(helper, List.of(one));
                    Tag saved = RecipeDataStore.type().codec().encodeStart(ops, store(helper)).getOrThrow();
                    RecipeDataStore loaded = RecipeDataStore.type().codec().parse(ops, saved).getOrThrow();
                    helper.assertValueEqual(loaded.peek(refId(written)).map(RecipeData::recipes),
                            Optional.of(List.of(one)), "the saved file reads back");

                    ItemStack blank = new ItemStack(ShareContent.RECIPE_DATA.get());
                    helper.assertTrue(blank.get(ModDataComponents.RECIPE_DATA.get()) == null, "no data");
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 53, blank);
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT).outcome(),
                            RecipeShare.Outcome.EMPTY_ITEM, "nothing to import");
                    menu.dataSlot().set(new ItemStack(Items.PAPER));
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.COPY).outcome(),
                            RecipeShare.Outcome.NO_ITEM, "no recipe data in the slot");
                }).thenSucceed();
    }

    /** A view-only player can neither select, copy nor import, and the item and book stay as they were. */
    private static void viewOnly(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RecipeSelection.clear();
                    Recipe sticks = recipe(Items.STICK, 0, true, Recipe.Source.MANUAL);
                    BookTabGameTests.core(helper).add(sticks);
                    BookTabGameTests.open(helper, players[1], sent, 61);
                    BookTabGameTests.is(helper,
                            DetectPayloads.select(
                                    new DetectPayloads.Select(61, Optional.of(sticks.id()), true, 0, BookList.View.ALL),
                                    players[1]),
                            -1, "the viewer's select is refused");
                    // The selection the viewer cannot make, made directly: copying still needs craft access.
                    RecipeSelection.set(players[1].getUUID(), BookTabGameTests.core(helper).libraryId(),
                            BookTabGameTests.core(helper).book(), sticks.id(), true);
                    ItemStack data = new ItemStack(ShareContent.RECIPE_DATA.get());
                    LibraryCoreMenu menu = coreMenu(helper, players[1], 62, data);
                    helper.assertFalse(menu.canShare(), "view only");
                    helper.assertValueEqual(press(menu, players[1], LibraryCoreMenu.COPY).outcome(),
                            RecipeShare.Outcome.DENIED, "copy refused");
                    helper.assertTrue(RecipeDataItem.ref(menu.dataSlot().getItem()).isEmpty(), "the item is blank");
                    menu.dataSlot().set(dataItem(helper, List.of(recipe(Items.TORCH, 0, true, Recipe.Source.MANUAL))));
                    helper.assertValueEqual(press(menu, players[1], LibraryCoreMenu.IMPORT).outcome(),
                            RecipeShare.Outcome.DENIED, "import refused");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 1, "the book unchanged");
                }).thenSucceed();
    }

    /**
     * "Select all shown" takes the manual and recorded recipes the search shows, on every page, and leaves out the
     * rest; the page says all are selected; a second press clears them.
     */
    private static void selectAll(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        BookList.View sticksOnly = new BookList.View("stick", BookList.Filter.ALL, BookList.Sort.NAME,
                Optional.empty());
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RecipeSelection.clear();
                    for (int i = 0; i < BookList.PAGE_SIZE + 5; i++) {
                        BookTabGameTests.core(helper).add(recipe(Items.STICK, i, true, Recipe.Source.MANUAL));
                    }
                    BookTabGameTests.core(helper).add(recipe(Items.TORCH, 0, true, Recipe.Source.RECORDED));
                    BookTabGameTests.open(helper, players[0], sent, 71);
                    BookTabGameTests.is(helper, DetectPayloads
                            .select(new DetectPayloads.Select(71, Optional.empty(), true, 0, sticksOnly), players[0]),
                            BookList.PAGE_SIZE + 5, "every stick recipe, on both pages");
                    DetectPayloads.Page page = lastPage(sent);
                    helper.assertTrue(page.allSelected(), "all shown selected");
                    helper.assertValueEqual(page.selected(), BookList.PAGE_SIZE + 5, "counted");
                    helper.assertTrue(page.entries().stream().allMatch(DetectPayloads.Entry::selected), "rows marked");
                    helper.assertFalse(
                            RecipeSelection.selected(players[0].getUUID(), BookTabGameTests.core(helper).libraryId(),
                                    byOutput(helper, Items.TORCH).id()),
                            "the torch recipe is not shown, so not selected");
                }).thenIdle(1).thenExecute(() -> {
                    BookTabGameTests.is(helper, DetectPayloads
                            .select(new DetectPayloads.Select(71, Optional.empty(), false, 0, sticksOnly), players[0]),
                            BookList.PAGE_SIZE + 5, "cleared again");
                    helper.assertValueEqual(lastPage(sent).selected(), 0, "none selected");
                }).thenSucceed();
    }

    /** A processing recipe with 81 different item inputs, as large as the editor allows. */
    private static Recipe large(int index) {
        List<PatternInput> inputs = new ArrayList<>();
        List<StoredKey<?>> picked = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (inputs.size() == RecipeDraft.MAX_INPUTS) {
                break;
            }
            if (!item.getDefaultInstance().isEmpty()) {
                StoredKey<ItemKey> key = item(item);
                inputs.add(new PatternInput(new PatternIngredient.Exact(key), 64, Optional.empty(), false));
                picked.add(key);
            }
        }
        return new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, inputs, picked,
                List.of(new PatternOutput(item(Items.STICK), 1 + index % 64, 1f)), Optional.empty(), Optional.empty(),
                BookTabGameTests.FURNACES, 0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
    }

    /**
     * 2,048 recipes of 81 inputs each copy and import whole, while the item's component stays a few hundred bytes,
     * saved and sent: the recipes are only in the world's saved data.
     */
    private static void large(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RecipeSelection.clear();
                    helper.assertTrue(BookTabGameTests.core(helper).capacity() >= RecipeData.MAX_RECIPES, "room");
                    List<Recipe> recipes = new ArrayList<>();
                    for (int i = 0; i < RecipeData.MAX_RECIPES; i++) {
                        Recipe recipe = large(i);
                        recipes.add(recipe);
                        BookTabGameTests.core(helper).add(recipe);
                        RecipeSelection.set(players[0].getUUID(), BookTabGameTests.core(helper).libraryId(),
                                BookTabGameTests.core(helper).book(), recipe.id(), true);
                    }
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 81,
                            new ItemStack(ShareContent.RECIPE_DATA.get()));
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.COPY),
                            new RecipeShare.Result(RecipeShare.Outcome.COPIED, RecipeData.MAX_RECIPES, 0, 0), "copied");
                    ItemStack data = menu.dataSlot().getItem();
                    RecipeDataRef ref = RecipeDataItem.ref(data).orElseThrow();
                    RegistryOps<Tag> ops = helper.getLevel().registryAccess()
                            .createSerializationContext(NbtOps.INSTANCE);
                    int saved = RecipeDataRef.CODEC.encodeStart(ops, ref).getOrThrow().sizeInBytes();
                    helper.assertTrue(saved < 1024, "the saved component is small: " + saved + " bytes");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    RecipeDataRef.STREAM_CODEC.encode(buffer, ref);
                    int sent = buffer.readableBytes();
                    helper.assertValueEqual(RecipeDataRef.STREAM_CODEC.decode(buffer), ref, "sent whole");
                    buffer.release();
                    helper.assertTrue(sent < 1024, "the sent component is small: " + sent + " bytes");
                    helper.assertValueEqual(entry(helper, data).recipes(), recipes, "the entry holds them all");
                    for (Recipe recipe : recipes) {
                        BookTabGameTests.core(helper).remove(recipe.id());
                    }
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT),
                            new RecipeShare.Result(RecipeShare.Outcome.IMPORTED, RecipeData.MAX_RECIPES, 0, 0),
                            "imported");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), RecipeData.MAX_RECIPES,
                            "all back");
                }).thenSucceed();
    }

    /**
     * An item whose entry this world does not hold (dropped, or written in another world) shows no data and imports
     * nothing; copying onto it writes a new entry under its id.
     */
    private static void missing(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        LibraryCoreMenu[] coreMenu = new LibraryCoreMenu[1];
        UUID elsewhere = UUID.randomUUID();
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RecipeSelection.clear();
                    ItemStack data = new ItemStack(ShareContent.RECIPE_DATA.get());
                    RecipeDataItem.write(data, new RecipeDataRef(elsewhere, 5, List.of()));
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 82, data);
                    coreMenu[0] = menu;
                    helper.assertTrue(menu.noData(), "no data");
                    helper.assertValueEqual(menu.itemRecipes(), 0, "no recipes counted");
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT).outcome(),
                            RecipeShare.Outcome.NO_DATA, "nothing imported");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 0, "the book unchanged");
                    Recipe sticks = recipe(Items.STICK, 0, true, Recipe.Source.MANUAL);
                    BookTabGameTests.core(helper).add(sticks);
                    BookTabGameTests.open(helper, players[0], sent, 83);
                    select(helper, players[0], 83, sticks);
                }).thenIdle(1).thenExecute(() -> {
                    LibraryCoreMenu menu = coreMenu[0];
                    players[0].containerMenu = menu;
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.COPY).outcome(),
                            RecipeShare.Outcome.COPIED, "copied");
                    helper.assertValueEqual(refId(menu.dataSlot().getItem()), elsewhere, "under the item's id");
                    helper.assertTrue(store(helper).has(elsewhere), "an entry again");
                    menu.broadcastChanges();
                    helper.assertFalse(menu.noData(), "data again");
                    helper.assertValueEqual(menu.itemRecipes(), 1, "one recipe");
                }).thenSucceed();
    }

    /**
     * Past the cap the entry used longest ago goes, its item then holding nothing; importing from an entry counts as a
     * use, so it outlives one written after it.
     */
    private static void entries(GameTestHelper helper) {
        BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    // A store of its own: the world's holds the other tests' entries.
                    RecipeDataStore store = RecipeDataStore.type().constructor().get();
                    RecipeData data = new RecipeData(List.of(recipe(Items.STICK, 0, true, Recipe.Source.MANUAL)));
                    UUID first = UUID.randomUUID();
                    UUID second = UUID.randomUUID();
                    UUID third = UUID.randomUUID();
                    store.write(first, data, 2);
                    store.write(second, data, 2);
                    helper.assertTrue(store.use(first).isPresent(), "first used again");
                    store.write(third, data, 2);
                    helper.assertValueEqual(store.size(), 2, "capped");
                    helper.assertTrue(store.has(first) && store.has(third), "the used and the newest stay");
                    helper.assertFalse(store.has(second), "the one used longest ago went");
                    store.write(first, data, 2);
                    helper.assertValueEqual(store.size(), 2, "a rewrite adds no entry");
                }).thenSucceed();
    }

    private static int dataItems(ServerPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ShareContent.RECIPE_DATA.get())) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /**
     * Shift-click moves one recipe data of a stack into the slot (it holds one) and paper not at all, and moves it back
     * out; closing the menu gives the slot's item back. The count of data items never changes.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel gives a player whose inventory can send slot packets
    private static void slot(GameTestHelper helper) {
        BookTabGameTests.setUp(helper);
        ServerPlayer owner = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    owner.getInventory().clearContent();
                    owner.setPos(Vec3.atCenterOf(BookTabGameTests.core(helper).getBlockPos().above()));
                    owner.getInventory().setItem(0, new ItemStack(ShareContent.RECIPE_DATA.get(), 3));
                    owner.getInventory().setItem(1, new ItemStack(Items.PAPER, 5));
                    LibraryCoreMenu menu = coreMenu(helper, owner, 84, ItemStack.EMPTY);
                    int hotbar = menu.slots.size() - 9;
                    menu.clicked(hotbar + 1, 0, ClickType.QUICK_MOVE, owner);
                    helper.assertFalse(menu.dataSlot().hasItem(), "paper stays out");
                    menu.clicked(hotbar, 0, ClickType.QUICK_MOVE, owner);
                    helper.assertValueEqual(menu.dataSlot().getItem().getCount(), 1, "one in the slot");
                    helper.assertValueEqual(dataItems(owner), 2, "two left in the inventory");
                    menu.clicked(0, 0, ClickType.QUICK_MOVE, owner);
                    helper.assertFalse(menu.dataSlot().hasItem(), "moved back out");
                    helper.assertValueEqual(dataItems(owner), 3, "all three back");
                    menu.clicked(hotbar, 0, ClickType.QUICK_MOVE, owner);
                    owner.doCloseContainer();
                    helper.assertFalse(menu.dataSlot().hasItem(), "the slot is empty after closing");
                    helper.assertValueEqual(dataItems(owner), 3, "given back on close");
                    helper.getLevel().getServer().getPlayerList().remove(owner);
                }).thenSucceed();
    }

    /**
     * Breaking the core makes the menu invalid, and closing it then gives the item back; a player who disconnected gets
     * it dropped at their feet instead.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel gives a player whose inventory can send slot packets
    private static void slotClosed(GameTestHelper helper) {
        ServerPlayer viewer = BookTabGameTests.setUp(helper)[1];
        ServerPlayer owner = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    owner.getInventory().clearContent();
                    owner.setPos(Vec3.atCenterOf(BookTabGameTests.core(helper).getBlockPos().above()));
                    LibraryCoreMenu menu = coreMenu(helper, owner, 85, new ItemStack(ShareContent.RECIPE_DATA.get()));
                    LibraryCoreMenu other = coreMenu(helper, viewer, 86, new ItemStack(ShareContent.RECIPE_DATA.get()));
                    helper.assertTrue(menu.stillValid(owner), "open");
                    helper.getLevel().removeBlock(BookTabGameTests.core(helper).getBlockPos(), false);
                    helper.assertFalse(menu.stillValid(owner), "a broken core closes the menu");
                    owner.doCloseContainer();
                    helper.assertValueEqual(dataItems(owner), 1, "given back");
                    viewer.disconnect();
                    helper.assertFalse(other.stillValid(viewer), "the viewer's menu too");
                    viewer.doCloseContainer();
                    helper.assertValueEqual(dataItems(viewer), 0, "not into a gone player's inventory");
                    List<ItemEntity> dropped = helper.getLevel().getEntities(EntityType.ITEM,
                            viewer.getBoundingBox().inflate(3),
                            entity -> entity.getItem().is(ShareContent.RECIPE_DATA.get()));
                    helper.assertValueEqual(dropped.size(), 1, "dropped at the player");
                    helper.getLevel().getServer().getPlayerList().remove(owner);
                }).thenSucceed();
    }

    private static DetectPayloads.Page lastPage(List<CustomPacketPayload> sent) {
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i) instanceof DetectPayloads.Page page) {
                return page;
            }
        }
        throw new GameTestAssertException("no page sent");
    }
}
