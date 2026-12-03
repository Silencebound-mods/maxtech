package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Screenshot mode's toolbar (mockup d) across the top of the world view: the station's camera spots, hide HUD, the
 * hall's fixed noon and clear weather, capture, batch capture (dev builds only) and leaving the mode. Client only.
 */
final class ScreenshotScreen extends ExtractScreen {
    private static final int HEIGHT = 14;
    private static final int GAP = 3;
    private final Hits hits = new Hits();

    ScreenshotScreen() {
        super(Component.translatable(ShowcaseTexts.SHOT_TITLE));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        // The view is what is being framed; nothing covers it.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        hits.clear();
        Optional<ShowcaseStation> station = ScreenshotMode.station();
        boolean dev = ShowcaseClient.state().map(ShowcaseState::dev).orElse(false);
        int cameras = station.map(s -> s.cameras().size()).orElse(0);
        Component[] labels = {Component.translatable(ShowcaseTexts.SHOT_CAMERA, 1),
                Component.translatable(ShowcaseTexts.SHOT_CAMERA, 2),
                Component.translatable(ShowcaseTexts.SHOT_HIDE_HUD), Component.translatable(ShowcaseTexts.SHOT_NOON),
                Component.translatable(ShowcaseTexts.SHOT_CAPTURE), Component.translatable(ShowcaseTexts.SHOT_BATCH),
                Component.translatable(ShowcaseTexts.SHOT_EXIT)};
        int total = -GAP;
        int[] widths = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            widths[i] = font.width(labels[i]) + 10;
            total += widths[i] + GAP;
        }
        int x = (width - total) / 2;
        int y = 6;
        Accent.box(graphics, x - 4, y - 4, total + 8, HEIGHT + 8 + 12);
        for (int i = 0; i < 2; i++) {
            int index = i;
            if (index == ScreenshotMode.camera() && index < cameras) {
                Accent.litButton(graphics, font, x, y, widths[i], HEIGHT, labels[i]);
                hits.add(x, y, widths[i], HEIGHT, () -> ScreenshotMode.toCamera(index));
            } else {
                hits.button(graphics, font, x, y, widths[i], HEIGHT, labels[i], index < cameras, mouseX, mouseY,
                        () -> ScreenshotMode.toCamera(index));
            }
            x += widths[i] + GAP;
        }
        if (Minecraft.getInstance().options.hideGui) {
            Accent.litButton(graphics, font, x, y, widths[2], HEIGHT, labels[2]);
            hits.add(x, y, widths[2], HEIGHT, ScreenshotMode::toggleHud);
        } else {
            hits.button(graphics, font, x, y, widths[2], HEIGHT, labels[2], true, mouseX, mouseY,
                    ScreenshotMode::toggleHud);
        }
        x += widths[2] + GAP;
        // Always lit: the hall's dimension has a fixed noon and a biome without rain.
        Accent.litButton(graphics, font, x, y, widths[3], HEIGHT, labels[3]);
        x += widths[3] + GAP;
        hits.button(graphics, font, x, y, widths[4], HEIGHT, labels[4], station.isPresent(), mouseX, mouseY,
                ScreenshotMode::capture);
        x += widths[4] + GAP;
        hits.button(graphics, font, x, y, widths[5], HEIGHT, labels[5], dev, mouseX, mouseY, ScreenshotMode::batch);
        if (!dev) {
            TextScale.text(graphics, font, Component.translatable(ShowcaseTexts.MENU_DEV), x + widths[5] - 14, y - 3,
                    Accent.AMBER, false);
        }
        x += widths[5] + GAP;
        hits.button(graphics, font, x, y, widths[6], HEIGHT, labels[6], true, mouseX, mouseY, () -> {
            ScreenshotMode.set(false);
            onClose();
        });
        Component info = station
                .map(s -> Component.translatable(ShowcaseTexts.SHOT_INFO, s.title(), ScreenshotMode.camera() + 1,
                        s.cameras().size()))
                .orElse(Component.translatable(ShowcaseTexts.SHOT_HINT, ShowcaseOverlay.key()));
        TextScale.text(graphics, font, info, (width - total) / 2, y + HEIGHT + 3, Accent.LABEL, false);
        super.extractRenderState(graphics, mouseX, mouseY, a);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return hits.click(event.x(), event.y()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
