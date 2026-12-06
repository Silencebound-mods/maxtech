package dev.silencebound.maxtech.lib.api.text;

import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Describes an item's tooltip once, for both a drawn tooltip and text-only views; get one from {@link Tooltips}. Rows
 * go into the current {@link TooltipSection group} (stats until {@link #section} picks another) and show in group
 * order. {@link #appendTo} gives every row as a plain text line (what search, Jade and the server see, the same words
 * as the drawn rows); on the client, Lib then draws those lines with icons, bars, headers and detail levels instead.
 * Text is the caller's: pass lang-key components and numbers formatted as elsewhere in the mod. With a {@link #portrait
 * portrait} the drawn tooltip is a card: the picture on the left, the name and the rows to its right.
 *
 * <p>
 * Build one per call, from {@code Item.appendHoverText} or a tooltip event; not thread-safe, never kept.
 */
@ApiStatus.Experimental
public final class TooltipBuilder {
    /** The text of a {@link #stat(TooltipIcon, Component, Component) label and value} line: "%s: %s". */
    public static final String STAT_KEY = "tooltip.maxtech_lib.stat";
    /** The text of a {@link #tier tier} line: "Tier: %s / %s". */
    public static final String TIER_KEY = "tooltip.maxtech_lib.tier";
    /** The label of a drawn {@link #tier tier} row: "Tier". */
    public static final String TIER_LABEL_KEY = "tooltip.maxtech_lib.tier.label";
    /** The line under a {@link #preview preview} for the kinds it does not show: "+%s more". */
    public static final String PREVIEW_MORE_KEY = "tooltip.maxtech_lib.preview.more";
    /** The dim last line of a drawn tooltip that shows differences: "Compared with held: %s". */
    public static final String COMPARED_KEY = "tooltip.maxtech_lib.compare.held";
    /** The text of a {@link #meter(Component, int, int, int) meter} line without a value: "%s: %s / %s". */
    public static final String METER_KEY = "tooltip.maxtech_lib.meter";
    /** The text of a {@link #drop(ItemStack, Component, int, int) drop} line: "%s %s" (name, amount). */
    public static final String DROP_KEY = "tooltip.maxtech_lib.drop";
    /** The text of a {@link #drop(ItemStack, Component, int, int, double) drop with a chance}: "%s %s (%s)". */
    public static final String DROP_CHANCE_KEY = "tooltip.maxtech_lib.drop.chance";
    /** A drop's amount from a minimum to a maximum: "%s–%s". */
    public static final String RANGE_KEY = "tooltip.maxtech_lib.range";
    /** A drop's chance: "%s%%". */
    public static final String PERCENT_KEY = "tooltip.maxtech_lib.percent";
    /** What text-only views put before a {@link #check met requirement}, in {@link TooltipIcon#TICK}'s colour. */
    public static final String MET_MARK = "✔";
    /** What text-only views put before an {@link #check unmet requirement}, in {@link TooltipIcon#CROSS}'s colour. */
    public static final String UNMET_MARK = "✘";
    /** The colour of a met requirement's text (RGB): dimmed, so the eye lands on what is left. */
    public static final int MET_TEXT = 0x7A8088;
    /** The colour of an unmet requirement's text (RGB). */
    public static final int UNMET_TEXT = 0xFFFFFF;
    /** The most cells a {@link #meter(Component, int, int, int) meter} has. */
    public static final int METER_MAX_CELLS = 20;
    /** The most cells a {@link #preview preview} shows. */
    public static final int PREVIEW_MAX = 12;
    /** Cells to a row of a drawn {@link #preview preview}. */
    public static final int PREVIEW_COLUMNS = 6;

    private final @Nullable AccentTheme theme;
    private final List<TooltipLayout.Entry> entries = new ArrayList<>();
    private final Map<TooltipSection, Component> headers = new EnumMap<>(TooltipSection.class);
    private final List<TooltipLayout.Comparison> comparisons = new ArrayList<>();
    private TooltipSection section = TooltipSection.STATS;
    private int level;
    private @Nullable ResourceLocation compareGroup;
    private @Nullable TooltipPortrait portrait;

    TooltipBuilder(@Nullable AccentTheme theme) {
        this.theme = theme;
    }

    /** Puts the next rows into {@code section}, under its default header. */
    public TooltipBuilder section(TooltipSection section) {
        this.section = section;
        return this;
    }

    /** Puts the next rows into {@code section} and names its header {@code header} (shown in drawn tooltips only). */
    public TooltipBuilder section(TooltipSection section, Component header) {
        headers.put(section, header);
        return section(section);
    }

    /** A plain line. */
    public TooltipBuilder line(Component line) {
        return add(new TooltipLayout.Text(line), line);
    }

    /** {@code line} with {@code icon} before it. */
    public TooltipBuilder stat(TooltipIcon icon, Component line) {
        return add(new TooltipLayout.IconLine(icon, line), line);
    }

    /**
     * A stat as a label and a value: drawn with {@code icon}, the value aligned to the right edge; as text "label:
     * value" ({@link #STAT_KEY}, grey where the parts have no colour of their own).
     */
    public TooltipBuilder stat(TooltipIcon icon, Component label, Component value) {
        return add(new TooltipLayout.Pair(icon, label, value),
                Component.translatable(STAT_KEY, label, value).withStyle(ChatFormatting.GRAY));
    }

    /**
     * {@code line} with a bar under it, {@code value} of {@code max} filled (clamped; {@code max} of 0 or less draws it
     * empty). Text-only views get {@code line} alone, so it should carry the numbers.
     */
    public TooltipBuilder bar(TooltipBar bar, Component line, long value, long max) {
        return add(new TooltipLayout.Bar(bar, line, value, max), line);
    }

    /**
     * {@code line} with a bar under it filled with {@code fluid}'s own sprite and colour; otherwise as {@link #bar}.
     */
    public TooltipBuilder fluidBar(Component line, Fluid fluid, long amount, long capacity) {
        return add(new TooltipLayout.FluidBar(line, fluid, amount, capacity), line);
    }

    /**
     * A state line in {@code state}'s colour, unless {@code line} has a colour of its own. Its words must say the state
     * too ("Not bound: ..."), not only its colour.
     */
    public TooltipBuilder state(TooltipState state, Component line) {
        Component coloured = line.getStyle().getColor() == null ? line.copy().withColor(state.rgb()) : line;
        return add(new TooltipLayout.Text(coloured), coloured);
    }

    /** A tier, drawn as {@code max} pips with the first {@code tier} lit; as text "Tier: tier / max". */
    public TooltipBuilder tier(int tier, int max) {
        int all = Math.max(1, max);
        int lit = Math.clamp(tier, 0, all);
        return add(new TooltipLayout.Tier(Component.translatable(TIER_LABEL_KEY), lit, all),
                Component.translatable(TIER_KEY, lit, all).withStyle(ChatFormatting.GRAY));
    }

    /**
     * A tag: {@code text} in a frame of {@code rgb} (RGB; any alpha is ignored) on a darkened fill of it, for a class
     * or a kind. Text-only views get {@code text} in {@code rgb}, unless it has a colour of its own.
     */
    public TooltipBuilder tag(Component text, int rgb) {
        Component coloured = text.getStyle().getColor() == null ? text.copy().withColor(rgb & 0xFFFFFF) : text;
        return add(new TooltipLayout.Tag(text, 0xFF000000 | rgb), coloured);
    }

    /**
     * A meter: {@code label}, then {@code cells} small cells at the right edge with the first {@code lit} in
     * {@code rgb} (RGB; any alpha is ignored); {@code cells} is clamped to 1 to {@link #METER_MAX_CELLS} and
     * {@code lit} to 0 to {@code cells}. As text "label: lit / cells" ({@link #METER_KEY}, grey).
     */
    public TooltipBuilder meter(Component label, int lit, int cells, int rgb) {
        int all = Math.clamp(cells, 1, METER_MAX_CELLS);
        int on = Math.clamp(lit, 0, all);
        return add(new TooltipLayout.Meter(label, null, on, all, 0xFF000000 | rgb),
                Component.translatable(METER_KEY, label, on, all).withStyle(ChatFormatting.GRAY));
    }

    /**
     * A meter with {@code value} right-aligned before its cells; otherwise as {@link #meter(Component, int, int, int)}.
     * As text "label: value" ({@link #STAT_KEY}, grey), so {@code value} should carry the number.
     */
    public TooltipBuilder meter(Component label, Component value, int lit, int cells, int rgb) {
        int all = Math.clamp(cells, 1, METER_MAX_CELLS);
        int on = Math.clamp(lit, 0, all);
        return add(new TooltipLayout.Meter(label, value, on, all, 0xFF000000 | rgb),
                Component.translatable(STAT_KEY, label, value).withStyle(ChatFormatting.GRAY));
    }

    /**
     * A row of {@code chips}, left to right in one line, for traits or flags; keep them few and short, the row does not
     * wrap. Text-only views get one line of the chips' texts, each in its colour unless it has its own, between grey
     * commas. No chips adds nothing.
     */
    public TooltipBuilder chips(List<TooltipChip> chips) {
        if (chips.isEmpty()) {
            return this;
        }
        MutableComponent text = Component.empty();
        for (int i = 0; i < chips.size(); i++) {
            TooltipChip chip = chips.get(i);
            if (i > 0) {
                text.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
            }
            Component own = chip.text();
            text.append(own.getStyle().getColor() == null ? own.copy().withColor(chip.argb() & 0xFFFFFF) : own);
        }
        return add(new TooltipLayout.Chips(List.copyOf(chips)), text);
    }

    /**
     * A drop without a chance: drawn as {@code icon}'s item in a slot, {@code name} and the amount at the right edge,
     * 18 pixels high; in a {@link #portrait card} under the portrait at its full width, with every row after it. The
     * amount is {@code min} when both are equal ("1"), else "min–max" ({@link #RANGE_KEY}); a negative {@code min}
     * counts as 0 and a {@code max} below {@code min} as {@code min}. A null {@code icon} draws an empty slot. As text
     * "name amount" ({@link #DROP_KEY}, grey where the name has no colour of its own). A stack's count is ignored; it
     * is drawn as it is, so don't change it afterwards. A name too wide for the screen ends with an ellipsis.
     */
    public TooltipBuilder drop(@Nullable ItemStack icon, Component name, int min, int max) {
        Component amount = amount(min, max);
        return add(new TooltipLayout.Drop(icon, name, amount, null, 1),
                Component.translatable(DROP_KEY, name, amount).withStyle(ChatFormatting.GRAY));
    }

    /**
     * A drop with {@code chance} (0 to 1, clamped; NaN counts as 0): as {@link #drop(ItemStack, Component, int, int)}
     * with a thin bar under the name filled to the chance and the percent after it, amber below 1 and green at 1. As
     * text "name amount (percent)" ({@link #DROP_CHANCE_KEY}, grey likewise).
     */
    public TooltipBuilder drop(@Nullable ItemStack icon, Component name, int min, int max, double chance) {
        double share = share(chance);
        Component amount = amount(min, max);
        Component percent = Component.translatable(PERCENT_KEY, percent(share));
        return add(new TooltipLayout.Drop(icon, name, amount, percent, share),
                Component.translatable(DROP_CHANCE_KEY, name, amount, percent).withStyle(ChatFormatting.GRAY));
    }

    /**
     * A header row: {@code text} in dim grey with a hairline to the right edge, drawn where it is placed whatever the
     * number of groups shown (the headers {@link #section} adds show only with three or more groups). In a
     * {@link #portrait card} a header after the card's rows goes under the portrait at its full width, with every row
     * after it. As text the component as its own line. {@code text} is not null; an empty one draws just the hairline.
     * Any thread, like the rest of the builder.
     */
    public TooltipBuilder header(Component text) {
        return add(new TooltipLayout.Heading(text), text);
    }

    /**
     * A requirement: drawn as a {@link TooltipIcon#TICK tick} when {@code met}, else a {@link TooltipIcon#CROSS cross},
     * then {@code text}, dimmed ({@link #MET_TEXT}) when met and white ({@link #UNMET_TEXT}) when not, unless it has a
     * colour of its own. As text the same line with {@link #MET_MARK} or {@link #UNMET_MARK} in the glyph's colour
     * before it ("✔ Class III researched").
     */
    public TooltipBuilder check(boolean met, Component text) {
        TooltipIcon glyph = met ? TooltipIcon.TICK : TooltipIcon.CROSS;
        Component own = text.getStyle().getColor() == null ? text.copy().withColor(met ? MET_TEXT : UNMET_TEXT) : text;
        Component line = Component.empty()
                .append(Component.literal(met ? MET_MARK : UNMET_MARK).withColor(glyph.argb() & 0xFFFFFF)).append(" ")
                .append(own);
        return add(new TooltipLayout.Check(met, text), line);
    }

    /**
     * {@code chance} (0 to 1, clamped; NaN counts as 0) as a percent number without the sign: whole percents as they
     * are ("80"), else rounded to a tenth ("12.5"); a chance above 0 never reads "0" but "&lt;0.1", and one below 1
     * never "100" but "99.9".
     */
    static String percent(double chance) {
        double share = share(chance);
        long tenths = Math.round(share * 1000);
        if (share > 0 && tenths == 0) {
            return "<0.1";
        }
        if (share < 1 && tenths == 1000) {
            tenths = 999;
        }
        return tenths % 10 == 0 ? Long.toString(tenths / 10) : tenths / 10 + "." + tenths % 10;
    }

    private static double share(double chance) {
        return Double.isNaN(chance) ? 0 : Math.clamp(chance, 0.0, 1.0);
    }

    private static Component amount(int min, int max) {
        int low = Math.max(0, min);
        int high = Math.max(low, max);
        return low == high ? Component.literal(Integer.toString(low)) : Component.translatable(RANGE_KEY, low, high);
    }

    /**
     * Shows {@code portrait} at the drawn tooltip's top left, with the item's name and every row to its right; the last
     * call wins. Text-only views show nothing for it, and a tooltip without rows shows no portrait either.
     */
    public TooltipBuilder portrait(TooltipPortrait portrait) {
        this.portrait = portrait;
        return this;
    }

    /**
     * What the item holds as a grid, like a shulker box's preview: the first {@link #PREVIEW_MAX} of {@code stacks} in
     * their order (put the biggest first), {@link #PREVIEW_COLUMNS} to a row, with "+N more" under them for the rest of
     * {@code kinds}, the number of kinds held (fewer than {@code stacks} counts as {@code stacks.size()}). Text-only
     * views get a "name: amount" line per shown cell and the "+N more" line. Without stacks only the "+N more" line,
     * and nothing at all when {@code kinds} is 0 too. Read the contents from the stack's own data components; a tooltip
     * is built every frame it shows.
     */
    public TooltipBuilder preview(List<TooltipStack> stacks, int kinds) {
        int shown = Math.min(stacks.size(), PREVIEW_MAX);
        int more = Math.max(kinds, stacks.size()) - shown;
        @Nullable
        Component moreLine = more > 0
                ? Component.translatable(PREVIEW_MORE_KEY, more).withStyle(ChatFormatting.GRAY)
                : null;
        List<TooltipStack> cells = stacks.size() == shown ? stacks : stacks.subList(0, shown);
        boolean first = true;
        for (int i = 0; i < shown; i++) {
            TooltipStack stack = cells.get(i);
            Component amount = stack.isFluid()
                    ? AmountUnit.MILLIBUCKETS.format(stack.amount())
                    : Component.literal(String.format(Locale.ROOT, "%,d", stack.amount()));
            add(first ? new TooltipLayout.Preview(List.copyOf(cells), moreLine) : null,
                    Component.translatable(STAT_KEY, stack.name(), amount).withStyle(ChatFormatting.GRAY));
            first = false;
        }
        if (moreLine != null) {
            add(first ? new TooltipLayout.Text(moreLine) : null, moreLine);
        }
        return this;
    }

    /**
     * Lets this tooltip compare with other items of {@code group}: while the player holds one on the cursor (or, with
     * nothing on the cursor, in the main hand) and hovers this one, the drawn tooltip shows how the stats marked with
     * {@link #compare} differ, green where this item is better and red where it is worse, and a dim "Compared with
     * held" line naming the other item. Text-only views never show differences.
     */
    public TooltipBuilder comparesAs(ResourceLocation group) {
        this.compareGroup = group;
        return this;
    }

    /** Marks the last row as stat {@code stat} with {@code value}, more being better; see {@link #comparesAs}. */
    public TooltipBuilder compare(String stat, long value) {
        return compare(stat, value, true);
    }

    /**
     * Marks the last row as stat {@code stat} with {@code value}; the difference to the other item's stat of the same
     * name is drawn after the row's value, green on the better side. Throws {@link IllegalStateException} before the
     * first row or after a {@link #preview preview}, {@link #tag tag}, {@link #chips chip row}, {@link #drop drop} or
     * {@link #check requirement}.
     */
    public TooltipBuilder compare(String stat, long value, boolean higherIsBetter) {
        TooltipLayout.@Nullable Row row = entries.isEmpty() ? null : entries.getLast().row();
        if (row == null || row instanceof TooltipLayout.Preview || row instanceof TooltipLayout.Tag
                || row instanceof TooltipLayout.Chips || row instanceof TooltipLayout.Drop
                || row instanceof TooltipLayout.Check) {
            throw new IllegalStateException("compare needs a stat row before it: " + stat);
        }
        comparisons.add(new TooltipLayout.Comparison(stat, value, higherIsBetter, row));
        return this;
    }

    /**
     * Adds the rows {@code rows} adds as rows a drawn tooltip shows only while {@code detail}'s key is held; text-only
     * views get them always. The current group and level are the same again afterwards.
     */
    public TooltipBuilder detail(TooltipDetail detail, Consumer<TooltipBuilder> rows) {
        TooltipSection savedSection = section;
        int savedLevel = level;
        level = Math.max(level, detail.level());
        try {
            rows.accept(this);
        } finally {
            level = savedLevel;
            section = savedSection;
        }
        return this;
    }

    /** The finished tooltip, rows sorted by group. */
    public TooltipLayout build() {
        List<TooltipLayout.Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(TooltipLayout.Entry::section));
        return new TooltipLayout(sorted, headers, theme, compareGroup, comparisons, portrait);
    }

    /**
     * Gives every row's text line to {@code lines}, groups in order; on the client, also tells Lib how to draw them. A
     * builder without rows gives nothing.
     */
    public void appendTo(Consumer<Component> lines) {
        TooltipLayout layout = build();
        if (layout.isEmpty()) {
            return;
        }
        for (Component text : layout.texts()) {
            lines.accept(text);
        }
        Tooltips.offer(layout);
    }

    private TooltipBuilder add(TooltipLayout.@Nullable Row row, Component text) {
        entries.add(new TooltipLayout.Entry(section, level, row, text));
        return this;
    }
}
