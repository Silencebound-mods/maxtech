package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.crafting.CraftingDetail;
import dev.silencebound.maxtech.storage.display.crafting.CraftingDetailFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingTexts;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The crafting status display source: a job held up by a full machine shows as a stuck row with its item, and the rows
 * clear once it is done; a click on a row is not taken; an unwatched screen sends nothing and a watched one sends when
 * a job is submitted.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CraftingStatusGameTests {
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final DisplaySettings PANEL = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STATUS);
    private static final String[] NAMES = {"crafting_status_rows", "crafting_status_unwatched",
            "crafting_blockers_missing", "crafting_blockers_stuck_steps", "crafting_detail_pick",
            "crafting_detail_script", "crafting_blockers_no_power"};

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(NAMES[0], StorageTestEnvironment.clearing(CraftingStatusGameTests::rows));
        StorageTests.function(NAMES[1], StorageTestEnvironment.clearing(CraftingStatusGameTests::unwatched));
        StorageTests.function(NAMES[2], StorageTestEnvironment.clearing(CraftingStatusGameTests::blockersMissing));
        StorageTests.function(NAMES[3], StorageTestEnvironment.clearing(CraftingStatusGameTests::blockersStuckSteps));
        StorageTests.function(NAMES[4], StorageTestEnvironment.clearing(CraftingStatusGameTests::pick));
        StorageTests.function(NAMES[5], StorageTestEnvironment.clearing(CraftingStatusGameTests::script));
        StorageTests.function(NAMES[6], StorageTestEnvironment.clearing(CraftingStatusGameTests::blockersNoPower));
    }

    private CraftingStatusGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("crafting_status"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /**
     * A controller, a device, a panel at x 3 on the crafting status source, a provider at x 3 (above) facing a chest at
     * x 4, and a CPU; returns the chest.
     */
    private static ChestBlockEntity setUp(GameTestHelper helper, boolean full) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(4), Blocks.CHEST);
        ChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4), ChestBlockEntity.class);
        if (full) {
            for (int i = 0; i < chest.getContainerSize(); i++) {
                chest.setItem(i, new ItemStack(Items.STONE, 64));
            }
        }
        BookFeeds.provider(helper, NetworkGameTests.at(3), Direction.EAST,
                List.of(new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                        List.of(new PatternInput(new PatternIngredient.Exact(RAW_IRON), 1, Optional.empty(), false)),
                        List.of(new PatternOutput(IRON, 1, 1f)), Optional.empty(), Optional.empty())));
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        return chest;
    }

    private static NetworkState network(GameTestHelper helper) {
        NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.controller(helper, 1));
        return network;
    }

    private static CraftingFeed feed(DisplayPanelBlockEntity panel) {
        if (!(panel.worker().feed() instanceof CraftingFeed feed)) {
            throw new GameTestAssertException("the panel has no crafting status feed");
        }
        return feed;
    }

    private static UUID submit(GameTestHelper helper) {
        NetworkState network = network(helper);
        NetworkGameTests.insert(network, RAW_IRON, 1);
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 1);
        return JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
    }

    /**
     * With no job the screen says so; a job whose machine is full shows its item with the stuck state and an item icon;
     * a click on the row is not taken; a cancelled job ends and the rows are empty again.
     */
    private static void rows(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_status_owner");
        setUp(helper, true);
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(1).above(), Direction.UP);
        panel.applyToWall(PANEL);
        panel.setOwner(OwnerRecord.of(owner));
        UUID[] id = new UUID[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper
                        .assertTrue(panel.network() != null && panel.network().recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> {
                    ScreenRows empty = feed(panel).rows(network(helper), 0);
                    helper.assertValueEqual(empty.rows().size(), 1, "one line");
                    helper.assertTrue(key(empty.rows().getFirst().text()).equals(CraftingTexts.EMPTY),
                            "no jobs says so");
                    id[0] = submit(helper);
                }).thenWaitUntil(() -> {
                    ScreenRows shown = feed(panel).rows(network(helper), 0);
                    helper.assertValueEqual(shown.rows().size(), 1, "the job's row");
                    ScreenRows.Row row = shown.rows().getFirst();
                    helper.assertValueEqual(row.tone(), ScreenRows.BAD, "stuck is red");
                    helper.assertTrue(row.icon().isPresent() && row.icon().get().equals(Items.IRON_INGOT), "its icon");
                    helper.assertTrue(key(row.note()).equals(CraftingTexts.STUCK), "stuck note");
                }).thenExecute(() -> {
                    helper.assertTrue(!panel.clickRow(owner), "a click on a row is not taken");
                    helper.assertTrue(JobQueue.cancel(helper.getLevel(), id[0]), "cancelled");
                }).thenWaitUntil(() -> {
                    ScreenRows shown = feed(panel).rows(network(helper), 0);
                    helper.assertTrue(key(shown.rows().getFirst().text()).equals(CraftingTexts.EMPTY),
                            "the finished job is gone");
                }).thenSucceed();
    }

    /**
     * A job submitted while nobody sees the screen sends nothing; once a viewer watches, the next job change sends the
     * rows.
     */
    private static void unwatched(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_status_viewer");
        setUp(helper, true);
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(1).above(), Direction.UP);
        panel.applyToWall(PANEL);
        panel.setOwner(OwnerRecord.of(owner));
        UUID[] id = new UUID[1];
        int[] sends = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper
                        .assertTrue(panel.network() != null && panel.network().recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> id[0] = submit(helper)).thenIdle(100).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().rowSends(), 0, "nobody sees it, nothing sent");
                    DisplayViewers.watch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos()));
                }).thenIdle(15).thenExecute(() -> {
                    sends[0] = panel.worker().rowSends();
                    helper.assertTrue(sends[0] > 0, "a viewer gets the rows");
                    JobQueue.cancel(helper.getLevel(), id[0]);
                }).thenIdle(15)
                .thenExecute(() -> helper.assertTrue(panel.worker().rowSends() > sends[0],
                        "the viewer gets the rows within the refresh interval when the job ends"))
                .thenExecute(
                        () -> DisplayViewers.unwatch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos())))
                .thenSucceed();
    }

    private static DisplayPanelBlockEntity detailPanel(GameTestHelper helper, DisplaySettings settings) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_detail_owner");
        DisplayPanelBlockEntity panel = DisplayGameTests.panel(helper, NetworkGameTests.at(1).above(), Direction.UP);
        panel.applyToWall(settings);
        panel.setOwner(OwnerRecord.of(owner));
        return panel;
    }

    private static CraftingDetailFeed detailFeed(DisplayPanelBlockEntity panel) {
        if (!(panel.worker().feed() instanceof CraftingDetailFeed feed)) {
            throw new GameTestAssertException("the panel has no crafting detail feed");
        }
        return feed;
    }

    private static Object arg(Component component, int index) {
        return component.getContents() instanceof TranslatableContents contents ? contents.getArgs()[index] : "";
    }

    /**
     * Three iron ingots asked for with no raw iron: the job stops partial, and the blockers view names the ingot as
     * waiting for 3 raw iron, with no CPU row and no stuck row. The steps view lists the step at 0 of 3 crafts.
     */
    private static void blockersMissing(GameTestHelper helper) {
        setUp(helper, false);
        DisplayPanelBlockEntity panel = detailPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_BLOCKERS));
        helper.startSequence()
                .thenWaitUntil(() -> helper
                        .assertTrue(panel.network() != null && panel.network().recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> {
                    NetworkState network = network(helper);
                    CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 3);
                    JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                            JobQueue.Request.player(UUID.randomUUID()));
                }).thenWaitUntil(() -> {
                    ScreenRows shown = detailFeed(panel).rows(network(helper), 0);
                    helper.assertTrue(key(shown.title()).equals(CraftingTexts.BLOCKERS_TITLE), "blockers title");
                    helper.assertValueEqual(shown.rows().size(), 1, "one blocker");
                    ScreenRows.Row row = shown.rows().getFirst();
                    helper.assertTrue(row.icon().isPresent() && row.icon().get().equals(Items.IRON_INGOT),
                            "the step that waits is the ingot");
                    helper.assertTrue(key(row.note()).equals(CraftingTexts.WAITING_FOR), "waiting for: " + row.note());
                    helper.assertValueEqual(arg(row.note(), 0), "3", "three missing");
                    helper.assertValueEqual(((Component) arg(row.note(), 1)).getString(),
                            new ItemStack(Items.RAW_IRON).getHoverName().getString(), "raw iron");
                    ScreenRows steps = CraftingDetail.rows(network(helper), CraftingDetail.View.STEPS, null);
                    helper.assertValueEqual(steps.rows().size(), 1, "one crafting step");
                    ScreenRows.Row step = steps.rows().getFirst();
                    helper.assertValueEqual(arg(step.note(), 0), 0L, "none done");
                    helper.assertValueEqual(arg(step.note(), 1), 3L, "of three");
                }).thenSucceed();
    }

    /**
     * A full machine holds the step up: the blockers view lists it with the provider's reason (red) and what is still
     * owed, and the steps view shows the step waiting with that reason, not blocked by anything else.
     */
    private static void blockersStuckSteps(GameTestHelper helper) {
        setUp(helper, true);
        DisplayPanelBlockEntity panel = detailPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STEPS));
        helper.startSequence()
                .thenWaitUntil(() -> helper
                        .assertTrue(panel.network() != null && panel.network().recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> submit(helper)).thenWaitUntil(() -> {
                    ScreenRows blockers = CraftingDetail.rows(network(helper), CraftingDetail.View.BLOCKERS, null);
                    helper.assertValueEqual(blockers.rows().size(), 1, "one blocker");
                    ScreenRows.Row row = blockers.rows().getFirst();
                    helper.assertValueEqual(row.tone(), ScreenRows.BAD, "red");
                    helper.assertTrue(key(row.note()).equals(StuckReason.MACHINE_FULL.translationKey()),
                            "the machine is full: " + row.note());
                    helper.assertValueEqual(arg(row.text(), 1), "1", "one ingot owed");
                    ScreenRows steps = detailFeed(panel).rows(network(helper), 0);
                    ScreenRows.Row step = steps.rows().getFirst();
                    helper.assertTrue(key(step.note()).equals(CraftingTexts.STEP_WAITING_FOR),
                            "waiting: " + step.note());
                    helper.assertValueEqual(arg(step.note(), 0), 0L, "none done");
                    helper.assertValueEqual(arg(step.note(), 1), 1L, "of one");
                    helper.assertTrue(
                            key((Component) arg(step.note(), 2)).equals(StuckReason.MACHINE_FULL.translationKey()),
                            "with the provider's reason");
                    helper.assertValueEqual(step.fill(), 0, "no progress yet");
                }).thenSucceed();
    }

    /** The picked item's job wins, then the newest running one, then the newest; no jobs gives none. */
    private static void pick(GameTestHelper helper) {
        helper.assertTrue(Objects.equals(CraftingDetail.pick(List.of(), null), null), "no jobs");
        CraftingJob oldIron = fake(IRON, JobState.RUNNING, 10);
        CraftingJob newGold = fake(StorageKeys.of(ItemKey.of(Items.GOLD_INGOT)), JobState.RUNNING, 20);
        CraftingJob newestPlanned = fake(StorageKeys.of(ItemKey.of(Items.COPPER_INGOT)), JobState.PLANNED, 30);
        CraftingJob newerIron = fake(IRON, JobState.PARTIAL, 25);
        List<CraftingJob> jobs = List.of(oldIron, newGold, newestPlanned, newerIron);
        helper.assertTrue(Objects.equals(CraftingDetail.pick(jobs, IRON), newerIron), "the newest job for the pick");
        helper.assertTrue(Objects.equals(CraftingDetail.pick(jobs, null), newGold), "no pick: the newest running job");
        helper.assertTrue(Objects.equals(CraftingDetail.pick(jobs, StorageKeys.of(ItemKey.of(Items.DIAMOND))), newGold),
                "a pick without a job falls back to the newest running one");
        helper.assertTrue(Objects.equals(CraftingDetail.pick(List.of(newestPlanned, newerIron), null), newestPlanned),
                "no running job: the newest");
        helper.assertTrue(Objects.equals(CraftingDetail.pick(List.of(oldIron, newerIron), null), oldIron),
                "the running job wins over a newer partial one");
        helper.succeed();
    }

    private static CraftingJob fake(StoredKey<?> key, JobState state, long created) {
        return new CraftingJob(UUID.randomUUID(), Optional.empty(), key, 1, List.of(), List.of(), state, created);
    }

    /**
     * A layout script with a blockers widget gets the job's rows from the server (rows are sent to a viewer, none
     * unwatched) and a script with two job widgets is refused.
     */
    private static void script(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafting_detail_script_owner");
        setUp(helper, true);
        DisplayPanelBlockEntity panel = detailPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED)
                        .withTemplate("#script\nrow: big 1 | blockers minecraft:iron_ingot"));
        helper.assertTrue(Templates.firstProblem("#script\nblockers\nsteps") != null, "two job widgets are refused");
        helper.startSequence()
                .thenWaitUntil(() -> helper
                        .assertTrue(panel.network() != null && panel.network().recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> {
                    detailFeed(panel);
                    submit(helper);
                }).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(panel.worker().rowSends(), 0, "nobody sees it, nothing sent");
                    DisplayViewers.watch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos()));
                }).thenIdle(15).thenExecute(() -> {
                    helper.assertTrue(panel.worker().rowSends() > 0, "a viewer gets the rows");
                    ScreenRows sent = panel.worker().sentRows();
                    helper.assertTrue(
                            sent != null && sent.rows().size() == 1
                                    && key(sent.rows().getFirst().note())
                                            .equals(StuckReason.MACHINE_FULL.translationKey()),
                            "the stuck step: " + sent);
                    DisplayViewers.unwatch(helper.getLevel(), owner, ChunkPos.asLong(panel.getBlockPos()));
                }).thenSucceed();
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }

    /**
     * A job on a network whose FE ran out stalls: the blockers view names no power first (red) and the steps view shows
     * the step waiting for power, since no worker can say so for a network it cannot reach.
     */
    private static void blockersNoPower(GameTestHelper helper) {
        setUp(helper, false);
        UUID[] id = new UUID[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(network(helper).recipes().isCraftable(IRON), "set up"))
                .thenExecute(() -> {
                    NetworkState network = network(helper);
                    NetworkGameTests.insert(network, RAW_IRON, 1);
                    NetworkGameTests.controllerEntity(helper, NetworkGameTests.controller(helper, 1)).buffer().load(0);
                    CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON, 1);
                    id[0] = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                            JobQueue.Request.player(UUID.randomUUID())).job().orElseThrow().id();
                }).thenWaitUntil(() -> {
                    JobRun run = JobQueue.progress(helper.getLevel(), id[0]);
                    helper.assertTrue(run != null && run.stalled(), "stalled");
                    ScreenRows blockers = CraftingDetail.rows(network(helper), CraftingDetail.View.BLOCKERS, null);
                    // The raw iron the stalled start could not take yet is listed too, as waited for.
                    ScreenRows.Row row = blockers.rows().getFirst();
                    helper.assertValueEqual(row.tone(), ScreenRows.BAD, "red");
                    helper.assertTrue(key(row.note()).equals(StuckReason.NO_POWER.translationKey()),
                            "no power first: " + row.note());
                    ScreenRows steps = CraftingDetail.rows(network(helper), CraftingDetail.View.STEPS, null);
                    ScreenRows.Row step = steps.rows().getFirst();
                    helper.assertTrue(
                            key((Component) arg(step.note(), 2)).equals(StuckReason.NO_POWER.translationKey()),
                            "the step waits for power: " + step.note());
                }).thenExecute(() -> JobQueue.cancel(helper.getLevel(), id[0])).thenSucceed();
    }
}
