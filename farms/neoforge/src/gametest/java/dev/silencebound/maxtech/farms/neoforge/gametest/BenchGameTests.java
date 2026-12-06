package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.bench.BenchRequirements;
import dev.silencebound.maxtech.farms.bench.BenchStatus;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.ExperimentOption;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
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
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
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
 * run without losing progress, and it goes on when they are back; a run survives a save and a broken bench, and
 * completes for the team that started it; a run that cannot complete gives back what Start took. The cells are the
 * GameTest pack's {@code test/bench_quick} (2 iron, 1 gold, a class I specimen, 100 ticks, 1000 MU, 500 mB) and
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
            Map.entry("bench_breaking_drops_contents", BenchGameTests::drops),
            Map.entry("bench_requires_others_at_finish_waits", BenchGameTests::requiresOthers),
            Map.entry("bench_already_complete_gives_back", BenchGameTests::alreadyComplete),
            Map.entry("bench_changed_cell_gives_back", BenchGameTests::changedCell),
            Map.entry("bench_creative_break_drops_run", BenchGameTests::creativeBreak),
            Map.entry("bench_select_out_of_range_refused", BenchGameTests::outOfRange),
            Map.entry("bench_quick_move_into_bench", BenchGameTests::quickMoveIn),
            Map.entry("bench_requirement_lines_met_and_unmet", BenchGameTests::requirementLines));
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("bench_research_off_runs_nothing",
            BenchGameTests::off);
    private static final Map<String, Consumer<GameTestHelper>> TURN_OFF = Map.of("bench_research_off_mid_run_pauses",
            BenchGameTests::turnedOff);
    private static final Map<String, Consumer<GameTestHelper>> SCALED = Map.of("bench_cost_multiplier_scales_costs",
            BenchGameTests::scaled);

    private BenchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : List.of(TREE, OFF, TURN_OFF, SCALED)) {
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
        // Their own batches: one turns research off mid-run, one scales every cost; no other test may see either.
        register(event, TURN_OFF, new FarmsConfigEnvironment("bench_turn_off", "research.mode", "tree"));
        register(event, SCALED,
                new FarmsConfigEnvironment("bench_scaled", "research.mode;research.costMultiplier", "tree;2"));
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
        ServerPlayer player = RollGameTests.player(helper);
        UUID owner = player.getUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertValueEqual(DangerClasses.of(ResourceLocation.withDefaultNamespace("cow")),
                java.util.Optional.of(DangerClass.I), "the cow's class");
        fill(bench, 3);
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
                    helper.assertFalse(team(helper, UUID.randomUUID()).completed(QUICK), "not another team");
                    helper.assertValueEqual(hub.energy().stored(), HUB_MU - QUICK_MU, "MU drawn");
                    helper.assertValueEqual(hub.storage().tank().amount(), HUB_MEDIUM - QUICK_MEDIUM, "medium drawn");
                    helper.assertValueEqual(bench.status(), BenchStatus.COMPLETE, "status after the run");
                    helper.assertValueEqual(bench.slots().getItem(0).getCount(), 1, "the extra iron stays");
                }).thenSucceed();
    }

    /**
     * Missing inputs, no specimen or a specimen without a class for a class I cell refuse Start and take nothing; a
     * class III specimen is enough, since the class is a minimum.
     */
    private static void missing(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertTrue(bench.select(QUICK), "selected");
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        bench.slots().setItem(1, new ItemStack(Items.GOLD_INGOT, 1));
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("cow"));
        helper.assertValueEqual(bench.start(owner), BenchStatus.MISSING_INPUTS, "one iron short");
        bench.slots().setItem(2, new ItemStack(Items.IRON_INGOT, 1));
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, ItemStack.EMPTY);
        helper.assertValueEqual(bench.start(owner), BenchStatus.NO_SPECIMEN, "no specimen");
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN,
                SpecimenItem.of(Specimen.fresh(SpecimenKind.CROP, ResourceLocation.withDefaultNamespace("wheat"))));
        helper.assertValueEqual(bench.start(owner), BenchStatus.WRONG_SPECIMEN, "a crop has no class");
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("iron_golem"));
        helper.assertValueEqual(bench.status(), BenchStatus.READY, "a class III golem is class I or higher");
        helper.assertTrue(bench.running().isEmpty(), "nothing runs");
        helper.assertValueEqual(bench.slots().getItem(0).getCount() + bench.slots().getItem(2).getCount(), 2,
                "iron kept");
        helper.assertValueEqual(bench.slots().getItem(1).getCount(), 1, "gold kept");
        helper.assertFalse(bench.slots().getItem(ExperimentBenchBlockEntity.SPECIMEN).isEmpty(), "specimen kept");
        bench.slots().setItem(ExperimentBenchBlockEntity.SPECIMEN, RollGameTests.specimen("cow"));
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "starts once all is there");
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
        helper.assertValueEqual(bench.start(bench.owner().orElseThrow()), BenchStatus.MISSING_INPUTS,
                "nothing to start with");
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
     * player of another team may look but not press Start, and is told why; the owner's team starts it.
     */
    private static void wrongTeam(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = bench(helper, null);
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        helper.assertValueEqual(bench.start(UUID.randomUUID()), BenchStatus.NO_OWNER, "ownerless");
        helper.assertTrue(bench.running().isEmpty() && bench.slots().getItem(0).getCount() == 2, "nothing taken");
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        bench.setOwner(owner);
        grant(helper, other, QUICK);
        helper.assertTrue(bench.select(AFTER), "selected the next cell");
        helper.assertValueEqual(bench.start(owner), BenchStatus.NOT_AVAILABLE,
                "the other team's progress does not count");
        helper.assertTrue(bench.select(QUICK), "selected again");
        ServerPlayer stranger = RollGameTests.player(helper);
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, stranger.getInventory(), bench);
        helper.assertValueEqual(menu.status(), BenchStatus.NOT_MEMBER, "the stranger is told why");
        helper.assertValueEqual(bench.status(), BenchStatus.READY, "ready for the owner's team");
        helper.assertFalse(menu.clickMenuButton(stranger, ExperimentBenchMenu.START), "a stranger cannot start it");
        helper.assertTrue(bench.running().isEmpty() && bench.slots().getItem(0).getCount() == 2, "nothing taken");
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "the owner starts it");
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
        helper.assertValueEqual(bench.start(owner), BenchStatus.NOT_AVAILABLE, "needs the quick cell");
        helper.assertFalse(bench.select(MaxtechFarms.id("mobs/speed_2")), "a points cell is no bench cell");
        grant(helper, owner, AFTER);
        helper.assertValueEqual(bench.start(owner), BenchStatus.COMPLETE, "complete already");
        helper.assertValueEqual(bench.slots().getItem(0).getCount(), 4, "nothing taken");
        Research.revoke(team(helper, owner), AFTER);
        grant(helper, owner, QUICK);
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "available now");
        helper.succeed();
    }

    /**
     * A bench broken mid-run drops one item holding its slots and its run, and nothing else; placed again by a player,
     * it is theirs, and finishes the run for the team that started it, not theirs.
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
                    helper.assertTrue(team(helper, owner).completed(QUICK), "completed for the starting team");
                    helper.assertFalse(team(helper, placer).completed(QUICK), "not for the placer's");
                }).thenSucceed();
    }

    /** With research off there is nothing to run: Start refuses and takes nothing. */
    private static void off(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 2);
        helper.assertValueEqual(bench.start(owner), BenchStatus.RESEARCH_OFF, "research off");
        helper.assertTrue(bench.running().isEmpty(), "nothing runs");
        helper.assertValueEqual(bench.slots().getItem(0).getCount(), 2, "nothing taken");
        helper.succeed();
    }

    /** Research turned off mid-run pauses it with its progress; turned on again, it finishes. */
    private static void turnedOff(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        int[] paused = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.progress() >= 40, "the run progressed"))
                .thenExecute(() -> FarmsServerConfig.setTestOverrides(Map.of("research.mode", "off")))
                .thenWaitUntil(() -> helper.assertValueEqual(bench.status(), BenchStatus.RESEARCH_OFF, "paused"))
                .thenExecute(() -> paused[0] = bench.progress()).thenIdle(60).thenExecute(() -> {
                    helper.assertValueEqual(bench.progress(), paused[0], "no progress with research off");
                    helper.assertTrue(paused[0] < QUICK_TICKS, "not finished: " + paused[0]);
                    helper.assertTrue(bench.running().isPresent(), "still running");
                    FarmsServerConfig.setTestOverrides(Map.of("research.mode", "tree"));
                }).thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> helper.assertTrue(team(helper, owner).completed(QUICK), "completed after"))
                .thenSucceed();
    }

    /** A team that lost a required cell mid-run waits at the end with the run kept; granted again, it completes. */
    private static void requiresOthers(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        grant(helper, owner, QUICK);
        helper.assertTrue(bench.select(AFTER), "selected");
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "started");
        Research.revoke(team(helper, owner), QUICK);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(bench.status(), BenchStatus.WAITING, "waits at the end"))
                .thenExecute(() -> {
                    helper.assertValueEqual(bench.running(), java.util.Optional.of(AFTER), "the run is kept");
                    helper.assertValueEqual(bench.progress(), bench.progressTotal(), "with its progress");
                    helper.assertTrue(bench.slots().isEmpty(), "nothing given back");
                    grant(helper, owner, QUICK);
                }).thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> helper.assertTrue(team(helper, owner).completed(AFTER), "completed")).thenSucceed();
    }

    /**
     * A run whose team got the cell elsewhere meanwhile (another bench) ends and gives back what Start took: into the
     * slots it came from where it fits, the rest dropped above the bench.
     */
    private static void alreadyComplete(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        bench.slots().setItem(0, new ItemStack(Items.IRON_INGOT, 63));
        for (int slot = 1; slot < ExperimentBenchBlockEntity.INPUTS; slot++) {
            bench.slots().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        grant(helper, owner, QUICK);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertValueEqual(bench.status(), BenchStatus.ENDED_COMPLETE, "says why");
                    helper.assertValueEqual(bench.slots().getItem(0).getCount(), 64, "one iron back in its slot");
                    helper.assertTrue(
                            bench.slots().getItem(ExperimentBenchBlockEntity.SPECIMEN).is(FarmsContent.SPECIMEN.get()),
                            "the specimen back");
                    List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                            new AABB(helper.absolutePos(BENCH)).inflate(3));
                    int iron = 0;
                    int gold = 0;
                    for (ItemEntity entity : dropped) {
                        iron += entity.getItem().is(Items.IRON_INGOT) ? entity.getItem().getCount() : 0;
                        gold += entity.getItem().is(Items.GOLD_INGOT) ? entity.getItem().getCount() : 0;
                    }
                    helper.assertValueEqual(iron, 1, "the iron that did not fit dropped");
                    helper.assertValueEqual(gold, 1, "the gold dropped");
                    helper.assertTrue(bench.select(QUICK), "selected again");
                    helper.assertValueEqual(bench.status(), BenchStatus.COMPLETE, "a new selection clears it");
                }).thenSucceed();
    }

    /** A run of a cell that is no bench cell any more (a datapack reload) ends and gives everything back. */
    private static void changedCell(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = startedBench(helper, owner);
        CompoundTag saved = bench.saveCustomOnly(helper.getLevel().registryAccess());
        CompoundTag run = saved.getCompound("run");
        run.putString("entry", MaxtechFarms.id("mobs/speed_2").toString());
        run.putInt("done", QUICK_TICKS);
        helper.setBlock(BENCH, Blocks.AIR);
        helper.setBlock(BENCH, FarmsContent.EXPERIMENT_BENCH.get());
        ExperimentBenchBlockEntity loaded = benchAt(helper);
        loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertTrue(loaded.running().isPresent(), "the run loaded");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(loaded.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertValueEqual(loaded.status(), BenchStatus.ENDED_CHANGED, "says why");
                    helper.assertValueEqual(loaded.slots().getItem(0).getCount(), 2, "iron back");
                    helper.assertTrue(loaded.slots().getItem(1).is(Items.GOLD_INGOT), "gold back");
                    helper.assertTrue(
                            loaded.slots().getItem(ExperimentBenchBlockEntity.SPECIMEN).is(FarmsContent.SPECIMEN.get()),
                            "the specimen back");
                    helper.assertFalse(team(helper, owner).completed(MaxtechFarms.id("mobs/speed_2")),
                            "nothing completed");
                }).thenSucceed();
    }

    /** A creative player breaking a running bench gets it as an item with its run, as a survival break does. */
    private static void creativeBreak(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ExperimentBenchBlockEntity bench = startedBench(helper, UUID.randomUUID());
        ServerPlayer creative = RollGameTests.player(helper);
        creative.setGameMode(GameType.CREATIVE);
        creative.gameMode.destroyBlock(helper.absolutePos(BENCH));
        helper.getLevel().getServer().getPlayerList().remove(creative);
        helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(BENCH)).isAir(), "broken");
        List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(BENCH)).inflate(3));
        helper.assertValueEqual(dropped.size(), 1, "one drop");
        ItemStack item = dropped.get(0).getItem();
        helper.assertTrue(item.is(FarmsContent.EXPERIMENT_BENCH_ITEM.get()), "the bench item");
        helper.assertTrue(item.get(DataComponents.BLOCK_ENTITY_DATA) != null, "with its run");
        helper.assertTrue(bench.isRemoved(), "the old bench is gone");
        helper.succeed();
    }

    /** A select click with a cell index beyond the tree is refused and keeps the selection. */
    private static void outOfRange(GameTestHelper helper) {
        ExperimentBenchBlockEntity bench = bench(helper, UUID.randomUUID());
        helper.assertTrue(bench.select(QUICK), "selected");
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        int size = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index().entries().size();
        helper.assertFalse(
                menu.clickMenuButton(player, new ResearchAction(ResearchAction.Kind.OPTION, size, 0).encode()),
                "past the last cell");
        helper.assertValueEqual(bench.selected(), java.util.Optional.of(QUICK), "selection kept");
        helper.succeed();
    }

    /**
     * Shift-clicking into the bench: inputs go to the input slots, a specimen only to the specimen slot, and a second
     * specimen stays in the inventory.
     */
    private static void quickMoveIn(GameTestHelper helper) {
        ExperimentBenchBlockEntity bench = bench(helper, UUID.randomUUID());
        ServerPlayer player = RollGameTests.player(helper);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        player.getInventory().setItem(1, RollGameTests.specimen("cow"));
        player.getInventory().setItem(2, RollGameTests.specimen("pig"));
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        int hotbar = ExperimentBenchBlockEntity.SLOTS + 27;
        menu.quickMoveStack(player, hotbar);
        menu.quickMoveStack(player, hotbar + 1);
        menu.quickMoveStack(player, hotbar + 2);
        helper.assertValueEqual(bench.slots().getItem(0).getCount(), 5, "iron in the first input slot");
        for (int slot = 1; slot < ExperimentBenchBlockEntity.INPUTS; slot++) {
            helper.assertTrue(bench.slots().getItem(slot).isEmpty(), "input slot " + slot + " empty");
        }
        helper.assertValueEqual(bench.slots().getItem(ExperimentBenchBlockEntity.SPECIMEN).getCount(), 1,
                "one specimen in the specimen slot");
        helper.assertValueEqual(player.getInventory().countItem(FarmsContent.SPECIMEN.get()), 1,
                "the second specimen stays");
        helper.succeed();
    }

    /** With costMultiplier 2 the quick cell takes 4 iron and 2 gold, and draws 2000 MU and 1000 mB over 100 ticks. */
    private static void scaled(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        UUID owner = UUID.randomUUID();
        ExperimentBenchBlockEntity bench = bench(helper, owner);
        helper.assertTrue(bench.select(QUICK), "selected");
        fill(bench, 3);
        bench.slots().setItem(1, new ItemStack(Items.GOLD_INGOT, 2));
        helper.assertValueEqual(bench.start(owner), BenchStatus.MISSING_INPUTS, "3 iron is short of 4");
        bench.slots().setItem(2, new ItemStack(Items.IRON_INGOT, 1));
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "started");
        for (int slot = 0; slot < ExperimentBenchBlockEntity.SLOTS; slot++) {
            helper.assertTrue(bench.slots().getItem(slot).isEmpty(), "slot " + slot + " used");
        }
        helper.assertValueEqual(bench.progressTotal(), QUICK_TICKS, "time is not scaled");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.running().isEmpty(), "the run ended"))
                .thenExecute(() -> {
                    helper.assertTrue(team(helper, owner).completed(QUICK), "completed");
                    helper.assertValueEqual(HUB_MU - hub.energy().stored(), 2 * QUICK_MU, "MU doubled");
                    helper.assertValueEqual(HUB_MEDIUM - hub.storage().tank().amount(), 2 * QUICK_MEDIUM,
                            "medium doubled");
                }).thenSucceed();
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
        helper.assertValueEqual(bench.start(owner), BenchStatus.RUNNING, "started");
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

    /**
     * The screen's requirement lines: a class III, stability 5 specimen and 2,000 mB of medium, each crossed until the
     * specimen in the slot or the hub's tank (as the menu syncs it) meets it.
     */
    private static void requirementLines(GameTestHelper helper) {
        RollGameTests.lab(helper, HUB_MEDIUM, HUB_MU);
        ServerPlayer player = RollGameTests.player(helper);
        ExperimentBenchBlockEntity bench = bench(helper, player.getUUID());
        ExperimentBenchMenu menu = new ExperimentBenchMenu(1, player.getInventory(), bench);
        ExperimentOption option = new ExperimentOption(
                List.of(new ExperimentOption.Input(new ExtraCodecs.TagOrElementLocation(
                        ResourceLocation.withDefaultNamespace("iron_ingot"), false), 1)),
                20, 0, HUB_MEDIUM, java.util.Optional.of(new ExperimentOption.SpecimenNeed(3, 5)));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bench.lab().isPresent(), "on the lab"))
                .thenExecute(() -> {
                    helper.assertValueEqual(menu.medium(), HUB_MEDIUM, "the hub's tank, as the menu syncs it");
                    helper.assertValueEqual(BenchRequirements.medium(option, menu.medium()).map(l -> l.met()),
                            java.util.Optional.of(true), "medium met");
                    helper.assertValueEqual(BenchRequirements.medium(option, HUB_MEDIUM - 1).map(l -> l.met()),
                            java.util.Optional.of(false), "medium short");
                    helper.assertValueEqual(met(option, ItemStack.EMPTY), List.of(false, false), "empty slot");
                    helper.assertValueEqual(met(option, specimen("cow", 3)), List.of(false, false), "class I, 3");
                    helper.assertValueEqual(met(option, specimen("cow", 5)), List.of(false, true), "class I, 5");
                    helper.assertValueEqual(met(option, specimen("iron_golem", 4)), List.of(true, false),
                            "class III, 4");
                    helper.assertValueEqual(met(option, specimen("iron_golem", 6)), List.of(true, true),
                            "class III, 6");
                    helper.assertTrue(BenchRequirements.specimen(option, ItemStack.EMPTY).get(0)
                            .text() instanceof net.minecraft.network.chat.MutableComponent text
                            && text.getContents() instanceof TranslatableContents key
                            && key.getKey().equals(BenchRequirements.CLASS_KEY), "the class line");
                }).thenSucceed();
    }

    private static List<Boolean> met(ExperimentOption option, ItemStack slot) {
        List<Boolean> met = new java.util.ArrayList<>();
        for (BenchRequirements.Line line : BenchRequirements.specimen(option, slot)) {
            met.add(line.met());
        }
        return met;
    }

    private static ItemStack specimen(String mob, int stability) {
        return SpecimenItem.of(new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace(mob), stability, 1,
                1, 1, java.util.EnumSet.noneOf(SpecimenTrait.class), 0, 0));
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
