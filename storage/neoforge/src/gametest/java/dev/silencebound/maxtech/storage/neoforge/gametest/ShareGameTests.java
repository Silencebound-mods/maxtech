package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.DataResult;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.share.LibraryCoreMenu;
import dev.silencebound.maxtech.storage.crafting.share.RecipeData;
import dev.silencebound.maxtech.storage.crafting.share.RecipeDataItem;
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
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
            "share_view_only", "share_select_all"};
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
                    RecipeData held = RecipeDataItem.data(menu.dataSlot().getItem());
                    helper.assertValueEqual(held.recipes(), List.of(sticks, torches), "both, in the book's order");
                    BookTabGameTests.core(helper).remove(sticks.id());
                    BookTabGameTests.core(helper).remove(torches.id());
                    RecipeShare.Result imported = press(menu, players[0], LibraryCoreMenu.IMPORT);
                    helper.assertValueEqual(imported, new RecipeShare.Result(RecipeShare.Outcome.IMPORTED, 2, 0, 0),
                            "imported");
                    RecipeBook book = BookTabGameTests.core(helper).book();
                    helper.assertValueEqual(book.get(sticks.id()), Optional.of(sticks), "off, priority 7, back");
                    helper.assertValueEqual(book.get(torches.id()), Optional.of(torches), "recorded, back");
                    helper.assertValueEqual(RecipeDataItem.data(menu.dataSlot().getItem()).size(), 2,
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
                    press(menu, players[0], LibraryCoreMenu.COPY);
                    helper.assertValueEqual(RecipeDataItem.data(menu.dataSlot().getItem()).recipes(),
                            List.of(byOutput(helper, Items.LADDER), byOutput(helper, Items.TORCH)),
                            "overwritten: ladder and torches, in the book's order");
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
                    ItemStack data = new ItemStack(ShareContent.RECIPE_DATA.get());
                    RecipeDataItem.write(data, new RecipeData(List.of(held, fresh)));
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
                    ItemStack data = new ItemStack(ShareContent.RECIPE_DATA.get());
                    RecipeDataItem.write(data,
                            new RecipeData(List.of(recipe(Items.TORCH, 0, true, Recipe.Source.MANUAL),
                                    recipe(Items.LADDER, 0, true, Recipe.Source.MANUAL),
                                    recipe(Items.CHEST, 0, true, Recipe.Source.MANUAL))));
                    LibraryCoreMenu menu = coreMenu(helper, players[0], 52, data);
                    helper.assertValueEqual(press(menu, players[0], LibraryCoreMenu.IMPORT),
                            new RecipeShare.Result(RecipeShare.Outcome.FULL, 1, 0, 2), "one fits, two left");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), capacity, "full");
                }).thenSucceed();
    }

    /**
     * The recipe data codecs refuse more than 2,048 recipes, an id twice, a detected recipe and a priority out of
     * range; the stream codec refuses an oversize count before reading recipes. An item without data imports nothing.
     */
    private static void refused(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    RegistryOps<Tag> ops = helper.getLevel().registryAccess()
                            .createSerializationContext(NbtOps.INSTANCE);
                    Recipe one = recipe(Items.STICK, 0, true, Recipe.Source.MANUAL);
                    List<Recipe> oversize = new ArrayList<>();
                    for (int i = 0; i <= RecipeData.MAX_RECIPES; i++) {
                        oversize.add(recipe(Items.STICK, 0, true, Recipe.Source.MANUAL));
                    }
                    helper.assertTrue(decode(ops, oversize).error().isPresent(), "2,049 recipes refused");
                    helper.assertTrue(decode(ops, oversize.subList(0, RecipeData.MAX_RECIPES)).result().isPresent(),
                            "2,048 recipes taken");
                    helper.assertTrue(decode(ops, List.of(one, one)).error().isPresent(), "an id twice refused");
                    helper.assertTrue(decode(ops, List.of(recipe(Items.STICK, 0, true, Recipe.Source.DETECTED))).error()
                            .isPresent(), "a detected recipe refused");
                    helper.assertTrue(decode(ops, List.of(recipe(Items.STICK, 5000, true, Recipe.Source.MANUAL)))
                            .error().isPresent(), "a priority out of range refused");

                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    buffer.writeVarInt(RecipeData.MAX_RECIPES + 1);
                    boolean thrown = false;
                    try {
                        RecipeData.STREAM_CODEC.decode(buffer);
                    } catch (RuntimeException e) {
                        thrown = true;
                    }
                    helper.assertTrue(thrown, "the stream codec refuses an oversize count");
                    buffer.clear();
                    RecipeData full = new RecipeData(oversize.subList(0, RecipeData.MAX_RECIPES));
                    RecipeData.STREAM_CODEC.encode(buffer, full);
                    helper.assertValueEqual(RecipeData.STREAM_CODEC.decode(buffer), full, "a full item goes through");
                    buffer.clear();
                    buffer.writeVarInt(2);
                    RecipeCodecs.STREAM_CODEC.encode(buffer, one);
                    RecipeCodecs.STREAM_CODEC.encode(buffer, one);
                    thrown = false;
                    try {
                        RecipeData.STREAM_CODEC.decode(buffer);
                    } catch (RuntimeException e) {
                        thrown = true;
                    }
                    helper.assertTrue(thrown, "the stream codec refuses an id twice");
                    buffer.release();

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

    private static DataResult<RecipeData> decode(RegistryOps<Tag> ops, List<Recipe> recipes) {
        Tag tag = RecipeCodecs.RECIPE.listOf().encodeStart(ops, recipes).getOrThrow();
        return RecipeData.CODEC.parse(ops, tag);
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
                    helper.assertTrue(RecipeDataItem.data(menu.dataSlot().getItem()).isEmpty(), "the item is blank");
                    RecipeDataItem.write(menu.dataSlot().getItem(),
                            new RecipeData(List.of(recipe(Items.TORCH, 0, true, Recipe.Source.MANUAL))));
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

    private static DetectPayloads.Page lastPage(List<CustomPacketPayload> sent) {
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i) instanceof DetectPayloads.Page page) {
                return page;
            }
        }
        throw new GameTestAssertException("no page sent");
    }
}
