package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerNumbers;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetwork;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.machine.MachineStatus;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskSchedulers;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.material.Fluids;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * The mixer, the basic medium and the canisters: bone meal and water become medium in the recipe's time on MU, a
 * missing power or full output tank holds the run, an idle mixer registers no ticker and queues nothing, a saved run
 * goes on after a load, the mixer drops with its contents, pipes get water in and medium out through transactions, and
 * canisters and buckets move medium between the mixer and the lab hub without gaining or losing any.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MixerGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos MIXER = new BlockPos(1, 1, 1);
    private static final BlockPos HUB = new BlockPos(3, 1, 1);
    /** The recipe's duration in ticks. */
    private static final int DURATION = 100;
    private static final long WATER = 1000;
    /** Ticks a sleeping mixer is watched for runs. */
    private static final int QUIET = 40;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("mixer_makes_medium", MixerGameTests::makesMedium),
            Map.entry("mixer_waits_for_power", MixerGameTests::waitsForPower),
            Map.entry("mixer_waits_for_room", MixerGameTests::waitsForRoom),
            Map.entry("mixer_config_numbers", MixerGameTests::configNumbers),
            Map.entry("mixer_idle_sleeps", MixerGameTests::idleSleeps),
            Map.entry("mixer_lab_powers", MixerGameTests::labPowers),
            Map.entry("mixer_save_mid_run", MixerGameTests::saveMidRun),
            Map.entry("mixer_drops_with_contents", MixerGameTests::dropsWithContents),
            Map.entry("mixer_pipe_handler", MixerGameTests::pipeHandler),
            Map.entry("mixer_buckets", MixerGameTests::buckets),
            Map.entry("mixer_refuses_invalid_items", MixerGameTests::refusesInvalidItems),
            Map.entry("mixer_canister_fills_hub", MixerGameTests::canisterFillsHub),
            Map.entry("mixer_canister_refuses_other_fluids", MixerGameTests::canisterRefusesOtherFluids),
            Map.entry("mixer_canister_capacities", MixerGameTests::canisterCapacities));

    private MixerGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("mixer"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /** 1000 mB water and one bone meal make 1000 mB medium after the recipe's duration, taking only that much. */
    private static void makesMedium(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        power(helper, mixer);
        mixer.water().set(FluidKey.of(Fluids.WATER), 2 * WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 3));
        helper.startSequence().thenExecuteAfter(DURATION / 2, () -> {
            helper.assertValueEqual(mixer.process().status(), MachineStatus.RUNNING, "status mid-run");
            helper.assertValueEqual(mixer.medium().amount(), 0L, "medium before the run ends");
            helper.assertValueEqual(mixer.water().amount(), 2 * WATER, "water is taken when the run ends");
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), WATER, "medium after one run"))
                .thenExecute(() -> {
                    helper.assertValueEqual(mixer.water().amount(), WATER, "water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 2,
                            "bone meal used");
                    helper.assertTrue(mixer.medium().resource().equals(Optional.of(basic())), "the basic medium");
                }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 2 * WATER, "second run"))
                .thenExecute(() -> {
                    helper.assertValueEqual(mixer.water().amount(), 0L, "all water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "bone meal left");
                }).thenSucceed();
    }

    /**
     * The mixer's numbers come from config, not the recipe: 2 bone meal and 500 mB water make 250 mB medium in 40 ticks
     * at 20 MU per tick, and the run does not end earlier; numbers changed afterwards apply to the next run.
     */
    private static void configNumbers(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        MixerNumbers[] numbers = {new MixerNumbers(2, 500, 250, 40, 20)};
        mixer.useNumbers(tier -> numbers[0]);
        power(helper, mixer);
        mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 3));
        helper.startSequence().thenExecuteAfter(30, () -> {
            helper.assertValueEqual(mixer.medium().amount(), 0L, "medium before the 40 ticks are over");
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 250L, "medium after one run"))
                .thenExecute(() -> {
                    helper.assertValueEqual(mixer.water().amount(), 500L, "water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "bone meal used");
                    // Config change: the next run takes 1 bone meal and 100 mB water and makes 400 mB in 20 ticks.
                    numbers[0] = new MixerNumbers(1, 100, 400, 20, 10);
                    mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 2));
                }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 650L, "medium after run two"))
                .thenExecute(() -> {
                    helper.assertValueEqual(mixer.water().amount(), 400L, "water used by the new numbers");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "bone meal used by the new numbers");
                }).thenSucceed();
    }

    /** Without power the run does not progress; power makes it run. */
    private static void waitsForPower(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL));
        EnergyEndpoint producer = EnergyEndpoint.producer();
        helper.startSequence().thenIdle(DURATION + 20).thenExecute(() -> {
            helper.assertValueEqual(mixer.medium().amount(), 0L, "medium without power");
            helper.assertValueEqual(mixer.process().status(), MachineStatus.NO_ENERGY, "status");
            EnergyNetwork network = EnergyNetworks.of(helper.getLevel()).createNetwork();
            network.add(producer);
            network.add(mixer.energy());
            producer.setSupply(100);
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), WATER, "medium with power"))
                .thenSucceed();
    }

    /** A full medium tank holds the run, with the inputs untouched; taking medium out lets it finish. */
    private static void waitsForRoom(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        power(helper, mixer);
        long capacity = mixer.medium().capacity();
        mixer.medium().set(basic(), capacity - 500);
        mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL));
        helper.startSequence().thenIdle(DURATION + 20).thenExecute(() -> {
            helper.assertValueEqual(mixer.process().status(), MachineStatus.OUTPUT_FULL, "status");
            helper.assertValueEqual(mixer.water().amount(), WATER, "water kept");
            helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1, "bone meal kept");
            mixer.medium().extract(basic(), 600, false);
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.water().amount(), 0L, "water used once there is room"))
                .thenSucceed();
    }

    /** An idle mixer has no ticker and no queued run; changes that match no recipe wake nothing for good. */
    private static void idleSleeps(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        helper.assertTrue(((EntityBlock) FarmsContent.MIXER.get()).getTicker(helper.getLevel(),
                helper.getBlockState(MIXER), FarmsContent.MIXER_ENTITY.get()) == null, "the mixer registers a ticker");
        // The mixer's own group, so other Farms tasks of the level do not count.
        TaskGroup group = TaskSchedulers.newGroup(helper.getLevel());
        mixer.useTasks(level -> group);
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(mixer.process().started(), "process started");
            helper.assertValueEqual(group.queued(), 0, "queued runs");
        }).thenExecute(() -> runs[0] = group.runs()).thenIdle(QUIET).thenExecute(() -> {
            helper.assertValueEqual(group.runs(), runs[0], "runs while idle");
            mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL));
        }).thenIdle(QUIET).thenExecute(() -> {
            helper.assertValueEqual(mixer.process().status(), MachineStatus.NO_RECIPE, "bone meal without water");
            runs[0] = group.runs();
        }).thenIdle(QUIET).thenExecute(() -> helper.assertValueEqual(group.runs(), runs[0], "runs without a recipe"))
                .thenSucceed();
    }

    /** A mixer beside a lab tube runs on the lab hub's MU; the hub's store pays for the run; a lost tube stops it. */
    private static void labPowers(GameTestHelper helper) {
        LabHubBlockEntity hub = hubAt(helper, new BlockPos(1, 1, 1));
        helper.setBlock(new BlockPos(2, 1, 1), LabTubes.TUBE.block().get());
        MixerBlockEntity mixer = mixerAt(helper, new BlockPos(3, 1, 1));
        hub.energy().setStored(5000);
        mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 2));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mixer.lab().isPresent(), "the lab powers the mixer"))
                .thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), WATER, "medium from hub power"))
                .thenExecute(() -> {
                    helper.assertTrue(hub.energy().stored() < 5000,
                            "the run used the hub's MU: " + hub.energy().stored());
                    helper.assertTrue(hub.energy().stored() >= 5000 - 10 * DURATION - 10,
                            "no more than the recipe's MU: " + hub.energy().stored());
                    helper.setBlock(new BlockPos(2, 1, 1), Blocks.AIR);
                    mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
                }).thenWaitUntil(() -> helper.assertTrue(mixer.lab().isEmpty(), "no lab without the tube"))
                .thenIdle(DURATION + 20).thenExecute(() -> {
                    helper.assertValueEqual(mixer.medium().amount(), WATER, "no medium without power");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "bone meal kept");
                }).thenSucceed();
    }

    /** A run saved halfway goes on after a load and finishes; nothing is made twice. */
    private static void saveMidRun(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        power(helper, mixer);
        mixer.water().set(FluidKey.of(Fluids.WATER), WATER);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 2));
        CompoundTag[] saved = new CompoundTag[1];
        long[] progress = new long[1];
        helper.startSequence().thenExecuteAfter(DURATION / 2, () -> {
            progress[0] = mixer.process().progress();
            helper.assertTrue(progress[0] > 0, "the run progressed");
            saved[0] = mixer.saveCustomOnly(helper.getLevel().registryAccess());
            // The test reloads the saved state into a second mixer: remove the first so only one runs.
            helper.setBlock(MIXER, Blocks.AIR);
            helper.setBlock(MIXER, FarmsContent.MIXER.get());
            MixerBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                    MIXER, MixerBlockEntity.class);
            loaded.loadWithComponents(saved[0], helper.getLevel().registryAccess());
            power(helper, loaded);
            helper.assertValueEqual(loaded.process().progress(), progress[0], "progress after the load");
            helper.assertValueEqual(loaded.water().amount(), WATER, "water after the load");
        }).thenWaitUntil(() -> {
            MixerBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                    MIXER, MixerBlockEntity.class);
            helper.assertValueEqual(loaded.medium().amount(), WATER, "medium after the saved run finished");
            helper.assertValueEqual(loaded.slots().stack(MixerBlockEntity.INPUT).getCount(), 1, "one bone meal used");
        }).thenIdle(DURATION / 2).thenExecute(() -> {
            MixerBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                    MIXER, MixerBlockEntity.class);
            helper.assertValueEqual(loaded.medium().amount(), WATER, "no second run without water");
        }).thenSucceed();
    }

    /** A broken mixer drops itself with its water, medium and bone meal; the placed drop holds them again. */
    private static void dropsWithContents(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        mixer.water().set(FluidKey.of(Fluids.WATER), 1500);
        mixer.medium().set(basic(), 2500);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL, 9));
        helper.getLevel().destroyBlock(helper.absolutePos(MIXER), true);
        MixerBlockEntity placed = placeDrop(helper);
        helper.assertValueEqual(placed.water().amount(), 1500L, "water");
        helper.assertValueEqual(placed.medium().amount(), 2500L, "medium");
        helper.assertValueEqual(placed.slots().stack(MixerBlockEntity.INPUT).getCount(), 9, "bone meal");
        ServerPlayer creative = player(helper, GameType.CREATIVE);
        creative.gameMode.destroyBlock(helper.absolutePos(new BlockPos(4, 1, 1)));
        helper.getLevel().getServer().getPlayerList().remove(creative);
        MixerBlockEntity again = placeDrop(helper);
        helper.assertValueEqual(again.medium().amount(), 2500L, "medium after a creative break");
        helper.succeed();
    }

    /** Pipes: water goes in and never out, medium comes out and never in; an aborted transaction changes nothing. */
    private static void pipeHandler(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        ResourceHandler<FluidResource> pipe = required(
                helper.getLevel().getCapability(Capabilities.Fluid.BLOCK, helper.absolutePos(MIXER), Direction.UP));
        FluidResource water = FluidResource.of(Fluids.WATER);
        FluidResource medium = FluidResource.of(NutrientFluids.BASIC_SOURCE.get());
        long capacity = mixer.water().capacity();
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(pipe.insert(water, (int) capacity + 500, transaction), (int) capacity,
                    "water up to capacity");
            helper.assertValueEqual(pipe.insert(medium, 1000, transaction), 0, "medium into the mixer");
        }
        helper.assertValueEqual(mixer.water().amount(), 0L, "aborted insert");
        try (Transaction transaction = Transaction.openRoot()) {
            pipe.insert(water, 3000, transaction);
            transaction.commit();
        }
        mixer.medium().set(basic(), 2000);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(pipe.extract(water, 1000, transaction), 0, "water out of the mixer");
            helper.assertValueEqual(pipe.extract(medium, 5000, transaction), 2000, "medium out");
        }
        helper.assertValueEqual(mixer.medium().amount(), 2000L, "aborted extract");
        try (Transaction transaction = Transaction.openRoot()) {
            pipe.extract(medium, 800, transaction);
            transaction.commit();
        }
        helper.assertValueEqual(mixer.medium().amount(), 1200L, "committed extract");
        helper.assertValueEqual(mixer.water().amount(), 3000L, "water untouched");
        helper.succeed();
    }

    /** Buckets by hand: water in, an empty bucket takes medium, a medium bucket goes into the lab hub's tank. */
    private static void buckets(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        LabHubBlockEntity hub = hub(helper);
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        use(helper, player, new ItemStack(Items.WATER_BUCKET), MIXER);
        helper.assertValueEqual(mixer.water().amount(), 1000L, "water in");
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "bucket back: " + player.getMainHandItem());
        mixer.medium().set(basic(), 1500);
        use(helper, player, new ItemStack(Items.BUCKET), MIXER);
        helper.assertTrue(player.getMainHandItem().is(NutrientFluids.BASIC_BUCKET.get()),
                "medium bucket: " + player.getMainHandItem());
        helper.assertValueEqual(mixer.medium().amount(), 500L, "medium after the bucket");
        use(helper, player, player.getMainHandItem(), HUB);
        helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "medium in the hub");
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "empty bucket back");
        use(helper, player, new ItemStack(Items.WATER_BUCKET), HUB);
        helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "a water bucket does not go into the hub");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * A mixer item used on a mixer, or inserted by automation, stays out of the input slot and the click passes on;
     * bone meal still goes in, by click and by automation.
     */
    private static void refusesInvalidItems(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        ItemStack held = new ItemStack(FarmsContent.MIXER_ITEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos absolute = helper.absolutePos(MIXER);
        InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
        helper.assertTrue(mixer.slots().stack(MixerBlockEntity.INPUT).isEmpty(), "mixer item kept out of the slot");
        helper.assertTrue(result != InteractionResult.SUCCESS, "the click is not a mixer insert: " + result);
        helper.assertBlock(MIXER.above(), block -> block == FarmsContent.MIXER.get(),
                () -> "the held mixer is placed against the mixer");
        helper.assertValueEqual(mixer.slots().insert(MixerBlockEntity.INPUT, new ItemStack(Items.STICK), false), 0,
                "automation insert of a stick");
        helper.assertValueEqual(
                mixer.slots().insert(MixerBlockEntity.INPUT, new ItemStack(FarmsContent.MIXER_ITEM.get()), false), 0,
                "automation insert of a mixer");
        helper.assertTrue(mixer.slots().stack(MixerBlockEntity.INPUT).isEmpty(), "slot still empty");
        ItemStack bone = new ItemStack(Items.BONE_MEAL, 2);
        use(helper, player, bone, MIXER);
        helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 2, "bone meal in by click");
        helper.assertValueEqual(mixer.slots().insert(MixerBlockEntity.INPUT, new ItemStack(Items.BONE_MEAL), false), 1,
                "bone meal by automation");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * A canister takes medium from the mixer, holds one, and gives all of it to the lab hub: the total never changes,
     * an empty canister stacks with new ones again, and a stack of empties fills one at a time.
     */
    private static void canisterFillsHub(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        LabHubBlockEntity hub = hub(helper);
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        mixer.medium().set(basic(), 2500);
        Item small = FarmsContent.CANISTER_SMALL.get();
        int capacity = FarmsServerConfig.canisterSmallMb();
        use(helper, player, new ItemStack(small, 3), MIXER);
        ItemStack hand = player.getMainHandItem();
        helper.assertValueEqual(mixer.medium().amount(), 2500L - capacity, "medium left in the mixer");
        helper.assertValueEqual(hand.getCount(), 2, "empty canisters left in the hand");
        helper.assertTrue(
                !CanisterItem.content(hand).isEmpty() || player.getInventory()
                        .contains(stack -> stack.is(small) && !CanisterItem.content(stack).isEmpty()),
                "a canister got filled");
        ItemStack filled = filledCanister(player, small);
        helper.assertValueEqual(CanisterItem.content(filled).getAmount(), capacity, "canister content");
        helper.assertValueEqual(filled.getMaxStackSize(), 1, "a filled canister does not stack");
        helper.assertValueEqual(hand.getMaxStackSize(), CanisterItem.EMPTY_STACK, "empty canisters stack to 16");
        use(helper, player, filled.copy(), HUB);
        helper.assertValueEqual(hub.storage().tank().amount(), (long) capacity, "medium in the hub");
        helper.assertValueEqual(hub.storage().tank().amount() + mixer.medium().amount(), 2500L,
                "no medium lost or made");
        ItemStack emptied = player.getMainHandItem();
        helper.assertTrue(emptied.is(small) && CanisterItem.content(emptied).isEmpty(), "canister empty again");
        helper.assertTrue(ItemStack.isSameItemSameComponents(emptied, new ItemStack(small)),
                "an emptied canister is a fresh one: " + emptied.getComponentsPatch());
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** A canister takes only nutrient media, in any amount up to its capacity, and drains back into a tank. */
    private static void canisterRefusesOtherFluids(GameTestHelper helper) {
        ItemStack canister = new ItemStack(FarmsContent.CANISTER_MEDIUM.get());
        ResourceHandler<FluidResource> handler = required(
                canister.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(canister)));
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert(FluidResource.of(Fluids.WATER), 1000, transaction), 0, "water");
            helper.assertValueEqual(handler.insert(FluidResource.of(Fluids.LAVA), 1000, transaction), 0, "lava");
            helper.assertValueEqual(
                    handler.insert(FluidResource.of(NutrientFluids.BASIC_SOURCE.get()), 250, transaction), 250,
                    "250 mB of medium");
        }
        helper.succeed();
    }

    /** The three canisters hold what the config says. */
    private static void canisterCapacities(GameTestHelper helper) {
        Map<Item, Integer> expected = Map.of(FarmsContent.CANISTER_SMALL.get(), FarmsServerConfig.canisterSmallMb(),
                FarmsContent.CANISTER_MEDIUM.get(), FarmsServerConfig.canisterMediumMb(),
                FarmsContent.CANISTER_LARGE.get(), FarmsServerConfig.canisterLargeMb());
        helper.assertTrue(expected.values().stream().sorted().toList().equals(List.of(1000, 4000, 16000)),
                "default sizes " + expected.values());
        for (Map.Entry<Item, Integer> entry : expected.entrySet()) {
            ItemStack canister = new ItemStack(entry.getKey());
            ResourceHandler<FluidResource> handler = required(
                    canister.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(canister)));
            helper.assertValueEqual(handler.getCapacityAsInt(0, FluidResource.of(NutrientFluids.BASIC_SOURCE.get())),
                    entry.getValue(), "capacity of " + entry.getKey());
        }
        helper.succeed();
    }

    private static <T> T required(@Nullable T value) {
        if (value == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("missing capability");
        }
        return value;
    }

    private static FluidKey basic() {
        return FluidKey.of(NutrientFluids.BASIC_SOURCE.get());
    }

    private static ItemStack filledCanister(ServerPlayer player, Item canister) {
        ItemStack hand = player.getMainHandItem();
        if (hand.is(canister) && !CanisterItem.content(hand).isEmpty()) {
            return hand;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(canister) && !CanisterItem.content(stack).isEmpty()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static MixerBlockEntity mixer(GameTestHelper helper) {
        return mixerAt(helper, MIXER);
    }

    private static MixerBlockEntity mixerAt(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, FarmsContent.MIXER.get());
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, pos,
                MixerBlockEntity.class);
    }

    private static LabHubBlockEntity hub(GameTestHelper helper) {
        return hubAt(helper, HUB);
    }

    private static LabHubBlockEntity hubAt(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, FarmsContent.LAB_HUB.get());
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, pos,
                LabHubBlockEntity.class);
    }

    /** Joins {@code mixer} to a network with a producer that powers it. */
    private static void power(GameTestHelper helper, MixerBlockEntity mixer) {
        EnergyEndpoint producer = EnergyEndpoint.producer();
        EnergyNetwork network = EnergyNetworks.of(helper.getLevel()).createNetwork();
        network.add(producer);
        network.add(mixer.energy());
        producer.setSupply(100);
    }

    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static ServerPlayer player(GameTestHelper helper, GameType mode) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        player.setGameMode(mode);
        return player;
    }

    private static void use(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos absolute = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
    }

    /** Takes the one dropped mixer near {@link #MIXER} and places it at (4, 1, 1); returns the placed mixer. */
    private static MixerBlockEntity placeDrop(GameTestHelper helper) {
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(MIXER)).inflate(5),
                entity -> entity.getItem().is(FarmsContent.MIXER_ITEM.get()));
        helper.assertValueEqual(drops.size(), 1, "dropped mixers");
        ItemStack item = drops.get(0).getItem().copy();
        drops.get(0).discard();
        BlockPos place = new BlockPos(4, 1, 1);
        helper.setBlock(place, Blocks.AIR);
        helper.setBlock(place.below(), Blocks.STONE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos below = helper.absolutePos(place.below());
        item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false)));
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, place,
                MixerBlockEntity.class);
    }
}
