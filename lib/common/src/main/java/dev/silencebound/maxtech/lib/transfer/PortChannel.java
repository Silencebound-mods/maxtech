package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.api.transfer.PortFaces;
import dev.silencebound.maxtech.lib.api.transfer.PortSettings;
import dev.silencebound.maxtech.lib.api.transfer.PortStatus;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * One resource kind of a {@link LibTransferPort}: its buffers, a neighbour cache per active face, the round-robin
 * cursor and the status. Server thread only.
 */
abstract class PortChannel {
    /** Faces in {@code get3DDataValue} order, the order of {@code PortFaces}. */
    static final Direction[] FACES = Direction.values();
    /** {@link #operate}: nothing to do until an event. */
    static final int NONE = 0;
    /** {@link #operate}: nothing moved, but a partner may change without telling the port, so poll with backoff. */
    static final int POLL = 1;
    /** {@link #operate}: something moved. */
    static final int MOVED = 2;

    final ResourceKind<?> kind;
    final Set<PortFaceMode> allowed;
    /** The owner's cap per operation ({@code Builder.rate}); {@code Long.MAX_VALUE} without one. */
    final long ownerCap;
    /** The face the next operation tries first; not saved. */
    int cursor;
    PortStatus status = PortStatus.OFF;

    PortChannel(ResourceKind<?> kind, Set<PortFaceMode> allowed, long ownerCap) {
        this.kind = kind;
        this.allowed = Set.copyOf(allowed);
        this.ownerCap = ownerCap;
    }

    /**
     * Makes neighbour caches for the faces active in {@code faces} (packed) that have none, and drops those of faces
     * that turned off. Called on start and on every settings change while started.
     */
    abstract void open(LibTransferPort port, ServerLevel level, BlockPos pos, int faces);

    /** Drops every neighbour cache; the port stopped. */
    abstract void close();

    /** Reads what the channel keeps from the settings (the filter). */
    abstract void settingsChanged(PortSettings settings);

    /** Forgets the filter's cached answer (tags may have changed); the next test asks the filter again. */
    abstract void forgetFilterAnswers();

    /** One operation over the faces active in {@code faces}, moving at most {@code amount}; {@link #NONE} etc. */
    abstract int operate(LibTransferPort port, int faces, long amount);

    /** Saves what the channel holds beyond its buffers (the energy remainder) beside the port's settings. */
    void save(ValueOutput output) {
    }

    /** Loads what {@link #save} wrote; data without it resets that state. */
    void load(ValueInput input) {
    }

    /** The configured most one operation moves, before the owner's and the player's caps. */
    abstract long configPerOp();

    /** What one operation may move with the player's cap {@code playerCap} (0 for none). */
    final long perOp(long playerCap) {
        long amount = Math.min(configPerOp(), ownerCap);
        return playerCap > 0 ? Math.min(amount, playerCap) : amount;
    }

    /** How a channel caches its partner beside a face: the item, FE or kind lookup. */
    @FunctionalInterface
    interface FaceLookup<T> {
        /** A cache with the rules of {@code BlockLookup.cache} with a validity check and an invalidation listener. */
        CachedBlockLookup<T> cache(ServerLevel level, BlockPos pos, Direction side, BooleanSupplier isValid,
                Runnable onInvalidate);
    }

    /** The neighbour caches of a channel's six faces in {@link #FACES} order; a slot is null while its face is off. */
    static final class Faces<T> {
        private final FaceLookup<T> lookup;
        private final @Nullable Face<T>[] faces;

        @SuppressWarnings("unchecked") // an empty array of this class's own element type
        Faces(FaceLookup<T> lookup) {
            this.lookup = lookup;
            this.faces = (Face<T>[]) new Face<?>[6];
        }

        /** The cache of face {@code index}, or null while that face is off. */
        @Nullable
        Face<T> at(int index) {
            return faces[index];
        }

        /** Makes caches for the faces active in {@code packed} that have none; drops those of faces turned off. */
        void open(LibTransferPort port, ServerLevel level, BlockPos pos, int packed) {
            for (int i = 0; i < 6; i++) {
                boolean active = PortFaces.get(packed, FACES[i]) != PortFaceMode.OFF;
                Face<T> face = faces[i];
                if (active && face == null) {
                    faces[i] = new Face<>(port, lookup, level, pos.relative(FACES[i]), FACES[i].getOpposite());
                } else if (!active && face != null) {
                    face.live = false;
                    faces[i] = null;
                }
            }
        }

        /** Drops every cache. */
        void close() {
            for (int i = 0; i < 6; i++) {
                Face<T> face = faces[i];
                if (face != null) {
                    face.live = false;
                    faces[i] = null;
                }
            }
        }

        /**
         * Replaces the stale cache {@code old} of face {@code index} with a new one; only while the port is started.
         */
        Face<T> renew(LibTransferPort port, int index, Face<T> old) {
            old.live = false;
            Face<T> face = new Face<>(port, lookup, port.level(), port.neighbourPos(index), FACES[index].getOpposite());
            faces[index] = face;
            return face;
        }
    }

    /**
     * The neighbour cache of one active face, with its own validity so a face turned off or a stopped port never hears
     * from its old cache. The level keeps the listener weakly; the channel keeps the face.
     */
    static final class Face<T> implements BooleanSupplier, Runnable {
        private final LibTransferPort port;
        final CachedBlockLookup<T> lookup;
        boolean live = true;
        /** The neighbour was seen outside full status: the cache may be stale, make a new one when it is back. */
        boolean stale;

        Face(LibTransferPort port, FaceLookup<T> lookup, ServerLevel level, BlockPos pos, Direction side) {
            this.port = port;
            this.lookup = lookup.cache(level, pos, side, this, this);
        }

        @Override
        public boolean getAsBoolean() {
            return live;
        }

        @Override
        public void run() {
            if (live) {
                port.wakeForEvent();
            }
        }
    }
}
