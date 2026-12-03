package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The checklist panel ({@link ChecklistPanel}) with working tick boxes and buttons, docked on the right edge over the
 * world, which stays visible: opened from the pad's checklist post or with the showcase key. Client only.
 */
final class ChecklistScreen extends ExtractScreen {
    static final int MARGIN = 4;
    static final int TOP = 24;
    private final ShowcaseStation station;
    private final Hits hits = new Hits();

    ChecklistScreen(ShowcaseStation station) {
        super(station.title());
        this.station = station;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        // The world stays visible: the steps are about what is in front of the player.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        hits.clear();
        ChecklistPanel.draw(graphics, font, station, width - MARGIN, TOP, hits, Component.empty(), mouseX, mouseY);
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
