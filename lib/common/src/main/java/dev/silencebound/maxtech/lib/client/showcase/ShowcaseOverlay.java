package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The showcase's HUD layer: the read-only checklist panel while the player stands on a built station's pad, or a line
 * naming the toolbar key in screenshot mode. Draws nothing outside the hall, with the HUD hidden or with a screen open.
 * Client thread.
 */
public final class ShowcaseOverlay {
    private static volatile Supplier<Component> keyName = () -> Component.literal("?");

    private ShowcaseOverlay() {
    }

    /** Sets how the showcase key's current binding is named; the client glue calls it. */
    public static void setKeyName(Supplier<Component> name) {
        keyName = name;
    }

    /** The showcase key's current binding. */
    static Component key() {
        return keyName.get();
    }

    public static void render(GuiGraphics guiGraphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.screen != null || !ShowcaseClient.inHall()) {
            return;
        }
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(guiGraphics);
        int width = guiGraphics.guiWidth();
        if (ScreenshotMode.on()) {
            Component line = Component.translatable(ShowcaseTexts.SHOT_HINT, keyName.get());
            TextScale.text(graphics, minecraft.font, line, (width - minecraft.font.width(line)) / 2, 6,
                    Accent.theme().text(), true);
            return;
        }
        Optional<ShowcaseStation> station = ShowcaseClient.stationHere();
        if (station.isEmpty()) {
            return;
        }
        ChecklistPanel.draw(graphics, minecraft.font, station.get(), width - ChecklistScreen.MARGIN,
                ChecklistScreen.TOP, null, Component.translatable(ShowcaseTexts.CHECKLIST_HINT, keyName.get()),
                Integer.MIN_VALUE, Integer.MIN_VALUE);
    }
}
