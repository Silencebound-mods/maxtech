package dev.silencebound.maxtech.storage.display;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.serialization.JsonOps;
import com.google.gson.JsonObject;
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

    /** Mode ids are saved and sent: they never change. */
    @Test
    void modeIdsAreStable() {
        assertEquals(3, DisplayMode.BIG.id());
        assertEquals(4, DisplayMode.PROGRESS.id());
        assertEquals(5, DisplayMode.LIGHT.id());
        assertEquals(6, DisplayMode.GAUGE.id());
        assertEquals(7, DisplayMode.RING.id());
        assertEquals(8, DisplayMode.SPARK.id());
        assertEquals(DisplayMode.VALUE, DisplayMode.byId(99));
    }
}
