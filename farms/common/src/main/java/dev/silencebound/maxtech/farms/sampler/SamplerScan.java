package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * What the server has found so far about the mob a player is sampling, for the sampler's screen; sent to that player
 * only while they sample ({@link #shouldSend}), never otherwise. The values come in one by one as sampling goes on and
 * the traits with the last payload ({@code done}), which the server sends in the tick that completes the sample.
 * Immutable; any thread.
 *
 * @param entityId
 *            the sampled mob's network id
 * @param ticksUsed
 *            ticks of sampling so far, 0 to {@link SamplerItem#USE_TICKS}
 * @param done
 *            whether this is the finished sample's payload; all values and the traits are then known
 * @param generation
 *            the specimen's generation, known from the start
 * @param growth
 *            Growth, or {@link #UNKNOWN} until found
 * @param gain
 *            Gain, or {@link #UNKNOWN} until found
 * @param strength
 *            Strength, or {@link #UNKNOWN} until found
 * @param traitMask
 *            the traits' bits ({@link SpecimenTrait#bit()}); only meaningful when {@code done}
 */
public record SamplerScan(int entityId, int ticksUsed, boolean done, int generation, int growth, int gain, int strength,
        int traitMask) implements CustomPacketPayload {
    /** A value not found yet. */
    public static final int UNKNOWN = 0;
    /** Ticks between two payloads while sampling, so a sample sends five: four while running and the last one. */
    public static final int INTERVAL = 10;

    public static final CustomPacketPayload.Type<SamplerScan> TYPE = new CustomPacketPayload.Type<>(
            MaxtechFarms.id("sampler_scan"));
    public static final StreamCodec<ByteBuf, SamplerScan> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
            SamplerScan::entityId, ByteBufCodecs.VAR_INT, SamplerScan::ticksUsed, ByteBufCodecs.BOOL, SamplerScan::done,
            ByteBufCodecs.VAR_INT, SamplerScan::generation, ByteBufCodecs.VAR_INT, SamplerScan::growth,
            ByteBufCodecs.VAR_INT, SamplerScan::gain, ByteBufCodecs.VAR_INT, SamplerScan::strength,
            ByteBufCodecs.VAR_INT, SamplerScan::traitMask, SamplerScan::new);

    /**
     * Whether the server sends a payload in the sampling tick with {@code remaining} use ticks left (the count before
     * this tick's decrement): every {@link #INTERVAL} ticks from the first, and in the tick that completes.
     */
    public static boolean shouldSend(int remaining) {
        return remaining == 1 || (SamplerItem.USE_TICKS - remaining) % INTERVAL == 0;
    }

    /**
     * The payload for a sample of {@code entityId} that will give {@code result}, with {@code remaining} use ticks
     * left: Growth after the first interval, Gain after the second, Strength after the third, and everything in the
     * completing tick.
     */
    public static SamplerScan of(int entityId, int remaining, Specimen result) {
        boolean done = remaining == 1;
        int ticksUsed = done ? SamplerItem.USE_TICKS : SamplerItem.USE_TICKS - remaining;
        int found = done ? 3 : ticksUsed / INTERVAL;
        int mask = 0;
        if (done) {
            for (SpecimenTrait trait : result.traits()) {
                mask |= trait.bit();
            }
        }
        return new SamplerScan(entityId, ticksUsed, done, result.generation(), found >= 1 ? result.growth() : UNKNOWN,
                found >= 2 ? result.gain() : UNKNOWN, found >= 3 ? result.strength() : UNKNOWN, mask);
    }

    /** Whether {@code trait} is among the found traits; false until {@link #done}. */
    public boolean hasTrait(SpecimenTrait trait) {
        return done && (traitMask & trait.bit()) != 0;
    }

    @Override
    public CustomPacketPayload.Type<SamplerScan> type() {
        return TYPE;
    }
}
