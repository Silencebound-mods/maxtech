package dev.silencebound.maxtech.storage.port;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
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
    static final byte NO_SIDE = -1;

    /** Each move: its lane, key, signed amount (more than 0 stored into the block, less taken) and undo side. */
    private final ObjectArrayList<PortResources.Lane<?>> lanes = new ObjectArrayList<>();
    private final ObjectArrayList<StoredKey<?>> keys = new ObjectArrayList<>();
    private final LongArrayList amounts = new LongArrayList();
    private final ByteArrayList sides = new ByteArrayList();
    /** The transaction each move ran in; a handler without transactions ignores it, but its methods take one. */
    private final ObjectArrayList<TransactionContext> contexts = new ObjectArrayList<>();
    /** What undos left over, to settle with the network: more than 0 to store into it, less than 0 to take. */
    private final Object2LongOpenHashMap<StoredKey<?>> stranded = new Object2LongOpenHashMap<>();
    /** Whether {@link #stranded} changed since the port last saved. */
    private boolean strandedChanged;
    /** Tells the port that what is stranded changed, so it saves; cheap, called inside a transaction's close. */
    private final Runnable onStranded;

    BusMoves(Runnable onStranded) {
        this.onStranded = onStranded;
    }

    /**
     * Takes up to {@code amount} of {@code key} out of {@code handler}, the bus side's handler; returns what moved.
     * Takes nothing unless a side that could put it back is known first ({@link #undoSide}).
     */
    <K> long take(PortResources.Lane<K> lane, ResourceStorage<K> handler, StoredKey<?> key, long amount,
            TransactionContext transaction) {
        return move(lane, handler, key, amount, false, transaction);
    }

    /** Stores up to {@code amount} of {@code key} into {@code handler}; like {@link #take}. */
    <K> long store(PortResources.Lane<K> lane, ResourceStorage<K> handler, StoredKey<?> key, long amount,
            TransactionContext transaction) {
        return move(lane, handler, key, amount, true, transaction);
    }

    private <K> long move(PortResources.Lane<K> lane, ResourceStorage<K> handler, StoredKey<?> key, long amount,
            boolean store, TransactionContext transaction) {
        lane.refusalsFor(handler);
        if (amount <= 0) {
            return 0;
        }
        K resource = lane.unwrap(key);
        // A take is undone by storing back, a store by taking back.
        byte side = undoSide(lane, resource, !store, transaction);
        if (side == NO_SIDE) {
            return 0;
        }
        long moved = Math.clamp(
                store ? handler.insert(resource, amount, transaction) : handler.extract(resource, amount, transaction),
                0, amount);
        if (moved <= 0) {
            return 0;
        }
        if (!reverses(lane.face(Direction.from3DDataValue(side)), resource, moved, !store, transaction)) {
            // The side no longer undoes all of it (the block changed in between): put back what goes back now and
            // forget the side; what stays has really moved and is credited, without an undo.
            lane.forgetUndoSide(resource, !store);
            lane.forgetFaces();
            long kept = moved - putBack(lane, resource, moved, !store, transaction);
            LOGGER.warn("Storage bus: no side of {} undoes a move of {} x {} any more; {} kept", handler, moved, key,
                    kept);
            if (kept > 0) {
                record(lane, key, store ? kept : -kept, NO_SIDE, transaction);
            }
            return kept;
        }
        record(lane, key, store ? moved : -moved, side, transaction);
        return moved;
    }

    /**
     * Before a move: the side, the bus's own first, that could undo it by storing back ({@code insert}) or taking back
     * {@code resource}: from the block's configuration where the bridge reads it (Mekanism's side configuration),
     * whatever the block holds; else as the lane remembers it for this handler and a simulation of one unit confirms,
     * else as one simulation of one unit per side finds it now. {@link #NO_SIDE} when none does, and the move is
     * refused; without a configuration, a block holding none of the resource (for a store) or full of it (for a take)
     * shows no side until one was found once. Nothing is moved to find out.
     */
    private static <K> byte undoSide(PortResources.Lane<K> lane, K resource, boolean insert,
            TransactionContext transaction) {
        int faces = lane.faces(insert);
        if (faces != -1) {
            // The block's configuration says which faces work that way, whatever it holds now.
            if ((faces & (1 << lane.side.get3DDataValue())) != 0) {
                return (byte) lane.side.get3DDataValue();
            }
            for (Direction face : PortResources.Lane.sides()) {
                if ((faces & (1 << face.get3DDataValue())) != 0) {
                    return (byte) face.get3DDataValue();
                }
            }
            return NO_SIDE;
        }
        byte known = lane.undoSide(resource, insert);
        if (known != NO_SIDE) {
            // Checked again: the side may have changed since it was found.
            if (reverses(lane.face(Direction.from3DDataValue(known)), resource, 1, insert, transaction)) {
                return known;
            }
            lane.forgetUndoSide(resource, insert);
        }
        byte found = NO_SIDE;
        if (reverses(lane.find(), resource, 1, insert, transaction)) {
            found = (byte) lane.side.get3DDataValue();
        } else {
            for (Direction face : PortResources.Lane.sides()) {
                if (face != lane.side && reverses(lane.face(face), resource, 1, insert, transaction)) {
                    found = (byte) face.get3DDataValue();
                    break;
                }
            }
        }
        if (found != NO_SIDE) {
            lane.rememberUndoSide(resource, insert, found);
        }
        return found;
    }

    private static <K> boolean reverses(@Nullable ResourceStorage<K> handler, K resource, long amount, boolean insert,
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
    private static <K> long putBack(PortResources.Lane<K> lane, K resource, long amount, boolean insert,
            TransactionContext transaction) {
        long back = 0;
        for (Direction face : PortResources.Lane.sides()) {
            ResourceStorage<K> handler = lane.face(face);
            if (handler != null && back < amount) {
                long left = amount - back;
                back += Math.clamp(insert
                        ? handler.insert(resource, left, transaction)
                        : handler.extract(resource, left, transaction), 0, left);
            }
        }
        return back;
    }

    private void record(PortResources.Lane<?> lane, StoredKey<?> key, long signed, byte side,
            TransactionContext transaction) {
        updateSnapshots(transaction);
        lanes.add(lane);
        keys.add(key);
        amounts.add(signed);
        sides.add(side);
        contexts.add(transaction);
    }

    /** What undos left over of {@code key}: more than 0 for the network to get, less than 0 to give; tests read it. */
    long stranded(StoredKey<?> key) {
        return stranded.getLong(key);
    }

    /** Whether what is stranded changed since the last call; the port saves then. */
    boolean takeStrandedChanged() {
        boolean changed = strandedChanged;
        strandedChanged = false;
        return changed;
    }

    /** What is stranded, for the port's save; allocates. */
    List<BusStranded> strandedEntries() {
        List<BusStranded> out = new ArrayList<>();
        for (Object2LongMap.Entry<StoredKey<?>> entry : Object2LongMaps.fastIterable(stranded)) {
            out.add(new BusStranded(entry.getKey(), entry.getLongValue()));
        }
        return out;
    }

    /** Replaces what is stranded with what a save held. */
    void loadStranded(List<BusStranded> entries) {
        stranded.clear();
        for (BusStranded entry : entries) {
            if (entry.amount() != 0) {
                stranded.addTo(entry.key(), entry.amount());
            }
        }
    }

    boolean hasStranded() {
        return !stranded.isEmpty();
    }

    /**
     * Settles what undos left over with {@code network}, outside any transaction: stores what left the block into it
     * and takes what stayed in the block out of it, as far as it goes; the rest waits for the next look.
     */
    void settle(NetworkState network) {
        List<StoredKey<?>> done = new ArrayList<>();
        for (Object2LongMap.Entry<StoredKey<?>> entry : Object2LongMaps.fastIterable(stranded)) {
            StoredKey<?> key = entry.getKey();
            long left = entry.getLongValue();
            long moved;
            try (Transaction root = Transaction.openRoot()) {
                moved = left > 0 ? network.insert(key, left, root) : -network.extract(key, -left, root);
                root.commit();
            }
            if (moved != 0) {
                strandedChanged = true;
            }
            entry.setValue(left - moved);
            if (left == moved) {
                done.add(key);
            }
        }
        for (StoredKey<?> key : done) {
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

    private <K> void undo(PortResources.Lane<K> lane, StoredKey<?> key, long signed, byte side,
            TransactionContext transaction) {
        long amount = Math.abs(signed);
        long back = 0;
        if (side != NO_SIDE) {
            try {
                ResourceStorage<K> handler = lane.face(Direction.from3DDataValue(side));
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
            // The block's configuration may have changed: read it again before the next move.
            lane.forgetFaces();
            // A take that did not go back left the block: the network gets it. A store that did not come back stayed in
            // the block while its source got it back: the network gives it up.
            long left = amount - back;
            stranded.addTo(key, signed < 0 ? left : -left);
            strandedChanged = true;
            onStranded.run();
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
