package dev.silencebound.maxtech.lib.client.tooltip;

import com.mojang.datafixers.util.Either;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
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
 * level. Layouts come from any thread (search trees build tooltips off the render thread); gathering runs on the render
 * thread.
 */
public final class RichTooltips {
    /** How many layouts are kept: more than one frame builds for the hovered stack and its neighbours' searches. */
    static final int CAPACITY = 64;
    private static final @Nullable TooltipLayout[] RING = new TooltipLayout[CAPACITY];
    private static int next;
    private static int size;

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
        if (size() == 0) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            FormattedText text = elements.get(i).left().orElse(null);
            TooltipLayout layout = text instanceof Component component ? find(component) : null;
            if (layout == null || !matches(elements, i, layout.texts())) {
                continue;
            }
            List<Either<FormattedText, TooltipComponent>> rows = expand(layout, level, accentFrame);
            List<Either<FormattedText, TooltipComponent>> run = elements.subList(i, i + layout.texts().size());
            run.clear();
            run.addAll(rows);
            i += rows.size() - 1;
        }
    }

    /** The elements a layout is drawn as: text rows as text (vanilla wraps them), the rest as components. */
    static List<Either<FormattedText, TooltipComponent>> expand(TooltipLayout layout, int level, boolean accentFrame) {
        List<TooltipLayout.Row> rows = layout.rows(level);
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>(rows.size() + 1);
        @Nullable
        AccentTheme theme = layout.theme().orElse(null);
        if (theme != null && accentFrame) {
            out.add(Either.right(new FrameTooltip(theme)));
        }
        for (TooltipLayout.Row row : rows) {
            if (row instanceof TooltipLayout.Text line) {
                out.add(Either.left(line.text()));
            } else {
                out.add(Either.right(new RowTooltip(row, theme)));
            }
        }
        return out;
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
     */
    public record RowTooltip(TooltipLayout.Row row, @Nullable AccentTheme theme) implements TooltipComponent {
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
