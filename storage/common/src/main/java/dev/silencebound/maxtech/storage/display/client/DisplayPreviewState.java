package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayView;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.jspecify.annotations.Nullable;

/**
 * What the settings screen's preview draws this frame: the display's settings and the view with the latest values the
 * client has, in the rectangle {@code x0, y0, x1, y1}. {@code scale} is GUI pixels per block of the face; {@code tick}
 * is the game time, so the picture is drawn again every tick and the face's scanline moves. Client thread.
 */
public record DisplayPreviewState(DisplaySettings settings, DisplayView view, long tick, int x0, int y0, int x1, int y1,
        float scale, @Nullable ScreenRectangle scissorArea,
        @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {
    public DisplayPreviewState(DisplaySettings settings, DisplayView view, long tick, int x0, int y0, int x1, int y1,
            float scale, @Nullable ScreenRectangle scissorArea) {
        this(settings, view, tick, x0, y0, x1, y1, scale, scissorArea,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
    }
}
