package dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import com.leclowndu93150.thaumaturge.content.essentia.jar.BlockEntityJarVoid;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The essentia type's bridge over Thaumaturge's {@link IEssentiaStorage} capability, its listable storage with
 * simulation, never the aspect container ({@code IAspectContainer}, which cannot simulate). A jar offers it only on the
 * faces it connects on (its top) and never on a null side. Thaumaturge's own transactions cannot join Lib's, so every
 * handler is a {@link SimulatingTypeHandler} and Lib moves essentia foreign side last. A void jar is never inserted
 * into: it takes everything and voids what it has no room for, leaking flux; Lib still takes from it.
 */
final class EssentiaBridge implements ResourceBridge<Holder<IAspect>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean warned;

    EssentiaBridge() {
    }

    @Override
    public Cache<Holder<IAspect>> cache(ServerLevel level, BlockPos pos, Direction side, BooleanSupplier isValid,
            Runnable onInvalidate) {
        BlockCapabilityCache<IEssentiaStorage, Direction> cache = BlockCapabilityCache
                .create(EssentiaCapabilities.STORAGE, level, pos, side, isValid, onInvalidate);
        EssentiaAccess both = new EssentiaAccess(true);
        EssentiaAccess takeOnly = new EssentiaAccess(false);
        return new Cache<>() {
            private @Nullable IEssentiaStorage last;
            private Optional<TypeHandler<Holder<IAspect>>> wrapped = Optional.empty();

            @Override
            @SuppressWarnings("ReferenceEquality") // the same handler instance keeps its wrapper
            public Optional<TypeHandler<Holder<IAspect>>> handler() {
                IEssentiaStorage current = cache.getCapability();
                if (current != last) {
                    last = current;
                    wrapped = current == null
                            ? Optional.empty()
                            : Optional.of(SimulatingTypeHandler.of(current, voidJar(level, pos) ? takeOnly : both,
                                    TypeHandler.Mode.SIMULATE_EXECUTE, SimulatingTypeHandler.INT_LIMIT));
                }
                return wrapped;
            }
        };
    }

    /**
     * Whether the block at {@code pos} is a void jar ({@code content}, not Thaumaturge's api); when that class cannot
     * be linked (a Thaumaturge whose internals moved), every block counts as one, so nothing is voided, warned once.
     */
    static boolean voidJar(ServerLevel level, BlockPos pos) {
        try {
            return level.getBlockEntity(pos) instanceof BlockEntityJarVoid;
        } catch (LinkageError e) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Thaumaturge's void jar could not be told apart; storage buses insert no essentia", e);
            }
            return true;
        }
    }
}
