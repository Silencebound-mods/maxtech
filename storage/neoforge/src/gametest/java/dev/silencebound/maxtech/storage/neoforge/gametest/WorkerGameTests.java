package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuMenu;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStatus;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.crafting.CpuRows;
import dev.silencebound.maxtech.storage.display.crafting.CraftingTexts;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingOutputs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import dev.silencebound.maxtech.storage.crafting.worker.BlockingMode;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.iface.InterfacePart;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Interfaces as workers (recipe book PR 5): a book recipe planned and run through an interface into a furnace, the
 * interface block's one worker per machine side, the group label, the group dispatch order, the three blocking modes,
 * status changes pushed to listeners, and workers leaving with their interface. Layout: a powered controller at x = 1,
 * a test storage device at x = 2, and the interface at x = 4 with its machines around it.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class WorkerGameTests {
    private static final String[] NAMES = {"worker_furnace_end_to_end", "worker_block_sides", "worker_group_label",
            "worker_group_dispatch", "worker_until_empty", "worker_full_sets", "worker_until_result",
            "worker_status_pushed", "worker_leaves_with_interface", "worker_part_faces_one", "worker_research_gate",
            "worker_stuck_delay", "worker_result_count", "worker_machine_breaks", "worker_counts_shown",
            "worker_lost_three_stuck", "worker_hold_counts_on_join", "worker_lost_returned_tool"};
    private static final StoredKey<ItemKey> RAW = item(Items.RAW_IRON);
    private static final StoredKey<ItemKey> INGOT = item(Items.IRON_INGOT);
    private static final StoredKey<ItemKey> COAL = item(Items.COAL);
    private static final WorkerType FURNACES = new WorkerType.Machine(
            new WorkerType.Target.Block(BuiltInRegistries.BLOCK.getKey(Blocks.FURNACE)));
    private static final BlockPos IFACE = NetworkGameTests.at(4);
    private static final BlockPos FURNACE = NetworkGameTests.at(5);
    private static final BlockPos CORE = NetworkGameTests.at(3);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], WorkerGameTests::furnaceEndToEnd);
        register(NAMES[1], WorkerGameTests::blockSides);
        register(NAMES[2], WorkerGameTests::groupLabel);
        register(NAMES[3], WorkerGameTests::groupDispatch);
        register(NAMES[4], WorkerGameTests::untilEmpty);
        register(NAMES[5], WorkerGameTests::fullSets);
        register(NAMES[6], WorkerGameTests::untilResult);
        register(NAMES[7], WorkerGameTests::statusPushed);
        register(NAMES[8], WorkerGameTests::leavesWithInterface);
        register(NAMES[9], WorkerGameTests::partFacesOne);
        register(NAMES[10], WorkerGameTests::researchGate);
        register(NAMES[11], WorkerGameTests::stuckDelay);
        register(NAMES[12], WorkerGameTests::resultCount);
        register(NAMES[13], WorkerGameTests::machineBreaks);
        register(NAMES[14], WorkerGameTests::countsShown);
        register(NAMES[15], WorkerGameTests::lostThreeStuck);
        register(NAMES[16], WorkerGameTests::holdCountsOnJoin);
        register(NAMES[17], WorkerGameTests::lostReturnedTool);
    }

    private WorkerGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("workers"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 900);
        }
    }

    private static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    private static PatternInput in(StoredKey<?> key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.empty(), false);
    }

    /** A manual processing recipe making one {@code output} from {@code inputs}, for {@code worker}. */
    private static Recipe recipe(WorkerType worker, StoredKey<?> output, List<PatternInput> inputs) {
        List<StoredKey<?>> picked = new ArrayList<>();
        for (PatternInput input : inputs) {
            picked.add(((PatternIngredient.Exact) input.ingredient()).key());
        }
        return new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, inputs, picked,
                List.of(new PatternOutput(output, 1, 1f)), Optional.empty(), Optional.empty(), worker, 0, true,
                Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
    }

    /** Controller, storage device and an interface block at x = 4. */
    private static InterfaceBlockEntity setUp(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        NetworkGameTests.cables(helper, 3, 3, CableContent.STORAGE_CABLE_TIER_1.type().get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        return GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
    }

    private static NetworkState network(InterfaceBlockEntity iface) {
        NetworkState network = iface.deviceLink().network();
        if (network == null) {
            throw new GameTestAssertException("the interface is in no network");
        }
        return network;
    }

    private static MachineWorker side(InterfaceBlockEntity iface, Direction side) {
        for (MachineWorker worker : iface.craft().sides()) {
            if (worker.side() == side) {
                return worker;
            }
        }
        throw new GameTestAssertException("no worker on " + side);
    }

    private static AbstractFurnaceBlockEntity furnace(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, AbstractFurnaceBlockEntity.class);
    }

    /** Waits until {@code count} workers of the interface's network are registered. */
    private static void workers(GameTestHelper helper, InterfaceBlockEntity iface, int count) {
        helper.assertValueEqual(network(iface).recipes().workers().size(), count, "workers registered");
    }

    private static Object2LongOpenHashMap<StoredKey<?>> inputs(StoredKey<?> key, long amount) {
        Object2LongOpenHashMap<StoredKey<?>> map = new Object2LongOpenHashMap<>();
        map.put(key, amount);
        return map;
    }

    /**
     * The whole chain with real blocks: a book recipe for the furnace block plans because the interface next to a
     * furnace registered as a worker; the CPU takes the raw iron and coal, the group dispatch hands them to the
     * interface, which puts them into the furnace's faces; the interface pulls the ingots back, the job ends done, and
     * storage holds exactly the two ingots with the inputs used up.
     */
    private static void furnaceEndToEnd(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FURNACE, Blocks.FURNACE);
        BlockPos cpu = NetworkGameTests.at(2).above();
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1), in(COAL, 1)));
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            LibraryCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, CORE, LibraryCoreBlockEntity.class);
            helper.assertTrue(core.formed() && core.inCharge(), "the library serves the network");
            if (core.capacity() == 0) {
                GameTestHelpers.getBlockEntity(helper, CORE.south(), LibraryShelfBlockEntity.class)
                        .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
            }
            workers(helper, iface, 1);
        }).thenExecute(() -> {
            LibraryCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, CORE, LibraryCoreBlockEntity.class);
            helper.assertValueEqual(core.add(smelt), RecipeBook.AddResult.ADDED, "recipe added");
            NetworkState network = network(iface);
            NetworkGameTests.insert(network, RAW, 2);
            NetworkGameTests.insert(network, COAL, 2);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, INGOT, 2);
            helper.assertTrue(plan.plan().complete(), "planned through the worker: " + plan.plan().missing());
            JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID()));
            id[0] = submission.job().orElseThrow(() -> new GameTestAssertException("refused")).id();
            helper.assertTrue(id[0].equals(GameTestHelpers.getBlockEntity(helper, cpu, CpuCoreBlockEntity.class).job()),
                    "on the CPU");
        }).thenWaitUntil(() -> {
            CraftingJob job = CraftingJobs.get(helper.getLevel()).get(id[0]);
            helper.assertTrue(job == null || job.state() == JobState.DONE, "done");
        }).thenExecute(() -> {
            NetworkState network = network(iface);
            helper.assertValueEqual(network.contents().amount(INGOT), 2L, "two ingots, counted once");
            helper.assertValueEqual(network.contents().amount(RAW), 0L, "raw iron used");
            helper.assertValueEqual(network.contents().amount(COAL), 0L, "coal used");
            AbstractFurnaceBlockEntity furnace = furnace(helper, FURNACE);
            helper.assertTrue(furnace.getItem(0).isEmpty() && furnace.getItem(2).isEmpty(),
                    "nothing left in the furnace");
            helper.assertValueEqual(side(iface, Direction.EAST).status(), Worker.Status.IDLE, "idle again");
        }).thenSucceed();
    }

    /**
     * Worker status in the CPU view and displays (recipe book PR 13): while the furnace smelts the job's ore, the CPU
     * view's status names the step's group as 1 of 1 busy; a worker's status change sends a new status at once, without
     * waiting for the progress interval, and nothing is sent while nothing changed. The CPUs display lists the step
     * with the group's load, and a group that only has stuck workers turns the row amber with the reason.
     */
    private static void countsShown(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BookCrafting.library(helper, CORE);
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FURNACE, Blocks.FURNACE);
        BlockPos cpu = NetworkGameTests.at(2).above();
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1), in(COAL, 1)));
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "worker_counts");
        player.setPos(helper.absoluteVec(cpu.getCenter()));
        helper.startSequence().thenWaitUntil(() -> {
            workers(helper, iface, 1);
            BookCrafting.book(helper, CORE, List.of(smelt));
        }).thenExecute(() -> {
            NetworkState network = network(iface);
            NetworkGameTests.insert(network, RAW, 1);
            NetworkGameTests.insert(network, COAL, 1);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertTrue(plan.plan().complete(), "planned");
            JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID()));
        }).thenWaitUntil(() -> helper.assertValueEqual(side(iface, Direction.EAST).status(), Worker.Status.BUSY,
                "the furnace smelts")).thenExecute(() -> {
                    MachineWorker worker = side(iface, Direction.EAST);
                    NetworkState network = network(iface);
                    CpuCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, cpu, CpuCoreBlockEntity.class);
                    List<CustomPacketPayload> sent = new ArrayList<>();
                    CpuMenu menu = CpuMenu.server(7, player, core, sent::add);
                    helper.assertTrue(menu.clickMenuButton(player, CpuMenu.WATCH), "watch");
                    menu.broadcastChanges();
                    CpuStatus status = last(sent);
                    helper.assertValueEqual(status.workers().size(), 1, "one book step");
                    CpuStatus.Workers group = status.workers().getFirst();
                    helper.assertValueEqual(group.busy(), 1, "one busy");
                    helper.assertValueEqual(group.total(), 1, "of one");
                    sent.clear();
                    menu.broadcastChanges();
                    helper.assertTrue(statuses(sent).isEmpty(), "nothing changed, nothing sent");
                    network.recipes().statusChanged(worker, Worker.Status.BUSY, Worker.Status.IDLE);
                    menu.broadcastChanges();
                    helper.assertValueEqual(statuses(sent).size(), 1, "a status change is sent at once");
                    menu.removed(player);
                    WorkerCounts counts = WorkerCounts.of(network, FURNACES);
                    ScreenRows busy = CpuRows
                            .list(List.of(new CpuRows.Step(Component.literal("ingot"), null, 1, 1, 1, 0, counts)));
                    helper.assertValueEqual(
                            ((TranslatableContents) busy.rows().getFirst().note().getContents()).getKey(),
                            CraftingTexts.CPU_STEP_WORKERS, "the display names the group's load");
                    WorkerCounts held = new WorkerCounts(0, 1,
                            List.of(new WorkerCounts.Stuck(worker.pos(), StuckReason.MACHINE_FULL)));
                    ScreenRows stuck = CpuRows
                            .list(List.of(new CpuRows.Step(Component.literal("ingot"), null, 1, 1, 0, 0, held)));
                    helper.assertValueEqual(stuck.rows().getFirst().tone(), ScreenRows.WARN, "amber while held");
                    helper.assertValueEqual(
                            ((TranslatableContents) stuck.rows().getFirst().note().getContents()).getKey(),
                            CraftingTexts.CPU_STEP_STUCK, "with the reason");
                }).thenSucceed();
    }

    private static List<CpuStatus> statuses(List<CustomPacketPayload> sent) {
        List<CpuStatus> out = new ArrayList<>();
        for (CustomPacketPayload payload : sent) {
            if (payload instanceof CpuStatus status) {
                out.add(status);
            }
        }
        return out;
    }

    private static CpuStatus last(List<CustomPacketPayload> sent) {
        List<CpuStatus> all = statuses(sent);
        if (all.isEmpty()) {
            throw new GameTestAssertException("no status sent");
        }
        return all.getLast();
    }

    /**
     * The interface block has no facing: a furnace east and a smoker north of it are two workers; the cable west, stone
     * south and air elsewhere are none. Breaking the smoker leaves one worker.
     */
    private static void blockSides(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        helper.setBlock(IFACE.north(), Blocks.SMOKER);
        helper.setBlock(IFACE.south(), Blocks.STONE);
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 2)).thenIdle(5).thenExecute(() -> {
            workers(helper, iface, 2);
            helper.assertTrue(side(iface, Direction.EAST).active(), "the furnace side works");
            helper.assertTrue(side(iface, Direction.NORTH).active(), "the smoker side works");
            helper.assertTrue(!side(iface, Direction.WEST).active(), "the cable is no machine");
            helper.assertTrue(!side(iface, Direction.UP).active(), "air is no machine");
            helper.assertTrue(!side(iface, Direction.SOUTH).active(), "stone is no machine");
            helper.assertTrue(side(iface, Direction.EAST).runs(FURNACES), "the furnace side runs furnace recipes");
            helper.assertTrue(!side(iface, Direction.NORTH).runs(FURNACES), "the smoker side does not");
            helper.assertTrue(
                    side(iface, Direction.NORTH).runs(new WorkerType.Machine(
                            new WorkerType.Target.RecipeType(ResourceLocation.withDefaultNamespace("smoking")))),
                    "the smoker side runs smoking");
            helper.destroyBlock(IFACE.north());
        }).thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            helper.assertTrue(network(iface).recipes().workers().getFirst() == side(iface, Direction.EAST),
                    "the furnace's worker stays");
        }).thenSucceed();
    }

    /** A group recipe runs on interfaces with that label, case-insensitively, and on no other. */
    private static void groupLabel(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        WorkerType smelters = new WorkerType.Machine(new WorkerType.Target.Group("smelters"));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            helper.assertTrue(!worker.runs(smelters), "no label, no group");
            iface.setLabel(DeviceLabel.of("Smelters", null));
            helper.assertTrue(worker.runs(smelters), "the label is the group");
            iface.setLabel(DeviceLabel.of("Kilns", null));
            helper.assertTrue(!worker.runs(smelters), "another label");
        }).thenSucceed();
    }

    /** A test worker whose load and status the test sets; takes every push and counts it. */
    private static final class FakeWorker implements Worker {
        Status status = Status.IDLE;
        int inFlight;
        int parallel = 1;
        int pushed;

        @Override
        public boolean runs(WorkerType type) {
            return type.equals(FURNACES);
        }

        @Override
        public Status status() {
            return status;
        }

        @Override
        public int parallel() {
            return parallel;
        }

        @Override
        public int inFlight() {
            return inFlight;
        }

        @Override
        public boolean canAccept(Recipe recipe) {
            return status != Status.STUCK;
        }

        @Override
        public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs) {
            pushed += crafts;
            return true;
        }
    }

    /**
     * Within a group: an idle worker first, then the least busy by crafts in flight for its parallel crafts; a stuck
     * worker gets nothing even when it has the least load. A batch is spread so the loads level out, the idle worker
     * taking the last craft of a tie.
     */
    private static void groupDispatch(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(iface)).thenExecute(() -> {
            NetworkState network = network(iface);
            Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
            CraftingPattern pattern = RecipePatterns.of(smelt);
            // Registered busy first, so the order comes from the rule, not registration.
            FakeWorker busy = new FakeWorker();
            busy.status = Worker.Status.BUSY;
            busy.inFlight = 1;
            FakeWorker idle = new FakeWorker();
            network.recipes().register(busy);
            network.recipes().register(idle);
            helper.assertValueEqual(WorkerDispatch.dispatch(network, smelt, pattern, 1, inputs(RAW, 1)), 1, "sent");
            helper.assertValueEqual(idle.pushed, 1, "the idle worker first");
            idle.pushed = 0;
            helper.assertValueEqual(WorkerDispatch.dispatch(network, smelt, pattern, 4, inputs(RAW, 4)), 4, "sent");
            helper.assertValueEqual(idle.pushed, 3, "levelled, the idle worker taking the tie");
            helper.assertValueEqual(busy.pushed, 1, "the busy worker's share");
            network.recipes().unregister(busy);
            network.recipes().unregister(idle);

            FakeWorker two = new FakeWorker();
            two.status = Worker.Status.BUSY;
            two.inFlight = 2;
            FakeWorker wide = new FakeWorker();
            wide.status = Worker.Status.BUSY;
            wide.inFlight = 3;
            wide.parallel = 8;
            FakeWorker stuck = new FakeWorker();
            stuck.status = Worker.Status.STUCK;
            for (Worker worker : List.of(two, stuck, wide)) {
                network.recipes().register(worker);
            }
            helper.assertValueEqual(WorkerDispatch.dispatch(network, smelt, pattern, 1, inputs(RAW, 1)), 1, "sent");
            helper.assertValueEqual(wide.pushed, 1, "the least busy for its parallel crafts");
            helper.assertValueEqual(stuck.pushed, 0, "the stuck worker is skipped");
            helper.assertTrue(WorkerDispatch.held(network, smelt), "workers run it, so a refused job waits");
        }).thenSucceed();
    }

    /** Wait until empty: refuses while the furnace's input holds raw iron, takes the batch once it is empty. */
    private static void untilEmpty(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 3));
            helper.assertTrue(worker.canAccept(smelt), "off: pushes while inputs remain");
            iface.craft().setBlocking(BlockingMode.UNTIL_EMPTY);
            helper.assertTrue(!worker.canAccept(smelt), "until empty: refuses while inputs remain");
            helper.assertValueEqual(worker.status(), Worker.Status.STUCK, "inputs nothing works off: stuck");
            furnace(helper, FURNACE).setItem(0, ItemStack.EMPTY);
        }).thenWaitUntil(() -> helper.assertTrue(side(iface, Direction.EAST).canAccept(smelt),
                "takes the batch once the input is empty")).thenSucceed();
    }

    /** Full sets only: two raw iron a craft; one or three in the input are a broken set, two or none are whole. */
    private static void fullSets(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 2)));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            iface.craft().setBlocking(BlockingMode.FULL_SETS);
            helper.assertTrue(worker.canAccept(smelt), "an empty machine holds no broken set");
            furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 2));
            helper.assertTrue(worker.canAccept(smelt), "one whole set");
            furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 3));
            helper.assertTrue(!worker.canAccept(smelt), "a set and a half is refused");
            iface.craft().setBlocking(BlockingMode.OFF);
            furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 1));
            helper.assertTrue(worker.canAccept(smelt), "off: a broken set does not matter");
            iface.craft().setBlocking(BlockingMode.FULL_SETS);
            helper.assertTrue(!worker.canAccept(smelt), "half a set is refused");
        }).thenSucceed();
    }

    /**
     * Until result: after a push the worker refuses the next batch until the batch's ingot is back in the network, then
     * takes work again.
     */
    private static void untilResult(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            furnace(helper, FURNACE).setItem(1, new ItemStack(Items.COAL, 1));
            iface.craft().setBlocking(BlockingMode.UNTIL_RESULT);
            helper.assertTrue(worker.push(smelt, 1, inputs(RAW, 1)), "the first batch goes in");
            helper.assertTrue(!worker.canAccept(smelt), "the next waits for the result");
            helper.assertValueEqual(worker.status(), Worker.Status.BUSY, "busy");
        }).thenWaitUntil(() -> helper.assertValueEqual(network(iface).contents().amount(INGOT), 1L, "the ingot came"))
                .thenExecute(() -> {
                    MachineWorker worker = side(iface, Direction.EAST);
                    helper.assertTrue(worker.canAccept(smelt), "takes work once the result is back");
                    helper.assertValueEqual(worker.status(), Worker.Status.IDLE, "idle");
                }).thenSucceed();
    }

    /** A listener on the network hears busy, then idle when the output is in, then stuck; nothing polls. */
    private static void statusPushed(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        List<String> heard = new ArrayList<>();
        NetworkRecipes.StatusListener listener = (worker, from, to) -> heard.add(from + ">" + to);
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            network(iface).recipes().listen(listener);
            furnace(helper, FURNACE).setItem(1, new ItemStack(Items.COAL, 1));
            helper.assertTrue(side(iface, Direction.EAST).push(smelt, 1, inputs(RAW, 1)), "pushed");
        }).thenWaitUntil(() -> helper.assertValueEqual(heard, List.of("IDLE>BUSY", "BUSY>IDLE"), "busy, then idle"))
                .thenExecute(() -> {
                    // Raw iron the furnace cannot work off (no fuel left) holds a wait-until-empty worker: stuck.
                    furnace(helper, FURNACE).setItem(1, ItemStack.EMPTY);
                    furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 1));
                    iface.craft().setBlocking(BlockingMode.UNTIL_EMPTY);
                    helper.assertTrue(!side(iface, Direction.EAST).canAccept(smelt), "refused");
                    helper.assertValueEqual(heard, List.of("IDLE>BUSY", "BUSY>IDLE", "IDLE>STUCK"), "then stuck");
                    network(iface).recipes().unlisten(listener);
                }).thenSucceed();
    }

    /** Workers leave the network with their interface: when it is unloaded, and when it is broken. */
    private static void leavesWithInterface(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        NetworkState[] network = new NetworkState[1];
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            network[0] = network(iface);
            // What a chunk unload does to the block entity.
            iface.setRemoved();
            helper.assertValueEqual(network[0].recipes().workers().size(), 0, "gone when unloaded");
            iface.clearRemoved();
            helper.destroyBlock(IFACE);
            helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        }).thenWaitUntil(
                () -> workers(helper, GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class), 1))
                .thenExecute(() -> {
                    InterfaceBlockEntity again = GameTestHelpers.getBlockEntity(helper, IFACE,
                            InterfaceBlockEntity.class);
                    NetworkState current = network(again);
                    helper.destroyBlock(IFACE);
                    helper.assertValueEqual(current.recipes().workers().size(), 0, "gone when broken");
                }).thenSucceed();
    }

    /** The part works only the block it faces, not a machine next to its cable on another side. */
    private static void partFacesOne(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        NetworkGameTests.cables(helper, 3, 4, CableContent.STORAGE_CABLE_TIER_1.type().get());
        helper.setBlock(FURNACE, Blocks.FURNACE);
        helper.setBlock(IFACE.north(), Blocks.SMOKER);
        CableParts parts = PartGameTests.parts(helper, 4);
        helper.assertTrue(parts.place(Direction.EAST, InterfaceContent.INTERFACE_PART, null,
                new ItemStack(InterfaceContent.INTERFACE_PART_ITEM.get())), "part not placed");
        InterfacePart part = (InterfacePart) PartGameTests.part(helper, parts, Direction.EAST);
        helper.startSequence().thenWaitUntil(() -> {
            NetworkState network = part.deviceLink().network();
            helper.assertTrue(network != null && network.recipes().workers().size() == 1, "one worker");
        }).thenExecute(() -> {
            helper.assertTrue(part.workers().getFirst().runs(FURNACES), "the faced furnace");
            CableParts again = PartGameTests.parts(helper, 4);
            NetworkState network = part.deviceLink().network();
            if (network == null) {
                throw new GameTestAssertException("the part left its network");
            }
            again.remove(Direction.EAST);
            helper.assertValueEqual(network.recipes().workers().size(), 0, "gone with the part");
        }).thenSucceed();
    }

    /**
     * The craft role needs the Interface research like the stock role: an owned interface whose team lacks it registers
     * no worker beside a furnace; completing the research registers it without any polling.
     */
    private static void researchGate(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "worker_research");
        ResearchState team = StorageResearch.team(owner);
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        BlockState state = helper.getBlockState(IFACE);
        state.getBlock().setPlacedBy(helper.getLevel(), helper.absolutePos(IFACE), state, owner, ItemStack.EMPTY);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        iface.deviceLink().network() != null && side(iface, Direction.EAST).active(),
                        "joined, sees furnace"))
                .thenIdle(20).thenExecute(() -> {
                    workers(helper, iface, 0);
                    helper.assertTrue(iface.workers().isEmpty(), "no worker offered without the research");
                    Research.addPoints(team, 1000);
                    helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id("port_tier_2")),
                            Research.Result.DONE, "Port Tier 2");
                    helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id("interface")),
                            Research.Result.DONE, "Interface");
                }).thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
                    // Revoked: the next dispatch refuses and the network drops the worker.
                    Research.revoke(team, MaxtechStorage.id("interface"));
                    MachineWorker worker = side(iface, Direction.EAST);
                    helper.assertFalse(worker.canAccept(recipe(FURNACES, INGOT, List.of(in(RAW, 1)))),
                            "refused once revoked");
                    workers(helper, iface, 0);
                }).thenSucceed();
    }

    /**
     * A full machine's retry wait is set once when the worker turns stuck: asking again, as the dispatch does several
     * times, leaves it; it doubles only on the next transition into stuck.
     */
    private static void stuckDelay(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            furnace(helper, FURNACE).setItem(0, new ItemStack(Items.RAW_IRON, 3));
            iface.craft().setBlocking(BlockingMode.UNTIL_EMPTY);
            helper.assertValueEqual(worker.stuckDelay(), 0, "not stuck yet");
            helper.assertTrue(!worker.canAccept(smelt), "refused");
            int first = worker.stuckDelay();
            helper.assertTrue(first > 0, "a wait is set");
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(!worker.canAccept(smelt), "still refused");
                helper.assertTrue(!worker.push(smelt, 1, inputs(RAW, 1)), "push refused");
            }
            helper.assertValueEqual(worker.stuckDelay(), first, "asking again does not double the wait");
        }).thenSucceed();
    }

    /**
     * The count of result holds is per network: a hold counts in its network, and a stopped worker takes it back, so a
     * missed count cannot keep another network's deliveries looking at workers.
     */
    private static void resultCount(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        NetworkState[] network = new NetworkState[1];
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            network[0] = network(iface);
            helper.assertTrue(!network[0].recipes().anyResultWaiting(), "no hold yet");
            furnace(helper, FURNACE).setItem(1, new ItemStack(Items.COAL, 1));
            iface.craft().setBlocking(BlockingMode.UNTIL_RESULT);
            helper.assertTrue(side(iface, Direction.EAST).push(smelt, 1, inputs(RAW, 1)), "pushed");
            helper.assertTrue(network[0].recipes().anyResultWaiting(), "the hold counts in its network");
            helper.destroyBlock(IFACE);
            helper.assertTrue(!network[0].recipes().anyResultWaiting(), "the broken interface took its hold back");
        }).thenSucceed();
    }

    /**
     * A result hold read from a save counts in the network as soon as the interface joins it, not after the worker's
     * first task run: here the interface is turned off by logic, so its tasks do not run at all.
     */
    private static void holdCountsOnJoin(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        CompoundTag[] saved = new CompoundTag[1];
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            furnace(helper, FURNACE).setItem(1, new ItemStack(Items.COAL, 1));
            iface.craft().setBlocking(BlockingMode.UNTIL_RESULT);
            helper.assertTrue(side(iface, Direction.EAST).push(smelt, 1, inputs(RAW, 1)), "pushed");
            saved[0] = iface.saveWithoutMetadata(helper.getLevel().registryAccess());
            helper.setBlock(IFACE, Blocks.AIR);
            helper.assertTrue(!NetworkGameTests.state(helper, NetworkGameTests.at(2)).recipes().anyResultWaiting(),
                    "gone with the interface");
            helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
            InterfaceBlockEntity again = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
            again.loadWithComponents(saved[0], helper.getLevel().registryAccess());
            again.deviceLink().setSwitchedOff(true);
        }).thenWaitUntil(() -> {
            InterfaceBlockEntity again = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
            helper.assertTrue(again.deviceLink().network() != null, "joined");
        }).thenExecute(() -> helper.assertTrue(
                NetworkGameTests.state(helper, NetworkGameTests.at(2)).recipes().anyResultWaiting(),
                "the saved hold counts at once")).thenSucceed();
    }

    /**
     * A furnace destroyed in the middle of a batch (lost-batch retry): its worker leaves the network's registry, the
     * job takes the lost craft back, takes its inputs from storage again and hands it to the other furnace of the
     * group; the job ends with both ingots and nothing more.
     */
    private static void machineBreaks(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BookCrafting.library(helper, CORE);
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FURNACE, Blocks.FURNACE);
        helper.setBlock(IFACE.north(), Blocks.FURNACE);
        BlockPos cpu = NetworkGameTests.at(2).above();
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1), in(COAL, 1)));
        UUID[] id = new UUID[1];
        MachineWorker[] worker = new MachineWorker[1];
        helper.startSequence().thenWaitUntil(() -> {
            workers(helper, iface, 2);
            BookCrafting.book(helper, CORE, List.of(smelt));
        }).thenExecute(() -> {
            NetworkState network = network(iface);
            NetworkGameTests.insert(network, RAW, 2);
            NetworkGameTests.insert(network, COAL, 2);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, INGOT, 2);
            helper.assertTrue(plan.plan().complete(), "planned: " + plan.plan().missing());
            JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID()));
            id[0] = submission.job().orElseThrow(() -> new GameTestAssertException("refused")).id();
            worker[0] = side(iface, Direction.EAST);
            // The retry takes the lost craft's inputs from storage again.
            NetworkGameTests.insert(network, RAW, 1);
            NetworkGameTests.insert(network, COAL, 1);
        }).thenWaitUntil(() -> helper.assertTrue(worker[0].inFlight() > 0, "a batch is in the east furnace"))
                .thenExecute(() -> helper.destroyBlock(FURNACE)).thenWaitUntil(() -> {
                    helper.assertFalse(network(iface).recipes().workers().contains(worker[0]),
                            "the broken furnace's worker left the registry");
                    workers(helper, iface, 1);
                }).thenWaitUntil(() -> {
                    CraftingJob job = CraftingJobs.get(helper.getLevel()).get(id[0]);
                    helper.assertTrue(job == null || job.state() == JobState.DONE, "the job finished");
                }).thenExecute(() -> {
                    NetworkState network = network(iface);
                    helper.assertValueEqual(network.contents().amount(INGOT), 2L, "both ingots, the lost one again");
                    helper.assertValueEqual(network.contents().amount(RAW), 0L, "the retry took the spare ore");
                    helper.assertValueEqual(worker[0].status(), Worker.Status.IDLE, "the broken side is idle");
                }).thenSucceed();
    }

    /**
     * A worker that loses {@link MachineWorker#MAX_LOST} batches in a row (here given up as lost) is stuck with
     * "machine lost" and dispatch skips it; a batch that comes back in between starts the count again, and another
     * machine in its place frees it.
     */
    private static void lostThreeStuck(GameTestHelper helper) {
        InterfaceBlockEntity iface = setUp(helper);
        helper.setBlock(FURNACE, Blocks.FURNACE);
        Recipe smelt = recipe(FURNACES, INGOT, List.of(in(RAW, 1)));
        helper.startSequence().thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
            MachineWorker worker = side(iface, Direction.EAST);
            NetworkState network = network(iface);
            helper.assertValueEqual(WorkerDispatch.dispatch(network, smelt, RecipePatterns.of(smelt), 1, inputs(RAW, 1),
                    UUID.randomUUID(), 0), 1, "a batch goes in");
            worker.run().clearPending(true);
            helper.assertValueEqual(worker.lostInRow(), 1, "one loss");
            furnace(helper, FURNACE).setItem(0, ItemStack.EMPTY);
            helper.assertValueEqual(
                    WorkerDispatch.dispatch(network, smelt, RecipePatterns.of(smelt), 1, inputs(RAW, 1)), 1,
                    "the next batch goes in");
            // Its ingot comes out as if smelted; the pull counts the batch done.
            furnace(helper, FURNACE).setItem(2, new ItemStack(Items.IRON_INGOT));
            worker.run().wake();
        }).thenWaitUntil(() -> helper.assertValueEqual(side(iface, Direction.EAST).lostInRow(), 0,
                "a batch that came back resets the count")).thenExecute(() -> {
                    MachineWorker worker = side(iface, Direction.EAST);
                    NetworkState network = network(iface);
                    furnace(helper, FURNACE).setItem(0, ItemStack.EMPTY);
                    for (int i = 0; i < MachineWorker.MAX_LOST; i++) {
                        helper.assertTrue(worker.stuck() == null, "not stuck after " + i + " losses");
                        helper.assertValueEqual(WorkerDispatch.dispatch(network, smelt, RecipePatterns.of(smelt), 1,
                                inputs(RAW, 1), UUID.randomUUID(), 0), 1, "a batch goes in");
                        worker.run().clearPending(true);
                        helper.assertValueEqual(worker.lostInRow(), i + 1, "the loss counted");
                        furnace(helper, FURNACE).setItem(0, ItemStack.EMPTY);
                    }
                    helper.assertTrue(worker.stuck() == StuckReason.MACHINE_LOST, "machine lost");
                    helper.assertValueEqual(worker.status(), Worker.Status.STUCK, "stuck");
                    helper.assertValueEqual(
                            WorkerDispatch.dispatch(network, smelt, RecipePatterns.of(smelt), 1, inputs(RAW, 1)), 0,
                            "dispatch skips it");
                    helper.setBlock(FURNACE, Blocks.AIR);
                }).thenWaitUntil(() -> workers(helper, iface, 0))
                .thenExecute(() -> helper.setBlock(FURNACE, Blocks.FURNACE))
                .thenWaitUntil(() -> workers(helper, iface, 1)).thenExecute(() -> {
                    MachineWorker worker = side(iface, Direction.EAST);
                    helper.assertTrue(worker.stuck() == null, "a new machine frees it");
                    helper.assertValueEqual(worker.lostInRow(), 0, "and forgets the losses");
                }).thenSucceed();
    }

    /**
     * A lost batch whose returned input (the coal of this recipe) came back already: the CPU holds that coal, the job
     * expects nothing more and takes no second one from storage; the lost craft does not count as sent.
     */
    private static void lostReturnedTool(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BookCrafting.library(helper, CORE);
        helper.setBlock(IFACE, InterfaceContent.INTERFACE.get());
        helper.setBlock(FURNACE, Blocks.FURNACE);
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
        Recipe smelt = recipe(FURNACES, INGOT,
                List.of(in(RAW, 1), new PatternInput(new PatternIngredient.Exact(COAL), 1, Optional.empty(), true)));
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> {
            workers(helper, iface, 1);
            BookCrafting.book(helper, CORE, List.of(smelt));
        }).thenExecute(() -> {
            NetworkState network = network(iface);
            NetworkGameTests.insert(network, RAW, 1);
            NetworkGameTests.insert(network, COAL, 2);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertTrue(plan.plan().complete(), "planned: " + plan.plan().missing());
            JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(UUID.randomUUID()));
            id[0] = submission.job().orElseThrow(() -> new GameTestAssertException("refused")).id();
        }).thenWaitUntil(() -> helper.assertTrue(side(iface, Direction.EAST).inFlight() > 0, "the batch is in"))
                .thenExecute(() -> {
                    JobRun run = run(helper, id[0]);
                    helper.assertValueEqual(run.extras().getLong(COAL), 1L, "the job expects the coal back");
                    // The coal comes back into storage first, as a machine that returns its tool would; the job
                    // counts it and the CPU takes it into its buffer.
                    CraftingOutputs.INSTANCE.delivered(network(iface), COAL, 1);
                    helper.assertValueEqual(run.extras().getLong(COAL), 0L, "the coal came back");
                    helper.assertValueEqual(run.pull().getLong(COAL) + run.buffer().getLong(COAL), 1L,
                            "the CPU holds the coal");
                    helper.destroyBlock(FURNACE);
                }).thenWaitUntil(() -> helper.assertValueEqual(run(helper, id[0]).sent(0), 0L,
                        "the lost craft counts as not sent"))
                .thenExecute(() -> {
                    JobRun run = run(helper, id[0]);
                    helper.assertValueEqual(run.extras().getLong(COAL), 0L, "the coal is no longer expected");
                    helper.assertValueEqual(run.pull().getLong(COAL) + run.buffer().getLong(COAL), 1L,
                            "the coal that came back serves the retry, no second one is wanted");
                }).thenSucceed();
    }

    private static JobRun run(GameTestHelper helper, UUID id) {
        JobRun run = CraftingRuns.get(helper.getLevel()).get(id);
        if (run == null) {
            throw new GameTestAssertException("no run for the job");
        }
        return run;
    }
}
