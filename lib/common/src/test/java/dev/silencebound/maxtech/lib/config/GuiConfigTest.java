package dev.silencebound.maxtech.lib.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.client.gui.GuiMotion;
import dev.silencebound.maxtech.lib.api.client.gui.GuiTheme;
import org.junit.jupiter.api.Test;

/** The client config accepts exactly the themes and motion levels the GUI knows, and defaults to dark and full. */
class GuiConfigTest {
    @Test
    void everyThemeAndMotionLevelIsValidAndNothingElse() {
        for (GuiTheme theme : GuiTheme.values()) {
            assertTrue(ClientConfig.validGuiTheme(theme.configName()), theme.configName());
        }
        for (GuiMotion motion : GuiMotion.values()) {
            assertTrue(ClientConfig.validGuiMotion(motion.configName()), motion.configName());
        }
        assertFalse(ClientConfig.validGuiTheme("Dark"));
        assertFalse(ClientConfig.validGuiTheme("high-contrast"));
        assertFalse(ClientConfig.validGuiMotion("none"));
        assertFalse(ClientConfig.validGuiMotion(""));
    }

    @Test
    void unloadedConfigReadsTheDefaults() {
        ClientConfig.register();
        assertEquals(GuiTheme.DARK, GuiTheme.fromConfig(ClientConfig.guiTheme()));
        assertEquals(GuiMotion.FULL, GuiMotion.fromConfig(ClientConfig.guiMotion()));
    }
}
