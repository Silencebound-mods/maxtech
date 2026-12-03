package dev.silencebound.maxtech.storage.crafting.job;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import org.jspecify.annotations.Nullable;

/**
 * The executor's progress on one job (M7c area A), kept beside the {@link CraftingJob} by its id in
 * {@link CraftingRuns}: what each step has sent and received, what the CPU holds (its buffer of inputs and
 * intermediates), what it still needs from storage and what is missing. Finished outputs stay in network storage as
 * they arrive; the CPU keeps only what its own unsent crafts still take. Created when a job is queued; dropped when it
 * finishes. Mutable, server thread only; {@link #version()} changes with every visible change, so screens send deltas
 * only when it moved. Its keys are the job's {@link StoredKey}s; saves read through {@link StorageKeys#CODEC}, so runs
 * saved with stack keys load unchanged, and a key of a kind no loaded mod registers stays and saves back unchanged.
 */
public final class JobRun {
    /** No CPU runs the job. */
    public static final long NO_CPU = Long.MIN_VALUE;
    /** {@link #startedAt()} of a job no CPU took yet, or of one saved before start times were kept. */
    public static final long NO_TIME = Long.MIN_VALUE;
    /** No node: for the network hints {@link JobDriver#anchor} keeps. */
    static final long NO_NODE = Long.MIN_VALUE;

    private record Amount(StoredKey<?> key, long amount) {
        static final Codec<Amount> CODEC = RecordCodecBuilder
                .create(i -> i.group(StorageKeys.CODEC.fieldOf("key").forGetter(Amount::key),
                        Codec.LONG.fieldOf("amount").forGetter(Amount::amount)).apply(i, Amount::new));
    }

    private record Saved(UUID job, long origin, long cpu, boolean started, List<Long> sent, List<Long> received,
            List<Long> inflight, List<Amount> buffer, List<Amount> extras, List<Amount> need, List<Amount> missing,
            List<Amount> pull, long delivered, int priority, int cpuTier, boolean cancelling) {
        static final MapCodec<Saved> CODEC = RecordCodecBuilder.mapCodec(i -> i
                .group(UUIDUtil.CODEC.fieldOf("job").forGetter(Saved::job),
                        Codec.LONG.fieldOf("origin").forGetter(Saved::origin),
                        Codec.LONG.optionalFieldOf("cpu", NO_CPU).forGetter(Saved::cpu),
                        Codec.BOOL.optionalFieldOf("started", false).forGetter(Saved::started),
                        Codec.LONG.listOf().fieldOf("sent").forGetter(Saved::sent),
                        Codec.LONG.listOf().fieldOf("received").forGetter(Saved::received),
                        Codec.LONG.listOf().fieldOf("inflight").forGetter(Saved::inflight),
                        Amount.CODEC.listOf().fieldOf("buffer").forGetter(Saved::buffer),
                        Amount.CODEC.listOf().fieldOf("extras").forGetter(Saved::extras),
                        Amount.CODEC.listOf().fieldOf("need").forGetter(Saved::need),
                        Amount.CODEC.listOf().fieldOf("missing").forGetter(Saved::missing),
                        Amount.CODEC.listOf().optionalFieldOf("pull", List.of()).forGetter(Saved::pull),
                        Codec.LONG.optionalFieldOf("delivered", 0L).forGetter(Saved::delivered),
                        Codec.INT.optionalFieldOf("priority", 0).forGetter(Saved::priority),
                        Codec.INT.optionalFieldOf("cpu_tier", 0).forGetter(Saved::cpuTier),
                        Codec.BOOL.optionalFieldOf("cancelling", false).forGetter(Saved::cancelling))
                .apply(i, Saved::new));
    }

    /**
     * The fields the 16 of {@link Saved} have no room for: the hand-over count, the start time and what the job knew of
     * its network at its last run ({@link JobDriver#anchor}); a run saved without the start time loads with
     * {@link #NO_TIME}, one saved without the network hints as if it never ran.
     */
    private record More(long handed, long startedAt, boolean cpuLocal, long controllerAt, long leftAt) {
        static final MapCodec<More> CODEC = RecordCodecBuilder
                .mapCodec(i -> i
                        .group(Codec.LONG.optionalFieldOf("handed", 0L).forGetter(More::handed),
                                Codec.LONG.optionalFieldOf("started_at", NO_TIME).forGetter(More::startedAt),
                                Codec.BOOL.optionalFieldOf("cpu_local", false).forGetter(More::cpuLocal),
                                Codec.LONG.optionalFieldOf("controller_at", NO_NODE).forGetter(More::controllerAt),
                                Codec.LONG.optionalFieldOf("left_at", NO_NODE).forGetter(More::leftAt))
                        .apply(i, More::new));
    }

    public static final Codec<JobRun> CODEC = Codec.mapPair(Saved.CODEC, More.CODEC).codec()
            .xmap(saved -> new JobRun(saved.getFirst(), saved.getSecond()), run -> Pair.of(run.save(),
                    new More(run.handed, run.startedAt, run.cpuLocal, run.controllerAt, run.leftAt)));

    private final UUID job;
    /** A node of the job's network; moved to another node of it when a split or a break leaves it elsewhere. */
    long origin;
    long cpu = NO_CPU;
    boolean started;
    long[] sent;
    long[] received;
    long[] inflight;
    final Object2LongLinkedOpenHashMap<StoredKey<?>> buffer = new Object2LongLinkedOpenHashMap<>();
    /** Returned inputs and crafting remainders on their way back from machines. */
    final Object2LongLinkedOpenHashMap<StoredKey<?>> extras = new Object2LongLinkedOpenHashMap<>();
    /** What the job start still takes from storage (the plan's peak use). */
    final Object2LongLinkedOpenHashMap<StoredKey<?>> need = new Object2LongLinkedOpenHashMap<>();
    final Object2LongLinkedOpenHashMap<StoredKey<?>> missing = new Object2LongLinkedOpenHashMap<>();
    /**
     * Outputs counted for the job that its unsent crafts still need, and returned inputs and remainders; they went into
     * storage and the CPU's next run takes them into its buffer. A run saved before outputs stayed in storage may owe
     * finished outputs here too; they reach the buffer and go back to storage when the job ends.
     */
    final Object2LongLinkedOpenHashMap<StoredKey<?>> pull = new Object2LongLinkedOpenHashMap<>();
    /** What the job's first request delivered so far, for a partial job's resume ({@link JobQueue}). */
    long delivered;
    /**
     * The job's items handed from storage to the requester's inventory so far (a delivery to the player); part of what
     * {@link #delivered} counts once the job ends, never added to it.
     */
    long handed;
    /** Game time a CPU first took the job; {@link #NO_TIME} before that, and for a run saved without it. */
    long startedAt = NO_TIME;
    /**
     * Finished outputs of the job's key that arrived in storage and still wait for one try to go to the requester's
     * inventory; the next handover ({@link CraftDelivery#handOver}) clears it. Not saved: after a restart they simply
     * stay in storage.
     */
    long handPending;
    /**
     * Cancelled while storage could not take everything the CPU holds: the CPU finishes the cancel when it runs, drops
     * the items storage refuses and keeps the rest (fluids) until storage has room. Counts no more outputs meanwhile.
     */
    boolean cancelling;
    final int priority;
    final int cpuTier;
    private long version;
    boolean stalled;
    /**
     * The player who cancelled the job, for the requester's toast (B09 item 21d); null when not a player or not
     * cancelled. Not saved: a cancel a restart interrupts reads as not by a player.
     */
    @Nullable
    UUID cancelledBy;
    /**
     * Set while the job waits only because a provider's lock mode held a step (B09 item 26): providers wake such runs
     * on an unlock or when they become free ({@link CraftingRuns#wakeHeld}). Not saved: a restart runs the job again.
     */
    boolean lockHeld;
    long lastCharge = Long.MIN_VALUE;
    long lastProgress;
    /**
     * Whether the CPU was on the job's own network at its last run, so a later split that parts them leaves the CPU on
     * a piece of that network rather than on a linked one.
     */
    boolean cpuLocal;
    /** The node of the controller in charge of the job's network at its last run, or {@link #NO_NODE}. */
    long controllerAt = NO_NODE;
    /**
     * A node of the piece the job's origin left in a split while batches were out, or {@link #NO_NODE}: outputs that
     * arrive there still count for the job until the batches are back or the pieces join again.
     */
    long leftAt = NO_NODE;
    /** Networks whose outputs this job counts: its own, the CPU's and the linked ones; refreshed by each CPU run. */
    final ObjectArrayList<NetworkState> claimNetworks = new ObjectArrayList<>(2);
    /** Who hears when the job ends; not saved, so a restart drops it (documented for background requesters). */
    @Nullable
    Consumer<JobState> onEnd;
    @Nullable
    Runnable wake;

    JobRun(UUID job, long origin, int steps, int priority, int cpuTier) {
        this.job = job;
        this.origin = origin;
        this.sent = new long[steps];
        this.received = new long[steps];
        this.inflight = new long[steps];
        this.priority = priority;
        this.cpuTier = cpuTier;
    }

    private JobRun(Saved saved, More more) {
        this(saved.job(), saved.origin(), saved.sent().size(), saved.priority(), saved.cpuTier());
        cancelling = saved.cancelling();
        cpu = saved.cpu();
        started = saved.started();
        for (int i = 0; i < sent.length; i++) {
            sent[i] = saved.sent().get(i);
            received[i] = i < saved.received().size() ? saved.received().get(i) : 0;
            inflight[i] = i < saved.inflight().size() ? saved.inflight().get(i) : 0;
        }
        load(buffer, saved.buffer());
        load(extras, saved.extras());
        load(need, saved.need());
        load(missing, saved.missing());
        load(pull, saved.pull());
        delivered = saved.delivered();
        handed = more.handed();
        startedAt = more.startedAt();
        cpuLocal = more.cpuLocal();
        controllerAt = more.controllerAt();
        leftAt = more.leftAt();
    }

    private static void load(Object2LongMap<StoredKey<?>> map, List<Amount> amounts) {
        for (Amount amount : amounts) {
            map.put(amount.key(), amount.amount());
        }
    }

    private Saved save() {
        return new Saved(job, origin, cpu, started, longs(sent), longs(received), longs(inflight), amounts(buffer),
                amounts(extras), amounts(need), amounts(missing), amounts(pull), delivered, priority, cpuTier,
                cancelling);
    }

    private static List<Long> longs(long[] values) {
        return new LongArrayList(values);
    }

    private static List<Amount> amounts(Object2LongMap<StoredKey<?>> map) {
        List<Amount> out = new ArrayList<>(map.size());
        for (Object2LongMap.Entry<StoredKey<?>> entry : map.object2LongEntrySet()) {
            out.add(new Amount(entry.getKey(), entry.getLongValue()));
        }
        return out;
    }

    /** Whether a cancel waits for the job's CPU to return what it holds. */
    public boolean cancelling() {
        return cancelling;
    }

    /** Forgets which networks the job counts outputs from, as after a restart; for tests. */
    public void forgetNetworks() {
        claimNetworks.clear();
    }

    public UUID job() {
        return job;
    }

    /** A node of the network the job was requested on; its storage gives and takes. */
    public long origin() {
        return origin;
    }

    /** The CPU core running the job, or {@link #NO_CPU}. */
    public long cpu() {
        return cpu;
    }

    /**
     * Game time a CPU first took the job, for the CPU view's elapsed time and estimate; {@link #NO_TIME} while it waits
     * for its first CPU, and for a run saved before start times were kept.
     */
    public long startedAt() {
        return startedAt;
    }

    /** Crafts sent so far for step {@code index}. */
    public long sent(int index) {
        return sent[index];
    }

    /** Main output received so far for step {@code index}. */
    public long received(int index) {
        return received[index];
    }

    /** Main output still expected back from machines for step {@code index}. */
    public long inflight(int index) {
        return inflight[index];
    }

    /** What the CPU holds now; read-only. */
    public Object2LongMap<StoredKey<?>> buffer() {
        return Object2LongMaps.unmodifiable(buffer);
    }

    /** Returned inputs and crafting remainders the job still expects back from its machines; read-only. */
    public Object2LongMap<StoredKey<?>> extras() {
        return Object2LongMaps.unmodifiable(extras);
    }

    /** What the CPU takes from storage into its buffer on its next run; read-only. */
    public Object2LongMap<StoredKey<?>> pull() {
        return Object2LongMaps.unmodifiable(pull);
    }

    /**
     * What the job lacks: the plan's shortfall plus anything the start could not take or a chance step did not yield.
     * Read-only. The extended report; classic mode shows only the state.
     */
    public Object2LongMap<StoredKey<?>> missing() {
        return Object2LongMaps.unmodifiable(missing);
    }

    /**
     * What the job start still has to take from storage; read-only. Empty once the job started. Inputs the network's FE
     * could not pay for yet stay here until a later run takes them (M7E).
     */
    public Object2LongMap<StoredKey<?>> need() {
        return Object2LongMaps.unmodifiable(need);
    }

    /**
     * Whether the CPU waits for FE: an unpowered CPU stalls and sends nothing (M7 C5), and a start whose inputs cost
     * more FE than the network holds waits for the next run (M7E).
     */
    public boolean stalled() {
        return stalled;
    }

    /** Priority of a background job (higher first among background jobs); 0 for players. */
    public int priority() {
        return priority;
    }

    /** The only CPU tier a background job may run on, 0 for any. */
    public int cpuTier() {
        return cpuTier;
    }

    /** Changes with every visible change of the progress; compare for equality. */
    public long version() {
        return version;
    }

    /** What to run when outputs were counted (the CPU wakes its task); set by the CPU running the job. */
    public void wake(Runnable wake) {
        this.wake = wake;
    }

    void changed() {
        version++;
    }

    /**
     * Counts up to {@code amount} of {@code key} that came back from a machine into storage against what job
     * {@code job} expects: first the main output of steps waiting on it, then returned inputs and remainders. Returns
     * what was counted. Returned inputs and remainders, and as much of the main output as the job's unsent crafts still
     * need beyond what the CPU holds or is owed ({@link #demand}), go on {@link #pull}: the CPU takes them from storage
     * into its buffer on its next run. The rest is a finished output and stays in storage; of the job's own key it is
     * offered to the requester when the job delivers to the player ({@link #handPending}).
     */
    long count(StoredKey<?> key, long amount, CraftingJob job) {
        List<CraftingJob.Step> steps = job.steps();
        long left = amount;
        for (int i = 0; i < steps.size() && left > 0; i++) {
            if (inflight[i] > 0 && steps.get(i).key().equals(key)) {
                long take = Math.min(left, inflight[i]);
                inflight[i] -= take;
                received[i] += take;
                left -= take;
            }
        }
        long main = amount - left;
        long extra = extras.getLong(key);
        if (left > 0 && extra > 0) {
            long take = Math.min(left, extra);
            subtract(extras, key, take);
            pull.addTo(key, take);
            left -= take;
        }
        long counted = amount - left;
        if (counted > 0) {
            if (main > 0) {
                long held = buffer.getLong(key) + pull.getLong(key);
                long keep = Math.min(main, Math.max(0, demand(key, job) - held));
                if (keep > 0) {
                    pull.addTo(key, keep);
                }
                if (main > keep && key.equals(job.key())) {
                    handPending += main - keep;
                }
            }
            changed();
            Runnable current = wake;
            if (current != null) {
                current.run();
            }
        }
        return counted;
    }

    /**
     * What the job's unsent crafts still take of {@code key} from the CPU's buffer: per crafting step that may still
     * send, its input amount times the crafts left, or the amount once for a returned input. An upper bound for chance
     * steps, so the CPU never lets go of an intermediate a later step needs.
     */
    long demand(StoredKey<?> key, CraftingJob job) {
        List<CraftingJob.Step> steps = job.steps();
        long total = 0;
        for (int p = 0; p < steps.size(); p++) {
            CraftingJob.Step step = steps.get(p);
            long crafts = step.crafts() - sent[p];
            if (step.pattern() < 0 || crafts <= 0 || received[p] >= step.toCraft()) {
                continue;
            }
            CraftingPattern pattern = job.patterns().get(step.pattern());
            int child = p + 1;
            for (int n = 0; n < pattern.inputs().size() && child < p + step.size(); n++) {
                if (steps.get(child).key().equals(key)) {
                    long each = pattern.inputs().get(n).amount();
                    long take = PatternReturns.returned(pattern, n) ? each : JobDriver.saturated(each, crafts);
                    total = total > Long.MAX_VALUE - take ? Long.MAX_VALUE : total + take;
                }
                child += steps.get(child).size();
            }
        }
        return total;
    }

    /** Whether the job waits for {@code key}: a step's main output or a returned input or remainder. */
    boolean expects(StoredKey<?> key, List<CraftingJob.Step> steps) {
        if (extras.getLong(key) > 0) {
            return true;
        }
        for (int i = 0; i < steps.size(); i++) {
            if (inflight[i] > 0 && steps.get(i).key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    static void subtract(Object2LongMap<StoredKey<?>> map, StoredKey<?> key, long amount) {
        long next = map.getLong(key) - amount;
        if (next <= 0) {
            map.removeLong(key);
        } else {
            map.put(key, next);
        }
    }
}
