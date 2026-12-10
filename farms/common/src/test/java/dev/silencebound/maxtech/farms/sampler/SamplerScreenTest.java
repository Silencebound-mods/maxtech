package dev.silencebound.maxtech.farms.sampler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.sampler.SamplerScreen.Problem;
import dev.silencebound.maxtech.farms.sampler.SamplerScreen.State;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The sampler screen's state choice (clear glass without a scannable target, errors only while targeting), its fade and
 * ring, and what the scan payload reveals when.
 */
class SamplerScreenTest {
    private static final Specimen BRED = new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace("zombie"),
            3, 4, 2, 6, EnumSet.of(SpecimenTrait.LUCKY));

    @Test
    void nonMobsAreNotScannable() {
        assertNull(SamplerScreen.problem(SamplerItem.Refusal.NOT_A_MOB, true));
        assertEquals(State.EMPTY, SamplerScreen.select(false, null, false));
        assertEquals(State.EMPTY, SamplerScreen.select(false, null, true), "no done screen without a target");
    }

    @Test
    void problemsComeInOrder() {
        assertEquals(Problem.NONE, SamplerScreen.problem(null, true));
        assertEquals(Problem.BOSS, SamplerScreen.problem(SamplerItem.Refusal.BOSS, false));
        assertEquals(Problem.NOT_SAMPLABLE, SamplerScreen.problem(SamplerItem.Refusal.PLAYER, true));
        assertEquals(Problem.NOT_SAMPLABLE, SamplerScreen.problem(SamplerItem.Refusal.BABY, true));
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
        for (int remaining = SamplerItem.BASE_USE_TICKS; remaining >= 1; remaining--) {
            if (SamplerScan.shouldSend(remaining, SamplerItem.BASE_USE_TICKS)) {
                sent.add(remaining);
            }
        }
        assertEquals(List.of(40, 30, 20, 10, 1), sent);
    }

    @Test
    void fastScansStillSendFiveAndRevealAllValues() {
        for (int total : new int[]{27, 20, 13, 8}) {
            List<Integer> sent = new ArrayList<>();
            for (int remaining = total; remaining >= 1; remaining--) {
                if (SamplerScan.shouldSend(remaining, total)) {
                    sent.add(remaining);
                }
            }
            assertTrue(sent.size() >= SamplerScan.STEPS && sent.size() <= SamplerScan.STEPS + 1,
                    "payloads of a " + total + " tick scan: " + sent);
            assertEquals(1, sent.getLast());
            SamplerScan last = SamplerScan.of(7, 1, total, BRED, 3);
            assertEquals(total, last.ticksUsed());
            assertTrue(last.done());
            assertEquals(0, SamplerScan.of(7, total, total, BRED, 3).growth(), "nothing found at the start");
        }
        assertEquals(4, SamplerScan.of(7, 20 - 5, 20, BRED, 3).growth(), "Growth after a quarter of a 20 tick scan");
        assertEquals(0, SamplerScan.of(7, 20 - 5, 20, BRED, 3).gain());
    }

    @Test
    void noVialIsItsOwnProblemAfterNoCharge() {
        assertEquals(Problem.NO_VIAL, SamplerScreen.problem(SamplerItem.Refusal.NO_VIAL, true));
        assertEquals(Problem.OUT_OF_RANGE, SamplerScreen.problem(SamplerItem.Refusal.NO_VIAL, false));
        assertEquals(State.ERROR, SamplerScreen.select(false, Problem.NO_VIAL, false));
    }

    @Test
    void stockLineKeyChangesWithEitherValue() {
        assertEquals(50, SamplerScreen.chargePercent(3200, 6400));
        assertEquals(100, SamplerScreen.chargePercent(9999, 6400));
        assertEquals(0, SamplerScreen.chargePercent(5, 0));
        assertNotEquals(SamplerScreen.stockKey(50, 3), SamplerScreen.stockKey(50, 2));
        assertNotEquals(SamplerScreen.stockKey(50, 3), SamplerScreen.stockKey(49, 3));
    }

    @Test
    void upgradeNumbers() {
        assertEquals(40, SamplerUpgrades.useTicks(40, 100));
        assertEquals(27, SamplerUpgrades.useTicks(40, 150));
        assertEquals(20, SamplerUpgrades.useTicks(40, 200));
        assertEquals(13, SamplerUpgrades.useTicks(40, 300));
        assertEquals(1, SamplerUpgrades.useTicks(40, 100_000));
        SamplerUpgrades.Kind range = SamplerUpgrades.Kind.RANGE;
        assertTrue(SamplerUpgrades.canApply(range, 0, 1));
        assertTrue(SamplerUpgrades.canApply(range, 1, 3));
        assertFalse(SamplerUpgrades.canApply(range, 2, 2), "the same tier is not an upgrade");
        assertFalse(SamplerUpgrades.canApply(range, 3, 1), "a lower tier is not an upgrade");
        assertFalse(SamplerUpgrades.canApply(range, 0, 4));
        assertTrue(SamplerUpgrades.canApply(SamplerUpgrades.Kind.MINERAL, 0, 1));
        assertFalse(SamplerUpgrades.canApply(SamplerUpgrades.Kind.MINERAL, 0, 2), "the mineral upgrade has one tier");
        assertTrue(SamplerUpgrades.canApply(SamplerUpgrades.Kind.BOTANY, 0, 1));
        assertFalse(SamplerUpgrades.canApply(SamplerUpgrades.Kind.BOTANY, 0, 2), "the botany upgrade has one tier");
        assertTrue(SamplerUpgrades.canApply(SamplerUpgrades.Kind.HUSBANDRY, 0, 1));
        assertFalse(SamplerUpgrades.canApply(SamplerUpgrades.Kind.HUSBANDRY, 0, 2),
                "the husbandry upgrade has one tier");
    }

    @Test
    void usageHintNamesWhatTheUpgradesSample() {
        assertEquals("tooltip.maxtech_farms.sampler.usage", SamplerUpgrades.usageKey(false, false, false));
        assertEquals("tooltip.maxtech_farms.sampler.usage_mineral", SamplerUpgrades.usageKey(true, false, false));
        assertEquals("tooltip.maxtech_farms.sampler.usage_botany", SamplerUpgrades.usageKey(false, true, false));
        assertEquals("tooltip.maxtech_farms.sampler.usage_husbandry", SamplerUpgrades.usageKey(false, false, true));
        assertEquals("tooltip.maxtech_farms.sampler.usage_mineral_botany", SamplerUpgrades.usageKey(true, true, false));
        assertEquals("tooltip.maxtech_farms.sampler.usage_botany_husbandry",
                SamplerUpgrades.usageKey(false, true, true));
        assertEquals("tooltip.maxtech_farms.sampler.usage_mineral_husbandry",
                SamplerUpgrades.usageKey(true, false, true));
        assertEquals("tooltip.maxtech_farms.sampler.usage_mineral_botany_husbandry",
                SamplerUpgrades.usageKey(true, true, true));
    }

    @Test
    void revealsValuesOneByOneAndTraitsLast() {
        SamplerScan first = SamplerScan.of(7, 40, 40, BRED, 3);
        assertEquals(new SamplerScan(7, 0, false, 3, 0, 0, 0, 0, 3), first);
        assertEquals(new SamplerScan(7, 10, false, 3, 4, 0, 0, 0, 3), SamplerScan.of(7, 30, 40, BRED, 3));
        assertEquals(new SamplerScan(7, 30, false, 3, 4, 2, 6, 0, 3), SamplerScan.of(7, 10, 40, BRED, 3));
        assertFalse(SamplerScan.of(7, 10, 40, BRED, 3).hasTrait(SpecimenTrait.LUCKY),
                "traits come with the last payload");
        SamplerScan last = SamplerScan.of(7, 1, 40, BRED, 3);
        assertEquals(new SamplerScan(7, SamplerItem.BASE_USE_TICKS, true, 3, 4, 2, 6, SpecimenTrait.LUCKY.bit(), 3),
                last);
        assertTrue(last.hasTrait(SpecimenTrait.LUCKY));
        assertFalse(last.hasTrait(SpecimenTrait.HARDY));
    }

    @Test
    void bossHasItsOwnProblemAndNoClass() {
        assertEquals(Problem.BOSS, SamplerScreen.problem(SamplerItem.Refusal.BOSS, true));
        assertEquals(Problem.NOT_SAMPLABLE, SamplerScreen.problem(SamplerItem.Refusal.PLAYER, true));
        assertEquals(State.ERROR, SamplerScreen.select(false, Problem.BOSS, false));
        assertEquals(SamplerScan.NO_CLASS, SamplerScan.of(7, 1, 40, BRED, SamplerScan.NO_CLASS).danger());
    }

    @Test
    void classAboveEveryMediumWarns() {
        assertTrue(SamplerScreen.aboveEveryMedium(5, 4));
        assertFalse(SamplerScreen.aboveEveryMedium(4, 4));
        assertFalse(SamplerScreen.aboveEveryMedium(1, 5));
        assertFalse(SamplerScreen.aboveEveryMedium(SamplerScan.NO_CLASS, 0), "no class, nothing to warn about");
    }

    @Test
    void previewShowsClassAndAllValuesBeforeSampling() {
        SamplerScan preview = SamplerScan.preview(7, BRED, 3);
        assertEquals(new SamplerScan(7, 0, false, 3, 4, 2, 6, 0, 3), preview);
        assertFalse(preview.hasTrait(SpecimenTrait.LUCKY), "traits stay hidden until the sample is done");
        assertEquals(3, SamplerScan.of(7, 40, 40, BRED, 3).danger(), "the class is known from the first payload");
    }

    @Test
    void payloadRoundTrips() {
        SamplerScan scan = SamplerScan.of(12345, 1, 40, BRED, 3);
        ByteBuf buffer = Unpooled.buffer();
        SamplerScan.STREAM_CODEC.encode(buffer, scan);
        assertEquals(scan, SamplerScan.STREAM_CODEC.decode(buffer));
    }
}
