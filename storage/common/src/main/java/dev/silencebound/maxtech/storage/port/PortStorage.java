package dev.silencebound.maxtech.storage.port;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirectJournal;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.NetworkView;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageProvider;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
// PLATFORM-LEAK: a storage bus moves through the mounted inventory's NeoForge transfer handlers inside the caller's
// transaction (PRD 7.2: every move is a transaction against the real handler).
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * A port in storage mode as one {@link StorageProvider} of its network (B09 item 8, AE2's storage bus): the inventory
 * or tank the port faces, read through and never copied.
 *
 * <ul>
 * <li><b>Store and take</b> go straight to the mounted handler inside the caller's transaction, so the handler's own
 * journal rolls them back with everything else; this provider only logs what moved and tells the network on the root
 * commit, with exactly those amounts. Nothing moves faster or slower than network access: the port's rate does not
 * apply. Other kinds (Mekanism's chemicals) go through the port's lanes ({@link PortResources}): a handler without
 * transactions that simulates moves at once and is undone through a side that allows it if the transaction rolls back
 * ({@link BusMoves}); one that only executes is neither shown nor moved.</li>
 * <li><b>Takes</b> are capped by what the network was told the inventory holds, so the index never goes below zero; an
 * inventory emptied behind the network's back (a hopper) gives only what is really there, and the next look corrects
 * the index.</li>
 * <li><b>Contents</b> are what the last look ({@link #refresh}) saw, filtered by the port's filter; the port looks
 * again on its own cadence ({@link BusCadence}) and soon after every committed move, and reports only the
 * difference.</li>
 * </ul>
 * It is a {@link NetworkView}, so the network's native reads (what a subnet or a bridge to another mod sees) leave it
 * out, like a bridge. A move that comes back into the same port while it is moving (a loop that slipped past the port's
 * check) moves nothing. Server thread only.
 */
public final class PortStorage extends SnapshotJournal<Integer> implements NetworkView, StorageProvider {
    private static final byte INSERT = 0;
    private static final byte EXTRACT = 1;

    /** What the provider needs from its port. */
    interface Host {
        /** The mounted item handler, or null when there is none or the port may not use it now. */
        @Nullable
        ResourceHandler<ItemResource> items();

        /** The mounted fluid handler, or null when there is none or the port may not use it now. */
        @Nullable
        ResourceHandler<FluidResource> fluids();

        /**
         * The port's lanes for the other bridged kinds (chemicals, say); a lane's handler is null while there is none.
         */
        PortResources kinds();

        /** Whether stores and takes may run now: the port is there, on, mounted and not refused. */
        boolean usable();

        BusAccess access();

        PortFilter filter();

        /** The port's insert priority; read when the network indexes the provider. */
        int priority();

        /** The port's extract priority; read when the network indexes the provider. */
        int extractPriority();

        /** The Storage network whose device the port faces, for loop checks; null for a plain inventory. */
        @Nullable
        NetworkState mountedNetwork();

        /** A rolled-back move left something stranded: the port saves. Called inside a transaction's close. */
        void strandedChanged();

        /** A move committed: look at the inventory again soon. Called inside the transaction's close; cheap only. */
        void moved();
    }

    private final Host host;
    /** 1.21.1: the moves on handlers without transactions, undone when their transaction rolls back. */
    private final LegacyDirectJournal direct = new LegacyDirectJournal();
    /** The moves on handlers of other kinds without transactions, undone when their transaction rolls back. */
    private final BusMoves kindMoves;
    /** What the network was told the inventory holds: the last look, changed since by committed moves. */
    private Object2LongOpenHashMap<StoredKey<?>> seen = new Object2LongOpenHashMap<>();
    /**
     * The stored key of each item or fluid key a look found, so a look builds only an item or fluid key for a resource
     * it saw before; keys the last look no longer found leave it.
     */
    private final Object2ObjectOpenHashMap<Object, StoredKey<?>> kinds = new Object2ObjectOpenHashMap<>();
    /** The next look, swapped with {@link #seen}. */
    private Object2LongOpenHashMap<StoredKey<?>> fresh = new Object2LongOpenHashMap<>();
    /** The moves of the open transactions, oldest first; a snapshot is the log's size. */
    private final ByteArrayList logKinds = new ByteArrayList();
    private final ObjectArrayList<StoredKey<?>> logKeys = new ObjectArrayList<>();
    private final LongArrayList logAmounts = new LongArrayList();
    /** Per key, what the open transactions took; kept with the log so the cap is O(1). */
    private final Object2LongOpenHashMap<StoredKey<?>> logExtracts = new Object2LongOpenHashMap<>();
    private @Nullable Listener listener;
    /** Whether the last look showed the contents to the network (read access, mounted, usable). */
    private boolean visible;
    /** Set while a move runs in the handler, so a move coming back through a loop does nothing. */
    private boolean busy;

    PortStorage(Host host) {
        this.host = host;
        this.kindMoves = new BusMoves(host::strandedChanged);
    }

    // --- StorageProvider -----------------------------------------------------------------------------------------

    @Override
    public long insert(StoredKey<?> key, long amount, TransactionContext transaction) {
        checkAmount(amount);
        if (amount == 0 || busy || !host.access().writes() || !host.filter().acceptsKey(key) || !host.usable()) {
            return 0;
        }
        int ask = (int) Math.min(amount, Integer.MAX_VALUE);
        long moved;
        busy = true;
        try {
            if (key.key() instanceof ItemKey item) {
                ResourceHandler<ItemResource> handler = host.items();
                moved = handler == null
                        ? 0
                        : PortDirectMoves.busInsert(direct, handler, StackKeys.toResource(item), ask, transaction);
            } else if (key.key() instanceof FluidKey fluid) {
                ResourceHandler<FluidResource> handler = host.fluids();
                moved = handler == null
                        ? 0
                        : PortDirectMoves.busInsert(direct, handler, StackKeys.toResource(fluid), ask, transaction);
            } else {
                PortResources.Lane<?> lane = host.kinds().lane(key.type());
                moved = lane == null ? 0 : insertKind(lane, key, ask, transaction);
            }
        } finally {
            busy = false;
        }
        if (moved > 0) {
            updateSnapshots(transaction);
            log(INSERT, key, moved);
        }
        return moved;
    }

    @Override
    public long extract(StoredKey<?> key, long amount, TransactionContext transaction) {
        checkAmount(amount);
        if (amount == 0 || busy || !visible || !host.access().reads() || !host.filter().acceptsKey(key)
                || !host.usable()) {
            return 0;
        }
        // Never more than the network was told: a stale look only makes the take smaller until the next one.
        long wanted = Math.min(amount, seen.getLong(key) - logExtracts.getLong(key));
        if (wanted <= 0) {
            return 0;
        }
        int ask = (int) Math.min(wanted, Integer.MAX_VALUE);
        long moved;
        busy = true;
        try {
            if (key.key() instanceof ItemKey item) {
                ResourceHandler<ItemResource> handler = host.items();
                moved = handler == null
                        ? 0
                        : PortDirectMoves.busExtract(direct, handler, StackKeys.toResource(item), ask, transaction);
            } else if (key.key() instanceof FluidKey fluid) {
                ResourceHandler<FluidResource> handler = host.fluids();
                moved = handler == null
                        ? 0
                        : PortDirectMoves.busExtract(direct, handler, StackKeys.toResource(fluid), ask, transaction);
            } else {
                PortResources.Lane<?> lane = host.kinds().lane(key.type());
                moved = lane == null ? 0 : extractKind(lane, key, ask, transaction);
            }
        } finally {
            busy = false;
        }
        moved = Math.clamp(moved, 0, ask);
        if (moved > 0) {
            updateSnapshots(transaction);
            log(EXTRACT, key, moved);
        }
        return moved;
    }

    /**
     * A store of another kind: straight into a transactional handler; into one that simulates at once, credited with
     * what moved and undone through a side that allows it on a rollback ({@link BusMoves}); a handler that only
     * executes is refused, since the bus cannot check first which of its sides could undo a move.
     */
    private <K> long insertKind(PortResources.Lane<K> lane, StoredKey<?> key, long amount,
            TransactionContext transaction) {
        ResourceStorage<K> handler = lane.find();
        if (handler == null) {
            return 0;
        }
        if (handler.transactional()) {
            return handler.insert(lane.unwrap(key), amount, transaction);
        }
        return handler.simulates() ? kindMoves.store(lane, handler, key, amount, transaction) : 0;
    }

    /** A take of another kind; like {@link #insertKind}. */
    private <K> long extractKind(PortResources.Lane<K> lane, StoredKey<?> key, long amount,
            TransactionContext transaction) {
        ResourceStorage<K> handler = lane.find();
        if (handler == null) {
            return 0;
        }
        if (handler.transactional()) {
            return handler.extract(lane.unwrap(key), amount, transaction);
        }
        return handler.simulates() ? kindMoves.take(lane, handler, key, amount, transaction) : 0;
    }

    /** What rolled-back moves of {@code key} left to settle with the network ({@link BusMoves}); tests read it. */
    public long stranded(StoredKey<?> key) {
        return kindMoves.stranded(key);
    }

    /** Whether what is stranded changed since the last call. */
    boolean takeStrandedChanged() {
        return kindMoves.takeStrandedChanged();
    }

    /** What is stranded, for the port's save. */
    List<BusStranded> strandedEntries() {
        return kindMoves.strandedEntries();
    }

    void loadStranded(List<BusStranded> entries) {
        kindMoves.loadStranded(entries);
    }

    /** Whether anything is stranded. */
    boolean hasStranded() {
        return kindMoves.hasStranded();
    }

    /** Settles what rolled-back moves left over with {@code network}; outside any transaction. */
    void settle(NetworkState network) {
        if (kindMoves.hasStranded()) {
            kindMoves.settle(network);
        }
    }

    @Override
    public long amount(StoredKey<?> key) {
        return seen.getLong(key);
    }

    @Override
    public void forEachStored(Visitor visitor) {
        for (Object2LongMap.Entry<StoredKey<?>> entry : Object2LongMaps.fastIterable(seen)) {
            visitor.visit(entry.getKey(), entry.getLongValue());
        }
    }

    @Override
    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    @Override
    public int priority() {
        return host.priority();
    }

    @Override
    public int extractPriority() {
        return host.extractPriority();
    }

    /** The Storage network the port mounts through another network's device, so loops through it can be found. */
    @Override
    public @Nullable NetworkState reaches() {
        return host.mountedNetwork();
    }

    private static void checkAmount(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Negative amount " + amount);
        }
    }

    private void log(byte kind, StoredKey<?> key, long amount) {
        logKinds.add(kind);
        logKeys.add(key);
        logAmounts.add(amount);
        if (kind == EXTRACT) {
            logExtracts.addTo(key, amount);
        }
    }

    private void truncate(int size) {
        if (size == 0) {
            logExtracts.clear();
        } else {
            for (int i = logKeys.size() - 1; i >= size; i--) {
                if (logKinds.getByte(i) == EXTRACT) {
                    StoredKey<?> key = logKeys.get(i);
                    long amount = logAmounts.getLong(i);
                    if (logExtracts.addTo(key, -amount) - amount <= 0) {
                        logExtracts.removeLong(key);
                    }
                }
            }
        }
        logKinds.size(size);
        logKeys.size(size);
        logAmounts.size(size);
    }

    private void addSeen(StoredKey<?> key, long delta) {
        if (seen.addTo(key, delta) + delta <= 0) {
            seen.removeLong(key);
        }
    }

    // --- Transactions --------------------------------------------------------------------------------------------

    @Override
    protected Integer createSnapshot() {
        return logKeys.size();
    }

    /** The handler rolls its own contents back; only the log's entries after {@code mark} go. */
    @Override
    protected void revertToSnapshot(Integer mark) {
        if (logKeys.size() > mark) {
            // A rolled-back move of another kind may leave something to settle (BusMoves): look again soon.
            host.moved();
        }
        truncate(mark);
    }

    /**
     * The moves are final: while the contents are shown, the network hears of each with the amount that moved, and
     * {@link #seen} follows; a store into a write-only inventory leaves the network's view (it is not shown).
     */
    @Override
    protected void onRootCommit(Integer originalState) {
        int size = logKeys.size();
        if (size == 0) {
            return;
        }
        if (visible) {
            Listener current = listener;
            for (int i = 0; i < size; i++) {
                StoredKey<?> key = logKeys.get(i);
                long delta = logKinds.getByte(i) == INSERT ? logAmounts.getLong(i) : -logAmounts.getLong(i);
                addSeen(key, delta);
                if (current != null) {
                    current.changed(key, delta);
                }
            }
        }
        truncate(0);
        host.moved();
    }

    // --- Looks ---------------------------------------------------------------------------------------------------

    /** Whether no open transaction has moves through this provider; a look waits for that. */
    boolean idle() {
        return logKeys.isEmpty();
    }

    /** Whether the last look showed the contents to the network. */
    boolean visible() {
        return visible;
    }

    /**
     * Looks at {@code items} and {@code fluids} (either may be null) and reports the difference to the last look: what
     * the filter accepts is shown, the rest is not. With both null, or {@code show} false, shows nothing (the inventory
     * is gone, unloaded, refused, write-only, or the port is off). Call only when {@link #idle}, outside any
     * transaction. Returns whether what is shown changed. Allocates only for keys it has not seen before.
     */
    boolean refresh(@Nullable ResourceHandler<ItemResource> items, @Nullable ResourceHandler<FluidResource> fluids,
            boolean show) {
        return refresh(items, fluids, null, show);
    }

    /**
     * {@link #refresh(ResourceHandler, ResourceHandler, boolean)} with the lanes of the other kinds ({@code lanes}).
     */
    boolean refresh(@Nullable ResourceHandler<ItemResource> items, @Nullable ResourceHandler<FluidResource> fluids,
            @Nullable PortResources lanes, boolean show) {
        fresh.clear();
        if (show) {
            PortFilter filter = host.filter();
            if (items != null) {
                collect(items, filter);
            }
            if (fluids != null) {
                collect(fluids, filter);
            }
            for (int i = 0; lanes != null && i < lanes.size(); i++) {
                collect(lanes.lane(i), filter);
            }
        }
        visible = show;
        boolean changed = false;
        Listener current = listener;
        for (Object2LongMap.Entry<StoredKey<?>> entry : Object2LongMaps.fastIterable(fresh)) {
            long delta = entry.getLongValue() - seen.getLong(entry.getKey());
            if (delta != 0) {
                changed = true;
                if (current != null) {
                    current.changed(entry.getKey(), delta);
                }
            }
        }
        for (Object2LongMap.Entry<StoredKey<?>> entry : Object2LongMaps.fastIterable(seen)) {
            if (!fresh.containsKey(entry.getKey())) {
                kinds.remove(entry.getKey().key());
                changed = true;
                if (current != null) {
                    current.changed(entry.getKey(), -entry.getLongValue());
                }
            }
        }
        Object2LongOpenHashMap<StoredKey<?>> last = seen;
        seen = fresh;
        fresh = last;
        return changed;
    }

    private <T extends Resource> void collect(ResourceHandler<T> handler, PortFilter filter) {
        int size = handler.size();
        for (int index = 0; index < size; index++) {
            T resource = handler.getResource(index);
            if (resource.isEmpty()) {
                continue;
            }
            long amount = handler.getAmountAsLong(index);
            if (amount > 0 && filter.accepts(resource)) {
                Object stack = StackKeys.of(resource);
                StoredKey<?> key = kinds.get(stack);
                if (key == null) {
                    key = StorageKeys.wrap(stack);
                    kinds.put(stack, key);
                }
                fresh.addTo(key, amount);
            }
        }
    }

    /** The contents of a lane's handler; one that only executes shows nothing, since the bus refuses its moves. */
    private <K> void collect(PortResources.Lane<K> lane, PortFilter filter) {
        ResourceStorage<K> handler = lane.find();
        if (handler == null || !handler.simulates()) {
            return;
        }
        int size = handler.size();
        for (int index = 0; index < size; index++) {
            K resource = handler.resourceAt(index);
            long amount = resource == null ? 0 : handler.amountAt(index);
            if (resource == null || amount <= 0) {
                continue;
            }
            StoredKey<K> key = lane.wrap(resource);
            if (filter.acceptsKey(key)) {
                fresh.addTo(key, amount);
            }
        }
    }

    /**
     * Forgets the contents without telling anyone; for a port leaving storage mode, after the network dropped the
     * provider (it already took off what it was told).
     */
    void forget() {
        seen.clear();
        kinds.clear();
        visible = false;
    }

    /**
     * A cheap mark of {@code handler}'s contents: every index's resource and amount mixed into one number, so a look
     * that finds the same mark can skip building the contents. A resource counts by its item or fluid and its component
     * patch, not by {@code Resource.hashCode}, which hashes the whole component map (the item's defaults too) and made
     * idle looks about twice as dear (perf_storage_idle_buses). Allocates nothing of its own.
     */
    static <T extends Resource> long fingerprint(@Nullable ResourceHandler<T> handler, long seed) {
        if (handler == null) {
            return seed * 31;
        }
        long hash = seed ^ handler.size();
        int size = handler.size();
        for (int index = 0; index < size; index++) {
            T resource = handler.getResource(index);
            if (resource.isEmpty()) {
                hash = mix(hash, 0);
                continue;
            }
            hash = mix(hash, kindHash(resource));
            hash = mix(hash, handler.getAmountAsLong(index));
        }
        return hash;
    }

    /**
     * {@link #fingerprint(ResourceHandler, long)} over every lane's handler: each index's key (by its own hash) and
     * amount. Allocates nothing of its own.
     */
    static long fingerprint(PortResources lanes, long seed) {
        long hash = seed;
        for (int i = 0; i < lanes.size(); i++) {
            hash = fingerprint(lanes.lane(i).find(), hash);
        }
        return hash;
    }

    private static <K> long fingerprint(@Nullable ResourceStorage<K> handler, long seed) {
        if (handler == null) {
            return seed * 31;
        }
        int size = handler.size();
        long hash = mix(seed, handler.simulates() ? size : -size);
        for (int index = 0; index < size; index++) {
            K resource = handler.resourceAt(index);
            if (resource == null) {
                hash = mix(hash, 0);
                continue;
            }
            hash = mix(hash, resource.hashCode());
            hash = mix(hash, handler.amountAt(index));
        }
        return hash;
    }

    /** The resource's item or fluid (identity) and component patch; an unknown resource type by its own hash. */
    private static int kindHash(Resource resource) {
        if (resource instanceof ItemResource item) {
            return 31 * System.identityHashCode(item.getItem()) + item.getComponentsPatch().hashCode();
        }
        if (resource instanceof FluidResource fluid) {
            return 31 * System.identityHashCode(fluid.getFluid()) + fluid.getComponentsPatch().hashCode();
        }
        return resource.hashCode();
    }

    /** One step of a 64-bit mix (the finaliser of SplitMix64 over the running value and the next one). */
    static long mix(long hash, long value) {
        long z = hash * 0x9E3779B97F4A7C15L + value;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The amount of {@code key} the network was told about; tests read it. */
    public long shown(StoredKey<?> key) {
        return seen.getLong(key);
    }

}
