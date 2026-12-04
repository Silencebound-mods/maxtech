package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.crafting.detect.DetectBuilder;
import dev.silencebound.maxtech.storage.crafting.hooks.CraftingHooks;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfMenu;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBooks;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.save.KeptList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Recipe Library (recipe book PR 3): capacity is the sum of the memory on the shelves by tier, adds over it are
 * refused, taking memory out of a full book is refused (by a click and through the menu), a second core on a network
 * does nothing for it, the book survives a save and its core being broken and placed again, and a broken shelf drops
 * its memory but leaves every recipe in a book now over capacity, and a recipe with more outputs than the save holds
 * never gets in nor fails the save. Runs with small recipes per tier (2, 3, 5, 7).
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class RecipeLibraryGameTests {
    private static final String[] NAMES = {"recipe_library_capacity_sums", "recipe_library_add_refused",
            "recipe_library_take_refused", "recipe_library_second_core", "recipe_library_book_saved",
            "recipe_library_shelf_break", "recipe_library_too_many_outputs"};
    /** Installs a listener for every book of the level, so it runs in a batch of its own. */
    private static final String HOOKS = "recipe_library_script_hooks";
    /** Runs with KubeJS only (-PwithKubeJs=true): the scripts in {@code src/gametest/kubejs}. */
    private static final String KUBEJS = "kubejs_recipe_book_changes";
    private static final int[] RECIPES = {2, 3, 5, 7};
    private static final BlockPos CORE = new BlockPos(2, 1, 2);
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    /** One more output each than a recipe holds. */
    private static final Item[] OUTPUTS = {Items.STONE, Items.DIRT, Items.SAND, Items.GRAVEL, Items.CLAY_BALL,
            Items.FLINT, Items.BONE};

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], RecipeLibraryGameTests::capacitySums);
        register(NAMES[1], RecipeLibraryGameTests::addRefused);
        register(NAMES[2], RecipeLibraryGameTests::takeRefused);
        register(NAMES[3], RecipeLibraryGameTests::secondCore);
        register(NAMES[4], RecipeLibraryGameTests::bookSaved);
        register(NAMES[5], RecipeLibraryGameTests::shelfBreak);
        register(NAMES[6], RecipeLibraryGameTests::tooManyOutputs);
        register(HOOKS, RecipeLibraryGameTests::scriptHooks);
        if (ModList.get().isLoaded("kubejs")) {
            register(KUBEJS, RecipeLibraryGameTests::kubeJsBookChanges);
        }
    }

    private RecipeLibraryGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(
                MaxtechStorage.id("recipe_library"),
                new StorageTestEnvironment(
                        "crafting.recipeLibrary.tier1Recipes;crafting.recipeLibrary.tier2Recipes;"
                                + "crafting.recipeLibrary.tier3Recipes;crafting.recipeLibrary.tier4Recipes",
                        "2;3;5;7", false));
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id(HOOKS),
                        new StorageTestEnvironment(
                                "crafting.recipeLibrary.tier1Recipes;crafting.recipeLibrary.tier2Recipes;"
                                        + "crafting.recipeLibrary.tier3Recipes;crafting.recipeLibrary.tier4Recipes",
                                "2;3;5;7", false)),
                HOOKS, MaxtechStorage.id("empty_16x12x16"), 200);
        if (ModList.get().isLoaded("kubejs")) {
            StorageTests.test(event,
                    event.registerEnvironment(MaxtechStorage.id(KUBEJS),
                            new StorageTestEnvironment(
                                    "crafting.recipeLibrary.tier1Recipes;crafting.recipeLibrary.tier2Recipes;"
                                            + "crafting.recipeLibrary.tier3Recipes;crafting.recipeLibrary.tier4Recipes",
                                    "2;3;5;7", false)),
                    KUBEJS, MaxtechStorage.id("empty_16x12x16"), 200);
        }
    }

    /** A stone-from-cobble machine recipe with a new id. */
    private static Recipe recipe() {
        return new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(COBBLE), 1, Optional.empty(), false)),
                List.of(COBBLE), List.of(new PatternOutput(STONE, 1, 1f)), Optional.empty(), Optional.empty(),
                new WorkerType.Machine(new WorkerType.Target.Group("furnaces")), 0, true, Recipe.Source.MANUAL,
                Recipe.Substitutes.NONE, Map.of());
    }

    private static ItemStack memory(int tier) {
        return new ItemStack(LibraryContent.MEMORY.get(tier - 1).get());
    }

    private static LibraryCoreBlockEntity core(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, LibraryCoreBlockEntity.class);
    }

    private static LibraryShelfBlockEntity shelf(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, LibraryShelfBlockEntity.class);
    }

    /** A core at {@link #CORE} with shelves east of it in a row; returns the shelves' positions. */
    private static List<BlockPos> library(GameTestHelper helper, int shelves) {
        helper.setBlock(CORE, LibraryContent.CORE.get());
        List<BlockPos> placed = new ArrayList<>();
        for (int i = 1; i <= shelves; i++) {
            BlockPos pos = CORE.east(i);
            helper.setBlock(pos, LibraryContent.SHELF.get());
            placed.add(pos);
        }
        return placed;
    }

    private static void formed(GameTestHelper helper, BlockPos core) {
        helper.assertTrue(core(helper, core).formed(), "library formed");
    }

    /**
     * Shelves of mixed tiers add up per tier; a shelf that does not touch the library adds nothing, and memory taken
     * out comes off again.
     */
    private static void capacitySums(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 2);
        BlockPos loose = CORE.south(4);
        helper.setBlock(loose, LibraryContent.SHELF.get());
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            LibraryShelfBlockEntity first = shelf(helper, shelves.get(0));
            LibraryShelfBlockEntity second = shelf(helper, shelves.get(1));
            helper.assertTrue(first.insert(memory(1)), "tier 1 in");
            helper.assertTrue(first.insert(memory(4)), "tier 4 in");
            helper.assertTrue(second.insert(memory(2)), "tier 2 in");
            helper.assertTrue(second.insert(memory(3)), "tier 3 in");
            helper.assertTrue(second.insert(memory(3)), "second tier 3 in");
            helper.assertTrue(shelf(helper, loose).insert(memory(4)), "loose shelf filled");
            LibraryCoreBlockEntity core = core(helper, CORE);
            helper.assertValueEqual(core.capacity(), RECIPES[0] + RECIPES[3] + RECIPES[1] + 2 * RECIPES[2],
                    "capacity of both shelves");
            helper.assertValueEqual(core.shelves(), 2, "shelves counted");
            helper.assertValueEqual(core.memories(), 5, "memory counted");
            ItemStack taken = second.take(1, helper.makeMockPlayer(GameType.SURVIVAL));
            helper.assertValueEqual(taken.getItem(), LibraryContent.MEMORY_3.get(), "tier 3 taken");
            helper.assertValueEqual(core.capacity(), RECIPES[0] + RECIPES[3] + RECIPES[1] + RECIPES[2],
                    "capacity after taking one");
        }).thenSucceed();
    }

    /** Adds fill the book to its capacity; the next is refused, a duplicate id too, and the book is unchanged. */
    private static void addRefused(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            shelf(helper, shelves.get(0)).insert(memory(2));
            LibraryCoreBlockEntity core = core(helper, CORE);
            List<Recipe> added = new ArrayList<>();
            for (int i = 0; i < RECIPES[1]; i++) {
                Recipe recipe = recipe();
                helper.assertValueEqual(core.add(recipe), RecipeBook.AddResult.ADDED, "add " + i);
                added.add(recipe);
            }
            helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.FULL, "add over capacity");
            helper.assertValueEqual(core.add(added.get(0)), RecipeBook.AddResult.DUPLICATE, "duplicate id");
            helper.assertValueEqual(core.book().size(), RECIPES[1], "book unchanged");
            helper.assertTrue(core.remove(added.get(0).id()), "removed one");
            helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.ADDED, "room again");
        }).thenSucceed();
    }

    /**
     * The script hooks ({@link CraftingHooks}, KubeJS's {@code recipeBookChanged}) hear each kind of book change once,
     * before it is made: added, disabled, enabled, edited, removed. A listener that refuses leaves the book as it was:
     * an add answers {@code REFUSED}, an update or a removal false.
     */
    private static void scriptHooks(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            shelf(helper, shelves.get(0)).insert(memory(2));
            LibraryCoreBlockEntity core = core(helper, CORE);
            HookRecorder recorder = HookRecorder.install();
            Recipe recipe = recipe();
            helper.assertValueEqual(core.add(recipe), RecipeBook.AddResult.ADDED, "added");
            Recipe off = with(recipe, false, 0);
            helper.assertTrue(core.update(off), "disabled");
            helper.assertTrue(core.update(recipe), "enabled");
            helper.assertTrue(core.update(with(recipe, true, 5)), "edited");
            helper.assertTrue(core.remove(recipe.id()), "removed");
            UUID id = recipe.id();
            helper.assertValueEqual(recorder.calls,
                    List.of("added " + id, "disabled " + id, "enabled " + id, "edited " + id, "removed " + id),
                    "one call per change, in order");

            Recipe kept = recipe();
            helper.assertValueEqual(core.add(kept), RecipeBook.AddResult.ADDED, "added before refusing");
            recorder.refuseBook = true;
            helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.REFUSED, "add refused");
            helper.assertFalse(core.update(with(kept, false, 0)), "update refused");
            helper.assertFalse(core.remove(kept.id()), "removal refused");
            helper.assertValueEqual(core.book().size(), 1, "book unchanged");
            helper.assertValueEqual(core.book().get(kept.id()), Optional.of(kept), "recipe unchanged");
            helper.assertValueEqual(core.add(kept), RecipeBook.AddResult.DUPLICATE,
                    "a duplicate is answered before the hook");
            helper.assertValueEqual(recorder.calls.size(), 9, "refused changes heard, the duplicate not");
        }).thenSucceed();
    }

    /**
     * {@link #scriptHooks} with the real KubeJS: the server script hears a book add and edit, and cancels every change
     * to a recipe that makes dragon eggs, so its add answers {@code REFUSED}, and an edit and a removal of a recipe
     * changed to make them are refused, leaving the book as it was.
     */
    private static void kubeJsBookChanges(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            shelf(helper, shelves.get(0)).insert(memory(2));
            LibraryCoreBlockEntity core = core(helper, CORE);
            Recipe recipe = recipe();
            helper.assertValueEqual(core.add(recipe), RecipeBook.AddResult.ADDED, "added");
            helper.assertTrue(core.update(with(recipe, true, 5)), "edited");
            helper.assertTrue(KubeJsProbe.lines().contains("book added:" + recipe.id() + ":false"), "heard the add");
            helper.assertTrue(KubeJsProbe.lines().contains("book edited:" + recipe.id() + ":false"), "heard the edit");
            Recipe egg = egg(recipe());
            helper.assertValueEqual(core.add(egg), RecipeBook.AddResult.REFUSED,
                    "the script refused the add: " + KubeJsProbe.lines());
            helper.assertFalse(core.update(egg(recipe)), "the script refused the edit");
            helper.assertTrue(KubeJsProbe.lines().contains("book added:" + egg.id() + ":true"),
                    "heard the refused add");
            helper.assertValueEqual(core.book().size(), 1, "book unchanged");
            helper.assertValueEqual(core.book().get(recipe.id()), Optional.of(with(recipe, true, 5)),
                    "recipe unchanged");
        }).thenSucceed();
    }

    /** {@code base} making a dragon egg, which the KubeJS test script refuses. */
    private static Recipe egg(Recipe base) {
        return new Recipe(base.id(), base.mode(), base.inputs(), base.picked(),
                List.of(new PatternOutput(StorageKeys.of(ItemKey.of(Items.DRAGON_EGG)), 1, 1f)), base.recipeType(),
                base.recipe(), base.worker(), base.priority(), base.enabled(), base.source(), base.substitutes(),
                base.overrides());
    }

    private static Recipe with(Recipe base, boolean enabled, int priority) {
        return new Recipe(base.id(), base.mode(), base.inputs(), base.picked(), base.outputs(), base.recipeType(),
                base.recipe(), base.worker(), priority, enabled, base.source(), base.substitutes(), base.overrides());
    }

    /**
     * With the book full, taking memory out is refused by a sneak-click and through the menu (a quick move and a
     * pick-up), and the memory stays; with a second memory in, one may go.
     */
    private static void takeRefused(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            LibraryShelfBlockEntity shelf = shelf(helper, shelves.get(0));
            shelf.insert(memory(1));
            LibraryCoreBlockEntity core = core(helper, CORE);
            for (int i = 0; i < RECIPES[0]; i++) {
                core.add(recipe());
            }
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.assertTrue(shelf.takeRefusal(0) != null, "refusal given");
            helper.assertTrue(shelf.take(0, player).isEmpty(), "click refused");
            LibraryShelfMenu menu = LibraryShelfMenu.forShelf(0, player.getInventory(), shelf);
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertTrue(menu.getCarried().isEmpty(), "nothing carried");
            helper.assertValueEqual(shelf.memory(0).getItem(), LibraryContent.MEMORY_1.get(), "memory stays");
            helper.assertFalse(player.getInventory().contains(memory(1)), "none in the inventory");
            helper.assertValueEqual(core.book().size(), RECIPES[0], "recipes stay");
            shelf.insert(memory(1));
            helper.assertTrue(shelf.takeRefusal(1) == null, "a spare memory may go");
            helper.assertFalse(shelf.take(1, player).isEmpty(), "spare taken");
            helper.assertTrue(shelf.take(0, player).isEmpty(), "the last needed one still refused");
        }).thenSucceed();
    }

    /**
     * Two library cores on one network: the first serves it, the second shows the standby line and adds nothing for the
     * network; once the first is broken the second serves.
     */
    private static void secondCore(GameTestHelper helper) {
        BlockPos controller = new BlockPos(1, 1, 8);
        helper.setBlock(controller, ControllerContent.CONTROLLER.get());
        for (int x = 2; x <= 10; x++) {
            ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 8)),
                    CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }
        BlockPos first = new BlockPos(3, 1, 9);
        BlockPos second = new BlockPos(8, 1, 9);
        helper.setBlock(first, LibraryContent.CORE.get());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(core(helper, first).inCharge(), "first serves"))
                .thenExecute(() -> helper.setBlock(second, LibraryContent.CORE.get()))
                .thenWaitUntil(() -> helper.assertTrue(core(helper, second).network() != null, "second joined"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, controller);
                    helper.assertTrue(RecipeLibraries.inCharge(network) == core(helper, first), "first in charge");
                    LibraryCoreBlockEntity standby = core(helper, second);
                    helper.assertTrue(standby.standby(), "second on standby");
                    helper.assertFalse(standby.inCharge(), "second does not serve");
                    helper.assertValueEqual(standby.statusLine().getString(),
                            "This network already has a recipe library", "standby line");
                    helper.destroyBlock(first);
                }).thenWaitUntil(() -> helper.assertTrue(core(helper, second).inCharge(), "second serves once alone"))
                .thenSucceed();
    }

    /**
     * Recipes come back equal through the book's save file codec, and the core broken and placed again from its item
     * elsewhere opens the same book.
     */
    private static void bookSaved(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        BlockPos elsewhere = CORE.south(5);
        UUID[] id = new UUID[1];
        List<Recipe> samples = RecipeGameTests.samples();
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            LibraryShelfBlockEntity shelf = shelf(helper, shelves.get(0));
            for (int i = 0; i < 2; i++) {
                shelf.insert(memory(4));
            }
            LibraryCoreBlockEntity core = core(helper, CORE);
            for (Recipe recipe : samples) {
                helper.assertValueEqual(core.add(recipe), RecipeBook.AddResult.ADDED, "add " + recipe.mode());
            }
            id[0] = core.libraryId();
            int index = RecipeBooks.shardOf(id[0]);
            RecipeBooks.Shard shard = RecipeBooks.shard(helper.getLevel().getServer(), index);
            RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            Tag saved = RecipeBooks.shardType(index).codec().encodeStart(ops, shard).getOrThrow();
            RecipeBooks.Shard loaded = RecipeBooks.shardType(index).codec().parse(ops, saved).getOrThrow();
            RecipeBook book = loaded.books().get(id[0]);
            if (book == null) {
                throw new GameTestAssertException("No book in the loaded file");
            }
            helper.assertValueEqual(List.copyOf(book.recipes()), samples, "recipes after load");
            ItemStack item = new ItemStack(LibraryContent.CORE.get());
            item.applyComponents(core.collectComponents());
            helper.assertValueEqual(item.get(ModDataComponents.RECIPE_LIBRARY.get()), id[0], "id on the item");
            helper.destroyBlock(CORE);
            helper.setBlock(elsewhere, LibraryContent.CORE.get());
            core(helper, elsewhere).applyComponentsFromItemStack(item);
        }).thenExecute(() -> {
            LibraryCoreBlockEntity placed = core(helper, elsewhere);
            helper.assertValueEqual(placed.libraryId(), id[0], "same library id");
            helper.assertValueEqual(List.copyOf(placed.book().recipes()), samples, "same book");
        }).thenSucceed();
    }

    /**
     * A shelf broken out of a full book drops itself with its memory; the book keeps every recipe, is over its capacity
     * and refuses new ones until memory is added again.
     */
    private static void shelfBreak(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 2);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            shelf(helper, shelves.get(0)).insert(memory(1));
            shelf(helper, shelves.get(1)).insert(memory(2));
            LibraryCoreBlockEntity core = core(helper, CORE);
            for (int i = 0; i < RECIPES[0] + RECIPES[1]; i++) {
                helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.ADDED, "fill " + i);
            }
            // Broken as a player breaks it: with drops.
            helper.getLevel().destroyBlock(helper.absolutePos(shelves.get(1)), true);
        }).thenWaitUntil(() -> helper.assertValueEqual(core(helper, CORE).capacity(), RECIPES[0], "capacity drops"))
                .thenExecute(() -> {
                    LibraryCoreBlockEntity core = core(helper, CORE);
                    helper.assertValueEqual(core.book().size(), RECIPES[0] + RECIPES[1], "every recipe kept");
                    helper.assertTrue(core.overCapacity(), "over capacity");
                    helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.FULL, "adds refused");
                    AABB around = new AABB(helper.absolutePos(shelves.get(1))).inflate(2);
                    List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
                    ItemStack dropped = ItemStack.EMPTY;
                    for (ItemEntity entity : drops) {
                        if (entity.getItem().is(LibraryContent.SHELF.get().asItem())) {
                            dropped = entity.getItem();
                        }
                    }
                    helper.assertFalse(dropped.isEmpty(), "shelf dropped");
                    ItemContainerContents contents = dropped.getOrDefault(DataComponents.CONTAINER,
                            ItemContainerContents.EMPTY);
                    helper.assertValueEqual(contents.copyOne().getItem(), LibraryContent.MEMORY_2.get(),
                            "memory in the shelf's item");
                    for (ItemEntity entity : drops) {
                        entity.discard();
                    }
                    shelf(helper, shelves.get(0)).insert(memory(2));
                    helper.assertFalse(core.overCapacity(), "fits again");
                    helper.assertValueEqual(core.add(recipe()), RecipeBook.AddResult.FULL, "exactly full");
                }).thenSucceed();
    }

    /** {@link #recipe()} with {@code outputs} outputs of different items. */
    private static Recipe recipe(int outputs) {
        Recipe base = recipe();
        List<PatternOutput> made = new ArrayList<>();
        for (int i = 0; i < outputs; i++) {
            made.add(new PatternOutput(StorageKeys.of(ItemKey.of(OUTPUTS[i])), 1, 1f));
        }
        return new Recipe(base.id(), base.mode(), base.inputs(), base.picked(), made, base.recipeType(), base.recipe(),
                base.worker(), base.priority(), base.enabled(), base.source(), base.substitutes(), base.overrides());
    }

    /**
     * A recipe with 7 outputs (the save holds 6) used to get into a book through code and then fail every save of the
     * world: now the book refuses it on add and update, the save writes the rest when one slips into a list anyway, and
     * detection lists such a game recipe greyed with its first 6 outputs instead of offering it. The book refuses an
     * amount over what the save holds the same way.
     */
    private static void tooManyOutputs(GameTestHelper helper) {
        List<BlockPos> shelves = library(helper, 1);
        helper.startSequence().thenWaitUntil(() -> formed(helper, CORE)).thenExecute(() -> {
            shelf(helper, shelves.get(0)).insert(memory(4));
            LibraryCoreBlockEntity core = core(helper, CORE);
            Recipe six = recipe(PatternCodecs.MAX_OUTPUTS);
            helper.assertValueEqual(core.add(six), RecipeBook.AddResult.ADDED, "six outputs fit");
            Recipe seven = recipe(PatternCodecs.MAX_OUTPUTS + 1);
            helper.assertValueEqual(core.add(seven), RecipeBook.AddResult.TOO_LARGE, "seven refused");
            Recipe grown = new Recipe(six.id(), six.mode(), six.inputs(), six.picked(), seven.outputs(),
                    six.recipeType(), six.recipe(), six.worker(), six.priority(), six.enabled(), six.source(),
                    six.substitutes(), six.overrides());
            helper.assertFalse(core.update(grown), "update to seven refused");
            helper.assertValueEqual(List.copyOf(core.book().recipes()), List.of(six), "book unchanged");
            Recipe base = recipe();
            Recipe huge = new Recipe(base.id(), base.mode(), base.inputs(), base.picked(),
                    List.of(new PatternOutput(STONE, PatternCodecs.MAX_AMOUNT + 1, 1f)), base.recipeType(),
                    base.recipe(), base.worker(), base.priority(), base.enabled(), base.source(), base.substitutes(),
                    base.overrides());
            helper.assertValueEqual(core.add(huge), RecipeBook.AddResult.TOO_LARGE, "an amount over the cap refused");
            helper.assertTrue(RecipeCodecs.RECIPE
                    .encodeStart(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), huge)
                    .isError(), "the codec refuses that amount");

            RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            int index = RecipeBooks.shardOf(core.libraryId());
            RecipeBooks.Shard shard = RecipeBooks.shard(helper.getLevel().getServer(), index);
            helper.assertTrue(RecipeBooks.shardType(index).codec().encodeStart(ops, shard).isSuccess(), "book saves");
            helper.assertTrue(RecipeCodecs.RECIPE.encodeStart(ops, seven).isError(), "the codec refuses seven");
            Tag list = KeptList.codec(RecipeCodecs.RECIPE).encodeStart(ops, KeptList.of(List.of(six, seven)))
                    .getOrThrow();
            KeptList<Recipe> read = KeptList.codec(RecipeCodecs.RECIPE).parse(ops, list).getOrThrow();
            helper.assertValueEqual(read.known(), List.of(six), "the list saves the rest");

            DetectBuilder builder = new DetectBuilder().item(new ItemStack(Items.COBBLESTONE), 1);
            for (Item output : OUTPUTS) {
                builder.output(new ItemStack(output));
            }
            DetectedRecipe detected = builder.build(MaxtechStorage.id("seven_outputs"),
                    ResourceLocation.withDefaultNamespace("smelting"), Recipe.Mode.PROCESSING);
            if (detected == null) {
                throw new GameTestAssertException("seven outputs not detected at all");
            }
            helper.assertValueEqual(detected.blocked(), DetectReason.TOO_MANY_OUTPUTS, "detected greyed");
            helper.assertValueEqual(detected.outputs().size(), PatternCodecs.MAX_OUTPUTS, "first six shown");
            helper.assertTrue(detected.toRecipe(WorkerType.crafter()).isEmpty(), "cannot be enabled");
        }).thenSucceed();
    }
}
