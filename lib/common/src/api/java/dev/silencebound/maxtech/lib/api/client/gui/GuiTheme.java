package dev.silencebound.maxtech.lib.api.client.gui;

import org.jetbrains.annotations.ApiStatus;

/**
 * The look of every MaxTech screen, picked by the player in Lib's client config ({@code gui.theme}) or the settings
 * button in a MaxTech screen's corner: dark (the default), a vanilla-like light grey, or high contrast. Each has a
 * {@link Palette}; mods' accent themes are fitted to it ({@link Palette#fit}). Any thread.
 */
@ApiStatus.Experimental
public enum GuiTheme {
    /** Graphite panels with a teal edge; the default. */
    DARK("dark"),
    /** Vanilla's light grey, to sit next to vanilla screens and most resource packs. */
    LIGHT("light"),
    /** Black panels, white edges and text, no gradients. */
    HIGH_CONTRAST("high_contrast");

    /** The constants, kept so resolving a config value every frame copies no array. */
    private static final GuiTheme[] ALL = values();

    private final String configName;

    GuiTheme(String configName) {
        this.configName = configName;
    }

    /** The value in the config file. */
    public String configName() {
        return configName;
    }

    /** The theme's colours. */
    public Palette palette() {
        return switch (this) {
            case DARK -> Palette.DARK;
            case LIGHT -> Palette.LIGHT;
            case HIGH_CONTRAST -> Palette.HIGH_CONTRAST;
        };
    }

    /** The theme a config value names; anything unknown is {@link #DARK}. */
    public static GuiTheme fromConfig(String value) {
        for (GuiTheme theme : ALL) {
            if (theme.configName.equals(value)) {
                return theme;
            }
        }
        return DARK;
    }
}
