// port-override: base=759ee2f0a1ddbb6a
package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayView;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jspecify.annotations.Nullable;

/**
 * What the settings screen's preview draws this frame: the display's settings and the view with the latest values the
 * client has, in the rectangle {@code x0, y0, x1, y1}. {@code scale} is GUI pixels per block of the face; {@code tick}
 * is the game time, so the picture is drawn again every tick and the face's scanline moves. Client thread.
 * <p>
 * 1.21.1 port: 26.1 hands this to a picture-in-picture renderer; 1.21.1 has none, so
 * {@link DisplayPreviewRenderer#draw} draws it straight into the screen (as Lib's faces preview). Same fields;
 * {@code bounds} as 26.1's {@code PictureInPictureRenderState}.
 */
public record DisplayPreviewState(DisplaySettings settings, DisplayView view, long tick, int x0, int y0, int x1, int y1,
        float scale, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) {
    public DisplayPreviewState(DisplaySettings settings, DisplayView view, long tick, int x0, int y0, int x1, int y1,
            float scale, @Nullable ScreenRectangle scissorArea) {
        this(settings, view, tick, x0, y0, x1, y1, scale, scissorArea, bounds(x0, y0, x1, y1, scissorArea));
    }

    private static @Nullable ScreenRectangle bounds(int x0, int y0, int x1, int y1,
            @Nullable ScreenRectangle scissorArea) {
        ScreenRectangle bounds = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
        return scissorArea != null ? scissorArea.intersection(bounds) : bounds;
    }
}
