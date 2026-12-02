package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.controller.alarm.AlarmCenter;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.crafting.CraftingFeed;
import dev.silencebound.maxtech.storage.display.top.TopStored;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * The server's reading of one custom display's template ({@link DisplayTemplate}): each slot resolved once when the
 * settings change, then read from the network's caches on the screen's task, only while someone sees it. Item counts
 * come from the counts index (their keys are listened to, so a change wakes the screen); tag counts and tag rates from
 * the screen's tag sums; rates from {@link RateWindow}s over those counts; power and bytes from the network's stats;
 * the top items from the shared {@link TopStored} pass; jobs and alarms from the job queue and the alarm panel. Reading
 * allocates nothing unless the template reads jobs. Server thread.
 */
public final class TemplateReader {
    /** A slot with nothing to show (no such rank, no job); the client shows a dash. */
    public static final long NONE = Long.MIN_VALUE;
    /** How far back the time-left values look at the cells' pace. */
    public static final long ETA_WINDOW = 2400;
    private static final long NEVER = Long.MIN_VALUE;
    /** Ticks a read may come late (a slow wake) before it counts as a gap. */
    private static final long GAP_SLACK = 20;

    /** How the screen hooks the slots up. */
    public interface Wiring {
        /** Wake the screen when {@code key}'s count changes. */
        void listen(StoredKey<?> key);

        /** Sum {@code tag} over the network; returns its index into the tag totals {@link #read} gets. */
        int tag(TagKey<Item> tag);
    }

    private final DisplayTemplate.Slot[] slots;
    private final @Nullable StoredKey<?>[] keys;
    private final int[] tags;
    private final @Nullable RateWindow[] windows;
    private final long[] values;
    private final @Nullable Item[] items;
    private final boolean sampled;
    private final boolean readsTop;
    private final boolean readsJobs;
    private final RateWindow bytes = new RateWindow(ETA_WINDOW);
    private @Nullable NetworkState powerNetwork;
    private long received;
    private long spent;
    private long powerTime;
    private long powerIn;
    private long powerOut;
    private int reads;
    private long lastRead = NEVER;

    public TemplateReader(DisplayTemplate template, Wiring wiring) {
        this(template.slots(), wiring);
    }

    /** A reader of {@code list}, the slots of a template or a layout script. */
    public TemplateReader(List<DisplayTemplate.Slot> list, Wiring wiring) {
        int size = list.size();
        slots = list.toArray(new DisplayTemplate.Slot[0]);
        keys = new StoredKey<?>[size];
        tags = new int[size];
        windows = new RateWindow[size];
        values = new long[size];
        items = new Item[size];
        boolean anySampled = false;
        boolean top = false;
        boolean jobs = false;
        for (int i = 0; i < size; i++) {
            DisplayTemplate.Slot slot = slots[i];
            tags[i] = -1;
            anySampled |= slot.kind().sampled();
            top |= slot.kind() == DisplayTemplate.Kind.TOP;
            jobs |= slot.kind() == DisplayTemplate.Kind.JOBS_RUNNING
                    || slot.kind() == DisplayTemplate.Kind.JOB_PROGRESS;
            if (slot.kind() == DisplayTemplate.Kind.RATE) {
                windows[i] = new RateWindow(slot.number());
            }
            if (slot.target().isEmpty()) {
                continue;
            }
            if (slot.isTag()) {
                ResourceLocation id = ResourceLocation.tryParse(slot.target().substring(1));
                if (id != null) {
                    tags[i] = wiring.tag(TagKey.create(Registries.ITEM, id));
                }
            } else {
                StoredKey<?> key = Templates.key(slot.target());
                if (key != null) {
                    keys[i] = key;
                    items[i] = key.key() instanceof ItemKey item ? item.item() : null;
                    if (slot.kind() == DisplayTemplate.Kind.COUNT) {
                        wiring.listen(key);
                    }
                }
            }
        }
        sampled = anySampled;
        readsTop = top;
        readsJobs = jobs;
    }

    /** Whether some slot is read on the cadence rather than pushed. */
    public boolean sampled() {
        return sampled;
    }

    /** Ticks until the next read while someone sees the screen: the cadence, slower for the top list's pass. */
    public int refreshTicks(int interval) {
        return readsTop ? Math.max(interval, TopStored.REFRESH_TICKS) : interval;
    }

    /** Reads so far; for tests. */
    public int reads() {
        return reads;
    }

    /** How many slots. */
    public int size() {
        return slots.length;
    }

    /** The values of the last {@link #read}, in slot order; do not change. */
    public long[] values() {
        return values;
    }

    /** The item each slot shows (the top items', a counted item's), null for none; do not change. */
    public @Nullable Item[] items() {
        return items;
    }

    /**
     * Reads every slot from {@code network} at {@code now}; {@code tagTotals} are the screen's tag sums and
     * {@code interval} the screen's cadence. After a gap well over the cadence (nobody saw the screen) the rate and
     * time-left windows start over, so they show nothing until there is a new span rather than a rate over the gap.
     */
    public void read(NetworkState network, long[] tagTotals, long now, int interval) {
        reads++;
        if (lastRead != NEVER && (now < lastRead || now - lastRead > 2L * refreshTicks(interval) + GAP_SLACK)) {
            for (RateWindow window : windows) {
                if (window != null) {
                    window.clear();
                }
            }
            bytes.clear();
        }
        lastRead = now;
        if (powerNetwork != network) {
            powerNetwork = network;
            received = network.energyReceived();
            spent = network.energySpent();
            powerTime = now;
            powerIn = 0;
            powerOut = 0;
            bytes.clear();
        } else if (now > powerTime) {
            long ticks = now - powerTime;
            powerIn = (network.energyReceived() - received) / ticks;
            powerOut = (network.energySpent() - spent) / ticks;
            received = network.energyReceived();
            spent = network.energySpent();
            powerTime = now;
        }
        long used = network.usedBytes();
        long total = network.totalBytes();
        bytes.sample(used, now);
        TopStored top = null;
        int topSize = 0;
        if (readsTop) {
            top = TopStored.of(network);
            topSize = top.read(network, now);
        }
        List<CraftingJob> jobs = readsJobs ? JobQueue.jobsOn(network) : List.of();
        for (int i = 0; i < slots.length; i++) {
            DisplayTemplate.Slot slot = slots[i];
            values[i] = switch (slot.kind()) {
                case COUNT -> amount(network, i, tagTotals);
                case RATE -> {
                    long amount = amount(network, i, tagTotals);
                    RateWindow window = windows[i];
                    if (window == null) {
                        yield 0;
                    }
                    window.sample(amount, now);
                    yield window.ready(now) ? window.perMinute(amount, now) : NONE;
                }
                case TOP -> {
                    int rank = slot.number() - 1;
                    ItemKey key = top != null && rank < topSize ? top.key(rank) : null;
                    items[i] = key == null ? null : key.item();
                    yield key == null || top == null ? NONE : top.count(rank);
                }
                case BYTES_USED -> used;
                case BYTES_FREE -> Math.max(0, total - used);
                case BYTES_PERCENT -> total <= 0 ? 0 : (long) ((double) used * 100 / total);
                case POWER_STORED -> network.storedEnergy();
                case POWER_IN -> powerIn;
                case POWER_OUT -> powerOut;
                case ETA_FULL, ETA_EMPTY -> {
                    long eta = DisplayStyles.eta(bytes.oldest(), used, bytes.span(now), used, total);
                    yield slot.kind() == DisplayTemplate.Kind.ETA_FULL
                            ? (eta > 0 ? eta : NONE)
                            : (eta < 0 ? -eta : NONE);
                }
                case JOBS_RUNNING -> running(jobs);
                case JOB_PROGRESS -> progress(network, jobs, items[i], items[i] == null ? keys[i] : null);
                case ALARMS -> {
                    AlarmCenter center = AlarmCenter.of(network);
                    yield center == null ? 0 : center.activeCount();
                }
            };
        }
    }

    private long amount(NetworkState network, int slot, long[] tagTotals) {
        StoredKey<?> key = keys[slot];
        if (key != null) {
            return network.amount(key);
        }
        int tag = tags[slot];
        return tag >= 0 && tag < tagTotals.length ? tagTotals[tag] : 0;
    }

    private static long running(List<CraftingJob> jobs) {
        long count = 0;
        for (int i = 0; i < jobs.size(); i++) {
            if (jobs.get(i).state() == JobState.RUNNING) {
                count++;
            }
        }
        return count;
    }

    /**
     * Percent done of the newest unfinished job for {@code item} (any components), or else for {@code other}, a key of
     * another kind; {@link #NONE} without one.
     */
    private static long progress(NetworkState network, List<CraftingJob> jobs, @Nullable Item item,
            @Nullable StoredKey<?> other) {
        CraftingJob newest = null;
        for (int i = 0; i < jobs.size(); i++) {
            CraftingJob job = jobs.get(i);
            boolean wanted = item != null
                    ? job.key().key() instanceof ItemKey key && key.item().equals(item)
                    : other != null && job.key().equals(other);
            if (wanted && (newest == null || job.created() > newest.created())) {
                newest = job;
            }
        }
        if (newest == null) {
            return NONE;
        }
        int fill = CraftingFeed.fill(newest, JobQueue.progress(network.level(), newest.id()));
        return fill == ScreenRows.NO_FILL ? 0 : fill / 10;
    }
}
