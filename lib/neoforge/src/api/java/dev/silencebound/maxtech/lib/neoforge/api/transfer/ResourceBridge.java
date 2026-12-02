package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * How transfer ports reach one resource type in the world: the type's capability, wrapped as {@link TypeHandler}s. Lib
 * registers bridges for items and fluids ({@link ResourceBridges}); a compat module registers its type's (Mekanism
 * chemicals, say). Energy moves through Lib's FE edges instead and has no bridge. Implementations are immutable and
 * safe from any thread; the caches they make are server thread only.
 *
 * @param <K>
 *            the key type of the type
 */
@ApiStatus.Experimental
public interface ResourceBridge<K> {
    /** {@link #faces}'s answer when the bridge cannot tell. */
    int UNKNOWN_FACES = -1;

    /**
     * A cache of the handler the block at {@code pos} offers on {@code side} (its face towards the port), built on
     * NeoForge's {@code BlockCapabilityCache}: {@code onInvalidate} runs when it may have changed, while
     * {@code isValid} holds. The listener must not read the cache or touch the level.
     */
    Cache<K> cache(ServerLevel level, BlockPos pos, Direction side, BooleanSupplier isValid, Runnable onInvalidate);

    /**
     * Which faces of the block at {@code pos} let the type in ({@code insert}) or out by the block's own configuration
     * (Mekanism's side configuration, say), as a mask of {@code 1 << Direction.get3DDataValue()} per face, whatever the
     * block holds now; {@link #UNKNOWN_FACES} when the bridge cannot tell, which is the default. Reads the block and
     * moves nothing, so a caller that cannot undo a move through the face it used can find one up front. Server thread
     * only; meant for when a handler is first used, not per operation.
     */
    default int faces(ServerLevel level, BlockPos pos, boolean insert) {
        return UNKNOWN_FACES;
    }

    /**
     * A handler over the container item {@code stack} (a filled or empty Mekanism chemical tank, say), which moves the
     * type in and out of the stack itself; empty (the default) when the item holds none of the type or the bridge has
     * no item side. Lib's item and fluid bridges answer empty: items in containers go through NeoForge's item access.
     * The handler changes {@code stack} at once if it is not transactional, so a caller hands it a stack of one, never
     * a shared stack. Server thread only; not for per-tick use.
     */
    default Optional<TypeHandler<K>> item(ItemStack stack) {
        return Optional.empty();
    }

    /** A cached handler lookup. */
    @ApiStatus.NonExtendable
    interface Cache<K> {
        /**
         * The handler there now, or empty. Returns the same instance while the block's capability does not change, so a
         * port can compare by identity; allocates only when it changes.
         */
        Optional<TypeHandler<K>> handler();
    }
}
