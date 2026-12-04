package dev.silencebound.maxtech.storage.network;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.concurrent.CowSnapshot;
import dev.silencebound.maxtech.lib.resource.KeyRegistry;
import dev.silencebound.maxtech.storage.api.StorageContents;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Optional;
import java.util.function.IntPredicate;
import org.jspecify.annotations.Nullable;

/**
 * A network's storage index (PRD 7.2, Storage data model): every key interned to an int id with its total over all
 * providers, a copy-on-write snapshot of those totals for off-thread readers, and per key the providers that hold it
 * with their amounts, so inserting into an existing stack and extracting are lookups instead of walks over every
 * provider. All of it changes only through the providers' {@link StorageProvider.Listener}s, i.e. by committed amounts.
 *
 * <p>
 * Keys are {@link StoredKey}s (ADR-0017), interned once; an unknown resource is never indexed, so it is never listed
 * and never found to extract. A second map finds the id of the item or fluid key inside an interned stored key, so a
 * device that reads items and fluids off a foreign inventory finds the interned key without making a stored key per
 * lookup. Server thread only.
 */
final class StorageIndex implements StorageContents {
    /** Keys at 0 are released this often (ticks), so ids stay few without churning on items that come and go. */
    static final int RELEASE_INTERVAL = 200;
    /** Most keys {@link #appeared} holds before it starts over. */
    static final int APPEARED_LIMIT = 1024;
    /** Most stored keys {@link #storedKey(int, Object)} caches for keys not interned before it starts over. */
    private static final int FRESH_LIMIT = 256;

    private final KeyRegistry<StoredKey<?>> keys = new KeyRegistry<>(StorageIndex::base);
    /** The id of the item or fluid key inside an interned stored key. */
    private final Object2IntOpenHashMap<Object> payloadIds = new Object2IntOpenHashMap<>();
    /**
     * By id, the item or fluid key {@link #payloadIds} holds it under; the registry has cleared the key when it reports
     * a release.
     */
    private final ObjectArrayList<@Nullable Object> payloadById = new ObjectArrayList<>();
    /** Stored keys made for item and fluid keys not interned; cleared past {@link #FRESH_LIMIT}. */
    private final Object2ObjectOpenHashMap<Object, StoredKey<?>> fresh = new Object2ObjectOpenHashMap<>();
    private final CowSnapshot<Int2LongOpenHashMap> totals = CowSnapshot.int2Long();
    /**
     * Key id -> the providers holding it, highest extract priority first (ties in the order they came); each entry
     * knows its own amount.
     */
    private final Int2ObjectOpenHashMap<ObjectArrayList<Entry>> holders = new Int2ObjectOpenHashMap<>();
    /** Every provider in the index, highest insert priority first. */
    private final ObjectArrayList<Entry> providers = new ObjectArrayList<>();
    private @Nullable Snapshot snapshot;
    private final IntPredicate itemIds = this::isItem;
    private volatile @Nullable Snapshot published;
    /** Open terminals; usually empty, so a change costs one size check. */
    private final ObjectArrayList<ContentsWatcher> watchers = new ObjectArrayList<>();
    /** Key listeners by key; usually empty, so a change costs one empty check. */
    private final Object2ObjectOpenHashMap<StoredKey<?>, ObjectArrayList<KeyListener>> keyListeners = new Object2ObjectOpenHashMap<>();
    /** The network's observer (research), told about every change with its delta; set once by the network. */
    @Nullable
    NetworkObserver observer;
    /** The network this index belongs to, for {@link #contentHook}; set once by the network. */
    @Nullable
    NetworkState network;
    /** The quest hook ({@link NetworkState#hookContents}); null without one, so a change costs one null check. */
    static NetworkState.@Nullable ContentHook contentHook;
    /** Where overflow a provider destroyed goes (the network's recovery bin); set once by the network. */
    StorageProvider.@Nullable Listener voids;
    /** Views of this storage in other networks, told every committed change of a provider that is no view. */
    private final ObjectArrayList<StorageProvider.Listener> nativeListeners = new ObjectArrayList<>(0);
    /** Items and mB of fluid in the index, kept with every change (telemetry reads them). */
    private long itemTotal;
    private long fluidTotal;
    /**
     * Keys whose total went from 0 to above 0, in that order (B09 item 18): export ports with fuzzy, tag or mod entries
     * read what appeared since their last run instead of walking every key. Holds at most {@link #APPEARED_LIMIT}; when
     * full it is emptied, and a reader whose position fell behind {@link #appearedStart()} walks every key once.
     */
    private final ObjectArrayList<StoredKey<?>> appeared = new ObjectArrayList<>();
    /** The log position of {@code appeared}'s first key. */
    private long appearedBase;

    StorageIndex() {
        payloadIds.defaultReturnValue(-1);
        keys.onRelease(this::released);
    }

    private static Object base(StoredKey<?> key) {
        return StorageKeys.base(key);
    }

    /** One indexed provider, what the index was told it holds, and the listener it reports to. */
    final class Entry implements StorageProvider.Listener {
        final StorageProvider provider;
        /** The provider's priorities, read once when it joins; a change makes it leave and rejoin. */
        final int insertPriority;
        final int extractPriority;
        /** Whether the provider shows another network ({@link NetworkView}); left out of the native reads. */
        final boolean view;
        /** Key id -> amount, as reported; what is subtracted when the provider leaves. */
        final Int2LongOpenHashMap held = new Int2LongOpenHashMap();

        Entry(StorageProvider provider) {
            this.provider = provider;
            this.insertPriority = provider.priority();
            this.extractPriority = provider.extractPriority();
            this.view = provider instanceof NetworkView;
        }

        @Override
        public void changed(StoredKey<?> key, long delta) {
            apply(this, key, delta);
        }

        @Override
        public void voided(StoredKey<?> key, long amount) {
            StorageProvider.Listener sink = voids;
            if (sink != null) {
                sink.voided(key, amount);
            }
        }
    }

    /** Indexes {@code provider}'s contents and starts listening to it. */
    Entry add(StorageProvider provider) {
        Entry entry = new Entry(provider);
        int at = 0;
        while (at < providers.size() && providers.get(at).insertPriority >= entry.insertPriority) {
            at++;
        }
        providers.add(at, entry);
        provider.forEachStored((key, amount) -> apply(entry, key, amount));
        provider.setListener(entry);
        return entry;
    }

    /**
     * Stops listening to {@code entry}'s provider and takes what the index was told it holds out of the totals; the
     * provider is not asked again, so a provider that already lost its contents cannot leave a count behind.
     */
    void remove(Entry entry) {
        if (!providers.remove(entry)) {
            return;
        }
        entry.provider.setListener(null);
        int[] ids = entry.held.keySet().toIntArray();
        for (int id : ids) {
            StoredKey<?> key = keys.key(id);
            if (key != null) {
                apply(entry, key, -entry.held.get(id));
            }
        }
    }

    /** Every indexed provider, highest insert priority first; read-only. */
    ObjectArrayList<Entry> providers() {
        return providers;
    }

    /**
     * The providers holding the key with {@code id}, highest extract priority first; null when none does. Read-only.
     */
    @Nullable
    ObjectArrayList<Entry> holders(int id) {
        return holders.get(id);
    }

    void apply(Entry entry, StoredKey<?> key, long delta) {
        // Unknown resources are never moved, energy is for gauges and menu values only (ADR-0017).
        if (delta == 0 || key.isUnknown() || key.type() == ResourceTypes.ENERGY) {
            return;
        }
        int id = intern(key);
        StoredKey<?> found = keys.key(id);
        StoredKey<?> interned = found == null ? key : found;
        long total = keys.add(id, delta);
        if (total > 0 && total == delta) {
            if (appeared.size() >= APPEARED_LIMIT) {
                appearedBase += appeared.size();
                appeared.clear();
            }
            appeared.add(interned);
        }
        if (key.type() == ResourceTypes.FLUID) {
            fluidTotal += delta;
        } else if (key.type() == ResourceTypes.ITEM) {
            itemTotal += delta;
        }
        Int2LongOpenHashMap live = totals.write();
        if (total == 0) {
            live.remove(id);
        } else {
            live.put(id, total);
        }
        for (int i = 0; i < watchers.size(); i++) {
            watchers.get(i).changed(id, total);
        }
        if (observer != null) {
            observer.keyChanged(interned, total, delta);
        }
        NetworkState.ContentHook hook = contentHook;
        if (hook != null && network != null) {
            hook.changed(network, interned);
        }
        if (!keyListeners.isEmpty()) {
            ObjectArrayList<KeyListener> listening = keyListeners.get(interned);
            if (listening != null) {
                for (int i = 0; i < listening.size(); i++) {
                    listening.get(i).keyChanged(interned, total);
                }
            }
        }
        if (!entry.view) {
            for (int i = 0; i < nativeListeners.size(); i++) {
                nativeListeners.get(i).changed(key, delta);
            }
        }
        long before = entry.held.get(id);
        long after = before + delta;
        if (after <= 0) {
            entry.held.remove(id);
        } else {
            entry.held.put(id, after);
        }
        if (before <= 0 && after > 0) {
            ObjectArrayList<Entry> list = holders.get(id);
            if (list == null) {
                list = new ObjectArrayList<>(2);
                holders.put(id, list);
            }
            // Highest extract priority first; from the end, so equal priorities cost one comparison.
            int at = list.size();
            while (at > 0 && list.get(at - 1).extractPriority < entry.extractPriority) {
                at--;
            }
            list.add(at, entry);
        } else if (before > 0 && after <= 0) {
            ObjectArrayList<Entry> list = holders.get(id);
            if (list != null) {
                list.remove(entry);
                if (list.isEmpty()) {
                    holders.remove(id);
                }
            }
        }
    }

    /** Starts telling {@code listener} every committed change of a provider that is no view; once per listener. */
    @SuppressWarnings("ReferenceEquality") // a view's listener is one object
    void listenNative(StorageProvider.Listener listener) {
        for (int i = 0; i < nativeListeners.size(); i++) {
            if (nativeListeners.get(i) == listener) {
                return;
            }
        }
        nativeListeners.add(listener);
    }

    @SuppressWarnings("ReferenceEquality") // as in listenNative
    void unlistenNative(StorageProvider.Listener listener) {
        for (int i = nativeListeners.size() - 1; i >= 0; i--) {
            if (nativeListeners.get(i) == listener) {
                nativeListeners.remove(i);
            }
        }
    }

    /** How much of {@code key} the providers that are no view hold. O(holders of the key). */
    long nativeAmount(StoredKey<?> key) {
        return nativeAmount(keys.id(key));
    }

    /** {@link #nativeAmount(StoredKey)} by id; 0 for -1. */
    long nativeAmount(int id) {
        ObjectArrayList<Entry> list = id < 0 ? null : holders.get(id);
        if (list == null) {
            return 0;
        }
        long amount = 0;
        for (int i = 0; i < list.size(); i++) {
            Entry entry = list.get(i);
            if (!entry.view) {
                amount += entry.held.get(id);
            }
        }
        return amount;
    }

    /** Visits every key the providers that are no view hold, each once with its amount. Only when a view mounts. */
    void forEachNative(StorageProvider.Visitor visitor) {
        Int2LongOpenHashMap sums = new Int2LongOpenHashMap();
        for (int i = 0; i < providers.size(); i++) {
            Entry entry = providers.get(i);
            if (!entry.view) {
                for (Int2LongMap.Entry held : entry.held.int2LongEntrySet()) {
                    sums.addTo(held.getIntKey(), held.getLongValue());
                }
            }
        }
        for (Int2LongMap.Entry sum : sums.int2LongEntrySet()) {
            StoredKey<?> key = keys.key(sum.getIntKey());
            if (key != null && sum.getLongValue() > 0) {
                visitor.visit(key, sum.getLongValue());
            }
        }
    }

    private boolean isItem(int id) {
        StoredKey<?> key = keys.key(id);
        return key != null && key.type() == ResourceTypes.ITEM;
    }

    /** The item keys with the largest totals, see {@link NetworkState#topItems}. */
    int top(int[] ids, long[] counts) {
        return TopKeys.select(totals.read(), itemIds, ids, counts);
    }

    /** Items in every provider together. */
    long itemTotal() {
        return itemTotal;
    }

    /** mB of fluid in every provider together. */
    long fluidTotal() {
        return fluidTotal;
    }

    /** Starts telling {@code watcher} about every change of a total; adding one twice adds it once. */
    // Watchers are compared by identity: an open terminal is one object.
    @SuppressWarnings("ReferenceEquality")
    void watch(ContentsWatcher watcher) {
        for (int i = 0; i < watchers.size(); i++) {
            if (watchers.get(i) == watcher) {
                return;
            }
        }
        watchers.add(watcher);
    }

    @SuppressWarnings("ReferenceEquality") // as in watch
    void unwatch(ContentsWatcher watcher) {
        for (int i = watchers.size() - 1; i >= 0; i--) {
            if (watchers.get(i) == watcher) {
                watchers.remove(i);
            }
        }
    }

    /** Calls {@code listener} on every change of {@code key}'s total; see {@link KeyListener}. */
    void listen(StoredKey<?> key, KeyListener listener) {
        ObjectArrayList<KeyListener> listening = keyListeners.get(key);
        if (listening == null) {
            listening = new ObjectArrayList<>(1);
            keyListeners.put(key, listening);
        }
        listening.add(listener);
    }

    /** Removes one registration of {@code listener} for {@code key}. */
    @SuppressWarnings("ReferenceEquality") // listeners are compared by identity, as watchers are
    void unlisten(StoredKey<?> key, KeyListener listener) {
        ObjectArrayList<KeyListener> listening = keyListeners.get(key);
        if (listening == null) {
            return;
        }
        for (int i = listening.size() - 1; i >= 0; i--) {
            if (listening.get(i) == listener) {
                listening.remove(i);
                break;
            }
        }
        if (listening.isEmpty()) {
            keyListeners.remove(key);
        }
    }

    /** Keys with at least one listener; for tests. */
    int listenedKeys() {
        return keyListeners.size();
    }

    private void released(int id) {
        Object payload = payloadById.get(id);
        if (payload != null) {
            payloadIds.removeInt(payload);
            payloadById.set(id, null);
        }
        for (int i = 0; i < watchers.size(); i++) {
            watchers.get(i).released(id);
        }
    }

    /** The log position of the oldest key {@link #appeared(long)} still holds. */
    long appearedStart() {
        return appearedBase;
    }

    /** The log position the next key that appears will get. */
    long appearedEnd() {
        return appearedBase + appeared.size();
    }

    /** The key at log position {@code position}, between {@link #appearedStart()} and {@link #appearedEnd()}. */
    StoredKey<?> appeared(long position) {
        return appeared.get((int) (position - appearedBase));
    }

    /** Releases keys whose total is 0; on a cadence, see {@link #RELEASE_INTERVAL}. */
    void releaseUnused() {
        keys.releaseUnused();
    }

    /** Interns {@code key}, and the item or fluid key inside it for {@link #payloadId}. */
    private int intern(StoredKey<?> key) {
        int id = keys.intern(key);
        // Grown for every id, so a released id of any kind finds its slot.
        if (payloadById.size() <= id) {
            payloadById.size(id + 1);
        }
        if (StorageKeys.movable(key) && payloadIds.getInt(key.key()) < 0) {
            payloadIds.put(key.key(), id);
            payloadById.set(id, key.key());
        }
        return id;
    }

    /** The id {@code key} is interned to, even at a total of 0 until it is released; -1 when it is not interned. */
    int rawId(StoredKey<?> key) {
        return keys.id(key);
    }

    /**
     * {@link #rawId(StoredKey)} for the item or fluid key ({@code ItemKey}, {@code FluidKey}) inside a stored key; one
     * map lookup, no allocation; -1 for any other object.
     */
    int payloadId(Object key) {
        return payloadIds.getInt(key);
    }

    /**
     * The stored key of the item or fluid key {@code key}, whose id {@link #payloadId(Object)} gave as {@code id}: the
     * interned one, or for a key not interned (-1) one from a small cache, so repeated tries of a key the network holds
     * none of allocate nothing. A cached key that gets stored is the one interned, so the cache never hands out a
     * second instance for long. Throws for a key that is no item or fluid key.
     */
    StoredKey<?> storedKey(int id, Object key) {
        StoredKey<?> interned = keys.key(id);
        if (interned != null) {
            return interned;
        }
        StoredKey<?> cached = fresh.get(key);
        if (cached == null) {
            if (fresh.size() >= FRESH_LIMIT) {
                fresh.clear();
            }
            cached = StorageKeys.wrap(key);
            fresh.put(key, cached);
        }
        return cached;
    }

    /** How much of {@code key} every provider together holds; 0 for a key not indexed. */
    @Override
    public long amount(StoredKey<?> key) {
        return keys.total(keys.id(key));
    }

    @Override
    public int keyId(StoredKey<?> key) {
        int id = keys.id(key);
        return id >= 0 && keys.total(id) > 0 ? id : -1;
    }

    @Override
    public Optional<StoredKey<?>> storedKey(int id) {
        return Optional.ofNullable(keys.key(id));
    }

    /** The stored key with {@code id}; {@code null} for an id not in use. Allocation-free. */
    @Nullable
    StoredKey<?> keyAt(int id) {
        return keys.key(id);
    }

    // The deprecated stack key methods look the item or fluid key up without making a stored key.
    @Deprecated
    @Override
    public long amount(StackKey key) {
        return keys.total(payloadIds.getInt(key));
    }

    @Deprecated
    @Override
    public int keyId(StackKey key) {
        int id = payloadIds.getInt(key);
        return id >= 0 && keys.total(id) > 0 ? id : -1;
    }

    @Deprecated
    @Override
    public @Nullable StackKey key(int id) {
        StoredKey<?> key = keys.key(id);
        return key != null && key.key() instanceof StackKey stack ? stack : null;
    }

    @Override
    public long amount(int id) {
        return keys.total(id);
    }

    @Override
    public int size() {
        return totals.read().size();
    }

    @Override
    public long generation() {
        return totals.generation();
    }

    @Override
    public Snapshot snapshot() {
        CowSnapshot.Snapshot<Int2LongOpenHashMap> taken = totals.snapshot();
        Snapshot current = snapshot;
        if (current == null || current.generation() != taken.generation()) {
            current = new Snapshot(taken.generation(), Int2LongMaps.unmodifiable(taken.value()));
            snapshot = current;
            published = current;
        }
        return current;
    }

    @Override
    public Optional<Snapshot> latestSnapshot() {
        return Optional.ofNullable(published);
    }
}
