package dev.silencebound.maxtech.lib.transfer;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge.ThaumaturgeEssentia;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * The essentia type's conformance against a real Thaumaturge jar (250 essentia of one aspect, reached through its top
 * only), and the bridge's own refusals: a jar holding another aspect takes none, and a void jar is never inserted into
 * but still gives. Loaded only with Thaumaturge ({@link ResourceConformanceGameTests} registers it behind
 * {@code ModList.isLoaded}).
 */
final class ThaumaturgeConformance {
    private ThaumaturgeConformance() {
    }

    static void jar(GameTestHelper helper, BlockPos at) {
        ResourceBridgeConformance.check(helper, type(), aspect(helper, "aer"), at, Direction.UP,
                () -> helper.setBlock(at, block("jar_normal")), 100);
        helper.succeed();
    }

    /** A jar of aer takes no ignis, though it has room, and keeps its aer; no handler on a side but the top. */
    static void otherAspect(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, block("jar_normal"));
        TypeHandler<Holder<IAspect>> jar = handler(helper, at, Direction.UP);
        Holder<IAspect> aer = aspect(helper, "aer");
        Holder<IAspect> ignis = aspect(helper, "ignis");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(jar.insert(aer, 50, transaction), 50L, "aer in");
            helper.assertValueEqual(jar.simulateInsert(ignis, 10, transaction), 0L, "ignis simulated");
            helper.assertValueEqual(jar.insert(ignis, 10, transaction), 0L, "ignis in");
            helper.assertValueEqual(jar.extract(ignis, 10, transaction), 0L, "ignis out");
            transaction.commit();
        }
        helper.assertValueEqual(jar.size(), 1, "one aspect");
        helper.assertValueEqual(jar.resourceAt(0).orElseThrow(), aer, "the jar's aspect");
        helper.assertValueEqual(jar.amountAt(0), 50L, "its aer");
        helper.assertTrue(ResourceBridges.get(type()).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(at), Direction.NORTH, () -> true, () -> {
                }).handler().isEmpty(), "a handler on the jar's side");
        helper.succeed();
    }

    /** A void jar takes nothing through the bridge, not even what it would void, and still gives what it holds. */
    static void voidJar(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, block("jar_void"));
        TypeHandler<Holder<IAspect>> jar = handler(helper, at, Direction.UP);
        Holder<IAspect> aer = aspect(helper, "aer");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(jar.simulateInsert(aer, 10, transaction), 0L, "simulated into a void jar");
            helper.assertValueEqual(jar.insert(aer, 10, transaction), 0L, "into a void jar");
            transaction.commit();
        }
        helper.assertValueEqual(jar.size(), 0, "the void jar is empty");
        helper.succeed();
    }

    private static TypeHandler<Holder<IAspect>> handler(GameTestHelper helper, BlockPos at, Direction side) {
        return ResourceBridges.get(type()).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(at), side, () -> true, () -> {
                }).handler().orElseThrow(() -> new IllegalStateException("no essentia handler on " + side));
    }

    @SuppressWarnings("unchecked") // the type registered under this id holds aspects
    private static ResourceType<Holder<IAspect>> type() {
        return (ResourceType<Holder<IAspect>>) ResourceTypes.byId(ThaumaturgeEssentia.ID).orElseThrow();
    }

    private static Holder<IAspect> aspect(GameTestHelper helper, String path) {
        return helper.getLevel().registryAccess().registryOrThrow(IAspect.REGISTRY_KEY)
                .getHolderOrThrow(ResourceKey.create(IAspect.REGISTRY_KEY, thaumaturge(path)));
    }

    private static net.minecraft.world.level.block.Block block(String path) {
        return BuiltInRegistries.BLOCK.get(thaumaturge(path));
    }

    private static ResourceLocation thaumaturge(String path) {
        return ResourceLocation.fromNamespaceAndPath("thaumaturge", path);
    }
}
