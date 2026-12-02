package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau.ArsSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * The Source type's conformance against a real Ars Nouveau Source jar (10,000 Source, which ignores the side). Loaded
 * only with Ars Nouveau ({@link ResourceConformanceGameTests} registers it behind {@code ModList.isLoaded}).
 */
final class ArsConformance {
    private ArsConformance() {
    }

    static void jar(GameTestHelper helper, BlockPos at) {
        ResourceBridgeConformance.check(helper, type(), ArsSource.INSTANCE, at, Direction.EAST, Direction.UP,
                () -> helper.setBlock(at, BuiltInRegistries.BLOCK.get(ars("source_jar"))), 4_000);
        helper.succeed();
    }

    @SuppressWarnings("unchecked") // the type registered under this id holds Source
    private static ResourceType<ArsSource> type() {
        return (ResourceType<ArsSource>) ResourceTypes.byId(ArsSource.ID).orElseThrow();
    }

    private static ResourceLocation ars(String path) {
        return ResourceLocation.fromNamespaceAndPath("ars_nouveau", path);
    }
}
