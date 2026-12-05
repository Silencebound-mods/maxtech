package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.bench.BenchStatus;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * The experiment bench (FM3 item 3): a full run completes its cell for the owner's team and draws exactly the cell's MU
 * and medium; Start refuses missing inputs, a missing or wrong specimen, an unavailable or complete cell, an ownerless
 * bench and research off, and takes nothing then; inputs come back out before Start; MU or medium running out pauses a
 * run without losing progress, and it goes on when they are back; a run survives a save and a broken bench. The cells
 * are the GameTest pack's {@code test/bench_quick} (2 iron, 1 gold, a class I specimen, 100 ticks, 1000 MU, 500 mB) and
 * {@code test/bench_after_quick}, which needs it.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BenchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    static final BlockPos BENCH = new BlockPos(3, 1, 1);
    static final ResourceLocation QUICK = MaxtechFarms.id("test/bench_quick");
    static final ResourceLocation AFTER = MaxtechFarms.id("test/bench_after_quick");
    private static final int QUICK_TICKS = 100;
    private static final long QUICK_MU = 1000;
    private static final long QUICK_MEDIUM = 500;
    private static final long HUB_MU = 5000;
    private static final long HUB_MEDIUM = 2000;
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("bench_full_run_completes_for_owner_team", BenchGameTests::fullRun),
            Map.entry("bench_missing_inputs_or_specimen_cannot_start", BenchGameTests::missing),
            Map.entry("bench_inputs_taken_out_before_start", BenchGameTests::takenOut),
            Map.entry("bench_power_loss_pauses_and_resumes", BenchGameTests::powerLoss),
            Map.entry("bench_medium_runs_out_pauses_and_resumes", BenchGameTests::mediumOut),
            Map.entry("bench_save_and_load_mid_run", BenchGameTests::saveMidRun),
            Map.entry("bench_wrong_team_and_ownerless", BenchGameTests::wrongTeam),
            Map.entry("bench_unavailable_cell_cannot_start", BenchGameTests::unavailable),
            Map.entry("bench_breaking_drops_contents", BenchGameTests::drops));
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("bench_research_off_runs_nothing",
            BenchGameTests::off);

    private BenchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : List.of(TREE, OFF)) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                        MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, TREE, new FarmsConfigEnvironment("bench_tree", "research.mode", "tree"));
        register(event, OFF, new FarmsConfigEnvironment("bench_off", "research.mode", "off"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 600, 0, true)));
        }
    }

    /**
     * Selected and started through the menu, a run takes the inputs and the specimen, draws the cell's MU and medium
     * and completes the cell for the owner's team only; an extra iron ingot stays.
     */
    private static void fullRun(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertValueEqual(DangerClasses.of(ResourceLocation.withDefaultNamespace("cow")),
                java.util.Optional.of(DangerClass.I), "the cow's class");
        fill(bench, 3);
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.lab().isPresent(), "on the lab"))
                .thenExecute(() -> {
                    helper.assertTrue(menu.clickMenuButton(player, select(helper, QUICK)), "selected");
                    helper.assertValueEqual(bench.selected(), java.util.Optional.of(QUICK), "selection");
                    helper.assertValueEqual(bench.status(), BenchStatus.READY, "ready");
                    helper.assertTrue(menu.clickMenuButton(player, ExperimentBenchMenu.START), "started");
                    helper.assertValueEqual(bench.running(), java.util.Optional.of(QUICK), "running");
                    helper.assertValueEqual(bench.slots().getItem(0).getCount(), 1, "one iron left");
                    for (int slot = 1; slot < ExperimentBenchBlockEntity.SLOTS; slot++) {
                        helper.assertTrue(bench.slots().getItem(slot).isEmpty(), "slot " + slot + " used");
                    }
                    helper.assertFalse(menu.clickMenuButton(player, ExperimentBenchMenu.START), "one run at a time");
                    helper.assertFalse(bench.select(AFTER), "no new selection during a run");
                }).thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "the owner's team has the cell");
                    helper.assertFalse(team(helper, player.getUUID()).completed(QUICK), "not the clicker's team");
                    helper.assertValueEqual(hub.energy().stored(), HUB_MU - QUICK_MU, "MU drawn");
                    helper.assertValueEqual(hub.storage().tank().amount(), HUB_MEDIUM - QUICK_MEDIUM, "medium drawn");
                    helper.assertValueEqual(bench.status(), BenchStatus.COMPLETE, "status after the run");
                    helper.assertValueEqual(bench.slots().getItem(0).getCount(), 1, "the extra iron stays");
                }).thenSucceed();
    }

    /** Missing inputs, no specimen or a class III specimen for a class I cell refuse Start and take nothing. */
    private static void missing(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = bench(helper, UUID.randomUUID());
        helper.assertTrue(bench.select(QUICK), "selected");
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        bench.slots().setItem(1, new ItemStack(Items.GOLD_INGOT, 1));
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("cow"));
        helper.assertValueEqual(bench.start(), BenchStatus.MISSING_INPUTS, "one iron short");
        bench.slots().setItem(2, new ItemStack(Items.IRON_INGOT, 1));
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, ItemStack.EMPTY);
        helper.assertValueEqual(bench.start(), BenchStatus.NO_SPECIMEN, "no specimen");
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("iron_golem"));
        helper.assertValueEqual(bench.start(), BenchStatus.WRONG_SPECIMEN, "a class III golem");
        helper.assertTrue(bench.running().isEmpty(), "nothing runs");
        helper.assertValueEqual(bench.slots().getItem(0).getCount() + bench.slots().getItem(2).getCount(), 2,
                "iron kept");
        helper.assertValueEqual(bench.slots().getItem(1).getCount(), 1, "gold kept");
        helper.assertFalse(bench.slots().getItem(ExperimentBenchBlockEntity.SPECIMEN).isEmpty(), "specimen kept");
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("cow"));
        helper.assertValueEqual(bench.start(), BenchStatus.RUNNING, "starts once all is there");
        helper.succeed();
    }

    /** Shift-clicking the inputs and the specimen out before Start gives them back whole; Start then refuses. */
    private static void takenOut(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = bench(helper, UUID.randomUUID());
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        ServerPlayer player = RollGameTests.player(helper);
        player.getInventory().clearContent();
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        helper.assertValueEqual(bench.status(), BenchStatus.READY, "ready");
        for (int slot = 0; slot < ExperimentBenchBlockEntity.SLOTS; slot++) {
            menu.quickMoveStack(player, slot);
        }
        helper.assertTrue(bench.slots().isEmpty(), "the bench is empty");
        helper.assertValueEqual(player.getInventory().countItem(Items.IRON_INGOT), 2, "iron back");
        helper.assertValueEqual(player.getInventory().countItem(Items.GOLD_INGOT), 1, "gold back");
        helper.assertValueEqual(player.getInventory().countItem(FarmsContent.SPECIMEN.get()), 1, "specimen back");
        helper.assertValueEqual(bench.start(), BenchStatus.MISSING_INPUTS, "nothing to start with");
        helper.assertTrue(bench.running().isEmpty(), "nothing runs");
        helper.succeed();
    }

    /** With the hub's MU gone mid-run the run stops where it is, then finishes once MU is back; 1000 MU in all. */
    private static void powerLoss(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        int[] paused = new int[1];
        long[] drawn = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.progress() >= 40, "the run progressed"))
                .thenExecute(() -> {
                    drawn[0] = HUB_MU - hub.energy().stored();
                    hub.energy().setStored(0);
                }).thenWaitUntil(() -> helper.assertValueEqual(bench.status(), BenchStatus.NO_POWER, "paused"))
                .thenExecute(() -> paused[0] = bench.progress()).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(bench.progress(), paused[0], "no progress without MU");
                    helper.assertTrue(paused[0] > 0 && paused[0] < QUICK_TICKS, "progress kept: " + paused[0]);
                    helper.assertTrue(bench.running().isPresent(), "still running");
                    hub.energy().setStored(HUB_MU);
                }).thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "completed after the pause");
                    helper.assertValueEqual(drawn[0] + HUB_MU - hub.energy().stored(), QUICK_MU, "MU in all");
                }).thenSucceed();
    }

    /** A hub tank running dry mid-run pauses it; medium poured in resumes it; 500 mB in all. */
    private static void mediumOut(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 200, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        int[] paused = new int[1];
        long[] drawn = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(bench.status(), BenchStatus.NO_MEDIUM, "paused"))
                .thenExecute(() -> paused[0] = bench.progress()).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(bench.progress(), paused[0], "no progress without medium");
                    helper.assertTrue(paused[0] > 0 && paused[0] < QUICK_TICKS, "progress kept: " + paused[0]);
                    drawn[0] = 200 - hub.storage().tank().amount();
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(hub.storage().fluidHandler()
                                .insert(FluidResource.of(NutrientFluids.BASIC_SOURCE.get()), 1000, transaction), 1000,
                                "medium poured in");
                        transaction.commit();
                    }
                }).thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "completed after the pause");
                    long after = 200 - drawn[0] + 1000 - hub.storage().tank().amount();
                    helper.assertValueEqual(drawn[0] + after, QUICK_MEDIUM, "medium in all");
                    helper.assertValueEqual(HUB_MU - hub.energy().stored(), QUICK_MU, "MU in all");
                }).thenSucceed();
    }

    /** A run saved halfway goes on after a load with its progress and owner, and completes once. */
    private static void saveMidRun(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        int[] progress = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.progress() >= 40, "the run progressed"))
                .thenExecute(() -> {
                    progress[0] = bench.progress();
                    CompoundTag saved = bench.saveCustomOnly(helper.getLevel().registryAccess());
                    helper.setBlock(BENCH, Blocks.AIR);
                    helper.setBlock(BENCH, FarmsContent.EXPERIMENT_BENCH.get());
                    ExperimentBenchBlockEntity loaded = benchAt(helper);
                    loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
                    helper.assertValueEqual(loaded.progress(), progress[0], "progress after the load");
                    helper.assertValueEqual(loaded.running(), java.util.Optional.of(QUICK), "run after the load");
                    helper.assertValueEqual(loaded.owner(), java.util.Optional.of(owner), "owner after the load");
                }).thenWaitUntil(() -> helper.assertTrue(benchAt(helper).running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "completed after the load");
                    helper.assertValueEqual(HUB_MU - hub.energy().stored(), QUICK_MU, "MU in all, none twice");
                }).thenSucceed();
    }

    /**
     * A bench nobody placed starts nothing; a cell another team could start but the owner's cannot stays closed; a
     * player of another team who presses Start runs it for the owner's team, not their own.
     */
    private static void wrongTeam(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = bench(helper, null);
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        helper.assertValueEqual(bench.start(), BenchStatus.NO_OWNER, "ownerless");
        helper.assertTrue(bench.running().isEmpty() && bench.slots().getItem(0).getCount() == 2, "nothing taken");
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        bench.setOwner(owner);
        grant(helper, other, QUICK);
        helper.assertTrue(bench.select(AFTER), "selected the next cell");
        helper.assertValueEqual(bench.start(), BenchStatus.NOT_AVAILABLE, "the other team's progress does not count");
        helper.assertTrue(bench.select(QUICK), "selected again");
        ServerPlayer stranger = RollGameTests.player(helper);
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, stranger.getInventory(), bench);
        helper.assertTrue(menu.clickMenuButton(stranger, ExperimentBenchMenu.START), "a stranger starts it");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "the owner's team has it");
                    helper.assertFalse(team(helper, stranger.getUUID()).completed(QUICK), "the stranger's has not");
                }).thenSucceed();
    }

    /** A cell whose requirement the team lacks does not start; once granted it does; a complete cell does not. */
    private static void unavailable(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        helper.assertTrue(bench.select(AFTER), "selected");
        helper.assertValueEqual(bench.start(), BenchStatus.NOT_AVAILABLE, "needs the quick cell");
        helper.assertFalse(bench.select(MaxtechFarms.id("mobs/speed_2")), "a points cell is no bench cell");
        grant(helper, owner, AFTER);
        helper.assertValueEqual(bench.start(), BenchStatus.COMPLETE, "complete already");
        helper.assertValueEqual(bench.slots().getItem(0).getCount(), 4, "nothing taken");
        Research.revoke(team(helper, owner), AFTER);
        grant(helper, owner, QUICK);
        helper.assertValueEqual(bench.start(), BenchStatus.RUNNING, "available now");
        helper.succeed();
    }

    /**
     * A bench broken mid-run drops one item holding its slots and its run, and nothing else; placed again by a player,
     * it is theirs and finishes the run for their team.
     */
    private static void drops(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        int[] progress = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.progress() >= 40, "the run progressed"))
                .thenExecute(() -> {
                    bench.slots().setItem(3, new ItemStack(Items.IRON_INGOT, 5));
                    progress[0] = bench.progress();
                    helper.getLevel().destroyBlock(helper.absolutePos(BENCH), true);
                    List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                            new AABB(helper.absolutePos(BENCH)).inflate(5));
                    helper.assertValueEqual(dropped.size(), 1, "one drop");
                    ItemStack item = dropped.get(0).getItem().copy();
                    helper.assertTrue(item.is(FarmsContent.EXPERIMENT_BENCH_ITEM.get()), "the bench item");
                    dropped.get(0).discard();
                    helper.setBlock(BENCH.below(), Blocks.STONE);
                    var placer = helper.makeMockPlayer(GameType.SURVIVAL);
                    placer.setItemInHand(InteractionHand.MAIN_HAND, item);
                    BlockPos below = helper.absolutePos(BENCH.below());
                    item.useOn(new UseOnContext(placer, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false)));
                    ExperimentBenchBlockEntity placed = benchAt(helper);
                    helper.assertValueEqual(placed.slots().getItem(3).getCount(), 5, "the slots came along");
                    helper.assertValueEqual(placed.running(), java.util.Optional.of(QUICK), "the run came along");
                    helper.assertValueEqual(placed.progress(), progress[0], "with its progress");
                    helper.assertValueEqual(placed.owner(), java.util.Optional.of(placer.getUUID()), "the placer's");
                }).thenWaitUntil(() -> helper.assertTrue(benchAt(helper).running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    ExperimentBenchBlockEntity placed = benchAt(helper);
                    UUID placer = placed.owner().orElseThrow();
                    helper.assertTrue(team(helper, placer).completed(QUICK), "completed for the placer's team");
                    helper.assertFalse(team(helper, owner).completed(QUICK), "not for the old owner's");
                }).thenSucceed();
    }

    /** With research off there is nothing to run: Start refuses and takes nothing. */
    private static void off(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = bench(helper, UUID.randomUUID());
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        helper.assertValueEqual(bench.start(), BenchStatus.RESEARCH_OFF, "research off");
        helper.assertTrue(bench.running().isEmpty(), "nothing runs");
        helper.assertValueEqual(bench.slots().getItem(0).getCount(), 2, "nothing taken");
        helper.succeed();
    }

    /** A bench at {@link #BENCH} beside the lab's tube, owned by {@code owner}. */
    private static ExperimentBenchBlockEntity bench(GameTestHelper helper, @Nullable UUID owner) {
        helper.setBlock(BENCH, FarmsContent.EXPERIMENT_BENCH.get());
        ExperimentBenchBlockEntity bench = benchAt(helper);
        bench.setOwner(owner);
        return bench;
    }

    /** An owned bench running the quick cell, with its inputs filled and Start pressed. */
    private static ExperimentBenchBlockEntity startedBench(GameTestHelper helper, UUID owner) {
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        helper.assertValueEqual(bench.start(), BenchStatus.RUNNING, "started");
        return bench;
    }

    private static ExperimentBenchBlockEntity benchAt(GameTestHelper helper) {
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, BENCH,
                ExperimentBenchBlockEntity.class);
    }

    /** {@code iron} iron ingots, a gold ingot and a cow specimen. */
    private static void fill(ExperimentBenchBlockEntity bench, int iron) {
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, iron));
        bench.slots().setItem(1, new ItemStack(Items.GOLD_INGOT, 1));
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("cow"));
    }

    private static int select(GameTestHelper helper, ResourceLocation id) {
        int index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index().entry(id).orElseThrow()
                .index();
        return new ResearchAction(ResearchAction.Kind.OPTION, index, 0).encode();
    }

    private static ResearchState team(GameTestHelper helper, UUID player) {
        return Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, player);
    }

    private static void grant(GameTestHelper helper, UUID player, ResourceLocation id) {
        helper.assertValueEqual(Research.grant(team(helper, player), id), Research.Result.DONE, "granting " + id);
    }
}
