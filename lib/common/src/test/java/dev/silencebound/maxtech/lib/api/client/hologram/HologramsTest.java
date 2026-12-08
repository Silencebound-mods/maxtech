package dev.silencebound.maxtech.lib.api.client.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HologramsTest {
    private static final MultiBufferSource NO_BUFFERS = type -> {
        throw new AssertionError("drew into the buffers");
    };

    @AfterEach
    void reset() {
        Holograms.setLimits(() -> Holograms.DEFAULT_VIEW_DISTANCE, () -> Holograms.DEFAULT_MAX_PER_CHUNK);
        Holograms.setShownSource(() -> true);
        Holograms.beginFrame();
        Holograms.flush(NO_BUFFERS);
    }

    /** Paints a queued panel's content without drawing; the render types need a running client. */
    private static final Holograms.EntryDrawer PAINT_ONLY = (entry, panel, pose, buffers) -> entry.painter()
            .paint(entry.content, pose, buffers, panel.width(), panel.height(), entry.time);

    private static HologramPanel panelAt(float x) {
        return new HologramPanel().anchor(x, 0, 0).size(2, 1).power(true, Long.MIN_VALUE);
    }

    @Test
    void queuedPanelsDrawOnceAtTheFlush() {
        Holograms.beginFrame();
        List<String> painted = new ArrayList<>();
        HologramPainter<String> painter = (content, pose, buffers, width, height, time) -> painted.add(content);
        assertTrue(Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(0), 1, 0.5, 0, 1L, 0F, painter, "vat"));
        assertEquals(List.of(), painted, "nothing is painted while block entities draw");
        assertEquals(1, Holograms.queued());
        Holograms.flush(NO_BUFFERS, PAINT_ONLY);
        assertEquals(List.of("vat"), painted, "the painter gets the content queued with the panel");
        assertEquals(0, Holograms.queued());
        Holograms.flush(NO_BUFFERS, PAINT_ONLY);
        assertEquals(List.of("vat"), painted, "a second flush draws nothing again");
    }

    @Test
    void panelsDrawFarthestFirst() {
        Holograms.beginFrame();
        List<String> painted = new ArrayList<>();
        HologramPainter<String> painter = (content, pose, buffers, width, height, time) -> painted.add(content);
        Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(3), 0, 0.5, 0, 1L, 0F, painter, "middle");
        Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(1), 0, 0.5, 0, 2L, 0F, painter, "near");
        Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(9), 0, 0.5, 0, 3L, 0F, painter, "far");
        Holograms.flush(NO_BUFFERS, PAINT_ONLY);
        assertEquals(List.of("far", "middle", "near"), painted);
    }

    @Test
    void aNewFrameDropsWhatTheLastOneQueued() {
        Holograms.beginFrame();
        Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(0), 1, 0.5, 0, 1L, 0F,
                (content, pose, buffers, width, height, time) -> {
                    throw new AssertionError("a stale panel painted " + content);
                }, "stale");
        Holograms.beginFrame();
        assertEquals(0, Holograms.queued());
        Holograms.flush(NO_BUFFERS);
    }

    @Test
    void queuedPanelsStillCountAgainstTheChunkCap() {
        Holograms.setLimits(() -> 48, () -> 2);
        Holograms.beginFrame();
        HologramPainter<String> painter = (content, pose, buffers, width, height, time) -> {
        };
        assertTrue(Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(0), 1, 0.5, 0, 1L, 0F, painter, "a"));
        assertTrue(Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(0), 1, 0.5, 0, 1L, 0F, painter, "b"));
        assertFalse(Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(0), 1, 0.5, 0, 1L, 0F, painter, "c"));
        assertEquals(2, Holograms.queued(), "the panel over the cap is not queued");
    }

    @Test
    void theQueueDoesNotGrowAcrossFrames() {
        HologramPainter<String> painter = (content, pose, buffers, width, height, time) -> {
        };
        Holograms.setLimits(() -> 48, () -> 256);
        Holograms.beginFrame();
        for (int i = 0; i < 40; i++) {
            Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(i % 8), 1, 0.5, 0, i, 0F, painter, "panel");
        }
        Holograms.flush(NO_BUFFERS, PAINT_ONLY);
        int made = Holograms.pooled();
        for (int frame = 0; frame < 5; frame++) {
            Holograms.beginFrame();
            for (int i = 0; i < 40; i++) {
                Holograms.draw(new PoseStack(), NO_BUFFERS, panelAt(i % 8), 1, 0.5, 0, i, 0F, painter, "panel");
            }
            Holograms.flush(NO_BUFFERS, PAINT_ONLY);
        }
        assertEquals(made, Holograms.pooled(), "later frames reuse the entries");
    }

    @Test
    void masterSwitchOffDrawsNothing() {
        Holograms.setShownSource(() -> false);
        Holograms.beginFrame();
        HologramPanel panel = new HologramPanel().anchor(0, 0, 0).size(2, 1).power(true, Long.MIN_VALUE);
        assertFalse(Holograms.draw(new PoseStack(), type -> {
            throw new AssertionError("a hidden panel drew");
        }, panel, 1, 0.5, 0, 1L, 0F, (content, pose, buffers, width, height, time) -> {
            throw new AssertionError("a hidden panel painted " + content);
        }, "panel"), "a panel next to the camera is hidden by the switch");
        assertFalse(Holograms.drawChart(new PoseStack(), type -> {
            throw new AssertionError("a hidden chart drew");
        }, panel, new HologramChart().count(1).set(0, 1F), 1, 0.5, 0, 1L, 0F));
        assertFalse(Holograms.shown());
    }

    @Test
    void steadyOnceTheFadeIsOver() {
        assertEquals(1F, Holograms.visibility(true, 100, 100 + Holograms.FADE_IN_TICKS));
        assertEquals(0F, Holograms.visibility(false, 100, 100 + Holograms.FADE_OUT_TICKS));
        assertEquals(0F, Holograms.visibility(false, Long.MIN_VALUE, 5));
        assertEquals(1F, Holograms.visibility(true, Long.MIN_VALUE, 5));
    }

    @Test
    void powerUpRisesSmoothlyWithoutDips() {
        assertEquals(0F, Holograms.visibility(true, 0, 0F), "starts dark");
        float last = 0F;
        for (float t = 0F; t <= Holograms.FADE_IN_TICKS + 2; t += 0.1F) {
            float visible = Holograms.visibility(true, 0, t);
            assertTrue(visible >= last, "never drops: " + last + " then " + visible + " at " + t);
            last = visible;
        }
        assertEquals(1F, last);
        assertTrue(Holograms.visibility(true, 0, 1.5F) > 0F && Holograms.visibility(true, 0, 1.5F) < 1F);
    }

    @Test
    void switchingOffFallsSmoothlyWithoutDips() {
        assertEquals(1F, Holograms.visibility(false, 0, 0F), "starts fully visible");
        float last = 1F;
        for (float t = 0F; t <= Holograms.FADE_OUT_TICKS + 2; t += 0.1F) {
            float visible = Holograms.visibility(false, 0, t);
            assertTrue(visible <= last, "never rises: " + last + " then " + visible + " at " + t);
            last = visible;
        }
        assertEquals(0F, last);
    }

    @Test
    void chunkCapCountsPerChunkAndFrame() {
        Holograms.setLimits(() -> 48, () -> 2);
        Holograms.beginFrame();
        assertTrue(Holograms.claim(1L));
        assertTrue(Holograms.claim(1L));
        assertFalse(Holograms.claim(1L), "third panel of chunk 1 is over the cap");
        assertTrue(Holograms.claim(2L), "other chunks have their own count");
        Holograms.beginFrame();
        assertTrue(Holograms.claim(1L), "a new frame starts again");
    }

    @Test
    void panelsBeyondTheViewDistanceAreSkippedWithoutClaiming() {
        Holograms.setLimits(() -> 16, () -> 1);
        Holograms.beginFrame();
        HologramPanel panel = new HologramPanel().anchor(0, 0, 0).size(2, 1).power(true, Long.MIN_VALUE);
        // A skipped panel never reaches the buffers, so none are needed here.
        assertFalse(Holograms.draw(new PoseStack(), type -> {
            throw new AssertionError("a skipped panel drew");
        }, panel, 17, 0.5, 0, 1L, 0F, (content, pose, buffers, width, height, time) -> {
            throw new AssertionError("a skipped panel painted " + content);
        }, "panel"), "17 blocks away is past 16");
        assertTrue(Holograms.claim(1L), "the skipped panel left its chunk's cap alone");
    }

    @Test
    void chartColumnsGrowInAndEaseToNewValues() {
        HologramChart chart = new HologramChart().count(2).set(0, 0.8F).set(1, 2F);
        assertEquals(1F, chart.target(1), "shares are clamped to 1");
        chart.ease(0F);
        assertEquals(0F, chart.shown(0), "a new column starts at nothing");
        chart.ease(5F);
        float early = chart.shown(0);
        assertTrue(early > 0F && early < 0.8F, "grows in: " + early);
        chart.ease(200F);
        chart.ease(400F);
        assertEquals(0.8F, chart.shown(0), 0.002F);
        chart.set(0, 0.2F).ease(405F);
        assertTrue(chart.shown(0) < 0.8F && chart.shown(0) > 0.2F, "eases down");
        assertEquals(0F, chart.shown(5), "outside the count");
        assertEquals(HologramChart.MAX_BARS, new HologramChart().count(99).count());
    }
}
