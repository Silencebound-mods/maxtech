package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * The lines of a gel vat's hologram panel (FM3 item 7b, mockup concept C), made once each time the panel's values
 * change, not per frame. A running vat shows its mob, class and stability, Growth, Gain and Strength as bars, the
 * success chance, the cycle time, the kills an hour and the cycle's progress bar; a vat that holds a specimen but does
 * not run shows its status in place of the kills and the bar; an empty vat shows its name and "No specimen". Pure; any
 * thread.
 */
public final class VatPanelLines {
    public static final String CLASS_KEY = "gui.maxtech_farms.vat_panel.class";
    public static final String GROWTH_KEY = "gui.maxtech_farms.vat_panel.growth";
    public static final String GAIN_KEY = "gui.maxtech_farms.vat_panel.gain";
    public static final String STRENGTH_KEY = "gui.maxtech_farms.vat_panel.strength";
    public static final String CHANCE_KEY = "gui.maxtech_farms.vat_panel.chance";
    public static final String CYCLE_KEY = "gui.maxtech_farms.vat_panel.cycle";
    public static final String KILLS_KEY = "gui.maxtech_farms.vat_panel.kills";

    /** What a line is and how the panel draws it. */
    public enum Kind {
        /** The mob's name, in the panel's colour. */
        TITLE,
        /** A plain value line. */
        TEXT,
        /** A label with a bar beside it, filled to {@link Line#bar()}. */
        BAR,
        /** The vat's status, coloured by {@link Line#tone()}. */
        STATUS,
        /** The cycle's progress bar across the panel; filled from the panel's phase as it is drawn. */
        PROGRESS,
        /** A row left free for item icons the painter draws (a stall's products); no text. */
        ICONS
    }

    /**
     * One line.
     *
     * @param text
     *            the text; empty for {@link Kind#PROGRESS}
     * @param bar
     *            how full a {@link Kind#BAR} line's bar is, 0 to 1; 0 for the others
     * @param tone
     *            the colour of a {@link Kind#STATUS} line; {@link MenuStatus.Tone#OK} for the others
     */
    public record Line(Kind kind, Component text, float bar, MenuStatus.Tone tone) {
    }

    private VatPanelLines() {
    }

    /** The lines of {@code panel}, with {@code mobName} as the specimen's mob's name. */
    public static List<Line> of(VatPanel panel, Component mobName) {
        List<Line> lines = new ArrayList<>(9);
        if (panel.status() == VatStatus.EMPTY || panel.danger() <= 0) {
            lines.add(line(Kind.TITLE, Component.translatable(VatMenu.TITLE_KEY)));
            // An empty vat still says why it does not form.
            VatStatus status = panel.status();
            lines.add(status(status == VatStatus.TWO_CONTROLLERS || status == VatStatus.CONTROLLER_PLACE
                    ? status
                    : VatStatus.EMPTY));
            return lines;
        }
        lines.add(line(Kind.TITLE, mobName));
        lines.add(line(Kind.TEXT, Component.translatable(CLASS_KEY,
                Component.translatable(DangerClass.ofLevel(panel.danger()).translationKey()), panel.stability())));
        lines.add(bar(GROWTH_KEY, panel.growth()));
        lines.add(bar(GAIN_KEY, panel.gain()));
        lines.add(bar(STRENGTH_KEY, panel.strength()));
        lines.add(line(Kind.TEXT, Component.translatable(CHANCE_KEY, panel.chancePercent())));
        lines.add(line(Kind.TEXT, Component.translatable(CYCLE_KEY, seconds(panel.cycleTicks()))));
        if (panel.status() == VatStatus.RUNNING) {
            lines.add(line(Kind.TEXT, Component.translatable(KILLS_KEY, panel.killsPerHour())));
            lines.add(new Line(Kind.PROGRESS, Component.empty(), 0F, MenuStatus.Tone.OK));
        } else {
            lines.add(status(panel.status()));
        }
        return lines;
    }

    /** {@code ticks} as seconds: one decimal under ten seconds ("4.5"), whole seconds rounded from there ("12"). */
    public static String seconds(int ticks) {
        if (ticks < 200) {
            int tenths = Math.max(0, ticks) / 2;
            return tenths % 10 == 0 ? Integer.toString(tenths / 10) : tenths / 10 + "." + tenths % 10;
        }
        return Integer.toString((ticks + 10) / 20);
    }

    /** How full a value's bar is: its share of {@link Specimen#MAX_VALUE}. */
    static float share(int value) {
        return Math.clamp(value / (float) Specimen.MAX_VALUE, 0F, 1F);
    }

    private static Line line(Kind kind, Component text) {
        return new Line(kind, text, 0F, MenuStatus.Tone.OK);
    }

    private static Line bar(String key, int value) {
        return new Line(Kind.BAR, Component.translatable(key), share(value), MenuStatus.Tone.OK);
    }

    private static Line status(VatStatus status) {
        return new Line(Kind.STATUS, Component.translatable(status.translationKey()), 0F, status.tone());
    }
}
