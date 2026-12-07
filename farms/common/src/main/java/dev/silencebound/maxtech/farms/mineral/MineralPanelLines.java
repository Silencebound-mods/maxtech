package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * The lines of a mineral vat's hologram panel (FM4 item 8c), in the gel vat's style ({@link VatPanelLines}) and made
 * once each time the panel's values change, not per frame. A culturing vat shows its mineral, stability, Growth and
 * Strength as bars, the success chance, the cycle time, the rolls an hour and the cycle's progress bar; a vat that
 * holds a mineral but does not run shows its status in place of the rolls and the bar; an empty vat shows its name and
 * "No specimen". Pure; any thread.
 */
public final class MineralPanelLines {
    public static final String STABILITY_KEY = "gui.maxtech_farms.mineral_panel.stability";
    public static final String ROLLS_KEY = "gui.maxtech_farms.mineral_panel.rolls";

    private MineralPanelLines() {
    }

    /** The lines of {@code panel}, with {@code mineralName} as its mineral's name. */
    public static List<Line> of(MineralPanel panel, Component mineralName) {
        List<Line> lines = new ArrayList<>(8);
        MineralVatStatus status = panel.status();
        if (panel.mineral() == null || panel.cycleTicks() <= 0) {
            lines.add(line(Kind.TITLE, Component.translatable(MineralVatMenu.TITLE_KEY)));
            lines.add(status(panel.mineral() == null ? MineralVatStatus.EMPTY : status));
            return lines;
        }
        lines.add(line(Kind.TITLE, mineralName));
        lines.add(line(Kind.TEXT, Component.translatable(STABILITY_KEY, panel.stability())));
        lines.add(bar(VatPanelLines.GROWTH_KEY, panel.growth()));
        lines.add(bar(VatPanelLines.STRENGTH_KEY, panel.strength()));
        lines.add(line(Kind.TEXT, Component.translatable(VatPanelLines.CHANCE_KEY, panel.chancePercent())));
        lines.add(line(Kind.TEXT,
                Component.translatable(VatPanelLines.CYCLE_KEY, VatPanelLines.seconds(panel.cycleTicks()))));
        if (status == MineralVatStatus.RUNNING) {
            lines.add(line(Kind.TEXT, Component.translatable(ROLLS_KEY, panel.rollsPerHour())));
            lines.add(line(Kind.PROGRESS, Component.empty()));
        } else {
            lines.add(status(status));
        }
        return lines;
    }

    private static Line line(Kind kind, Component text) {
        return new Line(kind, text, 0F, MenuStatus.Tone.OK);
    }

    private static Line bar(String key, int value) {
        float share = Math.clamp(value / (float) Specimen.MAX_VALUE, 0F, 1F);
        return new Line(Kind.BAR, Component.translatable(key), share, MenuStatus.Tone.OK);
    }

    private static Line status(MineralVatStatus status) {
        return new Line(Kind.STATUS, Component.translatable(status.translationKey()), 0F, status.tone());
    }
}
