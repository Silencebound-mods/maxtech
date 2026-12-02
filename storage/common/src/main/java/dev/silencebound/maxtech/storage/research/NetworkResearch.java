package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.lib.api.research.CounterOption;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.storage.api.StorageDevice;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.network.NetworkObserver;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * Research's view of one network (PRD 7.2: research progress is tracked incrementally from the change stream, never by
 * recounting). It keeps running sums of the items stored (in all, and per filtered store task) from the committed
 * deltas, reads the kind count and device counts the network keeps anyway, and reports a level to the owner's team only
 * when it rises above what this network already reported, so a busy network costs a few additions and comparisons per
 * change. Discovery is checked only when a key enters the network. Server thread.
 */
final class NetworkResearch implements NetworkObserver {
    private final NetworkState network;
    private final MinecraftServer server;
    private final boolean storeItems;
    private final boolean storeKinds;
    private final boolean cellFill;
    private final boolean drivesRunning;
    private final boolean portsThroughput;
    /** Filtered store tasks: their counters, items or tags, and this network's sums. */
    private final String[] filterCounters;
    private final @Nullable Item[] filterItems;
    private final @Nullable TagKey<Item>[] filterTags;
    private final long[] filtered;
    private final long[] reportedFiltered;
    private long items;
    private long reportedItems;
    private long reportedKinds;
    private long reportedDrives;
    private long reportedFill;
    private @Nullable ResearchData data;
    private @Nullable ResearchState team;
    private @Nullable UUID teamOwner;
    private int teamVersion = -1;

    // Arrays of a generic type are created raw; they hold only TagKey<Item>s.
    @SuppressWarnings("unchecked")
    NetworkResearch(NetworkState network) {
        this.network = network;
        this.server = network.level().getServer();
        ResearchTree tree = StorageResearch.tree(server);
        this.storeItems = tree.counterIndex(TaskType.STORE_ITEMS.getSerializedName()) >= 0;
        this.storeKinds = tree.counterIndex(TaskType.STORE_KINDS.getSerializedName()) >= 0;
        this.cellFill = tree.counterIndex(TaskType.CELL_FILL.getSerializedName()) >= 0;
        this.drivesRunning = tree.counterIndex(TaskType.DRIVES_RUNNING.getSerializedName()) >= 0;
        this.portsThroughput = tree.counterIndex(TaskType.PORTS_THROUGHPUT.getSerializedName()) >= 0;
        List<TaskOption> filters = new ArrayList<>();
        for (ResearchTree.Counter counter : tree.counters()) {
            TaskOption task = filteredStore(counter);
            if (task != null) {
                filters.add(task);
            }
        }
        int count = filters.size();
        filterCounters = new String[count];
        filterItems = new Item[count];
        filterTags = new TagKey[count];
        filtered = new long[count];
        reportedFiltered = new long[count];
        for (int i = 0; i < count; i++) {
            TaskOption task = filters.get(i);
            filterCounters[i] = task.counter();
            ResourceLocation item = task.item().orElse(null);
            filterItems[i] = item == null ? null : BuiltInRegistries.ITEM.get(item);
            filterTags[i] = task.tag().orElse(null);
        }
    }

    /** The filtered store task reading {@code counter}, the first that names it; null for any other counter. */
    private static @Nullable TaskOption filteredStore(ResearchTree.Counter counter) {
        for (ResearchTree.Entry reader : counter.readers()) {
            for (ResearchOption option : reader.entry().anyOf()) {
                if (option instanceof CounterOption read && read.counter().equals(counter.name())) {
                    return option instanceof TaskOption task && task.filteredStore() ? task : null;
                }
            }
        }
        return null;
    }

    @Override
    public void keyChanged(StoredKey<?> key, long total, long delta) {
        if (key.key() instanceof ItemKey item) {
            items += delta;
            for (int i = 0; i < filterCounters.length; i++) {
                if (matches(i, item.item())) {
                    filtered[i] += delta;
                }
            }
        }
        if (delta <= 0 || !StorageResearch.active()) {
            return;
        }
        ResearchState current = team();
        if (current == null) {
            return;
        }
        if (total == delta) {
            StorageResearch.entered(current, key);
        }
        if (storeItems && items > reportedItems) {
            reportedItems = items;
            Research.count(current, TaskType.STORE_ITEMS.getSerializedName(), items);
        }
        long kinds = network.contents().size();
        if (storeKinds && kinds > reportedKinds) {
            reportedKinds = kinds;
            Research.count(current, TaskType.STORE_KINDS.getSerializedName(), kinds);
        }
        for (int i = 0; i < filterCounters.length; i++) {
            if (filtered[i] > reportedFiltered[i]) {
                reportedFiltered[i] = filtered[i];
                Research.count(current, filterCounters[i], filtered[i]);
            }
        }
    }

    private boolean matches(int filter, Item item) {
        Item wanted = filterItems[filter];
        if (wanted != null) {
            return wanted.equals(item);
        }
        TagKey<Item> tag = filterTags[filter];
        return tag != null && item.builtInRegistryHolder().is(tag);
    }

    @Override
    public void devicesChanged() {
        if (!drivesRunning || !StorageResearch.active()) {
            return;
        }
        long drives = network.status() == StorageNetwork.Status.ONLINE && network.isPowered()
                ? network.deviceCount(StorageDevice.Role.STORAGE)
                : 0;
        ResearchState current = team();
        if (current != null && drives > reportedDrives) {
            reportedDrives = drives;
            Research.count(current, TaskType.DRIVES_RUNNING.getSerializedName(), drives);
        }
    }

    @Override
    public void transferred(StoredKey<?> key, long amount) {
        if (!portsThroughput || key.type() != ResourceTypes.ITEM || !StorageResearch.active()) {
            return;
        }
        ResearchState current = team();
        if (current != null) {
            Research.count(current, TaskType.PORTS_THROUGHPUT.getSerializedName(), amount);
        }
    }

    @Override
    public void cellFilled(int percent) {
        if (!cellFill || percent <= reportedFill || !StorageResearch.active()) {
            return;
        }
        ResearchState current = team();
        if (current != null) {
            reportedFill = percent;
            Research.count(current, TaskType.CELL_FILL.getSerializedName(), percent);
        }
    }

    /**
     * The owner's team, looked up again when the owner or any team membership changed; the levels this network reported
     * start over then, since they were reported to another team.
     */
    private @Nullable ResearchState team() {
        OwnerRecord owner = network.owner();
        if (!owner.isOwned()) {
            return null;
        }
        ResearchData current = data;
        if (current == null) {
            current = StorageResearch.data(server);
            data = current;
        }
        if (team == null || teamVersion != current.membershipVersion() || !owner.owner().equals(teamOwner)) {
            ResearchState found = current.stateOf(owner.owner());
            if (found != team) {
                reportedItems = 0;
                reportedKinds = 0;
                reportedDrives = 0;
                reportedFill = 0;
                Arrays.fill(reportedFiltered, 0);
            }
            team = found;
            teamOwner = owner.owner();
            teamVersion = current.membershipVersion();
        }
        return team;
    }
}
