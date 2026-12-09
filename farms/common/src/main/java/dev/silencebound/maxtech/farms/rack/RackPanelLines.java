package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * The lines of a soil rack's hologram panels (FM5 item 3d), in the vats' style ({@link VatPanelLines}) and made once
 * each time a panel's values change, not per frame: the summary over the controller, the panel of one plot and the
 * words of the Full and Idle markers. Pure; any thread.
 */
public final class RackPanelLines {
    public static final String TITLE_KEY = "gui.maxtech_farms.rack_panel.title";
    public static final String PLOTS_KEY = "gui.maxtech_farms.rack_panel.plots";
    public static final String COUNTS_KEY = "gui.maxtech_farms.rack_panel.counts";
    public static final String NEXT_KEY = "gui.maxtech_farms.rack_panel.next";
    public static final String EMPTY_PLOT_KEY = "gui.maxtech_farms.rack_panel.empty_plot";
    public static final String FULL_KEY = "gui.maxtech_farms.rack_panel.marker.full";
    public static final String IDLE_KEY = "gui.maxtech_farms.rack_panel.marker.idle";

    private RackPanelLines() {
    }

    /**
     * The summary of {@code panel}: the plot and layer counts, how many run, idle and are full, and the seconds to the
     * next harvest ({@code nextSeconds}, -1 for none). A rack that did not form says why.
     */
    public static List<Line> summary(RackPanel panel, int nextSeconds) {
        List<Line> lines = new ArrayList<>(4);
        lines.add(line(Kind.TITLE, Component.translatable(TITLE_KEY)));
        if (!panel.formed()) {
            lines.add(new Line(Kind.STATUS, Component.translatable(panel.result().translationKey()), 0F,
                    MenuStatus.Tone.WARN));
            return lines;
        }
        lines.add(line(Kind.TEXT, Component.translatable(PLOTS_KEY, panel.plotCount(), panel.layers())));
        lines.add(line(Kind.TEXT, Component.translatable(COUNTS_KEY, panel.running(), panel.idle(), panel.full())));
        if (nextSeconds >= 0) {
            lines.add(line(Kind.TEXT, Component.translatable(NEXT_KEY, nextSeconds)));
        }
        return lines;
    }

    /** The panel of plot {@code index}, with {@code plantName} as its plant's name. */
    public static List<Line> plot(RackPanel panel, int index, Component plantName) {
        List<Line> lines = new ArrayList<>(3);
        PlotStatus status = panel.status(index);
        lines.add(line(Kind.TITLE, plantName));
        lines.add(new Line(Kind.STATUS, Component.translatable(status.translationKey()), 0F, status.tone()));
        if (status == PlotStatus.RUNNING) {
            lines.add(line(Kind.PROGRESS, Component.empty()));
        }
        return lines;
    }

    /** The words of a marker: one status line, amber for Full and grey for Idle. */
    public static List<Line> marker(RackPanel.Marker marker) {
        boolean full = marker == RackPanel.Marker.FULL;
        return List.of(new Line(Kind.STATUS, Component.translatable(full ? FULL_KEY : IDLE_KEY), 0F,
                full ? MenuStatus.Tone.WARN : MenuStatus.Tone.OFF));
    }

    private static Line line(Kind kind, Component text) {
        return new Line(kind, text, 0F, MenuStatus.Tone.OK);
    }
}
