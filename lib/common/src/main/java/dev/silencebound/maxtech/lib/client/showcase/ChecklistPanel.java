package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.showcase.ShowcasePlayer;
import dev.silencebound.maxtech.lib.showcase.ShowcaseRequest;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The checklist panel of mockup (b): the station's title, version and progress, each step's "Try" and "Expect" with a
 * tick box, "All steps done" once every step is ticked, and the buttons Reset station, Give items, Report a problem and
 * Next station. Drawn on the HUD while the player stands on a pad (read-only, with a hint to press the showcase key)
 * and in {@link ChecklistScreen}, where the boxes and buttons work. Client thread.
 */
final class ChecklistPanel {
    static final int WIDTH = 176;
    private static final int PAD = 5;
    private static final int BOX = 8;
    private static final int LINE = 10;
    private static final int BUTTON = 14;

    private ChecklistPanel() {
    }

    /**
     * Draws the panel with its top right corner at ({@code right}, {@code top}); with {@code hits} the boxes and
     * buttons are noted for clicks, without them a hint line replaces the buttons. Returns the panel's height
     */
    static int draw(GuiGraphicsExtractor graphics, Font font, ShowcaseStation station, int right, int top,
            @Nullable Hits hits, Component hint, int mouseX, int mouseY) {
        int x = right - WIDTH;
        int ticks = ShowcaseClient.ticks(station);
        List<ChecklistStep> steps = station.steps();
        int done = Integer.bitCount(ticks & ((1 << Math.min(steps.size(), ShowcasePlayer.MAX_STEPS)) - 1));
        int textWidth = WIDTH - 2 * PAD - BOX - 4;
        int height = PAD + LINE + 4;
        for (ChecklistStep step : steps) {
            height += lines(font, ShowcaseTexts.CHECKLIST_TRY, step.tryText(), textWidth).size() * LINE;
            height += lines(font, ShowcaseTexts.CHECKLIST_EXPECT, step.expect(), textWidth).size() * LINE + 3;
        }
        boolean all = !steps.isEmpty() && done == steps.size();
        if (all) {
            height += LINE + 2;
        }
        height += hits != null ? 2 * (BUTTON + 2) + PAD : LINE + PAD;
        Accent.box(graphics, x, top, WIDTH, height);
        Component title = Component.translatable(ShowcaseTexts.CHECKLIST_TITLE, station.title(), station.version(),
                done, steps.size());
        Accent.text(graphics, font, title, x + PAD, top + PAD, WIDTH - 2 * PAD, Accent.palette().bright(), mouseX,
                mouseY);
        int y = top + PAD + LINE + 4;
        for (int i = 0; i < steps.size(); i++) {
            ChecklistStep step = steps.get(i);
            boolean ticked = i < ShowcasePlayer.MAX_STEPS && (ticks & 1 << i) != 0;
            int boxY = y;
            graphics.fill(x + PAD, boxY, x + PAD + BOX, boxY + BOX, Accent.palette().slotEdge());
            graphics.fill(x + PAD + 1, boxY + 1, x + PAD + BOX - 1, boxY + BOX - 1,
                    ticked ? Accent.theme().accent() : Accent.palette().slot());
            int textX = x + PAD + BOX + 4;
            int stepTop = y;
            for (FormattedCharSequence line : lines(font, ShowcaseTexts.CHECKLIST_TRY, step.tryText(), textWidth)) {
                TextScale.text(graphics, font, line, textX, y,
                        ticked ? Accent.palette().label() : Accent.theme().text(), false);
                y += LINE;
            }
            for (FormattedCharSequence line : lines(font, ShowcaseTexts.CHECKLIST_EXPECT, step.expect(), textWidth)) {
                TextScale.text(graphics, font, line, textX, y, Accent.palette().label(), false);
                y += LINE;
            }
            y += 3;
            if (hits != null) {
                int number = i + 1;
                hits.add(x + PAD - 1, stepTop - 1, WIDTH - 2 * PAD + 2, y - stepTop,
                        () -> ShowcaseClient.request(ShowcaseRequest.TICK, station.id(), ticked ? -number : number));
            }
        }
        if (all) {
            TextScale.text(graphics, font, Component.translatable(ShowcaseTexts.CHECKLIST_DONE), x + PAD, y,
                    Accent.palette().green(), false);
            y += LINE + 2;
        }
        if (hits == null) {
            TextScale.text(graphics, font, hint, x + PAD, y, Accent.palette().label(), false);
            return height;
        }
        int half = (WIDTH - 2 * PAD - 2) / 2;
        int report = firstOpenStep(steps.size(), ticks);
        hits.button(graphics, font, x + PAD, y, half, BUTTON, Component.translatable(ShowcaseTexts.CHECKLIST_RESET),
                true, mouseX, mouseY, () -> ShowcaseClient.request(ShowcaseRequest.RESET, station.id(), 0));
        hits.button(graphics, font, x + PAD + half + 2, y, half, BUTTON,
                Component.translatable(ShowcaseTexts.CHECKLIST_GIVE), true, mouseX, mouseY,
                () -> ShowcaseClient.request(ShowcaseRequest.GIVE, station.id(), 0));
        y += BUTTON + 2;
        hits.button(graphics, font, x + PAD, y, half, BUTTON, Component.translatable(ShowcaseTexts.CHECKLIST_REPORT),
                true, mouseX, mouseY, () -> ShowcaseClient.copyReport(station, report));
        hits.button(graphics, font, x + PAD + half + 2, y, half, BUTTON,
                Component.translatable(ShowcaseTexts.CHECKLIST_NEXT), true, mouseX, mouseY,
                () -> ShowcaseClient.request(ShowcaseRequest.NEXT, station.id(), 0));
        return height;
    }

    /** The step a report is about: the first unticked one, or the last when all are ticked; 0 without steps. */
    static int firstOpenStep(int steps, int ticks) {
        for (int i = 0; i < steps && i < ShowcasePlayer.MAX_STEPS; i++) {
            if ((ticks & 1 << i) == 0) {
                return i + 1;
            }
        }
        return steps;
    }

    private static List<FormattedCharSequence> lines(Font font, String label, Component text, int width) {
        FormattedText labelled = Component.translatable(label, text);
        return font.split(labelled, Math.max(20, width));
    }
}
