package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.List;
import org.junit.jupiter.api.Test;

class GuiThemeTest {
    /** A mint theme like Farms', to check that fitting works for any mod's colours. */
    private static final AccentTheme MINT = new AccentTheme(0xFF5FE08A, 0xFF1D7A45, 0xFF5FE08A, 0xFF1D7A45, 0xFFB8EFC9,
            0xFF5FE08A);
    /** A deep blue theme, whose colours need lightening for high contrast. */
    private static final AccentTheme DEEP = new AccentTheme(0xFF1F3F8F, 0xFF10204A, 0xFF3060C0, 0xFF102040, 0xFF6080C0,
            0xFF3050A0);

    @Test
    void configValuesPickThemesAndUnknownOnesFallBack() {
        assertEquals(GuiTheme.DARK, GuiTheme.fromConfig("dark"));
        assertEquals(GuiTheme.LIGHT, GuiTheme.fromConfig("light"));
        assertEquals(GuiTheme.HIGH_CONTRAST, GuiTheme.fromConfig("high_contrast"));
        assertEquals(GuiTheme.DARK, GuiTheme.fromConfig("purple"));
        assertEquals(GuiMotion.FULL, GuiMotion.fromConfig("full"));
        assertEquals(GuiMotion.MINIMAL, GuiMotion.fromConfig("minimal"));
        assertEquals(GuiMotion.OFF, GuiMotion.fromConfig("off"));
        assertEquals(GuiMotion.FULL, GuiMotion.fromConfig(""));
    }

    @Test
    void motionLevelsSayWhatMoves() {
        assertTrue(GuiMotion.FULL.hovers() && GuiMotion.FULL.transitions());
        assertTrue(GuiMotion.MINIMAL.hovers() && !GuiMotion.MINIMAL.transitions());
        assertTrue(!GuiMotion.OFF.hovers() && !GuiMotion.OFF.transitions());
    }

    @Test
    void accentFollowsTheThemeSource() {
        try {
            Accent.setThemeSource(() -> "light");
            assertSame(Palette.LIGHT, Accent.palette());
            assertEquals(Palette.fit(AccentTheme.LIB, GuiTheme.LIGHT), Accent.theme());
            assertSame(Accent.theme(MINT), Accent.theme(MINT), "fitted themes are cached");
            Accent.setThemeSource(() -> "dark");
            assertSame(Palette.DARK, Accent.palette());
            assertSame(MINT, Accent.theme(MINT), "the dark theme keeps a mod's colours");
        } finally {
            Accent.setThemeSource(GuiTheme.DARK::configName);
        }
    }

    @Test
    void fittingTwiceChangesNothing() {
        for (GuiTheme look : GuiTheme.values()) {
            for (AccentTheme theme : List.of(AccentTheme.LIB, MINT, DEEP)) {
                AccentTheme once = Palette.fit(theme, look);
                assertEquals(once, Palette.fit(once, look), look + " " + theme);
            }
        }
    }

    @Test
    void highContrastReachesSevenToOne() {
        Palette p = Palette.HIGH_CONTRAST;
        double need = Palette.HIGH_CONTRAST_TEXT;
        for (int colour : new int[]{p.label(), p.dim(), p.slotEdge(), p.amber(), p.red(), p.green(), p.gold(),
                p.bright()}) {
            assertAtLeast(need, colour, p.panel());
        }
        for (AccentTheme theme : List.of(AccentTheme.LIB, MINT, DEEP)) {
            AccentTheme fitted = Palette.fit(theme, GuiTheme.HIGH_CONTRAST);
            assertAtLeast(need, fitted.text(), p.panel());
            assertAtLeast(need, fitted.heading(), p.panel());
            assertAtLeast(need, fitted.accent(), p.panel());
            assertAtLeast(need, fitted.text(), fitted.accentDim());
        }
    }

    @Test
    void lightAndDarkTextReadsOnPanelsSlotsAndLitFaces() {
        Palette light = Palette.LIGHT;
        for (int colour : new int[]{light.label(), light.amber(), light.red(), light.green(), light.gold()}) {
            assertAtLeast(Palette.TEXT_CONTRAST, colour, light.panel());
            assertAtLeast(Palette.TEXT_CONTRAST, colour, light.slot());
        }
        for (AccentTheme theme : List.of(AccentTheme.LIB, MINT, DEEP)) {
            AccentTheme fitted = Palette.fit(theme, GuiTheme.LIGHT);
            assertAtLeast(Palette.TEXT_CONTRAST, fitted.text(), light.panel());
            assertAtLeast(Palette.TEXT_CONTRAST, fitted.text(), light.slot());
            assertAtLeast(Palette.TEXT_CONTRAST, fitted.text(), fitted.accentDim());
            assertAtLeast(Palette.TEXT_CONTRAST, fitted.heading(), light.panel());
            assertAtLeast(Palette.LINE_CONTRAST, fitted.accent(), light.panel());
        }
        Palette dark = Palette.DARK;
        assertAtLeast(Palette.TEXT_CONTRAST, dark.label(), dark.panel());
        assertAtLeast(Palette.TEXT_CONTRAST, AccentTheme.LIB.text(), dark.panel());
        assertAtLeast(Palette.TEXT_CONTRAST, AccentTheme.LIB.text(), AccentTheme.LIB.accentDim());
        assertAtLeast(Palette.LINE_CONTRAST, AccentTheme.LIB.accent(), dark.panel());
    }

    @Test
    void contrastMatchesWcag() {
        assertEquals(21.0, Palette.contrast(0xFF000000, 0xFFFFFFFF), 0.01);
        assertEquals(1.0, Palette.contrast(0xFF777777, 0xFF777777), 0.001);
    }

    @Test
    void tagsPickTheInkThatReads() {
        assertEquals(0xFF0C0E10, AccentTag.ink(Palette.DARK.green()));
        assertEquals(0xFFFFFFFF, AccentTag.ink(Palette.LIGHT.red()));
    }

    private static void assertAtLeast(double ratio, int colour, int on) {
        double actual = Palette.contrast(colour, on);
        assertTrue(actual >= ratio, String.format("%08X on %08X is %.2f:1, needs %.1f:1", colour, on, actual, ratio));
    }
}
