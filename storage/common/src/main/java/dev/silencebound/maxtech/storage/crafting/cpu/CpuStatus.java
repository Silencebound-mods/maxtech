package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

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
 */
public record CpuStatus(int containerId, int tier, CpuStats stats, boolean conflict, Optional<UUID> job, long startedAt,
        long crafts, long remaining, boolean stalled, List<Flight> inFlight) implements CustomPacketPayload {
    public static final Type<CpuStatus> TYPE = new Type<>(MaxtechStorage.id("cpu_status"));
    /** Steps in flight a status names at most; a bound on the payload, as many as a job view has nodes. */
    public static final int MAX_FLIGHTS = PlanView.MAX_NODES;

    /** Main output in flight for step {@code step}. */
    public record Flight(int step, long count) {
        static final StreamCodec<ByteBuf, Flight> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Flight::step,
                ByteBufCodecs.VAR_LONG, Flight::count, Flight::new);
    }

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
                    ByteBufCodecs.BOOL.decode(buffer), FLIGHTS_CODEC.decode(buffer));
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
        }
    };

    public CpuStatus {
        inFlight = List.copyOf(inFlight);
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
