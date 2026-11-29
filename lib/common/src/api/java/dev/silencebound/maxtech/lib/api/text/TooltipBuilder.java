package dev.silencebound.maxtech.lib.api.text;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Describes an item's tooltip once, for both a drawn tooltip and text-only views; get one from {@link Tooltips}. Rows
 * go into the current {@link TooltipSection group} (stats until {@link #section} picks another) and show in group
 * order. {@link #appendTo} gives every row as a plain text line (what search, Jade and the server see, the same words
 * as the drawn rows); on the client, Lib then draws those lines with icons, bars, headers and detail levels instead.
 * Text is the caller's: pass lang-key components and numbers formatted as elsewhere in the mod.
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

    private final @Nullable AccentTheme theme;
    private final List<TooltipLayout.Entry> entries = new ArrayList<>();
    private final Map<TooltipSection, Component> headers = new EnumMap<>(TooltipSection.class);
    private TooltipSection section = TooltipSection.STATS;
    private int level;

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
        return new TooltipLayout(sorted, headers, theme);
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

    private TooltipBuilder add(TooltipLayout.Row row, Component text) {
        entries.add(new TooltipLayout.Entry(section, level, row, text));
        return this;
    }
}
