package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * The clickable rectangles of one drawn frame: the showcase screens draw their rows and buttons themselves (the lists
 * scroll and change size), note each rectangle's action here, and look the click up afterwards. Client thread.
 */
final class Hits {
    private record Hit(int x, int y, int width, int height, Runnable action) {
    }

    private final List<Hit> hits = new ArrayList<>();

    void clear() {
        hits.clear();
    }

    void add(int x, int y, int width, int height, Runnable action) {
        hits.add(new Hit(x, y, width, height, action));
    }

    /** Draws a button and notes it; a disabled one is greyed and does nothing. */
    void button(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, Component label,
            boolean enabled, int mouseX, int mouseY, Runnable action) {
        if (!enabled) {
            Accent.disabledButton(graphics, font, x, y, width, height, label);
            return;
        }
        Accent.button(graphics, font, x, y, width, height, label, Accent.contains(x, y, width, height, mouseX, mouseY));
        add(x, y, width, height, action);
    }

    /** Runs the action under the click; the topmost (last added) wins. Returns whether one ran */
    boolean click(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (Accent.contains(hit.x(), hit.y(), hit.width(), hit.height(), mouseX, mouseY)) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }
}
