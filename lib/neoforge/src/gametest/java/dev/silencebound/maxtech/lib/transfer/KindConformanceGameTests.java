package dev.silencebound.maxtech.lib.transfer;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingKindBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingKindHandler;
import dev.silencebound.maxtech.lib.neoforge.compat.mekanism.MekanismWrongChemical;
import dev.silencebound.maxtech.lib.neoforge.gametest.TestTanks;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * {@link KindBridgeConformance} for every bridge Lib has: items (a vanilla chest, which cannot roll back on 1.21.1),
 * fluids (a NeoForge tank, which can), two test kinds over a simulate-flag store with {@code int} amounts through
 * {@link SimulatingKindBridge} (one simulating, one execute-only), and with Mekanism loaded its chemicals (a basic
 * chemical tank; {@code -PwithMekanism=true}).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class KindConformanceGameTests {
    /** A test kind reached through {@link SimulatingKindBridge} in {@link KindHandler.Mode#SIMULATE_EXECUTE}. */
    static final ResourceKind<Integer> SIMULATING = testKind("test_simulating");
    /** The same store as an {@link KindHandler.Mode#EXECUTE_ONLY} kind. */
    static final ResourceKind<Integer> EXECUTE_ONLY = testKind("test_execute_only");
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");
    private static final BlockPos AT = new BlockPos(1, 0, 1);
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        KindBridges.register(SIMULATING, SimulatingKindBridge.of(TestTanks.SIM, new SimAccess(),
                KindHandler.Mode.SIMULATE_EXECUTE, SimulatingKindHandler.INT_LIMIT));
        KindBridges.register(EXECUTE_ONLY, SimulatingKindBridge.of(TestTanks.SIM, new SimAccess(),
                KindHandler.Mode.EXECUTE_ONLY, SimulatingKindHandler.INT_LIMIT));
        test("kind_conformance_items", KindConformanceGameTests::items);
        test("kind_conformance_fluids", KindConformanceGameTests::fluids);
        test("kind_conformance_simulating", KindConformanceGameTests::simulating);
        test("kind_conformance_execute_only", KindConformanceGameTests::executeOnly);
        test("kind_conformance_handler_swapped", KindConformanceGameTests::handlerSwapped);
        if (ModList.get().isLoaded("mekanism")) {
            test("kind_conformance_mekanism_chemicals", helper -> MekanismConformance.chemicals(helper, AT));
            test("kind_conformance_mekanism_wrong_chemical", MekanismWrongChemical::test);
        }
    }

    private KindConformanceGameTests() {
    }

    private static ResourceKind<Integer> testKind(String name) {
        return ResourceKinds.register(MaxtechLib.id(name), Codec.INT, ByteBufCodecs.VAR_INT.cast(), key -> key,
                AmountUnit.ITEMS);
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> function);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("kind_conformance"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    private static void items(GameTestHelper helper) {
        KindBridgeConformance.check(helper, ResourceKinds.ITEM, ItemKey.of(Items.STONE), AT, Direction.EAST,
                () -> helper.setBlock(AT, Blocks.CHEST), 100);
        helper.succeed();
    }

    private static void fluids(GameTestHelper helper) {
        KindBridgeConformance.check(helper, ResourceKinds.FLUID, FluidKey.of(Fluids.WATER), AT, Direction.EAST,
                () -> TestTanks.tank(helper.getLevel(), helper.absolutePos(AT), 16_000, Block.UPDATE_ALL), 4000);
        helper.succeed();
    }

    /** The kit, then a request far above {@code int}: clamped before it reaches the store, so it fills it exactly. */
    private static void simulating(GameTestHelper helper) {
        KindBridgeConformance.check(helper, SIMULATING, 3, AT, Direction.EAST, () -> placeSim(helper), 1000);
        TestTanks.SimStore store = ((TestTanks.ForeignEntity) Objects
                .requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(AT)))).sim;
        KindHandler<Integer> handler = KindBridges.get(SIMULATING).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(AT), Direction.EAST, () -> true, () -> {
                }).handler().orElseThrow();
        try (Transaction root = Transaction.openRoot()) {
            helper.assertValueEqual(handler.simulateInsert(3, Long.MAX_VALUE, root), 10_000L, "simulated, clamped");
            helper.assertValueEqual(handler.insert(3, Long.MAX_VALUE, root), 10_000L, "inserted, clamped");
            helper.assertValueEqual(handler.extract(3, -5, root), 0L, "a negative request");
            root.commit();
        }
        helper.assertValueEqual(store.amount, 10_000, "the store is full");
        helper.succeed();
    }

    private static void executeOnly(GameTestHelper helper) {
        KindBridgeConformance.check(helper, EXECUTE_ONLY, 3, AT, Direction.EAST, () -> placeSim(helper), 1000);
        helper.succeed();
    }

    /**
     * The block keeps its place but swaps its handler instance between moves (and invalidates, as NeoForge asks): the
     * bridge's cache wraps the new handler, moves reach it, and the old one keeps what it had.
     */
    @SuppressWarnings("ReferenceEquality") // the wrapper's identity is what is tested
    private static void handlerSwapped(GameTestHelper helper) {
        placeSim(helper);
        BlockPos at = helper.absolutePos(AT);
        TestTanks.ForeignEntity entity = (TestTanks.ForeignEntity) Objects
                .requireNonNull(helper.getLevel().getBlockEntity(at));
        int[] invalidations = {0};
        KindBridge.Cache<Integer> cache = KindBridges.get(SIMULATING).orElseThrow().cache(helper.getLevel(), at,
                Direction.EAST, () -> true, () -> invalidations[0]++);
        KindHandler<Integer> first = cache.handler().orElseThrow();
        helper.assertTrue(first == cache.handler().orElseThrow(), "the same handler keeps its wrapper");
        try (Transaction root = Transaction.openRoot()) {
            helper.assertValueEqual(first.insert(3, 100, root), 100L, "into the first handler");
            root.commit();
        }
        TestTanks.SimStore old = entity.sim;
        entity.sim = new TestTanks.SimStore();
        helper.getLevel().invalidateCapabilities(at);
        helper.assertTrue(invalidations[0] > 0, "the swap did not invalidate the cache");
        KindHandler<Integer> second = cache.handler().orElseThrow();
        helper.assertTrue(second != first, "the swapped handler got no new wrapper");
        helper.assertValueEqual(second.amountAt(0), 0L, "the new handler starts empty");
        try (Transaction root = Transaction.openRoot()) {
            helper.assertValueEqual(second.insert(3, 40, root), 40L, "into the new handler");
            helper.assertValueEqual(second.extract(3, 100, root), 40L, "out of the new handler");
            root.commit();
        }
        helper.assertValueEqual(old.amount, 100, "the old handler keeps what it had");
        helper.assertValueEqual(entity.sim.amount, 0, "the new handler gave back what it took");
        helper.succeed();
    }

    private static void placeSim(GameTestHelper helper) {
        TestTanks.foreign(helper.getLevel(), helper.absolutePos(AT), 0, 0, 0);
    }

    /** {@link TestTanks.SimStore} as a simulate-flag handler with {@code int} amounts. */
    private static final class SimAccess implements SimulatingKindHandler.Access<Integer, TestTanks.SimStore> {
        @Override
        public int size(TestTanks.SimStore handler) {
            return 1;
        }

        @Override
        public @Nullable Integer resourceAt(TestTanks.SimStore handler, int index) {
            return handler.amount > 0 ? handler.key : null;
        }

        @Override
        public long amountAt(TestTanks.SimStore handler, int index) {
            return handler.amount;
        }

        @Override
        public long insert(TestTanks.SimStore handler, Integer key, long amount, boolean simulate) {
            return handler.insert(key, (int) amount, simulate);
        }

        @Override
        public long extract(TestTanks.SimStore handler, Integer key, long amount, boolean simulate) {
            return handler.extract(key, (int) amount, simulate);
        }
    }
}
