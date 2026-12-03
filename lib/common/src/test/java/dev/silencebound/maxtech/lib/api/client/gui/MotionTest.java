package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.List;
import org.junit.jupiter.api.Test;

class MotionTest {
    @Test
    void progressAndEasingStayBetweenZeroAndOne() {
        assertEquals(0.0F, Motion.progress(-10, 100));
        assertEquals(0.5F, Motion.progress(50, 100));
        assertEquals(1.0F, Motion.progress(500, 100));
        assertEquals(1.0F, Motion.progress(0, 0), "a zero duration is done at once");
        assertEquals(0.0F, Motion.easeOut(-1.0F));
        assertEquals(1.0F, Motion.easeOut(2.0F));
        assertTrue(Motion.easeOut(0.5F) > 0.5F, "ease-out is ahead of linear halfway");
        float last = 0.0F;
        for (int i = 1; i <= 20; i++) {
            float now = Motion.easeOut(i / 20.0F);
            assertTrue(now >= last, "the curve never goes back");
            last = now;
        }
        assertEquals(7, Motion.lerp(0, 10, 0.66F), "whole pixels");
    }

    @Test
    void fadesMoveByFrameTimeAndJumpWithoutMotion() {
        Motion.Fade fade = new Motion.Fade();
        assertEquals(0.0F, fade.update(false, 1000, GuiMotion.FULL), "the first frame shows the state as it is");
        assertEquals(0.5F, fade.update(true, 1000 + Motion.HOVER_IN_MS / 2, GuiMotion.FULL), 0.02F);
        assertEquals(1.0F, fade.update(true, 1000 + Motion.HOVER_IN_MS * 2, GuiMotion.FULL), "capped at full");
        float out = fade.update(false, 1000 + Motion.HOVER_IN_MS * 2 + 20, GuiMotion.FULL);
        assertTrue(out > 0.8F && out < 1.0F, "fading out is slower than in: " + out);
        assertEquals(0.0F, fade.update(false, 99_999, GuiMotion.OFF), "no motion jumps");
        assertEquals(1.0F, fade.update(true, 99_999, GuiMotion.OFF));
        Motion.Fade stalled = new Motion.Fade();
        stalled.update(false, 0, GuiMotion.MINIMAL);
        assertTrue(stalled.update(true, 10_000, GuiMotion.MINIMAL) < 1.0F, "a stalled frame advances one step only");
    }

    @Test
    void tweensEaseToTargetsAndBarsNeverShowMore() {
        Motion.Tween tween = new Motion.Tween();
        assertEquals(10, tween.to(10, 0, 100), "the first value is shown at once");
        assertEquals(10, tween.to(50, 1000, 100));
        long half = tween.value(1050, 100);
        assertTrue(half > 30 && half < 50, "halfway is past the middle: " + half);
        assertEquals(50, tween.value(1100, 100));
        assertEquals(20, tween.upTo(20, 1200, 100), "a drop shows at once");
        assertEquals(20, tween.upTo(80, 1300, 100));
        assertTrue(tween.value(1350, 100) <= 80);
        assertEquals(30, tween.to(30, 1400, 0), "zero duration jumps");
    }

    @Test
    void pressesShowForAShortTimeUnlessMotionIsOff() {
        assertTrue(Motion.held(1000, 1000 + Motion.PRESS_MS - 1, GuiMotion.MINIMAL));
        assertFalse(Motion.held(1000, 1000 + Motion.PRESS_MS, GuiMotion.FULL));
        assertFalse(Motion.held(1000, 1010, GuiMotion.OFF));
        assertFalse(Motion.held(Long.MIN_VALUE / 2, 1000, GuiMotion.FULL), "never pressed");
    }

    @Test
    void theLevelFollowsItsSource() {
        try {
            Motion.setLevelSource(() -> "off");
            assertEquals(GuiMotion.OFF, Motion.level());
        } finally {
            Motion.setLevelSource(GuiMotion.FULL::configName);
        }
    }

    @Test
    void tabRowsSlideWithFullMotionAndJumpWithout() {
        AccentTabRow row = new AccentTabRow(0, 0, List.of(AccentTabRow.Tab.text("a"), AccentTabRow.Tab.text("b")),
                new int[]{10, 10});
        row.slide(1000, GuiMotion.FULL);
        assertEquals(0, row.litX());
        row.setActive(1);
        row.slide(1001, GuiMotion.FULL);
        assertTrue(row.litX() < 12, "still sliding: " + row.litX());
        row.slide(1000 + Motion.SLIDE_MS + 1, GuiMotion.FULL);
        assertEquals(12, row.litX(), "arrived");
        row.setActive(0);
        row.slide(2000, GuiMotion.OFF);
        assertEquals(0, row.litX(), "no motion jumps");
        row.setActive(1);
        row.slide(2001, GuiMotion.MINIMAL);
        assertEquals(12, row.litX(), "minimal motion does not slide tabs");
    }

    @Test
    void barsEaseUpOnlyWithFullMotion() {
        AccentProgress bar = new AccentProgress(0, 0, AccentProgress.Shape.ARROW, AccentTheme.LIB, () -> 0, () -> 1);
        try {
            Motion.setLevelSource(() -> "off");
            bar.eased(0);
            assertEquals(20, bar.eased(20), "off shows the value at once");
            Motion.setLevelSource(() -> "full");
            bar.eased(0);
            assertTrue(bar.eased(20) < 20, "full eases up");
        } finally {
            Motion.setLevelSource(GuiMotion.FULL::configName);
        }
    }

    @Test
    void theFittedThemeCacheStaysSmall() {
        try {
            Accent.setThemeSource(() -> "light");
            for (int i = 0; i < 3 * Accent.FITTED_MAX; i++) {
                Accent.theme(
                        new AccentTheme(0xFF000000 | i, 0xFF101010, 0xFF202020, 0xFF303030, 0xFF404040, 0xFF505050));
            }
            assertTrue(Accent.fittedCount(GuiTheme.LIGHT) <= Accent.FITTED_MAX);
        } finally {
            Accent.setThemeSource(GuiTheme.DARK::configName);
        }
    }
}
