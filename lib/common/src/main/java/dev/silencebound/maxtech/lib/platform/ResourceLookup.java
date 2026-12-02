package dev.silencebound.maxtech.lib.platform;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Cached lookups of one resource type's storage beside a block ({@link TransferHelper#kind}); on NeoForge the type's
 * {@code ResourceBridge}.
 *
 * @param <K>
 *            the key type of the type
 */
public interface ResourceLookup<K> {
    /**
     * A cache of the storage at {@code pos} on {@code side}, with the rules of
     * {@link BlockLookup#cache(ServerLevel, BlockPos, Direction, BooleanSupplier, Runnable)}. {@code find} returns the
     * same instance while the block's capability does not change.
     */
    CachedBlockLookup<ResourceStorage<K>> cache(ServerLevel level, BlockPos pos, Direction side,
            BooleanSupplier isValid, Runnable onInvalidate);

    /**
     * The faces of the block at {@code pos} that let the type in ({@code insert}) or out by its configuration, as a
     * mask of {@code 1 << Direction.get3DDataValue()}; -1 when unknown (the bridge's {@code faces}). Moves nothing.
     */
    default int faces(ServerLevel level, BlockPos pos, boolean insert) {
        return -1;
    }

    /**
     * The type's storage inside the container item {@code stack} (the bridge's {@code item}); empty when it has none.
     * Changes the stack at once unless {@link ResourceStorage#transactional()}; hand it a stack of one. Not per tick.
     */
    default Optional<ResourceStorage<K>> item(ItemStack stack) {
        return Optional.empty();
    }
}
