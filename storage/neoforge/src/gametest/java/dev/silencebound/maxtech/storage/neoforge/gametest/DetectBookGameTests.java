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
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBooks;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Recipe Book's detected list (recipe book PR 8): an interface facing a furnace lists its smelting recipes greyed;
 * enabling one puts it in the book, where the planner uses it, and disabling takes it out; a stonecutter, which no
 * interface fills, lists Crafter recipes greyed for want of a worker; an enabled recipe whose game recipe is gone
 * stays, greyed as missing and not planned; an enabled one whose game recipe changed takes the new body, or is marked
 * missing when the book cannot save it; the list pages and searches on the server and its payload survives the trip.
 * Layout: a powered controller at x = 1, a test storage device at x = 2, the library core at x = 3 with a shelf south
 * of it, the interface at x = 4 and the faced block at x = 5.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DetectBookGameTests {
    private static final String[] NAMES = {"detect_book_enable", "detect_book_no_worker", "detect_book_missing",
            "detect_book_pages", "detect_book_payload", "detect_book_refresh", "detect_book_refresh_refused"};
    private static final StoredKey<ItemKey> RAW = item(Items.RAW_IRON);
    private static final StoredKey<ItemKey> INGOT = item(Items.IRON_INGOT);
    private static final StoredKey<ItemKey> COBBLE = item(Items.COBBLESTONE);
    private static final ResourceLocation RAW_SMELTING = ResourceLocation
            .withDefaultNamespace("iron_ingot_from_smelting_raw_iron");
    private static final WorkerType FURNACES = new WorkerType.Machine(
            new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("furnace")));
    private static final BlockPos CORE = NetworkGameTests.at(3);
    private static final BlockPos IFACE = NetworkGameTests.at(4);
    private static final BlockPos FACED = NetworkGameTests.at(5);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], DetectBookGameTests::enable);
        register(NAMES[1], DetectBookGameTests::noWorker);
        register(NAMES[2], DetectBookGameTests::missing);
        register(NAMES[3], DetectBookGameTests::pages);
        register(NAMES[4], DetectBookGameTests::payload);
        register(NAMES[5], DetectBookGameTests::refresh);
        register(NAMES[6], DetectBookGameTests::refreshRefused);
    }

    private DetectBookGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("detect_book"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** Controller, storage, a library with memory, an interface and {@code faced} east of it. */
    private static void setUp(GameTestHelper helper, Block faced) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FACED, faced);
    }

    /** Waits until the library serves the network and the interface has looked at {@code faced}. */
    private static void ready(GameTestHelper helper, Block faced) {
        LibraryCoreBlockEntity core = core(helper);
        helper.assertTrue(core.formed() && core.inCharge(), "the library serves the network");
        if (core.capacity() == 0) {
            GameTestHelpers.getBlockEntity(helper, CORE.south(), LibraryShelfBlockEntity.class)
                    .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
        }
        helper.assertTrue(core.capacity() > 0, "memory counted");
        helper.assertTrue(network(helper).recipes().facedBlocks().contains(faced), "the interface looked");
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

    private static DetectedRecipes.Row row(NetworkState network, UUID id) {
        for (DetectedRecipes.Row row : DetectedRecipes.rows(network)) {
            if (row.bookId().equals(id)) {
                return row;
            }
        }
        throw new GameTestAssertException("no row " + id);
    }

    /**
     * The furnace's recipes are listed greyed and runnable; enabling raw iron smelting adds its reference to the book
     * and the planner uses it; disabling removes it again.
     */
    private static void enable(GameTestHelper helper) {
        setUp(helper, Blocks.FURNACE);
        UUID id = DetectedRecipe.bookId(RAW_SMELTING, FURNACES);
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.FURNACE)).thenExecute(() -> {
            NetworkState network = network(helper);
            DetectedRecipes.Row row = row(network, id);
            helper.assertTrue(!row.enabled() && row.reason() == null && row.canEnable(), "greyed and runnable");
            helper.assertValueEqual(row.worker(), FURNACES, "on the furnace");
            NetworkGameTests.insert(network, RAW, 4);
            helper.assertTrue(!CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "not planned yet");
            helper.assertValueEqual(DetectedRecipes.toggle(network, id, true), DetectedRecipes.Toggle.ENABLED,
                    "enabled");
            Recipe held = core(helper).book().get(id).orElseThrow(() -> new GameTestAssertException("not in book"));
            helper.assertValueEqual(held.source(), Recipe.Source.DETECTED, "a detected recipe");
            helper.assertValueEqual(held.recipe(), Optional.of(RAW_SMELTING), "referencing the game recipe");
            helper.assertTrue(row(network, id).enabled(), "the row shows it enabled");
            helper.assertTrue(CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "planned now");
            helper.assertValueEqual(DetectedRecipes.toggle(network, id, false), DetectedRecipes.Toggle.DISABLED,
                    "disabled");
            helper.assertTrue(core(helper).book().get(id).isEmpty(), "out of the book");
            helper.assertTrue(!row(network, id).enabled(), "greyed again");
        }).thenSucceed();
    }

    /** A stonecutter is no machine: its recipes run on the Crafter, of which the network has none. */
    private static void noWorker(GameTestHelper helper) {
        setUp(helper, Blocks.STONECUTTER);
        UUID id = DetectedRecipe.bookId(ResourceLocation.withDefaultNamespace("stone_bricks_from_stone_stonecutting"),
                WorkerType.crafter());
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.STONECUTTER)).thenExecute(() -> {
            NetworkState network = network(helper);
            helper.assertTrue(network.recipes().workers().isEmpty(), "a stonecutter makes no worker");
            DetectedRecipes.Row row = row(network, id);
            helper.assertTrue(row.reason() == DetectReason.NO_WORKER, "no Crafter: " + row.reason());
            helper.assertTrue(row.canEnable(), "it may still be enabled for a Crafter to come");
        }).thenSucceed();
    }

    /**
     * An enabled detected recipe whose game recipe is gone (as after a datapack reload removed it) stays in the book
     * and the list, greyed as missing, and the planner leaves it out.
     */
    private static void missing(GameTestHelper helper) {
        setUp(helper, Blocks.FURNACE);
        ResourceLocation gone = MaxtechStorage.id("gone_from_the_pack");
        UUID id = DetectedRecipe.bookId(gone, FURNACES);
        Recipe stale = new Recipe(id, Recipe.Mode.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(RAW), 1, Optional.empty(), false)), List.of(RAW),
                List.of(new PatternOutput(INGOT, 1, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("smelting")), Optional.of(gone), FURNACES, 0, true,
                Recipe.Source.DETECTED, Recipe.Substitutes.NONE, Map.of());
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.FURNACE)).thenExecute(() -> {
            NetworkState network = network(helper);
            NetworkGameTests.insert(network, RAW, 4);
            helper.assertValueEqual(core(helper).add(stale), RecipeBook.AddResult.ADDED, "added");
            helper.assertTrue(!CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "a missing one plans not");
            DetectedRecipes.Row row = row(network, id);
            helper.assertTrue(row.enabled(), "still enabled in the book");
            helper.assertTrue(row.reason() == DetectReason.MISSING, "greyed as missing: " + row.reason());
            helper.assertTrue(core(helper).book().get(id).isPresent(), "kept in the book");
        }).thenSucceed();
    }

    /**
     * The furnace's long list comes in pages of 50 without overlap; a search narrows it; a page past the end clamps.
     */
    private static void pages(GameTestHelper helper) {
        setUp(helper, Blocks.FURNACE);
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.FURNACE)).thenExecute(() -> {
            NetworkState network = network(helper);
            DetectedRecipes.Page first = DetectedRecipes.page(network, 0, "");
            helper.assertTrue(first.pages() >= 2, "more than one page: " + first.total());
            helper.assertValueEqual(first.rows().size(), DetectedRecipes.PAGE_SIZE, "a full page");
            DetectedRecipes.Page second = DetectedRecipes.page(network, 1, "");
            Set<UUID> ids = new HashSet<>();
            for (DetectedRecipes.Row row : first.rows()) {
                ids.add(row.bookId());
            }
            for (DetectedRecipes.Row row : second.rows()) {
                helper.assertTrue(ids.add(row.bookId()), "pages do not overlap");
            }
            DetectedRecipes.Page last = DetectedRecipes.page(network, 999, "");
            helper.assertValueEqual(last.page(), last.pages() - 1, "clamped to the last page");
            DetectedRecipes.Page iron = DetectedRecipes.page(network, 0, "IRON_INGOT");
            helper.assertTrue(iron.total() > 0 && iron.total() < first.total(), "the search narrows the list");
            for (DetectedRecipes.Row row : iron.rows()) {
                helper.assertTrue(
                        row.recipe().toString().contains("iron_ingot") || row.outputs().getFirst().key().equals(INGOT),
                        "a match: " + row.recipe());
            }
        }).thenSucceed();
    }

    /** A page goes through its stream codec and back unchanged, rows, reasons and worker types included. */
    private static void payload(GameTestHelper helper) {
        setUp(helper, Blocks.STONECUTTER);
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.STONECUTTER)).thenExecute(() -> {
            BookList.Page found = BookList.page(network(helper), 0, BookList.View.ALL);
            List<DetectPayloads.Entry> entries = found.rows().stream()
                    .map(row -> DetectPayloads.Entry.of(row, false, BookPreferences.NONE)).toList();
            DetectPayloads.Page page = new DetectPayloads.Page(7, found.page(), found.pages(), found.total(),
                    BookList.View.ALL, entries, true, BookList.library(network(helper)), 3, true, List.of());
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            DetectPayloads.Page.CODEC.encode(buffer, page);
            DetectPayloads.Page read = DetectPayloads.Page.CODEC.decode(buffer);
            helper.assertValueEqual(read, page, "the same page");
            helper.assertTrue(!read.entries().isEmpty(), "with rows");
            helper.assertValueEqual(read.entries().getFirst().reason(), Optional.of(DetectReason.NO_WORKER),
                    "the reason kept");
        }).thenSucceed();
    }

    /**
     * A detected raw iron smelting recipe saved with another body (as before a datapack changed the game recipe), with
     * {@code priority}.
     */
    private static Recipe staleSmelting(int priority) {
        return new Recipe(DetectedRecipe.bookId(RAW_SMELTING, FURNACES), Recipe.Mode.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(COBBLE), 2, Optional.empty(), false)),
                List.of(COBBLE), List.of(new PatternOutput(INGOT, 3, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("smelting")), Optional.of(RAW_SMELTING), FURNACES,
                priority, true, Recipe.Source.DETECTED, Recipe.Substitutes.NONE, Map.of());
    }

    /** The current body of raw iron smelting for furnaces, as detection reads it. */
    private static Recipe freshSmelting(GameTestHelper helper) {
        DetectedRecipe found = WorkerRecipeIndex.of(helper.getLevel().getServer())
                .type(ResourceLocation.withDefaultNamespace("smelting")).byId().get(RAW_SMELTING);
        if (found == null) {
            throw new GameTestAssertException("raw iron smelting not detected");
        }
        return found.toRecipe(FURNACES).orElseThrow(() -> new GameTestAssertException("cannot be enabled"));
    }

    /**
     * An enabled detected recipe whose game recipe changed takes the new inputs and outputs at the next refresh and
     * keeps its own settings (priority, switches); it is not marked missing.
     */
    private static void refresh(GameTestHelper helper) {
        setUp(helper, Blocks.FURNACE);
        Recipe stale = staleSmelting(7);
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.FURNACE)).thenExecute(() -> {
            RecipeBook book = core(helper).book();
            helper.assertValueEqual(core(helper).add(stale), RecipeBook.AddResult.ADDED, "added");
            book.refreshDetected(WorkerRecipeIndex.of(helper.getLevel().getServer()));
            Recipe fresh = freshSmelting(helper);
            Recipe now = book.get(stale.id()).orElseThrow(() -> new GameTestAssertException("gone from the book"));
            helper.assertValueEqual(now.inputs(), fresh.inputs(), "the game recipe's inputs");
            helper.assertValueEqual(now.outputs(), fresh.outputs(), "the game recipe's outputs");
            helper.assertValueEqual(now.picked(), fresh.picked(), "the game recipe's picked keys");
            helper.assertValueEqual(now.priority(), 7, "its priority kept");
            helper.assertTrue(now.enabled(), "still enabled");
            helper.assertFalse(book.missing(stale.id()), "not missing");
        }).thenSucceed();
    }

    /**
     * A detected recipe whose new body the book cannot save (here a priority out of range from an old save, which the
     * refreshed recipe keeps) stays as it was and is marked missing, so it is not planned with a stale body.
     */
    private static void refreshRefused(GameTestHelper helper) {
        setUp(helper, Blocks.FURNACE);
        Recipe stale = staleSmelting(BookList.MAX_PRIORITY + 1);
        helper.startSequence().thenWaitUntil(() -> ready(helper, Blocks.FURNACE)).thenExecute(() -> {
            RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            UUID library = UUID.randomUUID();
            CompoundTag entry = new CompoundTag();
            entry.put("id", UUIDUtil.CODEC.encodeStart(ops, library).getOrThrow());
            ListTag recipes = new ListTag();
            recipes.add(RecipeCodecs.RECIPE.encodeStart(ops, stale).getOrThrow());
            entry.put("recipes", recipes);
            ListTag shard = new ListTag();
            shard.add(entry);
            RecipeBook book = RecipeBooks.shardType(0).codec().parse(ops, shard).getOrThrow().books().get(library);
            if (book == null) {
                throw new GameTestAssertException("the book did not load");
            }
            book.refreshDetected(WorkerRecipeIndex.of(helper.getLevel().getServer()));
            helper.assertTrue(book.missing(stale.id()), "marked missing");
            helper.assertValueEqual(book.get(stale.id()), Optional.of(stale), "kept as it was");
            helper.assertFalse(book.plannable().contains(stale), "not planned");
        }).thenSucceed();
    }
}
