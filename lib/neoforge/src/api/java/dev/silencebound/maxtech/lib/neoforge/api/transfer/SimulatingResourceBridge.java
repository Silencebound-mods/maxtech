package dev.silencebound.maxtech.lib.neoforge.api.transfer;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.ItemCapability;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A {@link ResourceBridge} over a mod's sided block capability whose handler has no transactions: each handler is
 * wrapped once as a {@link SimulatingTypeHandler}, and the wrapper is kept while the capability returns the same
 * instance. The side passed to the capability is the face towards the port; what a mod does with it (Ars Nouveau's jars
 * ignore it, Thaumaturge offers nothing on a null side) is up to the mod. Immutable and safe from any thread; register
 * it with {@link ResourceBridges} during mod construction.
 *
 * @param <K>
 *            the key type of the type
 * @param <H>
 *            the capability's handler type
 */
@ApiStatus.Experimental
public final class SimulatingResourceBridge<K, H> implements ResourceBridge<K> {
    private final BlockCapability<H, @Nullable Direction> capability;
    private final SimulatingTypeHandler.Access<K, H> access;
    private final TypeHandler.Mode mode;
    private final long limit;
    private final @Nullable FaceHint faces;
    private final @Nullable ItemCapability<H, @Nullable Void> items;

    private SimulatingResourceBridge(BlockCapability<H, @Nullable Direction> capability,
            SimulatingTypeHandler.Access<K, H> access, TypeHandler.Mode mode, long limit, @Nullable FaceHint faces,
            @Nullable ItemCapability<H, @Nullable Void> items) {
        SimulatingTypeHandler.check(mode, limit);
        this.capability = capability;
        this.access = access;
        this.mode = mode;
        this.limit = limit;
        this.faces = faces;
        this.items = items;
    }

    /**
     * What {@link ResourceBridge#faces} answers for a block; a mod's side configuration read without moving anything.
     */
    @FunctionalInterface
    public interface FaceHint {
        /** The faces letting the type in ({@code insert}) or out as a mask, or {@link ResourceBridge#UNKNOWN_FACES}. */
        int faces(ServerLevel level, BlockPos pos, boolean insert);
    }

    /**
     * A bridge over {@code capability}; {@code mode} and {@code limit} as in {@link SimulatingTypeHandler#of}, with the
     * same {@link IllegalArgumentException}s, thrown here.
     */
    public static <K, H> SimulatingResourceBridge<K, H> of(BlockCapability<H, @Nullable Direction> capability,
            SimulatingTypeHandler.Access<K, H> access, TypeHandler.Mode mode, long limit) {
        return new SimulatingResourceBridge<>(capability, access, mode, limit, null, null);
    }

    /**
     * {@link #of(BlockCapability, SimulatingTypeHandler.Access, TypeHandler.Mode, long)} that answers
     * {@link ResourceBridge#faces} through {@code faces}.
     */
    public static <K, H> SimulatingResourceBridge<K, H> of(BlockCapability<H, @Nullable Direction> capability,
            SimulatingTypeHandler.Access<K, H> access, TypeHandler.Mode mode, long limit, FaceHint faces) {
        return new SimulatingResourceBridge<>(capability, access, mode, limit, faces, null);
    }

    /**
     * This bridge with an item side: {@link ResourceBridge#item} wraps the handler {@code capability} gives for a
     * stack, with the same access, mode and limit as the blocks' handlers. Experimental, like
     * {@link ResourceBridge#item} (Lib 0.28.0).
     */
    @ApiStatus.Experimental
    public SimulatingResourceBridge<K, H> withItems(ItemCapability<H, @Nullable Void> capability) {
        return new SimulatingResourceBridge<>(this.capability, access, mode, limit, faces, capability);
    }

    @Override
    public Optional<TypeHandler<K>> item(ItemStack stack) {
        ItemCapability<H, @Nullable Void> capability = items;
        H handler = capability == null || stack.isEmpty() ? null : stack.getCapability(capability);
        return handler == null ? Optional.empty() : Optional.of(SimulatingTypeHandler.of(handler, access, mode, limit));
    }

    @Override
    public int faces(ServerLevel level, BlockPos pos, boolean insert) {
        FaceHint hint = faces;
        return hint == null ? UNKNOWN_FACES : hint.faces(level, pos, insert);
    }

    @Override
    public Cache<K> cache(ServerLevel level, BlockPos pos, Direction side, BooleanSupplier isValid,
            Runnable onInvalidate) {
        BlockCapabilityCache<H, @Nullable Direction> cache = BlockCapabilityCache.create(capability, level, pos, side,
                isValid, onInvalidate);
        return new Cache<>() {
            private @Nullable H last;
            private Optional<TypeHandler<K>> wrapped = Optional.empty();

            @Override
            @SuppressWarnings("ReferenceEquality") // the same handler instance keeps its wrapper
            public Optional<TypeHandler<K>> handler() {
                H current = cache.getCapability();
                if (current != last) {
                    last = current;
                    wrapped = current == null
                            ? Optional.empty()
                            : Optional.of(SimulatingTypeHandler.of(current, access, mode, limit));
                }
                return wrapped;
            }
        };
    }
}
