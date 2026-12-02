package dev.silencebound.maxtech.lib.transfer;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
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
 * {@link ResourceBridgeConformance} for every bridge Lib has: items (a vanilla chest, which cannot roll back on
 * 1.21.1), fluids (a NeoForge tank, which can), two test kinds over a simulate-flag store with {@code int} amounts
 * through {@link SimulatingResourceBridge} (one simulating, one execute-only), and with Mekanism loaded its chemicals
 * (a basic chemical tank; {@code -PwithMekanism=true}) and with Ars Nouveau its Source (a Source jar;
 * {@code -PwithArs=true}) and with Thaumaturge its essentia (jars; {@code -PwithThaumaturge=true}).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ResourceConformanceGameTests {
    /** A test kind reached through {@link SimulatingResourceBridge} in {@link TypeHandler.Mode#SIMULATE_EXECUTE}. */
    static final ResourceType<Integer> SIMULATING = testKind("test_simulating");
    /** The same store as an {@link TypeHandler.Mode#EXECUTE_ONLY} kind. */
    static final ResourceType<Integer> EXECUTE_ONLY = testKind("test_execute_only");
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");
    private static final BlockPos AT = new BlockPos(1, 0, 1);
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        ResourceBridges.register(SIMULATING, SimulatingResourceBridge.of(TestTanks.SIM, new SimAccess(),
                TypeHandler.Mode.SIMULATE_EXECUTE, SimulatingTypeHandler.INT_LIMIT));
        ResourceBridges.register(EXECUTE_ONLY, SimulatingResourceBridge.of(TestTanks.SIM, new SimAccess(),
                TypeHandler.Mode.EXECUTE_ONLY, SimulatingTypeHandler.INT_LIMIT));
        test("kind_conformance_items", ResourceConformanceGameTests::items);
        test("kind_conformance_fluids", ResourceConformanceGameTests::fluids);
        test("kind_conformance_simulating", ResourceConformanceGameTests::simulating);
        test("kind_conformance_execute_only", ResourceConformanceGameTests::executeOnly);
        test("kind_conformance_handler_swapped", ResourceConformanceGameTests::handlerSwapped);
        if (ModList.get().isLoaded("mekanism")) {
            test("kind_conformance_mekanism_chemicals", helper -> MekanismConformance.chemicals(helper, AT));
            test("kind_conformance_mekanism_wrong_chemical", MekanismWrongChemical::test);
        }
        if (ModList.get().isLoaded("ars_nouveau")) {
            test("kind_conformance_ars_source_jar", helper -> ArsConformance.jar(helper, AT));
        }
        if (ModList.get().isLoaded("thaumaturge")) {
            test("kind_conformance_thaumaturge_jar", helper -> ThaumaturgeConformance.jar(helper, AT));
            test("kind_conformance_thaumaturge_other_aspect", helper -> ThaumaturgeConformance.otherAspect(helper, AT));
            test("kind_conformance_thaumaturge_void_jar", helper -> ThaumaturgeConformance.voidJar(helper, AT));
        }
    }

    private ResourceConformanceGameTests() {
    }

    private static ResourceType<Integer> testKind(String name) {
        return ResourceTypes.register(MaxtechLib.id(name), Codec.INT, ByteBufCodecs.VAR_INT.cast(), key -> key,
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
        ResourceBridgeConformance.check(helper, ResourceTypes.ITEM, ItemKey.of(Items.STONE), AT, Direction.EAST,
                () -> helper.setBlock(AT, Blocks.CHEST), 100);
        helper.succeed();
    }

    private static void fluids(GameTestHelper helper) {
        ResourceBridgeConformance.check(helper, ResourceTypes.FLUID, FluidKey.of(Fluids.WATER), AT, Direction.EAST,
                () -> TestTanks.tank(helper.getLevel(), helper.absolutePos(AT), 16_000, Block.UPDATE_ALL), 4000);
        helper.succeed();
    }

    /** The kit, then a request far above {@code int}: clamped before it reaches the store, so it fills it exactly. */
    private static void simulating(GameTestHelper helper) {
        ResourceBridgeConformance.check(helper, SIMULATING, 3, AT, Direction.EAST, () -> placeSim(helper), 1000);
        TestTanks.SimStore store = ((TestTanks.ForeignEntity) Objects
                .requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(AT)))).sim;
        TypeHandler<Integer> handler = ResourceBridges.get(SIMULATING).orElseThrow()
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
        ResourceBridgeConformance.check(helper, EXECUTE_ONLY, 3, AT, Direction.EAST, () -> placeSim(helper), 1000);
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
        ResourceBridge.Cache<Integer> cache = ResourceBridges.get(SIMULATING).orElseThrow().cache(helper.getLevel(), at,
                Direction.EAST, () -> true, () -> invalidations[0]++);
        TypeHandler<Integer> first = cache.handler().orElseThrow();
        helper.assertTrue(first == cache.handler().orElseThrow(), "the same handler keeps its wrapper");
        try (Transaction root = Transaction.openRoot()) {
            helper.assertValueEqual(first.insert(3, 100, root), 100L, "into the first handler");
            root.commit();
        }
        TestTanks.SimStore old = entity.sim;
        entity.sim = new TestTanks.SimStore();
        helper.getLevel().invalidateCapabilities(at);
        helper.assertTrue(invalidations[0] > 0, "the swap did not invalidate the cache");
        TypeHandler<Integer> second = cache.handler().orElseThrow();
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
    private static final class SimAccess implements SimulatingTypeHandler.Access<Integer, TestTanks.SimStore> {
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
