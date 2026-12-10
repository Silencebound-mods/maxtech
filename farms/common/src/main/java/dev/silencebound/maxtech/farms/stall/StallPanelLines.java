package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The lines of a stall row's hologram panels (FM6 item 3d, mockup H2), in the vats' style ({@link VatPanelLines}) and
 * made once each time a panel's values change, not per frame: the summary over the controller and the panel of one
 * stall. The Full and Idle markers use the soil rack's words ({@link RackPanelLines#marker}). A stall's panel shows the
 * animal, its status, the cycle bar and a row of the icons of the products a cycle makes; a product that is skipped
 * (its tool card is missing, or it needs an empty container the row lacks) is not in the icon row but gets a short line
 * naming it and the reason, at most {@link #MAX_SKIPPED} of them. Pure; any thread.
 */
public final class StallPanelLines {
    public static final String TITLE_KEY = "gui.maxtech_farms.stall_panel.title";
    public static final String STALLS_KEY = "gui.maxtech_farms.stall_panel.stalls";
    public static final String NEXT_KEY = "gui.maxtech_farms.stall_panel.next";
    public static final String EMPTY_STALL_KEY = "gui.maxtech_farms.stall_panel.empty_stall";
    public static final String NO_CARD_KEY = "gui.maxtech_farms.stall_panel.skip.no_card";
    public static final String NO_CONTAINER_KEY = "gui.maxtech_farms.stall_panel.skip.no_container";
    /** The most skipped products a stall's panel names. */
    public static final int MAX_SKIPPED = 3;

    private StallPanelLines() {
    }

    /**
     * The summary of {@code panel}: the stall count, how many run, idle and are full, and the seconds to the next
     * cycle's end ({@code nextSeconds}, -1 for none). A row that did not form says why.
     */
    public static List<Line> summary(StallPanel panel, int nextSeconds) {
        List<Line> lines = new ArrayList<>(4);
        lines.add(line(Kind.TITLE, Component.translatable(TITLE_KEY)));
        if (!panel.formed()) {
            lines.add(new Line(Kind.STATUS, Component.translatable(panel.result().translationKey()), 0F,
                    MenuStatus.Tone.WARN));
            return lines;
        }
        lines.add(line(Kind.TEXT, Component.translatable(STALLS_KEY, panel.plots().count())));
        lines.add(line(Kind.TEXT,
                Component.translatable(RackPanelLines.COUNTS_KEY, panel.running(), panel.idle(), panel.full())));
        if (nextSeconds >= 0) {
            lines.add(line(Kind.TEXT, Component.translatable(NEXT_KEY, nextSeconds)));
        }
        return lines;
    }

    /**
     * The panel of stall {@code index}, with {@code animalName} as its animal's name and {@code itemNames} naming the
     * items of skipped products.
     */
    public static List<Line> stall(StallPanel panel, int index, Component animalName,
            Function<ResourceLocation, Component> itemNames) {
        List<Line> lines = new ArrayList<>(6);
        StallStatus status = panel.status(index);
        lines.add(line(Kind.TITLE, panel.animal(index) == null ? Component.translatable(EMPTY_STALL_KEY) : animalName));
        lines.add(new Line(Kind.STATUS, Component.translatable(status.translationKey()), 0F, status.tone()));
        if (status == StallStatus.RUNNING) {
            lines.add(line(Kind.PROGRESS, Component.empty()));
        }
        if (made(panel, index) > 0) {
            lines.add(line(Kind.ICONS, Component.empty()));
        }
        int named = 0;
        for (int i = 0; i < panel.productCount(index) && named < MAX_SKIPPED; i++) {
            AnimalYield.Outcome outcome = panel.productOutcome(index, i);
            if (outcome == AnimalYield.Outcome.NO_CARD || outcome == AnimalYield.Outcome.NO_CONTAINER) {
                lines.add(new Line(Kind.STATUS,
                        Component.translatable(outcome == AnimalYield.Outcome.NO_CARD ? NO_CARD_KEY : NO_CONTAINER_KEY,
                                itemNames.apply(panel.productItem(index, i))),
                        0F, MenuStatus.Tone.OFF));
                named++;
            }
        }
        return lines;
    }

    /** How many of stall {@code index}'s products a cycle makes, filled, as fluid or as plain items. */
    public static int made(StallPanel panel, int index) {
        int made = 0;
        for (int i = 0; i < panel.productCount(index); i++) {
            AnimalYield.Outcome outcome = panel.productOutcome(index, i);
            if (outcome != AnimalYield.Outcome.NO_CARD && outcome != AnimalYield.Outcome.NO_CONTAINER) {
                made++;
            }
        }
        return made;
    }

    private static Line line(Kind kind, Component text) {
        return new Line(kind, text, 0F, MenuStatus.Tone.OK);
    }
}
