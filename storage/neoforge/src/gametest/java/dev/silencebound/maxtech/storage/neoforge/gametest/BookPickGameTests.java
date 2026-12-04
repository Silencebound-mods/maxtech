package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.book.RecipeFinder;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.request.CraftDestinations;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A craft requested with no recipe in the book (finding design, item 7): the offer lists the furnace's recipes for iron
 * ingots, the one whose raw iron storage holds first and picked without asking (smelting prefers the furnace after the
 * blast furnace by default); a pick of a recipe not on offer, or of no amount, changes nothing; the pick adds the
 * recipe and starts the job; Undo cancels the job and takes the recipe out again. A powered controller at x = 1, a
 * storage device at x = 2 with a CPU on it, a terminal at x = 3, the library core at x = 4 with a shelf south of it, an
 * interface at x = 5 and a furnace at x = 6.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BookPickGameTests {
    private static final String AUTO = "book_pick_auto";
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
        StorageTests.function(AUTO, StorageTestEnvironment.clearing(BookPickGameTests::auto));
    }

    private BookPickGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("book_pick"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, environment, AUTO, MaxtechStorage.id("empty_16x12x16"), 400);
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

    private static void auto(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        helper.setBlock(TERMINAL, TerminalContent.TERMINAL.get());
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FACED, Blocks.FURNACE);
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "book_picker");
        BlockPos at = helper.absolutePos(TERMINAL);
        player.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        List<CustomPacketPayload> sent = new ArrayList<>();
        UUID[] picked = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            LibraryCoreBlockEntity core = core(helper);
            helper.assertTrue(core.formed() && core.inCharge(), "the library serves the network");
            if (core.capacity() == 0) {
                GameTestHelpers.getBlockEntity(helper, CORE.south(), LibraryShelfBlockEntity.class)
                        .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
            }
            helper.assertTrue(core.capacity() > 0, "memory counted");
            helper.assertTrue(network(helper).recipes().facedBlocks().contains(Blocks.FURNACE), "the interface looked");
        }).thenExecute(() -> {
            NetworkGameTests.insert(network(helper), RAW_IRON, 8);
            TerminalMenu menu = TerminalMenu.server(41, player.getInventory(),
                    GameTestHelpers.getBlockEntity(helper, TERMINAL, TerminalBlockEntity.class), update -> {
                    }, sent::add);
            player.containerMenu = menu;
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
                .thenExecute(() -> {
                    UUID job = RecipeFinder.last(player.getUUID()).flatMap(RecipeFinder.Picking::job).orElseThrow();
                    helper.assertTrue(running(network(helper), job), "the job is on the network");
                    helper.assertTrue(RecipeFinder.undo(new RecipeFinder.Undo(41), player), "undo");
                    helper.assertFalse(running(network(helper), job), "the job is cancelled");
                    helper.assertTrue(core(helper).book().get(picked[0]).isEmpty(), "the recipe is out again");
                    helper.assertTrue(RecipeFinder.last(player.getUUID()).isEmpty(), "nothing left to undo");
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
