package dev.silencebound.maxtech.farms.sampler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.sampler.SamplerScreen.Problem;
import dev.silencebound.maxtech.farms.sampler.SamplerScreen.State;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.resources.Identifier;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import org.junit.jupiter.api.Test;

/**
 * The sampler screen's state choice (clear glass without a scannable target, errors only while targeting), its fade and
 * ring, and what the scan payload reveals when.
 */
class SamplerScreenTest {
    private static final Specimen BRED = new Specimen(SpecimenKind.MOB, Identifier.withDefaultNamespace("zombie"), 3, 4,
            2, 6, EnumSet.of(SpecimenTrait.LUCKY));

    @Test
    void nonMobsAreNotScannable() {
        assertNull(SamplerScreen.problem(SamplerItem.Refusal.NOT_A_MOB, true));
        assertEquals(State.EMPTY, SamplerScreen.select(false, null, false));
        assertEquals(State.EMPTY, SamplerScreen.select(false, null, true), "no done screen without a target");
    }

    @Test
    void problemsComeInOrder() {
        assertEquals(Problem.NONE, SamplerScreen.problem(null, true));
        assertEquals(Problem.NOT_SAMPLABLE, SamplerScreen.problem(SamplerItem.Refusal.BOSS, false));
        assertEquals(Problem.NOT_SAMPLABLE, SamplerScreen.problem(SamplerItem.Refusal.PLAYER, true));
        assertEquals(Problem.OUT_OF_RANGE, SamplerScreen.problem(SamplerItem.Refusal.NO_CHARGE, false));
        assertEquals(Problem.OUT_OF_RANGE, SamplerScreen.problem(null, false));
        assertEquals(Problem.NO_CHARGE, SamplerScreen.problem(SamplerItem.Refusal.NO_CHARGE, true));
    }

    @Test
    void statesFollowTheTarget() {
        assertEquals(State.TARGETING, SamplerScreen.select(false, Problem.NONE, false));
        assertEquals(State.ERROR, SamplerScreen.select(false, Problem.OUT_OF_RANGE, false));
        assertEquals(State.DONE, SamplerScreen.select(false, Problem.NONE, true));
        assertEquals(State.DONE, SamplerScreen.select(false, Problem.NO_CHARGE, true), "the last charge's sample");
        assertEquals(State.SCANNING, SamplerScreen.select(true, Problem.NONE, true));
        assertEquals(State.SCANNING, SamplerScreen.select(true, null, false), "the mob moved out of the crosshair");
    }

    @Test
    void doneShowsForAWhile() {
        assertFalse(SamplerScreen.doneShowing(0, 10_000));
        assertTrue(SamplerScreen.doneShowing(10_000, 10_000 + SamplerScreen.DONE_MILLIS - 1));
        assertFalse(SamplerScreen.doneShowing(10_000, 10_000 + SamplerScreen.DONE_MILLIS));
    }

    @Test
    void fadesInAndOut() {
        float half = SamplerScreen.FADE_SECONDS / 2;
        assertEquals(0.5F, SamplerScreen.fade(0, true, half), 1e-5F);
        assertEquals(1F, SamplerScreen.fade(0.9F, true, half));
        assertEquals(0.5F, SamplerScreen.fade(1, false, half), 1e-5F);
        assertEquals(0F, SamplerScreen.fade(0.1F, false, half));
    }

    @Test
    void ringLightsWithProgress() {
        assertEquals(0, SamplerScreen.litSegments(0, 48));
        assertEquals(24, SamplerScreen.litSegments(0.5F, 48));
        assertEquals(48, SamplerScreen.litSegments(1.2F, 48));
        assertEquals(32, SamplerScreen.tenths(3.24));
    }

    @Test
    void canvasKeepsUnitsSquare() {
        assertEquals(9.4 / 5.9, (double) SamplerScreen.WIDTH / SamplerScreen.HEIGHT, 0.01);
    }

    @Test
    void sendsEveryIntervalAndOnCompletion() {
        List<Integer> sent = new ArrayList<>();
        for (int remaining = SamplerItem.USE_TICKS; remaining >= 1; remaining--) {
            if (SamplerScan.shouldSend(remaining)) {
                sent.add(remaining);
            }
        }
        assertEquals(List.of(40, 30, 20, 10, 1), sent);
    }

    @Test
    void revealsValuesOneByOneAndTraitsLast() {
        SamplerScan first = SamplerScan.of(7, 40, BRED);
        assertEquals(new SamplerScan(7, 0, false, 3, 0, 0, 0, 0), first);
        assertEquals(new SamplerScan(7, 10, false, 3, 4, 0, 0, 0), SamplerScan.of(7, 30, BRED));
        assertEquals(new SamplerScan(7, 30, false, 3, 4, 2, 6, 0), SamplerScan.of(7, 10, BRED));
        assertFalse(SamplerScan.of(7, 10, BRED).hasTrait(SpecimenTrait.LUCKY), "traits come with the last payload");
        SamplerScan last = SamplerScan.of(7, 1, BRED);
        assertEquals(new SamplerScan(7, SamplerItem.USE_TICKS, true, 3, 4, 2, 6, SpecimenTrait.LUCKY.bit()), last);
        assertTrue(last.hasTrait(SpecimenTrait.LUCKY));
        assertFalse(last.hasTrait(SpecimenTrait.HARDY));
    }

    @Test
    void payloadRoundTrips() {
        SamplerScan scan = SamplerScan.of(12345, 1, BRED);
        ByteBuf buffer = Unpooled.buffer();
        SamplerScan.STREAM_CODEC.encode(buffer, scan);
        assertEquals(scan, SamplerScan.STREAM_CODEC.decode(buffer));
    }
}
