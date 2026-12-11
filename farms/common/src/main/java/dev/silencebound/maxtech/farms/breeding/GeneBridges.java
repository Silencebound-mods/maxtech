package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Tells the Gene Bridges touching a parent block that it changed (its specimen, its hold, or it loaded or formed), so a
 * waiting bridge looks at its parents again instead of polling them. Reads only present chunks. Server thread only.
 */
public final class GeneBridges {
    private GeneBridges() {
    }

    /**
     * Wakes the bridges on the faces of the box from ({@code minX}, {@code minY}, {@code minZ}) to ({@code maxX},
     * {@code maxY}, {@code maxZ}), inclusive: a one-block parent or a gel vat's bounds.
     */
    public static void parentChanged(Level level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (level.isClientSide()) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                wake(level, pos.set(x, y, minZ - 1));
                wake(level, pos.set(x, y, maxZ + 1));
            }
        }
        for (int z = minZ; z <= maxZ; z++) {
            for (int y = minY; y <= maxY; y++) {
                wake(level, pos.set(minX - 1, y, z));
                wake(level, pos.set(maxX + 1, y, z));
            }
            for (int x = minX; x <= maxX; x++) {
                wake(level, pos.set(x, minY - 1, z));
                wake(level, pos.set(x, maxY + 1, z));
            }
        }
    }

    /** {@link #parentChanged(Level, int, int, int, int, int, int)} for the one-block parent at {@code pos}. */
    public static void parentChanged(Level level, BlockPos pos) {
        parentChanged(level, pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
    }

    private static void wake(Level level, BlockPos pos) {
        if (Conduits.isChunkPresent(level, pos.getX(), pos.getZ())) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity instanceof GeneBridgeBlockEntity bridge && !bridge.isRemoved()) {
                bridge.neighbourChanged();
            }
        }
    }
}
