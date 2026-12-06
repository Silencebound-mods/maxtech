package dev.silencebound.maxtech.lib.client.tooltip;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jspecify.annotations.Nullable;

/**
 * Turns the text lines of {@code Tooltips} builders back into drawn rows. A builder hands its layout over when it gives
 * its lines; the last {@link #CAPACITY} layouts are kept in a ring and found by the identity of their first line, so
 * lines another mod copied, reordered or cached away simply stay text, and memory stays bounded however many tooltips
 * are built (one per hovered frame, thousands for a search tree). Vanilla rebuilds the hovered tooltip every frame, so
 * a layout pushed out of the ring only costs the drawn look for the frame it was pushed out in. When the tooltip's
 * elements are gathered, a run of elements that is exactly a layout's lines is replaced by its rows at the held detail
 * level, with the differences to a compared item ({@link Comparing}) on its compared rows; a layout with a portrait
 * then puts everything from the tooltip's first line to its last row into a {@link CardTooltip}. Layouts come from any
 * thread (search trees build tooltips off the render thread); gathering runs on the render thread.
 */
public final class RichTooltips {
    /** How many layouts are kept: more than one frame builds for the hovered stack and its neighbours' searches. */
    static final int CAPACITY = 64;
    private static final @Nullable TooltipLayout[] RING = new TooltipLayout[CAPACITY];
    private static int next;
    private static int size;
    /** Green and red for a compared difference, as vanilla's green and red text. */
    static final int BETTER = 0x55FF55;
    static final int WORSE = 0xFF5555;
    static final int COMPARED_TEXT = 0x666666;
    private static final Differences DIFFERENCES = new Differences();

    private RichTooltips() {
    }

    /** Remembers {@code layout} for its first line; a layout without lines is ignored. */
    public static void offer(TooltipLayout layout) {
        if (layout.texts().isEmpty()) {
            return;
        }
        synchronized (RING) {
            RING[next] = layout;
            next = (next + 1) % CAPACITY;
            size = Math.min(size + 1, CAPACITY);
        }
    }

    /** How many layouts are kept now; at most {@link #CAPACITY}. */
    static int size() {
        synchronized (RING) {
            return size;
        }
    }

    /** The newest kept layout whose first line is {@code first} itself; null for none. */
    // Identity on purpose: only the builder's own line objects mark its run; an equal line may be another mod's.
    @SuppressWarnings("ReferenceEquality")
    static @Nullable TooltipLayout find(Component first) {
        synchronized (RING) {
            for (int k = 1; k <= size; k++) {
                TooltipLayout layout = RING[(next - k + CAPACITY) % CAPACITY];
                if (layout != null && layout.texts().getFirst() == first) {
                    return layout;
                }
            }
            return null;
        }
    }

    /**
     * Replaces each run of {@code elements} that is a known layout's lines with its rows at {@code level}; with
     * {@code accentFrame} a themed layout also marks the tooltip for its accent frame.
     */
    public static void gather(List<Either<FormattedText, TooltipComponent>> elements, int level, boolean accentFrame) {
        gather(elements, level, accentFrame, Comparing.NONE);
    }

    /**
     * As {@link #gather(List, int, boolean)}; a layout with a compare group that {@code comparing}'s item shares also
     * shows the differences to it. Render thread.
     */
    public static void gather(List<Either<FormattedText, TooltipComponent>> elements, int level, boolean accentFrame,
            Comparing comparing) {
        if (size() == 0) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            FormattedText text = elements.get(i).left().orElse(null);
            TooltipLayout layout = text instanceof Component component ? find(component) : null;
            if (layout == null || !matches(elements, i, layout.texts())) {
                continue;
            }
            @Nullable
            Component[] diffs = null;
            if (layout.compareGroup().isPresent()) {
                TooltipLayout other = comparing.other();
                if (other != null) {
                    diffs = DIFFERENCES.of(layout, other, comparing.otherName());
                }
            }
            List<Either<FormattedText, TooltipComponent>> rows = expand(layout, level, accentFrame, diffs,
                    DIFFERENCES.footer);
            List<Either<FormattedText, TooltipComponent>> run = elements.subList(i, i + layout.texts().size());
            run.clear();
            run.addAll(rows);
            TooltipPortrait portrait = layout.portrait().orElse(null);
            i = portrait != null ? card(elements, i + rows.size(), portrait) : i + rows.size() - 1;
        }
    }

    /**
     * Puts the first {@code end} elements into one {@link CardTooltip} beside {@code portrait}, the item's name and
     * everything up to the end of the builder's rows; an accent frame marker among them stays outside, after the card,
     * so vanilla's gap after the first element falls below the card. The first {@link TooltipLayout.Drop drop} or
     * {@link TooltipLayout.Heading header} row and everything after it stay below the card too, at its full width. A
     * tooltip that already has a card keeps it and gets no second one. Returns the index of the last element it
     * handled.
     */
    static int card(List<Either<FormattedText, TooltipComponent>> elements, int end, TooltipPortrait portrait) {
        int split = end;
        for (int k = 0; k < end; k++) {
            if (elements.get(k).right().orElse(null) instanceof RowTooltip row
                    && (row.row() instanceof TooltipLayout.Drop || row.row() instanceof TooltipLayout.Heading)) {
                split = k;
                break;
            }
        }
        List<Either<FormattedText, TooltipComponent>> children = new ArrayList<>(split);
        @Nullable
        Either<FormattedText, TooltipComponent> frame = null;
        for (int k = 0; k < split; k++) {
            Either<FormattedText, TooltipComponent> element = elements.get(k);
            TooltipComponent component = element.right().orElse(null);
            if (component instanceof CardTooltip) {
                return end - 1;
            }
            if (component instanceof FrameTooltip) {
                frame = element;
            } else {
                children.add(element);
            }
        }
        List<Either<FormattedText, TooltipComponent>> head = elements.subList(0, split);
        head.clear();
        head.add(Either.right(new CardTooltip(portrait, List.copyOf(children))));
        if (frame != null) {
            head.add(frame);
        }
        return head.size() - 1 + end - split;
    }

    /** The elements a layout is drawn as: text rows as text (vanilla wraps them), the rest as components. */
    static List<Either<FormattedText, TooltipComponent>> expand(TooltipLayout layout, int level, boolean accentFrame) {
        return expand(layout, level, accentFrame, null, null);
    }

    /**
     * As {@link #expand(TooltipLayout, int, boolean)}, with {@code diffs[i]} drawn on the row of the layout's
     * comparison {@code i} (null for none) and, when any is shown, {@code footer} as the last line.
     */
    // Identity on purpose: a comparison names its row object; another row may be equal to it.
    @SuppressWarnings("ReferenceEquality")
    static List<Either<FormattedText, TooltipComponent>> expand(TooltipLayout layout, int level, boolean accentFrame,
            @Nullable Component @Nullable [] diffs, @Nullable Component footer) {
        List<TooltipLayout.Row> rows = layout.rows(level);
        List<TooltipLayout.Comparison> comparisons = layout.comparisons();
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>(rows.size() + 2);
        @Nullable
        AccentTheme theme = layout.theme().orElse(null);
        if (theme != null && accentFrame) {
            out.add(Either.right(new FrameTooltip(theme)));
        }
        boolean compared = false;
        // The frame marker draws nothing, so the first row is still the first in the frame.
        boolean first = true;
        for (TooltipLayout.Row row : rows) {
            @Nullable
            Component diff = null;
            if (diffs != null) {
                for (int i = 0; i < comparisons.size() && i < diffs.length; i++) {
                    if (comparisons.get(i).row() == row) {
                        diff = diffs[i];
                        break;
                    }
                }
            }
            compared |= diff != null;
            if (row instanceof TooltipLayout.Text line && diff == null) {
                out.add(Either.left(line.text()));
            } else {
                out.add(Either.right(new RowTooltip(row, theme, diff, first)));
            }
            first = false;
        }
        if (compared && footer != null) {
            out.add(Either.left(footer));
        }
        return out;
    }

    /** {@code delta} as a difference: "(+4k)" or "(-48)", short as {@link InfoFormat#compact}. */
    static String differenceText(long delta) {
        return "(" + (delta > 0 ? "+" : "") + InfoFormat.compact(delta) + ")";
    }

    // Identity on purpose: only the builder's own line objects mark its run; an equal line may be another mod's.
    @SuppressWarnings("ReferenceEquality")
    private static boolean matches(List<Either<FormattedText, TooltipComponent>> elements, int start,
            List<Component> texts) {
        if (start + texts.size() > elements.size()) {
            return false;
        }
        for (int k = 0; k < texts.size(); k++) {
            if (elements.get(start + k).left().orElse(null) != texts.get(k)) {
                return false;
            }
        }
        return true;
    }

    /**
     * One drawn row.
     *
     * @param row
     *            what it shows
     * @param theme
     *            the tooltip's accent, for progress bars and pips; null without one
     * @param first
     *            whether it is the tooltip's first row, which a header row leaves without its gap above
     */
    public record RowTooltip(TooltipLayout.Row row, @Nullable AccentTheme theme, @Nullable Component diff,
            boolean first) implements TooltipComponent {
        public RowTooltip(TooltipLayout.Row row, @Nullable AccentTheme theme, @Nullable Component diff) {
            this(row, theme, diff, false);
        }

        public RowTooltip(TooltipLayout.Row row, @Nullable AccentTheme theme) {
            this(row, theme, null, false);
        }
    }

    /** The item a hovered tooltip compares with: what the player holds. Render thread. */
    public interface Comparing {
        /** Compares with nothing. */
        Comparing NONE = new Comparing() {
            @Override
            public @Nullable TooltipLayout other() {
                return null;
            }

            @Override
            public Component otherName() {
                return Component.empty();
            }
        };

        /** The held item's layout; null when nothing is held or the held item is the hovered one. */
        @Nullable
        TooltipLayout other();

        /** The held item's name, for the "Compared with held" line. */
        Component otherName();
    }

    /**
     * The last differences drawn, kept while the hovered stats and the other layout stay the same, so a tooltip shown
     * for many frames builds its difference texts once. Render thread.
     */
    static final class Differences {
        private @Nullable TooltipLayout other;
        private @Nullable Component otherName;
        private String[] stats = new String[0];
        private long[] values = new long[0];
        private @Nullable Component[] texts = new Component[0];
        @Nullable
        Component footer;

        // Identity on purpose: the other layout and its name are kept as long as the held stack is unchanged.
        @SuppressWarnings("ReferenceEquality")
        @Nullable
        Component[] of(TooltipLayout layout, TooltipLayout other, Component otherName) {
            List<TooltipLayout.Comparison> comparisons = layout.comparisons();
            if (other == this.other && otherName == this.otherName && same(comparisons)) {
                return texts;
            }
            int count = comparisons.size();
            String[] newStats = new String[count];
            long[] newValues = new long[count];
            @Nullable
            Component[] newTexts = new Component[count];
            for (int i = 0; i < count; i++) {
                newStats[i] = comparisons.get(i).stat();
                newValues[i] = comparisons.get(i).value();
            }
            for (TooltipLayout.Difference difference : layout.differences(other)) {
                for (int i = 0; i < count; i++) {
                    if (comparisons.get(i).row() == difference.row()) {
                        newTexts[i] = Component.literal(differenceText(difference.delta()))
                                .withColor(difference.better() ? BETTER : WORSE);
                        break;
                    }
                }
            }
            this.other = other;
            this.otherName = otherName;
            this.stats = newStats;
            this.values = newValues;
            this.texts = newTexts;
            this.footer = Component.translatable(TooltipBuilder.COMPARED_KEY, otherName).withColor(COMPARED_TEXT);
            return newTexts;
        }

        private boolean same(List<TooltipLayout.Comparison> comparisons) {
            if (comparisons.size() != stats.length) {
                return false;
            }
            for (int i = 0; i < stats.length; i++) {
                TooltipLayout.Comparison comparison = comparisons.get(i);
                if (comparison.value() != values[i] || !comparison.stat().equals(stats[i])) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * A portrait with the tooltip's first elements to its right, drawn as {@link ClientCardTooltip}.
     *
     * @param portrait
     *            the picture
     * @param children
     *            the elements beside it, the item's name first
     */
    public record CardTooltip(TooltipPortrait portrait,
            List<Either<FormattedText, TooltipComponent>> children) implements TooltipComponent {
    }

    /**
     * An empty first element that asks for the accent frame.
     *
     * @param theme
     *            the frame's colours
     */
    public record FrameTooltip(AccentTheme theme) implements TooltipComponent {
    }
}
