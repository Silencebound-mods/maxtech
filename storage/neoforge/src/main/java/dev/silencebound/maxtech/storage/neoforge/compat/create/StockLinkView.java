package dev.silencebound.maxtech.storage.neoforge.compat.create;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.TransferPreconditions;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.storage.api.StorageContents;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The whole network as one item inventory, for a Create packager in front of a stock link: one slot per item the
 * network holds, with its live total (capped at {@link Integer#MAX_VALUE}, read from the network's index on each call),
 * so Create's stock summary counts what the network counts. Every insert or extract is one operation through the link's
 * own {@link StorageTransfer} inside the caller's transaction and returns only what moved; the slots are a view, never
 * the source of truth.
 *
 * <p>
 * Which item each slot shows is rebuilt when read after the network's contents changed, at most once a game tick, so a
 * slot names the same item for the rest of the tick: Create simulates an extract from a slot and then extracts from the
 * same slot without checking the result, and a slot that changed its item in between would hand over the wrong item.
 * Server thread only; calls from other threads see and move nothing. Nothing ticks. A rebuild walks the network's
 * totals without allocating: the arrays only grow, and each item's {@link ItemResource} is cached by key.
 */
public final class StockLinkView implements ResourceHandler<ItemResource> {
    private static final int INITIAL_SLOTS = 64;

    private final DeviceLink link;
    private final Supplier<@Nullable Level> level;
    private final BooleanSupplier removed;
    private ItemKey[] keys = new ItemKey[INITIAL_SLOTS];
    private ItemResource[] resources = new ItemResource[INITIAL_SLOTS];
    /** Each shown key's resource, kept across rebuilds; cleared when it holds far more keys than the view shows. */
    private final Object2ObjectOpenHashMap<ItemKey, ItemResource> resourceCache = new Object2ObjectOpenHashMap<>();
    private int filled;
    private @Nullable NetworkState builtFor;
    private long builtGeneration = -1;
    // Far in the past, so the first read builds.
    private long builtAt = Long.MIN_VALUE;
    private ItemResource lastResource = ItemResource.EMPTY;
    private @Nullable ItemKey lastKey;

    /**
     * @param link
     *            the stock link's device link, whose network the view shows and moves through
     * @param removed
     *            whether the stock link is gone
     */
    public StockLinkView(DeviceLink link, Supplier<@Nullable Level> level, BooleanSupplier removed) {
        this.link = link;
        this.level = level;
        this.removed = removed;
        Arrays.fill(resources, ItemResource.EMPTY);
    }

    /** The network the view works with, or null when the link is gone, client side, or in no network. */
    private @Nullable NetworkState network() {
        if (removed.getAsBoolean() || !(level.get() instanceof ServerLevel)) {
            return null;
        }
        return link.network();
    }

    private boolean onServerThread() {
        return level.get() instanceof ServerLevel server && server.getServer().isSameThread();
    }

    /** Rebuilds the slots when the network or its contents changed since they were built, at most once a tick. */
    private void refresh() {
        NetworkState network = network();
        Level current = level.get();
        long now = current == null ? 0 : current.getGameTime();
        if (network == null) {
            if (filled > 0 || builtFor != null) {
                clear();
                builtFor = null;
            }
            return;
        }
        if (now == builtAt) {
            return;
        }
        StorageContents contents = network.contents();
        long generation = contents.generation();
        if (network == builtFor && generation == builtGeneration) {
            return;
        }
        builtAt = now;
        builtFor = network;
        builtGeneration = generation;
        clear();
        Int2LongMap totals = contents.snapshot().totals();
        if (resourceCache.size() > 2 * totals.size() + INITIAL_SLOTS) {
            resourceCache.clear();
        }
        for (Int2LongMap.Entry entry : Int2LongMaps.fastIterable(totals)) {
            if (entry.getLongValue() > 0
                    && StorageKeys.inner(network.storedKey(entry.getIntKey())) instanceof ItemKey key) {
                add(key);
            }
        }
    }

    private void clear() {
        Arrays.fill(resources, 0, filled, ItemResource.EMPTY);
        filled = 0;
    }

    private void add(ItemKey key) {
        if (filled == keys.length) {
            int size = keys.length * 2;
            keys = Arrays.copyOf(keys, size);
            resources = Arrays.copyOf(resources, size);
            Arrays.fill(resources, filled, size, ItemResource.EMPTY);
        }
        keys[filled] = key;
        ItemResource resource = resourceCache.get(key);
        if (resource == null) {
            resource = StackKeys.toResource(key);
            resourceCache.put(key, resource);
        }
        resources[filled] = resource;
        filled++;
    }

    /** The key of {@code resource}, reusing the last one: Create inserts the same item many times in a row. */
    private ItemKey keyOf(ItemResource resource) {
        ItemKey key = lastKey;
        if (key == null || !resource.equals(lastResource)) {
            key = StackKeys.of(resource);
            lastKey = key;
            lastResource = resource;
        }
        return key;
    }

    /** Slots shown now: one per item, and one more empty slot so a full view still takes items in. */
    @Override
    public int size() {
        if (!onServerThread()) {
            return 0;
        }
        refresh();
        return filled + 1;
    }

    @Override
    public ItemResource getResource(int index) {
        if (!onServerThread()) {
            return ItemResource.EMPTY;
        }
        refresh();
        return index >= 0 && index < filled ? resources[index] : ItemResource.EMPTY;
    }

    @Override
    public long getAmountAsLong(int index) {
        if (!onServerThread()) {
            return 0;
        }
        refresh();
        NetworkState network = builtFor;
        if (index < 0 || index >= filled || network == null) {
            return 0;
        }
        return Math.min(network.amount(network.storedKey(keys[index])), Integer.MAX_VALUE);
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return !resource.isEmpty() && onServerThread();
    }

    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        return insert(resource, amount, transaction);
    }

    /** One operation, whatever the index: the network decides where it goes. */
    @Override
    public int insert(ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0 || !onServerThread() || network() == null) {
            return 0;
        }
        StorageTransfer transfer = link.transfer();
        return transfer == null ? 0 : (int) transfer.insert(transfer.storedKey(keyOf(resource)), amount, transaction);
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0 || !onServerThread()) {
            return 0;
        }
        refresh();
        if (index < 0 || index >= filled || !resources[index].equals(resource)) {
            return 0;
        }
        return take(keys[index], amount, transaction);
    }

    /** One operation for {@code resource}, whatever slot shows it. */
    @Override
    public int extract(ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0 || !onServerThread()) {
            return 0;
        }
        return take(keyOf(resource), amount, transaction);
    }

    private int take(ItemKey key, int amount, TransactionContext transaction) {
        if (network() == null) {
            return 0;
        }
        StorageTransfer transfer = link.transfer();
        return transfer == null ? 0 : (int) transfer.extract(transfer.storedKey(key), amount, transaction);
    }

}
