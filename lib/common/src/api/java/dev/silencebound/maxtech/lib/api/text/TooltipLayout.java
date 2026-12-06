package dev.silencebound.maxtech.lib.api.text;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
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
    private final @Nullable ResourceLocation compareGroup;
    private final List<Comparison> comparisons;
    private final @Nullable TooltipPortrait portrait;

    TooltipLayout(List<Entry> entries, Map<TooltipSection, Component> headers, @Nullable AccentTheme theme) {
        this(entries, headers, theme, null, List.of(), null);
    }

    TooltipLayout(List<Entry> entries, Map<TooltipSection, Component> headers, @Nullable AccentTheme theme,
            @Nullable ResourceLocation compareGroup, List<Comparison> comparisons, @Nullable TooltipPortrait portrait) {
        this.entries = List.copyOf(entries);
        this.portrait = portrait;
        this.compareGroup = compareGroup;
        this.comparisons = List.copyOf(comparisons);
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

    /** The picture beside the rows ({@link TooltipBuilder#portrait}); empty for none. */
    public Optional<TooltipPortrait> portrait() {
        return Optional.ofNullable(portrait);
    }

    /**
     * The group of items this tooltip compares with ({@link TooltipBuilder#comparesAs}); empty when it compares none.
     */
    public Optional<ResourceLocation> compareGroup() {
        return Optional.ofNullable(compareGroup);
    }

    /** The stats that compare, in the order they were added; empty without a {@link #compareGroup()}. */
    public List<Comparison> comparisons() {
        return compareGroup == null ? List.of() : comparisons;
    }

    /**
     * How this tooltip's stats differ from {@code other}'s: one {@link Difference} per stat both have that is not
     * equal, in this tooltip's order. Empty unless both have the same {@link #compareGroup()}.
     */
    public List<Difference> differences(TooltipLayout other) {
        if (compareGroup == null || !Optional.of(compareGroup).equals(other.compareGroup())) {
            return List.of();
        }
        List<Difference> out = new ArrayList<>(comparisons.size());
        for (Comparison own : comparisons) {
            for (Comparison theirs : other.comparisons) {
                if (own.stat().equals(theirs.stat())) {
                    long delta = difference(own.value(), theirs.value());
                    if (delta != 0) {
                        out.add(new Difference(own.row(), delta, own.higherIsBetter() == delta > 0));
                    }
                    break;
                }
            }
        }
        return out;
    }

    /** {@code a - b}, saturated at the ends of {@code long}. */
    static long difference(long a, long b) {
        long delta = a - b;
        // Overflow only when the operands have different signs and the result's sign differs from a's.
        if (((a ^ b) & (a ^ delta)) < 0) {
            return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return delta;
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
            Row row = entry.row();
            if (entry.level() > level || row == null) {
                continue;
            }
            if (withHeaders && entry.section() != last) {
                Component header = headers.get(entry.section());
                rows.add(new Header(header != null ? header : Component.translatable(entry.section().headerKey())));
            }
            last = entry.section();
            rows.add(row);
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
     *            what a drawn tooltip shows; null for a text line the row before draws too (a preview's lines)
     * @param text
     *            what a text-only view shows
     */
    record Entry(TooltipSection section, int level, @Nullable Row row, Component text) {
    }

    /**
     * A stat that compares with the same stat of another item of the group.
     *
     * @param stat
     *            the stat's name, matched between the two tooltips
     * @param value
     *            the number compared
     * @param higherIsBetter
     *            whether more is the better side (green)
     * @param row
     *            the row the difference is drawn on
     */
    public record Comparison(String stat, long value, boolean higherIsBetter, Row row) {
    }

    /**
     * How one stat of the hovered item differs from the other item's.
     *
     * @param row
     *            the hovered item's row it is drawn on
     * @param delta
     *            hovered minus other, never 0
     * @param better
     *            whether the hovered item is the better one for it
     */
    public record Difference(Row row, long delta, boolean better) {
    }

    /** What one row of a drawn tooltip shows. */
    public sealed interface Row permits Text, IconLine, Pair, Bar, FluidBar, Tier, Preview, Tag, Meter, Chips, Drop,
            Check, Header, Heading, Hint {
    }

    /**
     * One drop: an item icon in a slot, its name, the amount at the right edge and, with a chance, a thin bar filled to
     * it with the percent after it. In a card it is drawn under the portrait, the card's full width, with every row
     * after it.
     *
     * @param icon
     *            the item shown, its count ignored; null for an empty slot
     * @param name
     *            the name
     * @param amount
     *            the amount text ("0–2", "1")
     * @param chance
     *            the percent text ("80%"); null for no bar
     * @param share
     *            the chance from 0 to 1 the bar is filled to; 1 without a chance
     */
    public record Drop(@Nullable ItemStack icon, Component name, Component amount, @Nullable Component chance,
            double share) implements Row {
    }

    /**
     * One requirement: a tick or a cross glyph, then the text, dimmed when met.
     *
     * @param met
     *            whether the requirement is met
     * @param text
     *            the requirement
     */
    public record Check(boolean met, Component text) implements Row {
    }

    /**
     * A tag: text in a one-pixel frame of its colour on a darkened fill of it, as wide as the text.
     *
     * @param text
     *            the tag's text
     * @param argb
     *            the frame's and the text's colour, opaque
     */
    public record Tag(Component text, int argb) implements Row {
    }

    /**
     * A meter: a label, an optional value right-aligned before the cells, and {@code cells} small cells at the right
     * edge, the first {@code lit} in the meter's colour.
     *
     * @param label
     *            the label
     * @param value
     *            the value text; null for none
     * @param lit
     *            the lit cells, 0 to {@code cells}
     * @param cells
     *            all cells, 1 to {@link TooltipBuilder#METER_MAX_CELLS}
     * @param argb
     *            the lit cells' colour, opaque
     */
    public record Meter(Component label, @Nullable Component value, int lit, int cells, int argb) implements Row {
    }

    /**
     * A row of chips, left to right.
     *
     * @param chips
     *            the chips, at least one
     */
    public record Chips(List<TooltipChip> chips) implements Row {
    }

    /**
     * A grid of item icons and fluid sprites with their amounts, {@link TooltipBuilder#PREVIEW_COLUMNS} to a row, then
     * a line for the kinds not shown.
     *
     * @param stacks
     *            the cells, at most {@link TooltipBuilder#PREVIEW_MAX}
     * @param more
     *            the "+N more" line; null when everything is shown
     */
    public record Preview(List<TooltipStack> stacks, @Nullable Component more) implements Row {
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
     * A header the builder put in on purpose ({@link TooltipBuilder#header}): drawn like a {@link Header} wherever it
     * sits, whatever the number of groups shown. In a card it goes under the portrait at the card's full width, with
     * every row after it.
     *
     * @param text
     *            the header
     */
    public record Heading(Component text) implements Row {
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
