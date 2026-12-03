package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.Nullable;

/**
 * Server to client: what a crafting CPU's progress view shows beside the job payloads of its {@code CraftingSession}:
 * the CPU's size, the job it runs (only this CPU's), when the CPU took it, its crafts done, whether it waits for power
 * and the crafts in flight per step. Sent while the view is open, when the job, its progress or the CPU changed, at
 * most every {@code CraftingSession.STATUS_INTERVAL} ticks for progress.
 *
 * @param tier
 *            the core's tier, 1 to 3
 * @param conflict
 *            another core touches the cluster, so this one runs nothing
 * @param job
 *            the job the CPU runs; empty when idle
 * @param startedAt
 *            game time the CPU took the job; {@code JobRun.NO_TIME} when unknown (saved before it was kept) or idle
 * @param crafts
 *            crafts the whole job runs
 * @param remaining
 *            crafts still to run
 * @param stalled
 *            the job waits for power
 * @param inFlight
 *            steps with crafts in machines now; the others have none
 * @param starter
 *            the name of the player who asked for the job, empty for stock keeping, logic and unknown players
 * @param workers
 *            for each Recipe Book step, how its worker group is doing (recipe book PR 13); sent again when a worker's
 *            status changes, never on a timer
 */
public record CpuStatus(int containerId, int tier, CpuStats stats, boolean conflict, Optional<UUID> job, long startedAt,
        long crafts, long remaining, boolean stalled, List<Flight> inFlight, String starter,
        List<Workers> workers) implements CustomPacketPayload {
    public static final Type<CpuStatus> TYPE = new Type<>(MaxtechStorage.id("cpu_status"));
    /** Steps in flight a status names at most; a bound on the payload, as many as a job view has nodes. */
    public static final int MAX_FLIGHTS = PlanView.MAX_NODES;
    /** The longest starter name a status carries: a player name. */
    public static final int MAX_STARTER = 16;

    /** Main output in flight for step {@code step}. */
    public record Flight(int step, long count) {
        static final StreamCodec<ByteBuf, Flight> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Flight::step,
                ByteBufCodecs.VAR_LONG, Flight::count, Flight::new);
    }

    /** One stuck worker of a step's group: where it is and why. */
    public record Stuck(BlockPos pos, StuckReason reason) {
        static final StreamCodec<ByteBuf, Stuck> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Stuck::pos,
                StuckReason.STREAM_CODEC, Stuck::reason, Stuck::new);
    }

    /**
     * The worker group of step {@code step}: {@code busy} of {@code total} workers have crafts in flight, and the first
     * stuck ones with their reason.
     */
    public record Workers(int step, int busy, int total, List<Stuck> stuck) {
        static final StreamCodec<ByteBuf, Workers> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Workers::step,
                ByteBufCodecs.VAR_INT, Workers::busy, ByteBufCodecs.VAR_INT, Workers::total,
                Stuck.CODEC.apply(ByteBufCodecs.list(WorkerCounts.MAX_STUCK)), Workers::stuck, Workers::new);

        public Workers {
            stuck = List.copyOf(stuck);
        }

        /** The step's group as {@link WorkerCounts} counted it. */
        public static Workers of(int step, WorkerCounts counts) {
            List<Stuck> stuck = new ArrayList<>(counts.stuck().size());
            for (WorkerCounts.Stuck one : counts.stuck()) {
                stuck.add(new Stuck(one.pos(), one.reason()));
            }
            return new Workers(step, counts.busy(), counts.total(), stuck);
        }
    }

    private static final StreamCodec<ByteBuf, List<Workers>> WORKERS_CODEC = Workers.CODEC
            .apply(ByteBufCodecs.list(MAX_FLIGHTS));
    private static final StreamCodec<ByteBuf, CpuStats> STATS_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
            CpuStats::steps, ByteBufCodecs.VAR_INT, CpuStats::lanes, ByteBufCodecs.VAR_INT, CpuStats::batch,
            ByteBufCodecs.VAR_LONG, CpuStats::muPerLane, ByteBufCodecs.VAR_INT, CpuStats::coLanes, CpuStats::new);
    private static final StreamCodec<ByteBuf, List<Flight>> FLIGHTS_CODEC = Flight.CODEC
            .apply(ByteBufCodecs.list(MAX_FLIGHTS));

    public static final StreamCodec<RegistryFriendlyByteBuf, CpuStatus> CODEC = new StreamCodec<>() {
        @Override
        public CpuStatus decode(RegistryFriendlyByteBuf buffer) {
            return new CpuStatus(ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer),
                    STATS_CODEC.decode(buffer), ByteBufCodecs.BOOL.decode(buffer),
                    ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buffer), buffer.readLong(),
                    ByteBufCodecs.VAR_LONG.decode(buffer), ByteBufCodecs.VAR_LONG.decode(buffer),
                    ByteBufCodecs.BOOL.decode(buffer), FLIGHTS_CODEC.decode(buffer),
                    ByteBufCodecs.stringUtf8(MAX_STARTER).decode(buffer), WORKERS_CODEC.decode(buffer));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, CpuStatus status) {
            ByteBufCodecs.VAR_INT.encode(buffer, status.containerId);
            ByteBufCodecs.VAR_INT.encode(buffer, status.tier);
            STATS_CODEC.encode(buffer, status.stats);
            ByteBufCodecs.BOOL.encode(buffer, status.conflict);
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buffer, status.job);
            buffer.writeLong(status.startedAt);
            ByteBufCodecs.VAR_LONG.encode(buffer, status.crafts);
            ByteBufCodecs.VAR_LONG.encode(buffer, status.remaining);
            ByteBufCodecs.BOOL.encode(buffer, status.stalled);
            FLIGHTS_CODEC.encode(buffer, status.inFlight);
            ByteBufCodecs.stringUtf8(MAX_STARTER).encode(buffer, status.starter);
            WORKERS_CODEC.encode(buffer, status.workers);
        }
    };

    public CpuStatus {
        inFlight = List.copyOf(inFlight);
        workers = List.copyOf(workers);
    }

    /** Lanes in use now; a lane is a step waiting on machines ({@link CpuStats#lanes}), so one per step in flight. */
    public int lanesInUse() {
        return inFlight.size();
    }

    /** The worker group of step {@code step}, or null for a step without one (a pattern or a stored input). */
    public @Nullable Workers workers(int step) {
        for (int i = 0; i < workers.size(); i++) {
            if (workers.get(i).step() == step) {
                return workers.get(i);
            }
        }
        return null;
    }

    /** Crafts in flight for step {@code step}; 0 when none. */
    public long inFlight(int step) {
        for (int i = 0; i < inFlight.size(); i++) {
            if (inFlight.get(i).step() == step) {
                return inFlight.get(i).count();
            }
        }
        return 0;
    }

    @Override
    public Type<CpuStatus> type() {
        return TYPE;
    }
}
