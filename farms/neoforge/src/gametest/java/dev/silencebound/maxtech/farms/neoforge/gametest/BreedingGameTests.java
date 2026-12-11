package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.GameType;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeMenu;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The Gene Bridge (FM7 item 3a): between two mineral vats (or two gel vats) of the same target on a lab it uses gel and
 * MU for one offspring per run with the parents paused, refuses different targets, waits without gel, MU or room in its
 * output, keeps its run over a save and travels with its gel and run on its dropped item.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BreedingGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos FIRST = new BlockPos(2, 1, 2);
    private static final BlockPos BRIDGE = new BlockPos(3, 1, 2);
    private static final BlockPos SECOND = new BlockPos(4, 1, 2);
    /** Offspring time, parents' cycles shorter than it, and every cycle succeeding. */
    private static final int TICKS = 100;
    private static final int MU_PER_TICK = 10;
    private static final String OPTIONS = "success.curve;success.maxPercent;minerals.cycleTicks;breeding.ticksPerOffspring;"
            + "breeding.muPerTick";
    private static final String VALUES = "1=100;100;20;" + TICKS + ";" + MU_PER_TICK;

    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("breeding_two_mineral_vats", BreedingGameTests::twoMineralVats),
            Map.entry("breeding_pauses_parents", BreedingGameTests::pausesParents),
            Map.entry("breeding_two_gel_vats", BreedingGameTests::twoGelVats),
            Map.entry("breeding_refuses_different_targets", BreedingGameTests::refusesDifferentTargets),
            Map.entry("breeding_waits_for_gel", BreedingGameTests::waitsForGel),
            Map.entry("breeding_waits_for_mu", BreedingGameTests::waitsForMu),
            Map.entry("breeding_output_full_waits", BreedingGameTests::outputFullWaits),
            Map.entry("breeding_save_mid_run", BreedingGameTests::saveMidRun),
            Map.entry("breeding_drop_keeps_run", BreedingGameTests::dropKeepsRun),
            Map.entry("breeding_canister_slot", BreedingGameTests::canisterSlot),
            Map.entry("breeding_cap_by_row", BreedingGameTests::capByRow),
            Map.entry("breeding_research_gate", BreedingGameTests::researchGate),
            Map.entry("breeding_parent_busy", BreedingGameTests::parentBusy),
            Map.entry("breeding_creative_break", BreedingGameTests::creativeBreak),
            Map.entry("breeding_finds_loaded_parent", BreedingGameTests::findsLoadedParent),
            Map.entry("breeding_gel_above_tank", BreedingGameTests::gelAboveTank),
            Map.entry("breeding_menu_syncs", BreedingGameTests::menuSyncs));
    /** Options some tests add to {@link #OPTIONS}, and their values. */
    private static final Map<String, String[]> EXTRA = Map.of("breeding_cap_by_row",
            new String[]{";research.mode", ";tree"}, "breeding_research_gate", new String[]{";research.mode", ";tree"},
            "breeding_gel_above_tank", new String[]{";breeding.tankCapacity;breeding.gelPerOffspring", ";1000;5000"},
            "breeding_menu_syncs", new String[]{";breeding.tankCapacity", ";100000"});

    private BreedingGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (String name : TESTS.keySet()) {
            String[] extra = EXTRA.getOrDefault(name, new String[]{"", ""});
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, OPTIONS + extra[0], VALUES + extra[1]));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 6 * TICKS + 200, 0, true)));
        }
    }

    /**
     * Two phosphorite vats of generations 2 and 3 breed one offspring of generation 4 with values from both, using one
     * offspring's gel and MU; with the output still full no second run starts.
     */
    private static void twoMineralVats(GameTestHelper helper) {
        lab(helper, 100_000);
        parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecuteAfter(TICKS / 2, () -> {
                    Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
                    helper.assertTrue(child != null, "a specimen in the output slot");
                    if (child == null) {
                        return;
                    }
                    helper.assertValueEqual(child.target(), BedContent.specimen(MineralBed.PHOSPHORITE).id(),
                            "the parents' target");
                    helper.assertValueEqual(child.stability(), 4, "generation: the higher parent's plus one");
                    helper.assertTrue(child.growth() == 5 || child.growth() == 6, "growth from 4 and 6");
                    helper.assertTrue(child.gain() == 3 || child.gain() == 4, "gain from 2 and 5");
                    helper.assertTrue(child.traits().size() <= 2, "at most two traits");
                    helper.assertValueEqual(bridge.gel().amount(), 1000L - FarmsServerConfig.breedingGelPerOffspring(),
                            "one offspring's gel");
                    helper.assertValueEqual(bridge.offspringMade(), 1L, "no second run with the output full");
                    helper.assertValueEqual(bridge.status(), BridgeStatus.OUTPUT_FULL, "the status");
                }).thenSucceed();
    }

    /**
     * While the bridge runs both parents are held, say so and roll nothing; once the offspring is out they run again.
     */
    private static void pausesParents(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        long[] rolled = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecuteAfter(1, () -> {
                    for (MineralVatBlockEntity vat : vats) {
                        helper.assertTrue(vat.bridgeHold().held(), "a parent is held");
                        helper.assertValueEqual(MineralVatStatus.of(vat), MineralVatStatus.BREEDING, "the status");
                    }
                    rolled[0] = RollGameTests.rolls(helper).rolled();
                }).thenExecuteAfter(TICKS - 30, () -> {
                    helper.assertTrue(bridge.isRunning(), "still running");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), rolled[0],
                            "cycles while the parents are held");
                }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    for (MineralVatBlockEntity vat : vats) {
                        helper.assertFalse(vat.bridgeHold().held(), "a parent is let go");
                    }
                }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= rolled[0] + 2,
                        "the parents roll again"))
                .thenSucceed();
    }

    /** Two one-block cow vats (the test pack's size) breed like mineral vats, the controller beside the bridge. */
    private static void twoGelVats(GameTestHelper helper) {
        lab(helper, 100_000);
        GelVat first = RollGameTests.vatAt(helper, FIRST, "cow");
        GelVat second = RollGameTests.vatAt(helper, SECOND, "cow");
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(first.bridgeHold().held() && second.bridgeHold().held(), "both vats held");
                }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
                    helper.assertTrue(child != null && child.kind() == SpecimenKind.MOB
                            && child.target().equals(ResourceLocation.withDefaultNamespace("cow"))
                            && child.stability() == 2, "a generation 2 cow, got " + child);
                    helper.assertFalse(first.bridgeHold().held(), "the vat is let go");
                }).thenSucceed();
    }

    /**
     * A phosphorite and a cinderite vat: the bridge says so, uses no gel, holds no parent and sleeps; a phosphorite
     * specimen put into the second vat wakes it and the run starts.
     */
    private static void refusesDifferentTargets(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.CINDERITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenIdle(TICKS + 20).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.DIFFERENT_TARGETS, "the status");
            helper.assertFalse(bridge.isRunning(), "no run");
            helper.assertValueEqual(bridge.gel().amount(), 1000L, "gel");
            helper.assertValueEqual(bridge.offspringMade(), 0L, "offspring");
            helper.assertFalse(vats[0].bridgeHold().held() || vats[1].bridgeHold().held(), "no parent held");
            assertAsleep(helper, bridge);
            vats[1].setSpecimen(SpecimenItem
                    .of(Specimen.fresh(SpecimenKind.MINERAL, BedContent.specimen(MineralBed.PHOSPHORITE).id())));
        }).thenExecuteAfter(2, () -> helper.assertTrue(bridge.isRunning(), "the new specimen woke the bridge"))
                .thenSucceed();
    }

    /** Without gel the bridge waits and holds nobody; gel through its fluid handler starts the run at once. */
    private static void waitsForGel(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 0);
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.NO_GEL, "the status");
            helper.assertFalse(bridge.isRunning(), "no run");
            helper.assertFalse(vats[0].bridgeHold().held(), "no parent held");
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = bridge.fluidHandler().insert(0, FluidResource.of(NutrientFluids.GEL_SOURCE.get()), 500,
                        transaction);
                helper.assertValueEqual(moved, 500, "gel in through the handler");
                helper.assertValueEqual(bridge.fluidHandler().extract(0,
                        FluidResource.of(NutrientFluids.GEL_SOURCE.get()), 500, transaction), 0, "no gel out");
                transaction.commit();
            }
        }).thenExecuteAfter(2, () -> helper.assertTrue(bridge.isRunning(), "the gel woke the bridge"))
                .thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenSucceed();
    }

    /**
     * With an empty MU store the run waits, keeps its parents and makes no progress. One MU short of a run it stops
     * short; the last MU lets it finish with the store empty: the run draws exactly its ticks times the rate.
     */
    private static void waitsForMu(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, 0);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        long run = (long) TICKS * MU_PER_TICK;
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.NO_POWER, "the status");
            helper.assertValueEqual(bridge.progress(), 0, "no progress without MU");
            helper.assertTrue(vats[0].bridgeHold().held(), "the parents stay held");
            // The hub has no MU event, so a bridge waiting for MU wakes on its backoff, which is spread by task
            // (up to about 72 ticks); the test wakes it as the lab would, so its timing does not depend on that.
            hub.energy().setStored(run - 1);
            bridge.labChanged();
        }).thenExecuteAfter(TICKS + 60, () -> {
            helper.assertValueEqual(bridge.offspringMade(), 0L, "one MU short: no offspring");
            helper.assertValueEqual(bridge.status(), BridgeStatus.NO_POWER, "the status");
            helper.assertTrue(bridge.progress() > 0 && bridge.progress() < TICKS,
                    "stopped short: " + bridge.progress());
            hub.energy().setStored(hub.energy().stored() + 1);
            bridge.labChanged();
        }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring after the last MU"))
                .thenExecute(() -> helper.assertValueEqual(hub.energy().stored(), 0L, "the run drew all of it"))
                .thenSucceed();
    }

    /** An offspring left in the output slot keeps the next run from starting: no gel used, nobody held. */
    private static void outputFullWaits(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        bridge.slots().set(GeneBridgeBlockEntity.OUTPUT,
                SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, BedContent.specimen(MineralBed.CINDERITE).id())));
        helper.startSequence().thenIdle(TICKS + 20).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.OUTPUT_FULL, "the status");
            helper.assertValueEqual(bridge.gel().amount(), 1000L, "gel");
            helper.assertFalse(vats[0].bridgeHold().held(), "no parent held");
            bridge.slots().set(GeneBridgeBlockEntity.OUTPUT, ItemStack.EMPTY);
        }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "it runs once the slot is empty"))
                .thenSucceed();
    }

    /** A bridge saved and loaded mid-run keeps its progress and gel and finishes the same run, once. */
    private static void saveMidRun(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        GeneBridgeBlockEntity[] loaded = new GeneBridgeBlockEntity[1];
        int[] progress = new int[1];
        long[] loadedAt = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() >= TICKS / 2, "mid-run"))
                .thenExecute(() -> {
                    progress[0] = bridge.progress();
                    loadedAt[0] = helper.getLevel().getGameTime();
                    loaded[0] = reload(helper, bridge);
                    helper.assertTrue(loaded[0].isRunning(), "still running after the load");
                    helper.assertValueEqual(loaded[0].progress(), progress[0], "progress after the load");
                    helper.assertValueEqual(loaded[0].gel().amount(), bridge.gel().amount(), "gel after the load");
                }).thenExecuteAfter(2, () -> {
                    helper.assertTrue(vats[0].bridgeHold().held() && vats[1].bridgeHold().held(),
                            "the loaded bridge holds the parents again");
                }).thenWaitUntil(() -> helper.assertValueEqual(loaded[0].offspringMade(), 1L, "the run finished"))
                .thenExecute(() -> {
                    helper.assertValueEqual(loaded[0].gel().amount(),
                            1000L - FarmsServerConfig.breedingGelPerOffspring(), "one offspring's gel in all");
                    // The rest of the run and one step to start its clock again; a run from the start takes TICKS.
                    long took = helper.getLevel().getGameTime() - loadedAt[0];
                    helper.assertTrue(took <= TICKS - progress[0] + GeneBridgeBlockEntity.STEP + 2,
                            "finished from the saved progress " + progress[0] + " in " + took + " ticks");
                }).thenSucceed();
    }

    /**
     * A bridge broken mid-run drops itself with its gel, canister and run and lets the parents go; placed back between
     * them by a player it goes on from the same progress.
     */
    private static void dropKeepsRun(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        ItemStack canister = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        int[] progress = new int[1];
        long[] gel = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() >= TICKS / 2, "mid-run"))
                .thenExecute(() -> {
                    bridge.slots().set(GeneBridgeBlockEntity.CANISTER, canister);
                    progress[0] = bridge.progress();
                    gel[0] = bridge.gel().amount();
                    helper.getLevel().destroyBlock(helper.absolutePos(BRIDGE), true);
                    helper.assertFalse(vats[0].bridgeHold().held() || vats[1].bridgeHold().held(),
                            "the parents are let go");
                    AABB around = new AABB(helper.absolutePos(BRIDGE)).inflate(3);
                    List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
                    helper.assertValueEqual(drops.size(), 1, "dropped item entities");
                    ItemStack dropped = drops.get(0).getItem().copy();
                    drops.get(0).discard();
                    helper.assertTrue(dropped.is(BreedingContent.GENE_BRIDGE_ITEM.get()), "the bridge dropped itself");
                    helper.assertTrue(dropped.has(DataComponents.BLOCK_ENTITY_DATA), "with its contents");
                    ServerPlayer player = RollGameTests.player(helper);
                    helper.setBlock(BRIDGE.below(), Blocks.STONE);
                    RollGameTests.use(helper, player, dropped, BRIDGE.below());
                    GeneBridgeBlockEntity placed = GameTestHelpers.getBlockEntity(helper, BRIDGE,
                            GeneBridgeBlockEntity.class);
                    helper.assertTrue(placed.isRunning(), "the run came along");
                    helper.assertValueEqual(placed.progress(), progress[0], "its progress");
                    helper.assertValueEqual(placed.gel().amount(), gel[0], "its gel");
                    helper.assertTrue(placed.slots().stack(GeneBridgeBlockEntity.CANISTER).is(canister.getItem()),
                            "its canister");
                    helper.assertValueEqual(placed.ownerRecord().owner(), player.getUUID(), "the placer owns it");
                })
                .thenWaitUntil(() -> helper.assertValueEqual(
                        GameTestHelpers.getBlockEntity(helper, BRIDGE, GeneBridgeBlockEntity.class).offspringMade(), 1L,
                        "the placed bridge finished the run"))
                .thenSucceed();
    }

    /** A gel canister in the canister slot empties into the tank, and the run starts on that gel. */
    private static void canisterSlot(GameTestHelper helper) {
        lab(helper, 100_000);
        parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 0);
        ItemStack canister = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        canister.set(FarmsContent.CANISTER_FLUID.get(),
                SimpleFluidContent.copyOf(new FluidStack(NutrientFluids.GEL_SOURCE.get(), 1000)));
        canister.set(DataComponents.MAX_STACK_SIZE, 1);
        helper.assertTrue(canister.has(FarmsContent.CANISTER_FLUID.get()), "the canister holds gel");
        bridge.slots().set(GeneBridgeBlockEntity.CANISTER, canister);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run on the canister's gel"))
                .thenExecute(() -> {
                    helper.assertValueEqual(bridge.gel().amount(), 1000L - FarmsServerConfig.breedingGelPerOffspring(),
                            "the canister's gel less one run");
                    ItemStack left = bridge.slots().stack(GeneBridgeBlockEntity.CANISTER);
                    helper.assertTrue(left.is(FarmsContent.CANISTER_SMALL.get()), "the canister stays");
                    helper.assertFalse(left.has(FarmsContent.CANISTER_FLUID.get()), "emptied");
                }).thenSucceed();
    }

    /**
     * With research on and an unowned bridge only row I of the Minerals tab counts: parents of generations 2 and 3 give
     * an offspring of generation 3, not 4.
     */
    private static void capByRow(GameTestHelper helper) {
        lab(helper, 100_000);
        parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        UUID team = UUID.randomUUID();
        bridge.setOwner(GelVat.ownedBy(team));
        grantBridge(helper, team);
        helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring"))
                .thenExecute(() -> {
                    Specimen child = SpecimenItem.data(bridge.slots().stack(GeneBridgeBlockEntity.OUTPUT));
                    helper.assertTrue(child != null, "a specimen in the output slot");
                    helper.assertValueEqual(child == null ? -1 : child.stability(),
                            FarmsServerConfig.breedingGenerationCap(1), "generation capped by row I");
                }).thenSucceed();
    }

    /**
     * With research on, a bridge of a team without the unlock says so and sleeps: no gel, no MU, no hold on the
     * parents. Sampling II of any tab wakes it and it breeds.
     */
    private static void researchGate(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        UUID team = UUID.randomUUID();
        bridge.setOwner(GelVat.ownedBy(team));
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.NEEDS_RESEARCH, "the status");
            helper.assertFalse(bridge.isRunning(), "no run");
            helper.assertValueEqual(bridge.gel().amount(), 1000L, "no gel used");
            helper.assertValueEqual(bridge.progress(), 0, "no progress, so no MU used");
            helper.assertFalse(vats[0].bridgeHold().held(), "the parents run on");
            assertAsleep(helper, bridge);
            grantBridge(helper, team);
        }).thenWaitUntil(() -> helper.assertValueEqual(bridge.offspringMade(), 1L, "one offspring once researched"))
                .thenSucceed();
    }

    private static void grantBridge(GameTestHelper helper, UUID team) {
        helper.assertValueEqual(Research.grant(Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, team),
                MaxtechFarms.id("minerals/sampling_2")), Research.Result.DONE, "granting minerals/sampling_2");
    }

    /**
     * Two bridges share the second vat: one breeds, the other says the parent is busy and sleeps; when the first lets
     * the vat go, the second breeds too.
     */
    private static void parentBusy(GameTestHelper helper) {
        lab(helper, 100_000);
        parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        BlockPos otherBridge = SECOND.east();
        BlockPos third = otherBridge.east();
        helper.setBlock(otherBridge.north(), LabTubes.TUBE.block().get());
        helper.setBlock(third.north(), LabTubes.TUBE.block().get());
        MineralVatGameTests.mineralVat(helper, third, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity one = bridge(helper, 1000);
        helper.setBlock(otherBridge, BreedingContent.GENE_BRIDGE.get());
        GeneBridgeBlockEntity two = GameTestHelpers.getBlockEntity(helper, otherBridge, GeneBridgeBlockEntity.class);
        two.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), 1000);
        GeneBridgeBlockEntity[] waiting = new GeneBridgeBlockEntity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(one.isRunning() || two.isRunning(), "a run"))
                .thenExecuteAfter(2, () -> {
                    helper.assertFalse(one.isRunning() && two.isRunning(), "only one bridge runs");
                    waiting[0] = one.isRunning() ? two : one;
                    helper.assertValueEqual(waiting[0].status(), BridgeStatus.PARENT_BUSY, "the other's status");
                    assertAsleep(helper, waiting[0]);
                }).thenWaitUntil(() -> helper.assertValueEqual(one.offspringMade() + two.offspringMade(), 1L, "one"))
                .thenExecuteAfter(2, () -> helper.assertTrue(waiting[0].isRunning(), "the let-go vat woke the other"))
                .thenWaitUntil(() -> helper.assertValueEqual(waiting[0].offspringMade(), 1L, "the other's offspring"))
                .thenSucceed();
    }

    /**
     * A creative player breaking a bridge mid-run gets one bridge item with its gel and run, as in survival, and the
     * parents go free.
     */
    private static void creativeBreak(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.progress() >= TICKS / 2, "mid-run"))
                .thenExecute(() -> {
                    int progress = bridge.progress();
                    long gel = bridge.gel().amount();
                    ServerPlayer player = RollGameTests.player(helper);
                    player.setGameMode(GameType.CREATIVE);
                    helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(BRIDGE)), "broken");
                    helper.assertFalse(vats[0].bridgeHold().held() || vats[1].bridgeHold().held(),
                            "the parents are let go");
                    AABB around = new AABB(helper.absolutePos(BRIDGE)).inflate(3);
                    List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
                    helper.assertValueEqual(drops.size(), 1, "dropped item entities");
                    ItemStack dropped = drops.get(0).getItem().copy();
                    drops.get(0).discard();
                    helper.assertValueEqual(dropped.getCount(), 1, "one bridge");
                    helper.assertTrue(dropped.is(BreedingContent.GENE_BRIDGE_ITEM.get()), "the bridge dropped itself");
                    player.setGameMode(GameType.SURVIVAL);
                    helper.setBlock(BRIDGE.below(), Blocks.STONE);
                    RollGameTests.use(helper, player, dropped, BRIDGE.below());
                    GeneBridgeBlockEntity placed = GameTestHelpers.getBlockEntity(helper, BRIDGE,
                            GeneBridgeBlockEntity.class);
                    helper.assertValueEqual(placed.progress(), progress, "its progress");
                    helper.assertValueEqual(placed.gel().amount(), gel, "its gel");
                }).thenSucceed();
    }

    /**
     * A vat appearing beside a waiting bridge without a block update, as a vat in a chunk that loads after the
     * bridge's, and off the tubes: the vat's load wakes the bridge, which finds it.
     */
    private static void findsLoadedParent(GameTestHelper helper) {
        lab(helper, 100_000);
        // Off the tubes, so joining the lab does not wake the bridge either.
        helper.setBlock(SECOND.north(), Blocks.AIR);
        MineralVatGameTests.mineralVat(helper, FIRST, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(bridge.status(), BridgeStatus.NO_PARENTS, "one vat only");
            assertAsleep(helper, bridge);
            helper.getLevel().setBlock(helper.absolutePos(SECOND),
                    MineralVatContent.MINERAL_VAT.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }).thenExecuteAfter(5, () -> helper.assertValueEqual(bridge.status(), BridgeStatus.EMPTY_PARENT,
                "the bridge found the loaded vat, still empty")).thenSucceed();
    }

    /** Gel per offspring set above the tank is cut to the tank: a full tank pays one run instead of none. */
    private static void gelAboveTank(GameTestHelper helper) {
        lab(helper, 100_000);
        parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(bridge.isRunning(), "a run started"))
                .thenExecute(() -> helper.assertValueEqual(bridge.gel().amount(), 0L, "the whole tank paid it"))
                .thenSucceed();
    }

    /**
     * A server menu's changes, carried to a client menu as the packets would, show the parents' specimens (values and
     * traits), the gel, the progress and the status, and follow a change.
     */
    private static void menuSyncs(GameTestHelper helper) {
        lab(helper, 100_000);
        MineralVatBlockEntity[] vats = parents(helper, MineralBed.PHOSPHORITE, MineralBed.PHOSPHORITE);
        GeneBridgeBlockEntity bridge = bridge(helper, 1000);
        ServerPlayer player = RollGameTests.player(helper);
        GeneBridgeMenu server = new GeneBridgeMenu(1, player.getInventory(), bridge);
        GeneBridgeMenu client = new GeneBridgeMenu(2, player.getInventory());
        server.addSlotListener(new ContainerListener() {
            @Override
            public void slotChanged(AbstractContainerMenu menu, int slot, ItemStack stack) {
                client.getSlot(slot).set(stack.copy());
            }

            @Override
            public void dataChanged(AbstractContainerMenu menu, int id, int value) {
                client.setData(id, value);
            }
        });
        helper.startSequence().thenWaitUntil(
                () -> helper.assertTrue(bridge.progress() >= GeneBridgeBlockEntity.STEP, "the run has made progress"))
                .thenExecute(() -> {
                    server.broadcastChanges();
                    Specimen a = client.parent(0);
                    Specimen b = client.parent(1);
                    helper.assertTrue(a != null && b != null, "both parents shown");
                    if (a == null || b == null) {
                        return;
                    }
                    helper.assertValueEqual(a, SpecimenItem.data(vats[0].specimen()), "parent A as in its vat");
                    helper.assertValueEqual(b, SpecimenItem.data(vats[1].specimen()), "parent B as in its vat");
                    helper.assertValueEqual(a.traits(), EnumSet.of(SpecimenTrait.LUCKY), "parent A's traits");
                    helper.assertValueEqual(b.traits(), EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.FRUGAL),
                            "parent B's traits");
                    helper.assertValueEqual(client.progressTicks(), bridge.progress(), "progress");
                    helper.assertValueEqual(client.gel(), bridge.gel().amount(), "gel");
                    helper.assertValueEqual(client.status(), BridgeStatus.RUNNING, "status");
                    helper.assertTrue(client.running(), "running");
                    helper.assertTrue(client.cap() > 0, "the lab's generation cap");
                    bridge.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), 70_000L);
                    server.broadcastChanges();
                    helper.assertValueEqual(client.gel(), bridge.gel().amount(), "a gel amount above 15 bits");
                }).thenSucceed();
    }

    /** The bridge waits for an event: not queued and no timer. */
    private static void assertAsleep(GameTestHelper helper, GeneBridgeBlockEntity bridge) {
        helper.assertFalse(bridge.task().isQueued(), "the bridge is not queued");
        helper.assertValueEqual(bridge.task().wakeAt(), -1L, "the bridge has no timer");
    }

    // ---- helpers

    /** A hub with basic medium and {@code mu} MU, and tubes along the north of the parents and the bridge. */
    private static LabHubBlockEntity lab(GameTestHelper helper, long mu) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 100_000, mu);
        helper.setBlock(BRIDGE.north(), LabTubes.TUBE.block().get());
        helper.setBlock(SECOND.north(), LabTubes.TUBE.block().get());
        return hub;
    }

    /**
     * Mineral vats of {@code first} and {@code second} beside the bridge's place: generation 2, Growth 4, Gain 2,
     * Strength 6 and Lucky, and generation 3, Growth 6, Gain 5, Strength 2 and Lucky and Frugal.
     */
    private static MineralVatBlockEntity[] parents(GameTestHelper helper, MineralBed first, MineralBed second) {
        MineralVatBlockEntity one = MineralVatGameTests.mineralVat(helper, FIRST, first);
        one.setSpecimen(SpecimenItem.of(new Specimen(SpecimenKind.MINERAL, BedContent.specimen(first).id(), 2, 4, 2, 6,
                EnumSet.of(SpecimenTrait.LUCKY))));
        MineralVatBlockEntity other = MineralVatGameTests.mineralVat(helper, SECOND, second);
        other.setSpecimen(SpecimenItem.of(new Specimen(SpecimenKind.MINERAL, BedContent.specimen(second).id(), 3, 6, 5,
                2, EnumSet.of(SpecimenTrait.LUCKY, SpecimenTrait.FRUGAL))));
        return new MineralVatBlockEntity[]{one, other};
    }

    /** A bridge between the parents holding {@code gel} mB. */
    private static GeneBridgeBlockEntity bridge(GameTestHelper helper, long gel) {
        helper.setBlock(BRIDGE, BreedingContent.GENE_BRIDGE.get());
        GeneBridgeBlockEntity bridge = GameTestHelpers.getBlockEntity(helper, BRIDGE, GeneBridgeBlockEntity.class);
        if (gel > 0) {
            bridge.gel().set(FluidKey.of(NutrientFluids.GEL_SOURCE.get()), gel);
        }
        return bridge;
    }

    /** Saves the bridge and loads it again as its chunk would; returns the new block entity. */
    private static GeneBridgeBlockEntity reload(GameTestHelper helper, GeneBridgeBlockEntity bridge) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = bridge.saveWithFullMetadata(level.registryAccess());
        bridge.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(bridge.getBlockPos(), bridge.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof GeneBridgeBlockEntity again)) {
            throw new GameTestAssertException("the bridge did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        return again;
    }
}
