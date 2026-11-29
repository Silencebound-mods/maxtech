package dev.silencebound.maxtech.storage.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.junit.jupiter.api.Test;

class DisplayStylesTest {
    @Test
    void referencePrefersTargetThenMaxThenPeak() {
        assertEquals(5, DisplayStyles.reference(5, 10, 20));
        assertEquals(10, DisplayStyles.reference(0, 10, 20));
        assertEquals(20, DisplayStyles.reference(0, 0, 20));
        assertEquals(0, DisplayStyles.reference(0, 0, -3));
    }

    @Test
    void fractionIsClamped() {
        assertEquals(0.5, DisplayStyles.fraction(5, 10));
        assertEquals(1.0, DisplayStyles.fraction(50, 10));
        assertEquals(0.0, DisplayStyles.fraction(-5, 10));
        assertEquals(0.0, DisplayStyles.fraction(5, 0));
    }

    @Test
    void trendHasADeadBand() {
        assertEquals(1, DisplayStyles.trend(100, 130));
        assertEquals(-1, DisplayStyles.trend(100, 70));
        assertEquals(0, DisplayStyles.trend(1000, 1010));
        assertEquals(0, DisplayStyles.trend(0, 0));
        assertEquals(1, DisplayStyles.trend(0, 1));
    }

    @Test
    void lightThresholdsFollowTheDirection() {
        StyleSettings filling = StyleSettings.DEFAULT;
        assertEquals(ScreenRows.GOOD, DisplayStyles.tone(74, filling));
        assertEquals(ScreenRows.WARN, DisplayStyles.tone(75, filling));
        assertEquals(ScreenRows.BAD, DisplayStyles.tone(90, filling));
        StyleSettings low = new StyleSettings(0, 25, 10, true);
        assertEquals(ScreenRows.GOOD, DisplayStyles.tone(26, low));
        assertEquals(ScreenRows.WARN, DisplayStyles.tone(25, low));
        assertEquals(ScreenRows.BAD, DisplayStyles.tone(10, low));
    }

    @Test
    void parsesAmounts() {
        assertEquals(0, DisplayStyles.parseAmount("  "));
        assertEquals(2000, DisplayStyles.parseAmount("2000"));
        assertEquals(2000, DisplayStyles.parseAmount("2,000"));
        assertEquals(2000, DisplayStyles.parseAmount("2k"));
        assertEquals(1500, DisplayStyles.parseAmount("1.5k"));
        assertEquals(1_250_000, DisplayStyles.parseAmount("1.25M"));
        assertEquals(-1, DisplayStyles.parseAmount("lots"));
        assertEquals(-1, DisplayStyles.parseAmount("-5"));
        assertEquals(-1, DisplayStyles.parseAmount("."));
        assertEquals(-1, DisplayStyles.parseAmount("1.2345k"));
        assertEquals(-1, DisplayStyles.parseAmount("99999999999P"));
    }

    @Test
    void lightPresetsCycleAndKeepTheTarget() {
        StyleSettings style = new StyleSettings(500, 75, 90, false);
        StyleSettings next = style.nextLight();
        assertEquals(500, next.target());
        assertEquals(90, next.warn());
        StyleSettings wrapped = next.nextLight().nextLight().nextLight();
        assertEquals(75, wrapped.warn());
        assertEquals(75 | 90 << 7, style.packLight());
    }

    /** A save written before styles existed has no "style" field and loads with the defaults. */
    @Test
    void oldSettingsLoadWithDefaultStyle() {
        JsonObject old = new JsonObject();
        old.addProperty("mode", "bar");
        old.addProperty("window", 120);
        DisplaySettings loaded = DisplaySettings.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertEquals(DisplayMode.BAR, loaded.mode());
        assertEquals(StyleSettings.DEFAULT, loaded.style());
    }

    @Test
    void styleRoundTripsAndClamps() {
        DisplaySettings settings = DisplaySettings.DEFAULT.withMode(DisplayMode.GAUGE)
                .withStyle(new StyleSettings(1240, 25, 10, true));
        var json = DisplaySettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow();
        assertEquals(settings, DisplaySettings.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        StyleSettings wild = new StyleSettings(Long.MAX_VALUE, 500, -5, false);
        assertEquals(StyleSettings.MAX_TARGET, wild.target());
        assertEquals(100, wild.warn());
        assertEquals(0, wild.bad());
    }

    /** A style saved before the icon pin existed loads cycling; the pin round-trips and survives the light cycle. */
    @Test
    void iconPinDefaultsOffAndRoundTrips() {
        JsonObject oldStyle = new JsonObject();
        oldStyle.addProperty("target", 40);
        oldStyle.addProperty("warn", 50);
        JsonObject old = new JsonObject();
        old.add("style", oldStyle);
        StyleSettings loaded = DisplaySettings.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().style();
        assertEquals(40, loaded.target());
        assertFalse(loaded.pinIcon());
        DisplaySettings pinned = DisplaySettings.DEFAULT.withStyle(loaded.withPinIcon(true));
        var json = DisplaySettings.CODEC.encodeStart(JsonOps.INSTANCE, pinned).getOrThrow();
        assertEquals(pinned, DisplaySettings.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        assertTrue(pinned.style().nextLight().pinIcon());
        assertTrue(pinned.style().withTarget(5).pinIcon());
    }

    /** Mode ids are saved and sent: they never change. */
    @Test
    void modeIdsAreStable() {
        assertEquals(3, DisplayMode.BIG.id());
        assertEquals(4, DisplayMode.PROGRESS.id());
        assertEquals(5, DisplayMode.LIGHT.id());
        assertEquals(6, DisplayMode.GAUGE.id());
        assertEquals(7, DisplayMode.RING.id());
        assertEquals(8, DisplayMode.SPARK.id());
        assertEquals(9, DisplayMode.GRID.id());
        assertEquals(10, DisplayMode.TABLE.id());
        assertEquals(11, DisplayMode.STACK.id());
        assertEquals(12, DisplayMode.ETA.id());
        assertEquals(13, DisplayMode.HIST.id());
        assertEquals(14, DisplayMode.TICKER.id());
        assertEquals(DisplayMode.VALUE, DisplayMode.byId(99));
    }

    @Test
    void sourceIdsAreStable() {
        assertEquals(16, DisplaySourceKind.TOP_ITEMS.id());
        assertEquals(17, DisplaySourceKind.STORAGE_KINDS.id());
        assertEquals(DisplaySourceKind.TOP_ITEMS, DisplaySourceKind.byId(16));
    }

    @Test
    void newModesBelongToTheirSources() {
        assertTrue(DisplayMode.GRID.drawnFor(DisplaySourceKind.TOP_ITEMS));
        assertFalse(DisplayMode.GRID.drawnFor(DisplaySourceKind.POWER_STORED));
        assertTrue(DisplayMode.STACK.drawnFor(DisplaySourceKind.STORAGE_KINDS));
        assertTrue(DisplayMode.HIST.drawnFor(DisplaySourceKind.HISTORY));
        assertFalse(DisplayMode.HIST.drawnFor(DisplaySourceKind.TEXT));
        assertTrue(DisplayMode.TICKER.drawnFor(DisplaySourceKind.TEXT));
        assertTrue(DisplayMode.TICKER.drawnFor(DisplaySourceKind.LOGIC_NOTICES));
        assertFalse(DisplayMode.TICKER.drawnFor(DisplaySourceKind.PRODUCTION));
        assertTrue(DisplayMode.GAUGE.drawnFor(DisplaySourceKind.POWER_STORED));
        assertFalse(DisplayMode.GAUGE.drawnFor(DisplaySourceKind.TOP_ITEMS));
        assertTrue(DisplayMode.ETA.usesTarget());
    }

    @Test
    void etaCountsDownToTheReferenceOrToEmpty() {
        // 100 more in 200 ticks: 400 left to a reference of 500 from 100 takes 800 ticks.
        assertEquals(800, DisplayStyles.eta(0, 100, 200, 100, 500));
        // Falling by 50 in 100 ticks from 100: empty in 200 ticks.
        assertEquals(-200, DisplayStyles.eta(150, 100, 100, 100, 0));
        assertEquals(0, DisplayStyles.eta(100, 101, 200, 101, 500));
        assertEquals(0, DisplayStyles.eta(0, 100, 0, 100, 500));
        // Rising without a reference, or already past it.
        assertEquals(0, DisplayStyles.eta(0, 100, 200, 100, 0));
        assertEquals(0, DisplayStyles.eta(0, 100, 200, 600, 500));
        // Further off than a hundred days reads as steady.
        assertEquals(0, DisplayStyles.eta(0, 100, 20, 100, 1_000_000_000_000L));
    }

    @Test
    void durationsPickTheirUnit() {
        assertEquals(DisplayStyles.SECONDS, DisplayStyles.unit(20 * 59));
        assertEquals(DisplayStyles.MINUTES, DisplayStyles.unit(-20 * 60));
        assertEquals(DisplayStyles.HOURS, DisplayStyles.unit(72_000 * 3));
        assertEquals(DisplayStyles.DAYS, DisplayStyles.unit(72_000 * 48));
        assertEquals(3, DisplayStyles.amount(72_000 * 3, DisplayStyles.HOURS));
        assertEquals(1, DisplayStyles.amount(5, DisplayStyles.SECONDS));
        assertEquals(21, DisplayStyles.amount(-1200 * 20 - 1, DisplayStyles.MINUTES));
    }

    @Test
    void hourlyBarsAverageTheirPoints() {
        // Points every 30 minutes (36000 ticks), five of them: the newest two are the last hour's bar.
        long[] sums = new long[3];
        int[] counts = new int[3];
        DisplayStyles.hourly(LongArrayList.of(10, 20, 30, 40, 50), 36_000, sums, counts);
        assertEquals(10, sums[0]);
        assertEquals(25, sums[1]);
        assertEquals(45, sums[2]);
        DisplayStyles.hourly(LongArrayList.of(10, 20), 36_000, sums, counts);
        assertEquals(-1, sums[0]);
        assertEquals(-1, sums[1]);
        assertEquals(15, sums[2]);
    }
}
