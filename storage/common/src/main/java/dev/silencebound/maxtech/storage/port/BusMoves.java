package dev.silencebound.maxtech.storage.port;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.platform.KindStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
// PLATFORM-LEAK: the storage bus moves inside its network's NeoForge transfer transactions (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * One storage bus's moves on a handler of another kind without transactions that simulates (Mekanism's chemicals). The
 * bus moves inside its network's transaction, so it cannot put the handler last: each move is carried out at once and
 * the network is credited exactly what the handler really moved. The move is kept only if some side of the block could
 * undo it (Mekanism's sides are one-way: a tank's front only gives, its other sides only take); the undo goes through
 * that side if the transaction rolls back, newest move first.
 *
 * <ul>
 * <li>No side can undo a move: it is put back at once where the handler allows, and the bus refuses that direction for
 * that handler from then on. What cannot be put back has really moved and stays credited, without an undo.</li>
 * <li>An undo the handler refuses in part, or one that throws, does not lose or make anything: the difference is kept
 * as stranded, a take's in the network's favour (it left the block) and a store's against it (it stayed in the block
 * while its source got it back), and the bus settles it with its network at its next look ({@link #settle}). Each such
 * undo is logged; the other undos still run.</li>
 * </ul>
 * Allocates only to grow its log. Server thread only.
 */
final class BusMoves extends SnapshotJournal<Integer> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final byte NO_SIDE = -1;

    /** Each move: its lane, key, signed amount (more than 0 stored into the block, less taken) and undo side. */
    private final ObjectArrayList<PortKinds.Lane<?>> lanes = new ObjectArrayList<>();
    private final ObjectArrayList<KindKey<?>> keys = new ObjectArrayList<>();
    private final LongArrayList amounts = new LongArrayList();
    private final ByteArrayList sides = new ByteArrayList();
    /** The transaction each move ran in; a handler without transactions ignores it, but its methods take one. */
    private final ObjectArrayList<TransactionContext> contexts = new ObjectArrayList<>();
    /** What undos left over, to settle with the network: more than 0 to store into it, less than 0 to take. */
    private final Object2LongOpenHashMap<KindKey<?>> stranded = new Object2LongOpenHashMap<>();

    /** Takes up to {@code amount} of {@code key} out of {@code handler}, the bus side's handler; returns what moved. */
    <K> long take(PortKinds.Lane<K> lane, KindStorage<K> handler, KindKey<?> key, long amount,
            TransactionContext transaction) {
        lane.refusalsFor(handler);
        if (lane.refuseTakes || amount <= 0) {
            return 0;
        }
        K resource = lane.unwrap(key);
        long got = Math.clamp(handler.extract(resource, amount, transaction), 0, amount);
        if (got <= 0) {
            return 0;
        }
        byte side = undoSide(lane, resource, got, true, transaction);
        if (side == NO_SIDE) {
            lane.refuseTakes = true;
            long kept = got - putBack(lane, resource, got, true, transaction);
            LOGGER.warn("Storage bus: no side of {} takes {} back; the bus takes none from it now ({} kept)", handler,
                    key, kept);
            if (kept > 0) {
                record(lane, key, -kept, NO_SIDE, transaction);
            }
            return kept;
        }
        record(lane, key, -got, side, transaction);
        return got;
    }

    /** Stores up to {@code amount} of {@code key} into {@code handler}; like {@link #take}. */
    <K> long store(PortKinds.Lane<K> lane, KindStorage<K> handler, KindKey<?> key, long amount,
            TransactionContext transaction) {
        lane.refusalsFor(handler);
        if (lane.refuseStores || amount <= 0) {
            return 0;
        }
        K resource = lane.unwrap(key);
        long put = Math.clamp(handler.insert(resource, amount, transaction), 0, amount);
        if (put <= 0) {
            return 0;
        }
        byte side = undoSide(lane, resource, put, false, transaction);
        if (side == NO_SIDE) {
            lane.refuseStores = true;
            long kept = put - putBack(lane, resource, put, false, transaction);
            LOGGER.warn("Storage bus: no side of {} gives {} back; the bus stores none in it now ({} kept)", handler,
                    key, kept);
            if (kept > 0) {
                record(lane, key, kept, NO_SIDE, transaction);
            }
            return kept;
        }
        record(lane, key, put, side, transaction);
        return put;
    }

    /**
     * The side, the bus's own first, whose handler says it would take ({@code insert}) or give {@code amount} back;
     * {@link #NO_SIDE} for none.
     */
    private static <K> byte undoSide(PortKinds.Lane<K> lane, K resource, long amount, boolean insert,
            TransactionContext transaction) {
        if (reverses(lane.find(), resource, amount, insert, transaction)) {
            return (byte) lane.side.get3DDataValue();
        }
        for (Direction face : PortKinds.Lane.sides()) {
            if (face != lane.side && reverses(lane.face(face), resource, amount, insert, transaction)) {
                return (byte) face.get3DDataValue();
            }
        }
        return NO_SIDE;
    }

    private static <K> boolean reverses(@Nullable KindStorage<K> handler, K resource, long amount, boolean insert,
            TransactionContext transaction) {
        if (handler == null) {
            return false;
        }
        long would = insert
                ? handler.simulateInsert(resource, amount, transaction)
                : handler.simulateExtract(resource, amount, transaction);
        return would >= amount;
    }

    /** Moves {@code amount} back at once through every side that takes some; returns how much went back. */
    private static <K> long putBack(PortKinds.Lane<K> lane, K resource, long amount, boolean insert,
            TransactionContext transaction) {
        long back = 0;
        for (Direction face : PortKinds.Lane.sides()) {
            KindStorage<K> handler = lane.face(face);
            if (handler != null && back < amount) {
                long left = amount - back;
                back += Math.clamp(insert
                        ? handler.insert(resource, left, transaction)
                        : handler.extract(resource, left, transaction), 0, left);
            }
        }
        return back;
    }

    private void record(PortKinds.Lane<?> lane, KindKey<?> key, long signed, byte side,
            TransactionContext transaction) {
        updateSnapshots(transaction);
        lanes.add(lane);
        keys.add(key);
        amounts.add(signed);
        sides.add(side);
        contexts.add(transaction);
    }

    /** What undos left over of {@code key}: more than 0 for the network to get, less than 0 to give; tests read it. */
    long stranded(KindKey<?> key) {
        return stranded.getLong(key);
    }

    boolean hasStranded() {
        return !stranded.isEmpty();
    }

    /**
     * Settles what undos left over with {@code network}, outside any transaction: stores what left the block into it
     * and takes what stayed in the block out of it, as far as it goes; the rest waits for the next look.
     */
    void settle(NetworkState network) {
        List<KindKey<?>> done = new ArrayList<>();
        for (Object2LongMap.Entry<KindKey<?>> entry : Object2LongMaps.fastIterable(stranded)) {
            KindKey<?> key = entry.getKey();
            long left = entry.getLongValue();
            long moved;
            try (Transaction root = Transaction.openRoot()) {
                moved = left > 0 ? network.insert(key, left, root) : -network.extract(key, -left, root);
                root.commit();
            }
            entry.setValue(left - moved);
            if (left == moved) {
                done.add(key);
            }
        }
        for (KindKey<?> key : done) {
            stranded.removeLong(key);
        }
    }

    @Override
    protected Integer createSnapshot() {
        return lanes.size();
    }

    @Override
    protected void revertToSnapshot(Integer mark) {
        for (int i = lanes.size() - 1; i >= mark; i--) {
            undo(lanes.get(i), keys.get(i), amounts.getLong(i), sides.getByte(i), contexts.get(i));
        }
        lanes.size(mark);
        keys.size(mark);
        amounts.size(mark);
        sides.size(mark);
        contexts.size(mark);
    }

    private <K> void undo(PortKinds.Lane<K> lane, KindKey<?> key, long signed, byte side,
            TransactionContext transaction) {
        long amount = Math.abs(signed);
        long back = 0;
        if (side != NO_SIDE) {
            try {
                KindStorage<K> handler = lane.face(Direction.from3DDataValue(side));
                K resource = lane.unwrap(key);
                // A handler without transactions changes at once and ignores the transaction it is given.
                if (handler != null) {
                    back = Math.clamp(signed < 0
                            ? handler.insert(resource, amount, transaction)
                            : handler.extract(resource, amount, transaction), 0, amount);
                }
            } catch (RuntimeException e) {
                LOGGER.error("Storage bus: undoing a move of {} x {} failed", amount, key, e);
            }
        }
        if (back < amount) {
            // A take that did not go back left the block: the network gets it. A store that did not come back stayed in
            // the block while its source got it back: the network gives it up.
            long left = amount - back;
            stranded.addTo(key, signed < 0 ? left : -left);
            LOGGER.error("Storage bus: rolled back a move of {} x {} {} the block, {} of it went back; the rest is"
                    + " settled with the network", amount, key, signed < 0 ? "out of" : "into", back);
        }
    }

    /** The moves stay done; a root opened from another journal's commit may have moved since, so only outside one. */
    @Override
    protected void onRootCommit(Integer originalState) {
        if (!isInTransaction()) {
            lanes.clear();
            keys.clear();
            amounts.clear();
            sides.clear();
            contexts.clear();
        }
    }
}
