package dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.SimulatingTypeHandler;
import net.minecraft.core.Holder;
import org.jspecify.annotations.Nullable;

/**
 * {@link IEssentiaStorage} as the essentia type's handler: one index per aspect it holds, {@code int} amounts, simulate
 * and execute through the flag overloads (each its own Thaumaturge root transaction). Never inserts an aspect into a
 * storage that holds others but not it, so a jar holding another aspect is refused here as well as by the jar; with
 * {@code inserts} false it inserts nothing at all (void jars). The contents snapshot is kept while the storage's
 * {@link IEssentiaStorage#contentRevision} stands, so a scan reads it once. Server thread only.
 */
final class EssentiaAccess implements SimulatingTypeHandler.Access<Holder<IAspect>, IEssentiaStorage> {
    private final boolean inserts;
    private @Nullable IEssentiaStorage lastHandler;
    private long lastRevision;
    private AspectList lastContents = AspectList.EMPTY;

    EssentiaAccess(boolean inserts) {
        this.inserts = inserts;
    }

    @SuppressWarnings("ReferenceEquality") // the snapshot belongs to this handler instance
    private AspectList contents(IEssentiaStorage handler) {
        long revision = handler.contentRevision();
        if (handler != lastHandler || revision != lastRevision) {
            lastContents = handler.contents();
            lastHandler = handler;
            lastRevision = revision;
        }
        return lastContents;
    }

    @Override
    public int size(IEssentiaStorage handler) {
        return contents(handler).size();
    }

    @Override
    public @Nullable Holder<IAspect> resourceAt(IEssentiaStorage handler, int index) {
        AspectList contents = contents(handler);
        if (index < 0 || index >= contents.size()) {
            return null;
        }
        AspectInstance entry = contents.entries().get(index);
        return entry.amount() > 0 ? entry.aspect() : null;
    }

    @Override
    public long amountAt(IEssentiaStorage handler, int index) {
        AspectList contents = contents(handler);
        return index < 0 || index >= contents.size() ? 0 : contents.entries().get(index).amount();
    }

    @Override
    public long insert(IEssentiaStorage handler, Holder<IAspect> key, long amount, boolean simulate) {
        if (!inserts) {
            return 0;
        }
        AspectList contents = contents(handler);
        if (!contents.isEmpty() && contents.amountOf(key) <= 0) {
            return 0;
        }
        try {
            return handler.insert(key, (int) amount, simulate);
        } catch (IllegalStateException e) {
            // A Thaumaturge transaction open on this thread: the flag overloads refuse before changing anything.
            return 0;
        }
    }

    @Override
    public long extract(IEssentiaStorage handler, Holder<IAspect> key, long amount, boolean simulate) {
        try {
            return handler.extract(key, (int) amount, simulate);
        } catch (IllegalStateException e) {
            return 0;
        }
    }
}
