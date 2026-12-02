package dev.silencebound.maxtech.lib.neoforge.transfer;

import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A kind's {@link ResourceBridge} as the {@link ResourceLookup} Lib's ports use in common code: each cache wraps the
 * bridge's handler once and keeps the wrapper while the handler instance stays the same.
 */
public final class BridgeLookup<K> implements ResourceLookup<K> {
    private final ResourceBridge<K> bridge;

    public BridgeLookup(ResourceBridge<K> bridge) {
        this.bridge = bridge;
    }

    @Override
    public CachedBlockLookup<ResourceStorage<K>> cache(ServerLevel level, BlockPos pos, Direction side,
            BooleanSupplier isValid, Runnable onInvalidate) {
        ResourceBridge.Cache<K> cache = bridge.cache(level, pos, side, isValid, onInvalidate);
        return new CachedBlockLookup<>() {
            private @Nullable TypeHandler<K> last;
            private @Nullable ResourceStorage<K> wrapped;

            @Override
            @SuppressWarnings("ReferenceEquality") // the same handler instance keeps its wrapper
            public @Nullable ResourceStorage<K> find() {
                TypeHandler<K> current = cache.handler().orElse(null);
                if (current != last) {
                    last = current;
                    wrapped = current == null ? null : new Storage<>(current);
                }
                return wrapped;
            }
        };
    }

    @Override
    public int faces(ServerLevel level, BlockPos pos, boolean insert) {
        return bridge.faces(level, pos, insert);
    }

    @Override
    public Optional<ResourceStorage<K>> item(ItemStack stack) {
        return bridge.item(stack).map(Storage::new);
    }

    private record Storage<K>(TypeHandler<K> handler) implements ResourceStorage<K> {
        @Override
        public int size() {
            return handler.size();
        }

        @Override
        public @Nullable K resourceAt(int index) {
            return handler.resourceAt(index).orElse(null);
        }

        @Override
        public long amountAt(int index) {
            return handler.amountAt(index);
        }

        @Override
        public long insert(K key, long amount, TransactionContext transaction) {
            return handler.insert(key, amount, transaction);
        }

        @Override
        public long extract(K key, long amount, TransactionContext transaction) {
            return handler.extract(key, amount, transaction);
        }

        @Override
        public boolean transactional() {
            return handler.transactional();
        }

        @Override
        public boolean simulates() {
            return handler.mode() != TypeHandler.Mode.EXECUTE_ONLY;
        }

        @Override
        public long simulateInsert(K key, long amount, TransactionContext transaction) {
            return handler.simulateInsert(key, amount, transaction);
        }

        @Override
        public long simulateExtract(K key, long amount, TransactionContext transaction) {
            return handler.simulateExtract(key, amount, transaction);
        }
    }
}
