package dev.silencebound.maxtech.lib.api.text;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A finished {@link TooltipBuilder} tooltip: its text lines for text-only views and the rows a drawn tooltip shows at
 * each detail level. Mods only build these; Lib's client turns them into tooltip components, so the row types here may
 * change between Lib versions. Immutable; any thread.
 */
@ApiStatus.Internal
public final class TooltipLayout implements TooltipComponent {
    private final List<Entry> entries;
    private final List<Component> texts;
    private final Map<TooltipSection, Component> headers;
    private final @Nullable AccentTheme theme;

    TooltipLayout(List<Entry> entries, Map<TooltipSection, Component> headers, @Nullable AccentTheme theme) {
        this.entries = List.copyOf(entries);
        List<Component> lines = new ArrayList<>(entries.size());
        for (Entry entry : this.entries) {
            lines.add(entry.text());
        }
        this.texts = List.copyOf(lines);
        this.headers = headers.isEmpty() ? Map.of() : new EnumMap<>(headers);
        this.theme = theme;
    }

    /** The text lines of every row at every level, groups in order: what text-only views show. */
    public List<Component> texts() {
        return texts;
    }

    /** Whether the tooltip has no rows. */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** The accent the tooltip is drawn in; empty for the vanilla frame. */
    public Optional<AccentTheme> theme() {
        return Optional.ofNullable(theme);
    }

    /**
     * The rows a drawn tooltip shows at {@code level} ({@link TooltipDetail#levelFor}): the groups in order, each under
     * a {@link Header} when three or more groups show, then a {@link Hint} naming the key for the next level while rows
     * are hidden.
     */
    public List<Row> rows(int level) {
        int shown = 0;
        boolean hiddenShift = false;
        boolean hiddenCtrl = false;
        @Nullable
        TooltipSection last = null;
        for (Entry entry : entries) {
            if (entry.level() > level) {
                hiddenShift |= entry.level() == TooltipDetail.SHIFT.level();
                hiddenCtrl |= entry.level() == TooltipDetail.CTRL.level();
            } else if (entry.section() != last) {
                shown++;
                last = entry.section();
            }
        }
        boolean withHeaders = shown >= 3;
        List<Row> rows = new ArrayList<>(entries.size() + 5);
        last = null;
        for (Entry entry : entries) {
            if (entry.level() > level) {
                continue;
            }
            if (withHeaders && entry.section() != last) {
                Component header = headers.get(entry.section());
                rows.add(new Header(header != null ? header : Component.translatable(entry.section().headerKey())));
            }
            last = entry.section();
            rows.add(entry.row());
        }
        if (hiddenShift && level < TooltipDetail.SHIFT.level()) {
            rows.add(new Hint(TooltipDetail.SHIFT));
        } else if (hiddenCtrl) {
            rows.add(new Hint(TooltipDetail.CTRL));
        }
        return rows;
    }

    /**
     * One row as the builder took it.
     *
     * @param section
     *            its group
     * @param level
     *            the detail level it shows from
     * @param row
     *            what a drawn tooltip shows
     * @param text
     *            what a text-only view shows
     */
    record Entry(TooltipSection section, int level, Row row, Component text) {
    }

    /** What one row of a drawn tooltip shows. */
    public sealed interface Row permits Text, IconLine, Pair, Bar, FluidBar, Tier, Header, Hint {
    }

    /**
     * A plain text line, drawn and wrapped as vanilla does.
     *
     * @param text
     *            the line
     */
    public record Text(Component text) implements Row {
    }

    /**
     * An icon before a text line.
     *
     * @param icon
     *            the icon
     * @param text
     *            the line
     */
    public record IconLine(TooltipIcon icon, Component text) implements Row {
    }

    /**
     * An icon, a label and a value aligned to the tooltip's right edge.
     *
     * @param icon
     *            the icon
     * @param label
     *            the label
     * @param value
     *            the value
     */
    public record Pair(TooltipIcon icon, Component label, Component value) implements Row {
    }

    /**
     * A text line with a bar under it, as wide as the tooltip.
     *
     * @param kind
     *            the bar's look
     * @param text
     *            the line
     * @param value
     *            the filled amount
     * @param max
     *            the whole; 0 or less draws an empty bar
     */
    public record Bar(TooltipBar kind, Component text, long value, long max) implements Row {
    }

    /**
     * A text line with a bar under it filled with a fluid's sprite.
     *
     * @param text
     *            the line
     * @param fluid
     *            the fluid; the empty fluid draws an empty bar
     * @param amount
     *            the amount held
     * @param capacity
     *            the whole; 0 or less draws an empty bar
     */
    public record FluidBar(Component text, Fluid fluid, long amount, long capacity) implements Row {
    }

    /**
     * A tier as pips: a label, then {@code max} pips of which the first {@code tier} are lit.
     *
     * @param label
     *            the label ("Tier")
     * @param tier
     *            the lit pips
     * @param max
     *            all pips
     */
    public record Tier(Component label, int tier, int max) implements Row {
    }

    /**
     * A group's header: dim text and a hairline to the right edge.
     *
     * @param text
     *            the header
     */
    public record Header(Component text) implements Row {
    }

    /**
     * The dim last line naming the key that shows more ("Hold [Shift] for details").
     *
     * @param detail
     *            the level the key shows
     */
    public record Hint(TooltipDetail detail) implements Row {
    }
}
