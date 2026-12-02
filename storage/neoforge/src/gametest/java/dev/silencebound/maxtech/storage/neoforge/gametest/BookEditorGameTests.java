package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.DraftFill;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.StorageKeys;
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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Recipe Book editor's server side and drafts (batch C, commit 2): a crafting draft finds its output and saves as a
 * manual recipe; an edit replaces the recipe; Delete removes it after the checks; a detected recipe opens read only and
 * its copy saves as a new manual one; the server refuses a view-only player, another container, a full book, edits of
 * detected recipes and recipes that do not hold (a table output the game recipe does not give, too many inputs); a
 * recipe viewer's transfer (the path JEI's and REI's "+" take) fills a draft in the right mode. Layout as in
 * {@link BookTabGameTests}.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookEditorGameTests {
    private static final String[] NAMES = {"book_editor_save", "book_editor_edit", "book_editor_delete",
            "book_editor_copy", "book_editor_refusals", "book_editor_transfer"};
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final WorkerType GROUP = new WorkerType.Machine(new WorkerType.Target.Group("Infusers"));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], BookEditorGameTests::save);
        register(NAMES[1], BookEditorGameTests::edit);
        register(NAMES[2], BookEditorGameTests::delete);
        register(NAMES[3], BookEditorGameTests::copy);
        register(NAMES[4], BookEditorGameTests::refusals);
        register(NAMES[5], BookEditorGameTests::transfer);
    }

    private BookEditorGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("book_editor"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /** Planks over planks, as JEI's crafting category gives the stick recipe: nine cells, the planks tag's items. */
    private static List<List<ItemStack>> stickCells() {
        List<ItemStack> planks = new ArrayList<>();
        planks.add(new ItemStack(Items.OAK_PLANKS));
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(ItemTags.PLANKS)) {
            if (!holder.value().equals(Items.OAK_PLANKS)) {
                planks.add(new ItemStack(holder.value()));
            }
        }
        List<List<ItemStack>> cells = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            cells.add(i == 0 || i == 3 ? planks : List.of());
        }
        return cells;
    }

    /** The draft's recipe, or the test fails naming the problem. */
    private static Recipe built(GameTestHelper helper, RecipeDraft draft) {
        RecipeDraft.Built built = draft.build(helper.getLevel(), UUID.randomUUID());
        return built.recipe()
                .orElseThrow(() -> new GameTestAssertException("not built: " + built.problem().orElse(null)));
    }

    /** A processing recipe for {@code GROUP}: one planks in, {@code amount} sticks out. */
    private static RecipeDraft processing(long amount) {
        return RecipeDraft.empty().withMode(Recipe.Mode.PROCESSING).withInput(0, RecipeDraft.Slot.of(PLANKS, 2))
                .withOutput(0, new PatternOutput(STICK, amount, 1f)).withWorker(Optional.of(GROUP));
    }

    private static EditorPayloads.Save save(int container, Recipe recipe, boolean added) {
        return new EditorPayloads.Save(container, recipe, added);
    }

    /**
     * A crafting draft finds sticks from the planks and their tag; Save puts it into the book as a manual, enabled
     * recipe with substitutes off; a processing draft for a group saves too, and the answer goes out.
     */
    private static void save(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        List<CustomPacketPayload> sent = new ArrayList<>();
        Recipe[] saved = new Recipe[2];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], sent, 11);
                    EditorPayloads.Info info = EditorPayloads.info(new EditorPayloads.AskInfo(11), players[0]);
                    if (info == null || !info.canEdit()) {
                        throw new GameTestAssertException("the owner may edit");
                    }
                    helper.assertTrue(info.workers().contains(BookTabGameTests.FURNACES),
                            "the pick list offers the furnace: " + info.workers());
                    RecipeDraft draft = DraftFill.crafting(RecipeDraft.empty(), stickCells(), helper.getLevel());
                    helper.assertValueEqual(draft.output(0).map(PatternOutput::key).orElse(null), STICK,
                            "the grid finds sticks");
                    helper.assertTrue(draft.input(0).flatMap(RecipeDraft.Slot::tag)
                            .equals(Optional.of(new PatternIngredient.ItemTag(ItemTags.PLANKS))), "planks by tag");
                    saved[0] = built(helper, draft);
                    BookTabGameTests.is(helper, EditorPayloads.save(save(11, saved[0], true), players[0]),
                            EditorPayloads.Result.SAVED, "saved");
                    Recipe held = BookTabGameTests.core(helper).book().get(saved[0].id()).orElseThrow();
                    helper.assertTrue(held.source() == Recipe.Source.MANUAL && held.enabled(), "manual, enabled");
                    helper.assertValueEqual(held.mainOutput().amount(), 4L, "four sticks");
                    helper.assertValueEqual(held.substitutes(), Recipe.Substitutes.NONE, "substitutes off");
                    helper.assertTrue(sent.stream().anyMatch(payload -> payload instanceof EditorPayloads.Saved done
                            && done.result() == EditorPayloads.Result.SAVED), "the answer went out");
                }).thenIdle(1).thenExecute(() -> {
                    saved[1] = built(helper, processing(3));
                    BookTabGameTests.is(helper, EditorPayloads.save(save(11, saved[1], true), players[0]),
                            EditorPayloads.Result.SAVED, "processing saved");
                    helper.assertValueEqual(
                            BookTabGameTests.core(helper).book().get(saved[1].id()).orElseThrow().worker(), GROUP,
                            "for the group");
                }).thenSucceed();
    }

    /** Saving over a book recipe replaces it in place; a changed source or a recipe the book lost is refused. */
    private static void edit(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        Recipe first = built(helper, processing(3));
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], new ArrayList<>(), 21);
                    BookTabGameTests.core(helper).add(first);
                    RecipeDraft draft = RecipeDraft.of(first, false, helper.getLevel()).withPriority(7).withOutput(0,
                            new PatternOutput(STICK, 5, 0.5f));
                    helper.assertTrue(draft.editing(), "an edit");
                    Recipe changed = built(helper, draft);
                    helper.assertValueEqual(changed.id(), first.id(), "the same id");
                    BookTabGameTests.is(helper, EditorPayloads.save(save(21, changed, false), players[0]),
                            EditorPayloads.Result.SAVED, "replaced");
                    Recipe held = BookTabGameTests.core(helper).book().get(first.id()).orElseThrow();
                    helper.assertValueEqual(held.priority(), 7, "priority");
                    helper.assertValueEqual(held.mainOutput(), new PatternOutput(STICK, 5, 0.5f), "chance output");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 1, "still one recipe");
                }).thenIdle(1).thenExecute(() -> {
                    Recipe recorded = new Recipe(first.id(), first.mode(), first.inputs(), first.picked(),
                            first.outputs(), first.recipeType(), first.recipe(), first.worker(), 1, true,
                            Recipe.Source.RECORDED, first.substitutes(), Map.of());
                    BookTabGameTests.is(helper, EditorPayloads.save(save(21, recorded, false), players[0]),
                            EditorPayloads.Result.INVALID, "the source may not change");
                }).thenIdle(1).thenExecute(() -> {
                    Recipe gone = built(helper, processing(2));
                    BookTabGameTests.is(helper, EditorPayloads.save(save(21, gone, false), players[0]),
                            EditorPayloads.Result.MISSING, "an edit of a recipe the book lacks");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(gone.id()).isEmpty(), "not added");
                }).thenSucceed();
    }

    /** Delete removes a manual recipe; a detected recipe in the book is left to its switch. */
    private static void delete(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        Recipe recipe = built(helper, processing(3));
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], new ArrayList<>(), 31);
                    BookTabGameTests.core(helper).add(recipe);
                    BookList.toggle(BookTabGameTests.network(helper), BookTabGameTests.RAW, true);
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(BookTabGameTests.RAW).isPresent(),
                            "the detected recipe is in the book");
                    BookTabGameTests.is(helper,
                            EditorPayloads.delete(new EditorPayloads.Delete(31, recipe.id()), players[0]),
                            EditorPayloads.Result.DELETED, "deleted");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(recipe.id()).isEmpty(), "gone");
                }).thenIdle(1).thenExecute(() -> {
                    BookTabGameTests.is(helper,
                            EditorPayloads.delete(new EditorPayloads.Delete(31, BookTabGameTests.RAW), players[0]),
                            EditorPayloads.Result.NOT_EDITABLE, "a detected recipe stays");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(BookTabGameTests.RAW).isPresent(),
                            "still in the book");
                }).thenSucceed();
    }

    /**
     * A detected recipe not in the book opens read only; its copy saves as a new manual recipe with the same inputs and
     * outputs, and the detected one stays out of the book.
     */
    private static void copy(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], new ArrayList<>(), 41);
                    EditorPayloads.Opened opened = EditorPayloads
                            .open(new EditorPayloads.Open(41, BookTabGameTests.RAW), players[0]);
                    if (opened == null || opened.recipe().isEmpty()) {
                        throw new GameTestAssertException("the detected recipe did not open");
                    }
                    helper.assertTrue(opened.detected(), "detected");
                    RecipeDraft view = RecipeDraft.of(opened.recipe().get(), true, helper.getLevel());
                    helper.assertValueEqual(view.build(helper.getLevel(), UUID.randomUUID()).problem(),
                            Optional.of(RecipeDraft.Problem.DETECTED), "read only");
                    Recipe copied = built(helper, view.copyToManual());
                    helper.assertTrue(!copied.id().equals(BookTabGameTests.RAW), "a new id");
                    BookTabGameTests.is(helper, EditorPayloads.save(save(41, copied, true), players[0]),
                            EditorPayloads.Result.SAVED, "the copy saved");
                    Recipe held = BookTabGameTests.core(helper).book().get(copied.id()).orElseThrow();
                    helper.assertValueEqual(held.source(), Recipe.Source.MANUAL, "manual");
                    helper.assertValueEqual(held.outputs(), opened.recipe().get().outputs(), "the same outputs");
                    helper.assertValueEqual(held.worker(), BookTabGameTests.FURNACES, "the same worker");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(BookTabGameTests.RAW).isEmpty(),
                            "the detected recipe stays out of the book");
                }).thenSucceed();
    }

    /**
     * The server refuses another container, a view-only player, a detected source, a table output the game recipe does
     * not give, more than 81 inputs and a full book; nothing goes into the book.
     */
    private static void refusals(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_1.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], new ArrayList<>(), 51);
                    BookTabGameTests.open(helper, players[1], new ArrayList<>(), 52);
                    Recipe sticks = built(helper,
                            DraftFill.crafting(RecipeDraft.empty(), stickCells(), helper.getLevel()));
                    helper.assertTrue(EditorPayloads.save(save(50, sticks, true), players[0]) == null,
                            "another container finds no session");
                    BookTabGameTests.is(helper, EditorPayloads.save(save(52, sticks, true), players[1]),
                            EditorPayloads.Result.VIEW_ONLY, "the viewer");
                    helper.assertTrue(BookTabGameTests.core(helper).book().isEmpty(), "nothing saved");
                }).thenIdle(1).thenExecute(() -> {
                    Recipe sticks = built(helper,
                            DraftFill.crafting(RecipeDraft.empty(), stickCells(), helper.getLevel()));
                    Recipe five = new Recipe(sticks.id(), sticks.mode(), sticks.inputs(), sticks.picked(),
                            List.of(new PatternOutput(STICK, 5, 1f)), sticks.recipeType(), sticks.recipe(),
                            sticks.worker(), 0, true, Recipe.Source.MANUAL, sticks.substitutes(), Map.of());
                    BookTabGameTests.is(helper, EditorPayloads.save(save(51, five, true), players[0]),
                            EditorPayloads.Result.INVALID, "five sticks from two planks");
                }).thenIdle(1).thenExecute(() -> {
                    Recipe one = built(helper, processing(1));
                    List<PatternInput> inputs = new ArrayList<>();
                    List<StoredKey<?>> picked = new ArrayList<>();
                    for (int i = 0; i < RecipeDraft.MAX_INPUTS + 1; i++) {
                        inputs.add(one.inputs().getFirst());
                        picked.add(PLANKS);
                    }
                    Recipe many = new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, inputs, picked, one.outputs(),
                            Optional.empty(), Optional.empty(), GROUP, 0, true, Recipe.Source.MANUAL,
                            Recipe.Substitutes.NONE, Map.of());
                    BookTabGameTests.is(helper, EditorPayloads.save(save(51, many, true), players[0]),
                            EditorPayloads.Result.INVALID, "82 inputs");
                }).thenIdle(1).thenExecute(() -> {
                    Recipe one = built(helper, processing(1));
                    Recipe detected = new Recipe(one.id(), one.mode(), one.inputs(), one.picked(), one.outputs(),
                            one.recipeType(), one.recipe(), one.worker(), 0, true, Recipe.Source.DETECTED,
                            one.substitutes(), Map.of());
                    BookTabGameTests.is(helper, EditorPayloads.save(save(51, detected, true), players[0]),
                            EditorPayloads.Result.NOT_EDITABLE, "a detected source");
                    helper.assertTrue(BookTabGameTests.core(helper).book().isEmpty(), "still nothing saved");
                    int capacity = BookTabGameTests.core(helper).capacity();
                    for (int i = 0; i < capacity; i++) {
                        helper.assertValueEqual(
                                BookTabGameTests.core(helper).add(BookTabGameTests.manual(STICK, 1 + i, 0)),
                                RecipeBook.AddResult.ADDED, "filled");
                    }
                }).thenIdle(1).thenExecute(() -> {
                    Recipe extra = built(helper, processing(9));
                    BookTabGameTests.is(helper, EditorPayloads.save(save(51, extra, true), players[0]),
                            EditorPayloads.Result.FULL, "a full book");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(extra.id()).isEmpty(), "not added");
                }).thenSucceed();
    }

    /**
     * A recipe viewer's recipe fills a draft as JEI's and REI's "+" do: a stonecutter recipe becomes a stonecutting
     * draft with the recipe's output; a smelting recipe a processing draft for machines running smelting with its
     * chance output kept; both save. The payloads survive their codecs.
     */
    private static void transfer(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    BookTabGameTests.open(helper, players[0], new ArrayList<>(), 61);
                    StoredKey<ItemKey> stone = StorageKeys.of(ItemKey.of(Items.STONE));
                    StoredKey<ItemKey> slab = StorageKeys.of(ItemKey.of(Items.STONE_SLAB));
                    RecipeDraft cut = DraftFill.transfer(RecipeDraft.empty().withPriority(4),
                            Optional.of(ResourceLocation.withDefaultNamespace("stonecutting")),
                            Optional.of(ResourceLocation.withDefaultNamespace("stone_slab_from_stone_stonecutting")),
                            List.of(new PatternTransfer.Entry(stone, 1, Optional.empty(), 1f)),
                            List.of(new PatternTransfer.Entry(slab, 2, Optional.empty(), 1f)), helper.getLevel());
                    helper.assertValueEqual(cut.mode(), Recipe.Mode.STONECUTTING, "stonecutting");
                    helper.assertValueEqual(cut.output(0), Optional.of(new PatternOutput(slab, 2, 1f)), "two slabs");
                    helper.assertValueEqual(cut.priority(), 4, "the draft's priority kept");
                    BookTabGameTests.is(helper, EditorPayloads.save(save(61, built(helper, cut), true), players[0]),
                            EditorPayloads.Result.SAVED, "stonecutting saved");
                }).thenIdle(1).thenExecute(() -> {
                    StoredKey<ItemKey> raw = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
                    StoredKey<ItemKey> ingot = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
                    StoredKey<FluidKey> water = StorageKeys.of(FluidKey.of(Fluids.WATER));
                    ResourceLocation smelting = ResourceLocation.withDefaultNamespace("smelting");
                    RecipeDraft smelt = DraftFill.transfer(RecipeDraft.empty(), Optional.of(smelting), Optional.empty(),
                            List.of(new PatternTransfer.Entry(raw, 1, Optional.empty(), 1f),
                                    new PatternTransfer.Entry(water, 250, Optional.empty(), 1f)),
                            List.of(new PatternTransfer.Entry(ingot, 1, Optional.empty(), 1f),
                                    new PatternTransfer.Entry(raw, 1, Optional.empty(), 0.25f)),
                            helper.getLevel());
                    helper.assertValueEqual(smelt.mode(), Recipe.Mode.PROCESSING, "processing");
                    helper.assertValueEqual(smelt.worker(),
                            Optional.of(new WorkerType.Machine(new WorkerType.Target.RecipeType(smelting))),
                            "smelting machines");
                    helper.assertValueEqual(smelt.output(1).map(PatternOutput::chance), Optional.of(0.25f),
                            "the chance kept");
                    helper.assertValueEqual(smelt.input(1).map(RecipeDraft.Slot::amount), Optional.of(250L),
                            "the fluid amount");
                    Recipe recipe = built(helper, smelt);
                    BookTabGameTests.is(helper, EditorPayloads.save(save(61, recipe, true), players[0]),
                            EditorPayloads.Result.SAVED, "processing saved");
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                            helper.getLevel().registryAccess());
                    EditorPayloads.Save save = save(61, recipe, true);
                    EditorPayloads.Save.CODEC.encode(buffer, save);
                    helper.assertValueEqual(EditorPayloads.Save.CODEC.decode(buffer), save, "the same save");
                    EditorPayloads.Saved saved = new EditorPayloads.Saved(61, recipe.id(), EditorPayloads.Result.FULL);
                    EditorPayloads.Saved.CODEC.encode(buffer, saved);
                    helper.assertValueEqual(EditorPayloads.Saved.CODEC.decode(buffer), saved, "the same answer");
                    EditorPayloads.Info info = new EditorPayloads.Info(61, true,
                            new BookList.Library(BookList.State.READY, 2, 512),
                            List.of(WorkerType.crafter(), BookTabGameTests.FURNACES, GROUP));
                    EditorPayloads.Info.CODEC.encode(buffer, info);
                    helper.assertValueEqual(EditorPayloads.Info.CODEC.decode(buffer), info, "the same info");
                    EditorPayloads.Opened opened = new EditorPayloads.Opened(61, recipe.id(), Optional.of(recipe),
                            false);
                    EditorPayloads.Opened.CODEC.encode(buffer, opened);
                    helper.assertValueEqual(EditorPayloads.Opened.CODEC.decode(buffer), opened, "the same recipe");
                    buffer.release();
                }).thenSucceed();
    }
}
