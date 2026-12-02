package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.compat.mekanism.MekanismChemicals;
import java.util.Objects;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * The chemical kind's conformance against a real Mekanism basic chemical tank, with hydrogen: filled from the east (an
 * input face by default), emptied from the north, its front and only output face. Loaded only with Mekanism
 * ({@link ResourceConformanceGameTests} registers it behind {@code ModList.isLoaded}).
 */
final class MekanismConformance {
    private MekanismConformance() {
    }

    @SuppressWarnings("unchecked") // the kind registered under this id holds chemicals
    static void chemicals(GameTestHelper helper, BlockPos at) {
        ResourceType<Chemical> kind = (ResourceType<Chemical>) ResourceTypes.byId(MekanismChemicals.ID).orElseThrow();
        ResourceLocation hydrogenId = ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen");
        Chemical hydrogen = MekanismAPI.CHEMICAL_REGISTRY.get(hydrogenId);
        helper.assertTrue(hydrogenId.equals(MekanismAPI.CHEMICAL_REGISTRY.getKey(hydrogen)), "no hydrogen");
        Block tank = BuiltInRegistries.BLOCK
                .get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank"));
        ResourceBridgeConformance.check(helper, kind, hydrogen, at, Direction.EAST, Direction.NORTH,
                () -> place(helper, at, tank), 4000);
        helper.succeed();
    }

    /**
     * Places {@code block} as a player would: a Mekanism machine's default side configuration comes from its item's
     * data components, so one set by {@code setBlock} alone offers its chemical handler on no side.
     */
    private static void place(GameTestHelper helper, BlockPos at, Block block) {
        helper.setBlock(at, block);
        Objects.requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(at)), "no tank block entity")
                .applyComponentsFromItemStack(new ItemStack(block));
    }
}
