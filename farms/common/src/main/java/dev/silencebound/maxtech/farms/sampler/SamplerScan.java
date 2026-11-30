package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.lib.shim.misc.StreamCodecs;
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
 *            ticks of sampling so far, 0 to the sample's length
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
 * @param danger
 *            the mob's danger class level, 1 to 5, known from the start; {@link #NO_CLASS} for none
 */
public record SamplerScan(int entityId, int ticksUsed, boolean done, int generation, int growth, int gain, int strength,
        int traitMask, int danger) implements CustomPacketPayload {
    /** A value not found yet. */
    public static final int UNKNOWN = 0;
    /** The danger level of a mob without a class. */
    public static final int NO_CLASS = 0;
    /** Payload steps in a sample: up to four while running and the last one, whatever the scan speed. */
    public static final int STEPS = 4;

    public static final CustomPacketPayload.Type<SamplerScan> TYPE = new CustomPacketPayload.Type<>(
            MaxtechFarms.id("sampler_scan"));
    public static final StreamCodec<ByteBuf, SamplerScan> STREAM_CODEC = StreamCodecs.composite(ByteBufCodecs.VAR_INT,
            SamplerScan::entityId, ByteBufCodecs.VAR_INT, SamplerScan::ticksUsed, ByteBufCodecs.BOOL, SamplerScan::done,
            ByteBufCodecs.VAR_INT, SamplerScan::generation, ByteBufCodecs.VAR_INT, SamplerScan::growth,
            ByteBufCodecs.VAR_INT, SamplerScan::gain, ByteBufCodecs.VAR_INT, SamplerScan::strength,
            ByteBufCodecs.VAR_INT, SamplerScan::traitMask, ByteBufCodecs.VAR_INT, SamplerScan::danger,
            SamplerScan::new);

    /** Ticks between two payloads in a sample of {@code total} ticks. */
    public static int interval(int total) {
        return Math.max(1, (total + STEPS - 1) / STEPS);
    }

    /**
     * Whether the server sends a payload in the sampling tick with {@code remaining} use ticks left (the count before
     * this tick's decrement) of a sample of {@code total} ticks: every {@link #interval} ticks from the first, and in
     * the tick that completes.
     */
    public static boolean shouldSend(int remaining, int total) {
        return remaining == 1 || (total - remaining) % interval(total) == 0;
    }

    /**
     * The payload for a sample of {@code entityId} of {@code total} ticks that will give {@code result}, with
     * {@code remaining} use ticks left: Growth after the first quarter, Gain after the second, Strength after the
     * third, and everything in the completing tick. {@code danger} is the mob's class level or {@link #NO_CLASS}.
     */
    public static SamplerScan of(int entityId, int remaining, int total, Specimen result, int danger) {
        boolean done = remaining == 1;
        int ticksUsed = done ? total : total - remaining;
        int found = done ? 3 : Math.min(3, ticksUsed / interval(total));
        int mask = 0;
        if (done) {
            for (SpecimenTrait trait : result.traits()) {
                mask |= trait.bit();
            }
        }
        return new SamplerScan(entityId, ticksUsed, done, result.generation(), found >= 1 ? result.growth() : UNKNOWN,
                found >= 2 ? result.gain() : UNKNOWN, found >= 3 ? result.strength() : UNKNOWN, mask, danger);
    }

    /**
     * What the screen shows while the player only targets the mob: the values a sample of it would give and its class,
     * no traits yet. The client works it out itself; nothing is sent.
     */
    public static SamplerScan preview(int entityId, Specimen result, int danger) {
        return new SamplerScan(entityId, 0, false, result.generation(), result.growth(), result.gain(),
                result.strength(), 0, danger);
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
