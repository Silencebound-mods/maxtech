package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.RecipeFinder;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.request.CraftDestinations;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A craft requested with no recipe in the book (finding design, item 7): the offer lists the furnace's recipes for iron
 * ingots, the one whose raw iron storage holds first and picked without asking (smelting prefers the furnace after the
 * blast furnace by default); a pick of a recipe not on offer, or of no amount, changes nothing; the pick adds the
 * recipe and starts the job; Undo cancels the job and takes the recipe out again, and no iron is made or lost. Undo
 * before the plan comes back starts nothing; Undo puts back a recipe the book held switched off, and leaves one that
 * was changed since; Undo after the job finished takes the recipe back and keeps the ingot; after the window it is
 * refused; a player with view access cannot pick, nor undo once only view is left. A powered controller at x = 1, a
 * storage device at x = 2 with a CPU on it, a terminal at x = 3, the library core at x = 4 with a shelf south of it, an
 * interface at x = 5 and a furnace at x = 6.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookPickGameTests {
    private static final String AUTO = "book_pick_auto";
    private static final String[] UNDO = {"book_pick_undo_plan", "book_pick_undo_kept", "book_pick_undo_finished",
            "book_pick_undo_access"};
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> IRON_INGOT = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final ResourceLocation RAW_SMELTING = ResourceLocation
            .withDefaultNamespace("iron_ingot_from_smelting_raw_iron");
    private static final BlockPos TERMINAL = NetworkGameTests.at(3);
    private static final BlockPos CORE = NetworkGameTests.at(4);
    private static final BlockPos IFACE = NetworkGameTests.at(5);
    private static final BlockPos FACED = NetworkGameTests.at(6);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(AUTO, BookPickGameTests::auto);
        register(UNDO[0], BookPickGameTests::undoPlan);
        register(UNDO[1], BookPickGameTests::undoKept);
        register(UNDO[2], BookPickGameTests::undoFinished);
        register(UNDO[3], BookPickGameTests::undoAccess);
    }

    private BookPickGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("book_pick"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, environment, AUTO, MaxtechStorage.id("empty_16x12x16"), 400);
        for (String name : UNDO) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 1200);
        }
    }

    private static NetworkState network(GameTestHelper helper) {
        NetworkState network = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class).deviceLink()
                .network();
        if (network == null) {
            throw new GameTestAssertException("the interface is in no network");
        }
        return network;
    }

    private static LibraryCoreBlockEntity core(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, CORE, LibraryCoreBlockEntity.class);
    }

    /** The layout; with {@code crafter} secured, its owner first and {@code crafter} with craft access. */
    private static ServerPlayer setUp(GameTestHelper helper, String name, boolean secured) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        helper.setBlock(TERMINAL, TerminalContent.TERMINAL.get());
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FACED, Blocks.FURNACE);
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), name);
        if (secured) {
            ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), name + "_owner");
            NetworkGameTests.controllerEntity(helper, controller).setOwner(OwnerRecord.of(owner));
            ControllerClusterGameTests.expansion(helper, controller.above(), ExpansionContent.SECURITY_MODULE);
            access(helper, player, AccessLevel.CRAFT);
        }
        BlockPos at = helper.absolutePos(TERMINAL);
        player.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        return player;
    }

    private static void access(GameTestHelper helper, ServerPlayer player, AccessLevel level) {
        NetworkGameTests.controllerEntity(helper, NetworkGameTests.controller(helper, 1)).setSecurity(
                SecuritySettings.DEFAULT.withPlayer(player.getUUID(), player.getGameProfile().getName(), level));
    }

    private static void ready(GameTestHelper helper) {
        LibraryCoreBlockEntity core = core(helper);
        helper.assertTrue(core.formed() && core.inCharge(), "the library serves the network");
        if (core.capacity() == 0) {
            GameTestHelpers.getBlockEntity(helper, CORE.south(), LibraryShelfBlockEntity.class)
                    .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
        }
        helper.assertTrue(core.capacity() > 0, "memory counted");
        helper.assertTrue(network(helper).recipes().facedBlocks().contains(Blocks.FURNACE), "the interface looked");
    }

    private static TerminalMenu open(GameTestHelper helper, ServerPlayer player, int containerId,
            List<CustomPacketPayload> sent) {
        TerminalMenu menu = TerminalMenu.server(containerId, player.getInventory(),
                GameTestHelpers.getBlockEntity(helper, TERMINAL, TerminalBlockEntity.class), update -> {
                }, sent::add);
        player.containerMenu = menu;
        return menu;
    }

    /** The raw iron recipe on offer for an iron ingot. */
    private static UUID offered(ServerPlayer player, int containerId) {
        RecipeFinder.Found found = RecipeFinder.find(new RecipeFinder.Find(containerId, IRON_INGOT), player);
        if (found == null) {
            throw new GameTestAssertException("no offer");
        }
        for (var candidate : found.candidates()) {
            if (candidate.recipe().equals(Optional.of(RAW_SMELTING))) {
                return candidate.bookId();
            }
        }
        throw new GameTestAssertException("raw iron is not on offer");
    }

    private static boolean pick(ServerPlayer player, int containerId, UUID bookId) {
        return RecipeFinder.pick(
                new RecipeFinder.Pick(containerId, IRON_INGOT, bookId, 1, 1, 0, CraftDestinations.STORAGE), player);
    }

    private static boolean undo(ServerPlayer player, int containerId) {
        return RecipeFinder.undo(new RecipeFinder.Undo(containerId), player);
    }

    /** All the iron in the network and the furnace: raw, smelting or smelted. */
    private static long iron(GameTestHelper helper) {
        NetworkState network = network(helper);
        AbstractFurnaceBlockEntity furnace = GameTestHelpers.getBlockEntity(helper, FACED,
                AbstractFurnaceBlockEntity.class);
        long total = network.amount(RAW_IRON) + network.amount(IRON_INGOT);
        for (int slot = 0; slot < furnace.getContainerSize(); slot++) {
            ItemStack stack = furnace.getItem(slot);
            if (stack.is(Items.RAW_IRON) || stack.is(Items.IRON_INGOT)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean sentNotice(List<CustomPacketPayload> sent, String key) {
        for (CustomPacketPayload payload : sent) {
            if (payload instanceof RequestPayloads.Notice notice && notice.key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static void auto(GameTestHelper helper) {
        ServerPlayer player = setUp(helper, "book_picker", false);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper), RAW_IRON, 8);
            open(helper, player, 41, sent);
            RecipeFinder.Found found = RecipeFinder.find(new RecipeFinder.Find(41, IRON_INGOT), player);
            if (found == null) {
                throw new GameTestAssertException("no offer");
            }
            helper.assertTrue(found.canPick(), "the player may add one");
            helper.assertTrue(found.candidates().size() > 1, "several furnace recipes: " + found.candidates().size());
            helper.assertValueEqual(found.auto(), 0, "the first is picked without asking");
            helper.assertValueEqual(found.candidates().getFirst().recipe().orElseThrow(), RAW_SMELTING,
                    "raw iron first: storage holds it");
            picked[0] = found.candidates().getFirst().bookId();
            helper.assertFalse(RecipeFinder.pick(
                    new RecipeFinder.Pick(41, IRON_INGOT, UUID.randomUUID(), 1, 1, 0, CraftDestinations.STORAGE),
                    player), "a recipe not on offer");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertFalse(RecipeFinder
                    .pick(new RecipeFinder.Pick(41, IRON_INGOT, picked[0], 0, 1, 0, CraftDestinations.STORAGE), player),
                    "no amount");
            helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "nothing added by refused picks");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertFalse(
                    RecipeFinder.pick(
                            new RecipeFinder.Pick(41, RAW_IRON, picked[0], 1, 1, 0, CraftDestinations.STORAGE), player),
                    "the recipe is no offer for another item");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertTrue(RecipeFinder
                    .pick(new RecipeFinder.Pick(41, IRON_INGOT, picked[0], 1, 2, 0, CraftDestinations.STORAGE), player),
                    "the pick");
            helper.assertTrue(core(helper).book().get(picked[0]).map(recipe -> recipe.enabled()).orElse(false),
                    "the recipe is in the book, on");
            helper.assertTrue(sent.stream().anyMatch(payload -> payload instanceof RecipeFinder.Picked),
                    "the client heard");
        }).thenWaitUntil(() -> helper.assertTrue(
                RecipeFinder.last(player.getUUID()).flatMap(RecipeFinder.Picking::job).isPresent(), "the job started"))
                .thenWaitUntil(
                        () -> helper.assertTrue(network(helper).amount(RAW_IRON) < 8, "the job took raw iron out"))
                .thenExecute(() -> {
                    UUID job = RecipeFinder.last(player.getUUID()).flatMap(RecipeFinder.Picking::job).orElseThrow();
                    helper.assertTrue(running(network(helper), job), "the job is on the network");
                    helper.assertTrue(RecipeFinder.undo(new RecipeFinder.Undo(41), player), "undo");
                    helper.assertFalse(running(network(helper), job), "the job is cancelled");
                    helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "the recipe is out again");
                    helper.assertTrue(RecipeFinder.last(player.getUUID()).isEmpty(), "nothing left to undo");
                    helper.assertValueEqual(iron(helper), 8L, "no iron made or lost by the undo");
                }).thenIdle(40).thenExecute(() -> helper.assertValueEqual(iron(helper), 8L, "nor after it settled"))
                .thenSucceed();
    }

    /**
     * A pick while another plan of the session runs is refused: no Picked, the book as before. Undo before the plan
     * comes back: the plan starts no job, the recipe is out, nothing moved.
     */
    private static void undoPlan(GameTestHelper helper) {
        ServerPlayer player = setUp(helper, "book_undo_plan", false);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper), RAW_IRON, 8);
            open(helper, player, 51, sent);
            picked[0] = offered(player, 51);
            CraftingSession session = RequestContent.session(player, 51);
            helper.assertTrue(session != null && session.planOrder(9, List.of(new CraftingPlanner.Root(RAW_IRON, 1))),
                    "another plan runs");
            helper.assertFalse(pick(player, 51, picked[0]), "a pick while it runs");
            helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "the book as before");
            helper.assertFalse(sent.stream().anyMatch(payload -> payload instanceof RecipeFinder.Picked),
                    "no Picked sent");
            helper.assertTrue(RecipeFinder.last(player.getUUID()).isEmpty(), "nothing to undo");
        }).thenWaitUntil(() -> {
            CraftingSession session = RequestContent.session(player, 51);
            helper.assertTrue(session != null && !session.planning(), "the other plan came back");
        }).thenExecute(() -> {
            helper.assertTrue(pick(player, 51, picked[0]), "the pick");
            helper.assertTrue(RecipeFinder.last(player.getUUID()).flatMap(RecipeFinder.Picking::job).isEmpty(),
                    "the plan is still running");
            helper.assertTrue(undo(player, 51), "undo");
            helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "the recipe is out again");
        }).thenIdle(40).thenExecute(() -> {
            helper.assertTrue(JobQueue.jobsOn(network(helper)).isEmpty(), "the plan that came back started nothing");
            helper.assertValueEqual(network(helper).amount(RAW_IRON), 8L, "nothing moved");
            helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "still out");
        }).thenSucceed();
    }

    /**
     * The book held the recipe switched off: Undo switches it off again instead of taking it out. A recipe changed
     * after the pick (its priority) stays as it is, and the job is cancelled all the same.
     */
    private static void undoKept(GameTestHelper helper) {
        ServerPlayer player = setUp(helper, "book_undo_kept", false);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            open(helper, player, 61, sent);
            picked[0] = offered(player, 61);
            NetworkState network = network(helper);
            helper.assertValueEqual(BookList.toggle(network, picked[0], true), DetectedRecipes.Toggle.ENABLED,
                    "in the book");
            Recipe on = core(helper).book().get(picked[0]).orElseThrow();
            core(helper).update(off(on));
            helper.assertTrue(pick(player, 61, picked[0]), "picked while held switched off");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertTrue(undo(player, 61), "undo");
            Recipe held = core(helper).book().get(picked[0]).orElse(null);
            helper.assertTrue(held != null && !held.enabled(), "still in the book, switched off again");
        }).thenWaitUntil(() -> {
            // The undone pick's plan runs on the worker pool until it comes back; a pick meanwhile is refused as busy.
            CraftingSession session = RequestContent.session(player, 61);
            helper.assertTrue(session != null && !session.planning(), "the undone pick's plan came back");
        }).thenExecute(() -> {
            helper.assertTrue(pick(player, 61, picked[0]), "picked again");
            helper.assertTrue(BookList.setPriority(network(helper), picked[0], 5), "someone changes it");
        }).thenIdle(1).thenExecute(() -> {
            sent.clear();
            helper.assertTrue(undo(player, 61), "undo");
            Recipe held = core(helper).book().get(picked[0]).orElse(null);
            helper.assertTrue(held != null && held.enabled() && held.priority() == 5, "the changed recipe stays");
            helper.assertTrue(sentNotice(sent, RecipeFinder.UNDONE_KEPT_KEY), "the player is told");
        }).thenIdle(40).thenExecute(() -> helper.assertTrue(JobQueue.jobsOn(network(helper)).isEmpty(), "no job left"))
                .thenSucceed();
    }

    private static Recipe off(Recipe on) {
        return new Recipe(on.id(), on.mode(), on.inputs(), on.picked(), on.outputs(), on.recipeType(), on.recipe(),
                on.worker(), on.priority(), false, on.source(), on.substitutes(), on.overrides());
    }

    /**
     * With fuel the job finishes; Undo then takes the recipe back and the ingot stays. A second pick is no longer taken
     * back after {@link RecipeFinder#UNDO_TICKS}.
     */
    private static void undoFinished(GameTestHelper helper) {
        ServerPlayer player = setUp(helper, "book_undo_finished", false);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            GameTestHelpers.getBlockEntity(helper, FACED, AbstractFurnaceBlockEntity.class).setItem(1,
                    new ItemStack(Items.COAL, 8));
            NetworkGameTests.insert(network(helper), RAW_IRON, 8);
            open(helper, player, 71, sent);
            picked[0] = offered(player, 71);
            helper.assertTrue(pick(player, 71, picked[0]), "the pick");
        }).thenWaitUntil(() -> helper.assertTrue(
                network(helper).amount(IRON_INGOT) == 1 && JobQueue.jobsOn(network(helper)).isEmpty(),
                "the job made its ingot and ended")).thenExecute(() -> {
                    helper.assertTrue(undo(player, 71), "undo after the job ended");
                    helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "the recipe is out again");
                    helper.assertValueEqual(network(helper).amount(IRON_INGOT), 1L, "the ingot stays");
                    helper.assertValueEqual(iron(helper), 8L, "no iron made or lost");
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertTrue(pick(player, 71, picked[0]), "picked again");
                }).thenIdle(RecipeFinder.UNDO_TICKS + 1).thenExecute(() -> {
                    sent.clear();
                    helper.assertFalse(undo(player, 71), "too late");
                    helper.assertTrue(sentNotice(sent, RecipeFinder.UNDO_LATE_KEY), "the player is told");
                    helper.assertTrue(core(helper).book().get(picked[0]).map(Recipe::enabled).orElse(false),
                            "the recipe stays");
                    helper.assertTrue(RecipeFinder.last(player.getUUID()).isEmpty(), "the late pick is dropped");
                }).thenSucceed();
    }

    /** View access cannot pick; a pick is not taken back once only view access is left. */
    private static void undoAccess(GameTestHelper helper) {
        ServerPlayer player = setUp(helper, "book_undo_access", true);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            NetworkGameTests.insert(network(helper), RAW_IRON, 8);
            open(helper, player, 81, sent);
            picked[0] = offered(player, 81);
            access(helper, player, AccessLevel.VIEW);
        }).thenIdle(1).thenExecute(() -> {
            helper.assertFalse(pick(player, 81, picked[0]), "view access cannot pick");
            helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "nothing added");
            access(helper, player, AccessLevel.CRAFT);
        }).thenIdle(1).thenExecute(() -> {
            helper.assertTrue(pick(player, 81, picked[0]), "craft access picks");
            access(helper, player, AccessLevel.VIEW);
        }).thenIdle(1).thenExecute(() -> {
            helper.assertFalse(undo(player, 81), "view access cannot undo");
            helper.assertTrue(core(helper).book().get(picked[0]).map(Recipe::enabled).orElse(false),
                    "the recipe stays");
        }).thenSucceed();
    }

    private static boolean running(NetworkState network, UUID id) {
        for (CraftingJob job : JobQueue.jobsOn(network)) {
            if (job.id().equals(id) && !job.state().finished()) {
                return true;
            }
        }
        return false;
    }
}
