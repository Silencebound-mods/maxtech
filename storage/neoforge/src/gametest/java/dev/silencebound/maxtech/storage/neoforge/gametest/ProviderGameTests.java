package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.worker.BlockingMode;
import dev.silencebound.maxtech.storage.crafting.worker.CraftingDeliveries;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * An interface working a real machine (moved from the pattern provider's tests), driven through {@code WorkerDispatch}
 * as a job's step is: furnace faces and the pull from its bottom, brewing stand faces, a fluid machine's tanks, a
 * blocking mode, a machine emptied behind the network's back, logic switching it off, and interface deliveries. A
 * powered controller at x = 1, a test storage device at x = 2, the interface at x = 3 and its machine at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ProviderGameTests {
    private static final String[] NAMES = {"machine_worker_furnace_faces_and_pull",
            "machine_worker_brewing_stand_faces", "machine_worker_fluid_machine", "machine_worker_blocking_mode",
            "machine_worker_no_dupe_emptied_machine", "machine_worker_interface_delivery",
            "machine_worker_switched_off_by_logic", "machine_worker_outputs_one_operation"};
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        ProviderTestContent.init();
        StorageTests.function(NAMES[0], StorageTestEnvironment.clearing(ProviderGameTests::furnace));
        StorageTests.function(NAMES[1], StorageTestEnvironment.clearing(ProviderGameTests::brewing));
        StorageTests.function(NAMES[2], StorageTestEnvironment.clearing(ProviderGameTests::fluidMachine));
        StorageTests.function(NAMES[3], StorageTestEnvironment.clearing(ProviderGameTests::blocking));
        StorageTests.function(NAMES[4], StorageTestEnvironment.clearing(ProviderGameTests::noDupe));
        StorageTests.function(NAMES[5], StorageTestEnvironment.clearing(ProviderGameTests::interfaceDelivery));
        StorageTests.function(NAMES[6], StorageTestEnvironment.clearing(ProviderGameTests::switchedOff));
        StorageTests.function(NAMES[7], StorageTestEnvironment.clearing(ProviderGameTests::outputsOneOperation));
    }

    private ProviderGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("machine_worker"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 700);
        }
    }

    private static PatternInput in(StoredKey<?> key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.empty(), false);
    }

    private static PatternInput in(StoredKey<?> key, long amount, Direction face) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.of(face), false);
    }

    private static CraftingPattern processing(List<PatternInput> inputs, StoredKey<?> output, long amount) {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING, inputs,
                List.of(new PatternOutput(output, amount, 1f)), Optional.empty(), Optional.empty());
    }

    /** Raw iron and coal into a furnace; the faces come from the furnace rule at dispatch. */
    private static CraftingPattern smelting() {
        return processing(List.of(in(RAW_IRON, 1), in(COAL, 1)), IRON, 1);
    }

    private static Object2LongOpenHashMap<StoredKey<?>> inputs(Object... keysAndAmounts) {
        Object2LongOpenHashMap<StoredKey<?>> map = new Object2LongOpenHashMap<>();
        for (int i = 0; i < keysAndAmounts.length; i += 2) {
            map.addTo((StoredKey<?>) keysAndAmounts[i], ((Number) keysAndAmounts[i + 1]).longValue());
        }
        return map;
    }

    /** Controller, storage device and an interface at x = 3 working the machine east of it at x = 4. */
    private static InterfaceBlockEntity setUp(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        return BookCrafting.iface(helper, NetworkGameTests.at(3));
    }

    /** The interface's network once its worker for the machine is registered; throws until then. */
    private static NetworkState network(InterfaceBlockEntity provider) {
        return BookCrafting.network(provider, Direction.EAST);
    }

    /** The interface's worker for the machine at x = 4. */
    private static MachineWorker worker(InterfaceBlockEntity provider) {
        return BookCrafting.worker(provider, Direction.EAST);
    }

    /** Hands {@code crafts} crafts of {@code pattern} to the workers of the machine at x = 4. */
    private static int dispatch(GameTestHelper helper, NetworkState network, CraftingPattern pattern, int crafts,
            Object2LongOpenHashMap<StoredKey<?>> inputs) {
        return BookCrafting.dispatch(network, pattern, helper.getBlockState(NetworkGameTests.at(4)).getBlock(), crafts,
                inputs);
    }

    private static <T extends BlockEntity> T machine(GameTestHelper helper, Class<T> type) {
        return GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4), type);
    }

    /**
     * Raw iron goes in on top and coal into the fuel slot from the side; the ingot is pulled from the bottom into the
     * network and reported to the delivery listeners.
     */
    private static void furnace(GameTestHelper helper) {
        CraftingPattern pattern = smelting();
        helper.setBlock(NetworkGameTests.at(4), Blocks.FURNACE);
        InterfaceBlockEntity provider = setUp(helper);
        long[] delivered = new long[1];
        CraftingDeliveries.Listener listener = new CraftingDeliveries.Listener() {
            @Override
            public boolean expects(NetworkState network, StoredKey<?> key) {
                return false;
            }

            @Override
            public void delivered(NetworkState network, StoredKey<?> key, long amount) {
                if (network == provider.network() && key.equals(IRON)) {
                    delivered[0] += amount;
                }
            }
        };
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            CraftingDeliveries.listen(listener);
            Object2LongOpenHashMap<StoredKey<?>> inputs = inputs(RAW_IRON, 1, COAL, 1);
            helper.assertValueEqual(dispatch(helper, network(provider), pattern, 1, inputs), 1,
                    "one craft handed over");
            helper.assertTrue(inputs.isEmpty(), "the inputs left the caller");
            FurnaceBlockEntity furnace = machine(helper, FurnaceBlockEntity.class);
            helper.assertTrue(furnace.getItem(0).is(Items.RAW_IRON), "raw iron on top");
            helper.assertTrue(furnace.getItem(1).is(Items.COAL), "coal in the fuel slot");
            helper.assertValueEqual(worker(provider).inFlight(), 1, "one craft in flight");
        }).thenWaitUntil(() -> helper.assertValueEqual(network(provider).contents().amount(IRON), 1L,
                "the ingot pulled into the network")).thenExecute(() -> {
                    CraftingDeliveries.unlisten(listener);
                    helper.assertValueEqual(delivered[0], 1L, "the ingot reported");
                    helper.assertValueEqual(worker(provider).inFlight(), 0, "nothing in flight");
                    helper.assertTrue(machine(helper, FurnaceBlockEntity.class).getItem(2).isEmpty(),
                            "the output slot emptied");
                }).thenSucceed();
    }

    /** The ingredient goes in on top, bottles and blaze powder from the side. */
    private static void brewing(GameTestHelper helper) {
        StoredKey<ItemKey> water = StorageKeys
                .of(ItemKey.of(PotionContents.createItemStack(Items.POTION, Potions.WATER)));
        StoredKey<ItemKey> awkward = StorageKeys
                .of(ItemKey.of(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD)));
        StoredKey<ItemKey> wart = StorageKeys.of(ItemKey.of(Items.NETHER_WART));
        StoredKey<ItemKey> powder = StorageKeys.of(ItemKey.of(Items.BLAZE_POWDER));
        CraftingPattern pattern = processing(List.of(in(wart, 1), in(water, 3), in(powder, 1)), awkward, 3);
        helper.setBlock(NetworkGameTests.at(4), Blocks.BREWING_STAND);
        InterfaceBlockEntity provider = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertValueEqual(
                    dispatch(helper, network(provider), pattern, 1, inputs(wart, 1, water, 3, powder, 1)), 1,
                    "one craft handed over");
            BrewingStandBlockEntity stand = machine(helper, BrewingStandBlockEntity.class);
            for (int i = 0; i < 3; i++) {
                helper.assertTrue(stand.getItem(i).is(Items.POTION), "a water bottle in slot " + i);
            }
            helper.assertTrue(stand.getItem(3).is(Items.NETHER_WART), "the wart on top");
            helper.assertTrue(stand.getItem(4).is(Items.BLAZE_POWDER), "blaze powder as fuel");
        }).thenSucceed();
    }

    /** Water goes into the top tank; the lava comes back from the side the provider touches. */
    private static void fluidMachine(GameTestHelper helper) {
        StoredKey<FluidKey> water = StorageKeys.of(FluidKey.of(Fluids.WATER));
        StoredKey<FluidKey> lava = StorageKeys.of(FluidKey.of(Fluids.LAVA));
        CraftingPattern pattern = processing(List.of(in(water, 1000, Direction.UP)), lava, 1000);
        helper.setBlock(NetworkGameTests.at(4), ProviderTestContent.FLUID_MACHINE.get());
        InterfaceBlockEntity provider = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertValueEqual(dispatch(helper, network(provider), pattern, 2, inputs(water, 2000)), 2,
                    "two crafts handed over");
            ProviderTestContent.FluidMachine machine = machine(helper, ProviderTestContent.FluidMachine.class);
            helper.assertValueEqual(machine.input.getAmountAsInt(0), 2000, "water in the top tank");
            machine.process();
        }).thenWaitUntil(() -> helper.assertValueEqual(network(provider).contents().amount(lava), 2000L,
                "the lava pulled into the network")).thenSucceed();
    }

    /**
     * Wait until empty holds a second batch while the furnace still holds the first's input; off (the default), it
     * goes; the setting is kept in the item.
     */
    private static void blocking(GameTestHelper helper) {
        CraftingPattern pattern = processing(List.of(in(RAW_IRON, 1)), IRON, 1);
        helper.setBlock(NetworkGameTests.at(4), Blocks.FURNACE);
        InterfaceBlockEntity provider = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            NetworkState network = network(provider);
            helper.assertValueEqual(provider.craft().blocking(), BlockingMode.OFF, "off by default");
            provider.craft().setBlocking(BlockingMode.UNTIL_EMPTY);
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, inputs(RAW_IRON, 1)), 1, "the first batch");
            helper.assertTrue(!worker(provider).canAccept(BookCrafting.machineRecipe(pattern, Blocks.FURNACE)),
                    "blocked while the furnace holds raw iron");
            helper.assertValueEqual(provider.collectComponents().get(ModDataComponents.INTERFACE_BLOCKING.get()),
                    BlockingMode.UNTIL_EMPTY, "the setting goes into the item");
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, inputs(RAW_IRON, 1)), 0, "the second waits");
            provider.craft().setBlocking(BlockingMode.OFF);
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, inputs(RAW_IRON, 1)), 1,
                    "non-blocking takes it");
            helper.assertValueEqual(machine(helper, FurnaceBlockEntity.class).getItem(0).getCount(), 2,
                    "both in the furnace");
        }).thenSucceed();
    }

    /**
     * Turned off by logic (M7L area E), a provider accepts no batch and dispatch sends it nothing, the raw iron stays
     * with the caller; turned on again it takes the batch at once.
     */
    private static void switchedOff(GameTestHelper helper) {
        CraftingPattern pattern = processing(List.of(in(RAW_IRON, 1)), IRON, 1);
        helper.setBlock(NetworkGameTests.at(4), Blocks.FURNACE);
        InterfaceBlockEntity provider = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            NetworkState network = network(provider);
            Recipe recipe = BookCrafting.machineRecipe(pattern, Blocks.FURNACE);
            helper.assertTrue(worker(provider).canAccept(recipe), "on, it accepts");
            provider.setSwitchedOff(true);
            helper.assertTrue(!worker(provider).canAccept(recipe), "off, it accepts");
            Object2LongOpenHashMap<StoredKey<?>> held = inputs(RAW_IRON, 1);
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, held), 0, "dispatched while off");
            helper.assertValueEqual(held.getLong(RAW_IRON), 1L, "the input stays with the caller");
            helper.assertTrue(machine(helper, FurnaceBlockEntity.class).getItem(0).isEmpty(), "furnace while off");
            provider.setSwitchedOff(false);
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, held), 1, "dispatched when on again");
            helper.assertValueEqual(machine(helper, FurnaceBlockEntity.class).getItem(0).getCount(), 1, "furnace");
        }).thenSucceed();
    }

    /**
     * The furnace is emptied by hand after the push: the provider pulls nothing, the network gains nothing, and the
     * batch is given up once its time has run out.
     */
    private static void noDupe(GameTestHelper helper) {
        CraftingPattern pattern = smelting();
        helper.setBlock(NetworkGameTests.at(4), Blocks.FURNACE);
        InterfaceBlockEntity provider = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertValueEqual(dispatch(helper, network(provider), pattern, 1, inputs(RAW_IRON, 1, COAL, 1)), 1,
                    "pushed");
            FurnaceBlockEntity furnace = machine(helper, FurnaceBlockEntity.class);
            furnace.setItem(0, ItemStack.EMPTY);
            furnace.setItem(1, ItemStack.EMPTY);
            // A stale ingot the provider never asked for stays where it is.
            furnace.setItem(2, new ItemStack(Items.GOLD_INGOT));
        }).thenIdle(260).thenExecute(() -> {
            NetworkState network = network(provider);
            helper.assertValueEqual(network.contents().amount(IRON), 0L, "no ingot from nowhere");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.GOLD_INGOT))), 0L,
                    "an unexpected output stays in the machine");
            helper.assertValueEqual(worker(provider).inFlight(), 1, "still waiting within its time");
        }).thenWaitUntil(() -> helper.assertValueEqual(worker(provider).inFlight(), 0, "the batch was given up"))
                .thenExecute(
                        () -> helper.assertValueEqual(network(provider).contents().amount(IRON), 0L, "still no ingot"))
                .thenSucceed();
    }

    /**
     * A pattern with two outputs into a barrel standing in for the machine: two ingots and three nuggets in two slots
     * come out in one operation (4 FE), not one per slot (M7E follow-up); both are credited, the raw iron left in the
     * barrel stays, and nothing is in flight afterwards.
     */
    private static void outputsOneOperation(GameTestHelper helper) {
        StoredKey<ItemKey> nugget = StorageKeys.of(ItemKey.of(Items.GOLD_NUGGET));
        CraftingPattern pattern = new CraftingPattern(CraftingPattern.Kind.PROCESSING, List.of(in(RAW_IRON, 1)),
                List.of(new PatternOutput(IRON, 2, 1f), new PatternOutput(nugget, 3, 1f)), Optional.empty(),
                Optional.empty());
        helper.setBlock(NetworkGameTests.at(4), Blocks.BARREL);
        InterfaceBlockEntity provider = setUp(helper);
        long[] before = new long[2];
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            NetworkState network = network(provider);
            helper.assertValueEqual(dispatch(helper, network, pattern, 1, inputs(RAW_IRON, 1)), 1, "pushed");
            before[0] = network.operations();
            before[1] = network.storedEnergy();
            BarrelBlockEntity barrel = machine(helper, BarrelBlockEntity.class);
            barrel.setItem(20, new ItemStack(Items.IRON_INGOT, 2));
            barrel.setItem(21, new ItemStack(Items.GOLD_NUGGET, 3));
        }).thenWaitUntil(() -> helper.assertValueEqual(worker(provider).inFlight(), 0, "nothing in flight"))
                .thenExecute(() -> {
                    NetworkState network = network(provider);
                    helper.assertValueEqual(network.contents().amount(IRON), 2L, "ingots in the network");
                    helper.assertValueEqual(network.contents().amount(nugget), 3L, "nuggets in the network");
                    helper.assertValueEqual(network.contents().amount(RAW_IRON), 0L, "raw iron in the network");
                    helper.assertValueEqual(network.operations() - before[0], 1L, "operations to pull both");
                    helper.assertValueEqual(before[1] - network.storedEnergy(), 4L, "FE to pull both");
                }).thenSucceed();
    }

    /** An insert into an interface of a key a job waits for is reported once its transaction commits. */
    private static void interfaceDelivery(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), InterfaceContent.INTERFACE.get());
        InterfaceBlockEntity iface = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                InterfaceBlockEntity.class);
        long[] delivered = new long[1];
        CraftingDeliveries.Listener listener = new CraftingDeliveries.Listener() {
            @Override
            public boolean expects(NetworkState network, StoredKey<?> key) {
                return network == iface.network() && key.equals(IRON);
            }

            @Override
            public void delivered(NetworkState network, StoredKey<?> key, long amount) {
                delivered[0] += amount;
            }
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(iface.network() != null, "in a network"))
                .thenExecute(() -> {
                    CraftingDeliveries.listen(listener);
                    try {
                        int slot = iface.worker().itemHandler().size() - 1;
                        try (Transaction simulation = Transaction.openRoot()) {
                            iface.worker().itemHandler().insert(slot, ItemResource.of(Items.IRON_INGOT), 2, simulation);
                        }
                        helper.assertValueEqual(delivered[0], 0L, "a simulation reports nothing");
                        try (Transaction transaction = Transaction.openRoot()) {
                            iface.worker().itemHandler().insert(slot, ItemResource.of(Items.IRON_INGOT), 2,
                                    transaction);
                            iface.worker().itemHandler().insert(slot, ItemResource.of(Items.GOLD_INGOT), 1,
                                    transaction);
                            transaction.commit();
                        }
                        helper.assertValueEqual(delivered[0], 2L, "two ingots reported, the gold not expected");
                    } finally {
                        CraftingDeliveries.unlisten(listener);
                    }
                }).thenSucceed();
    }

}
