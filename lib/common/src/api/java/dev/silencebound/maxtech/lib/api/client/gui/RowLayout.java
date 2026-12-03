package dev.silencebound.maxtech.lib.api.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;

/**
 * Places a row of pieces left to right from measured widths instead of magic offsets (audit X3 and X6, 2026-12-03). An
 * instance walks one row: {@link #next} hands out each piece's x and moves on by its width and the gap, so a piece that
 * grows pushes the rest along and nothing is placed by hand. The static helpers size pieces from their text
 * ({@link #width}), share a row's room among pieces that want more than there is ({@link #share}, the widest give way
 * first so short labels stay whole) and size a frame to the window ({@link #frame}). Plain arithmetic apart from
 * {@link #width}, which measures with the client's font. Instances are small and mutable; keep one per screen and
 * {@link #start} it again rather than making one per frame. Not thread safe; client thread in practice.
 */
@ApiStatus.Experimental
public final class RowLayout {
    private int gap;
    private int start;
    private int x;

    /** A row starting at {@code x} with {@code gap} pixels between pieces. */
    public RowLayout(int x, int gap) {
        start(x, gap);
    }

    /** A row starting at {@code x} with {@link LayoutCheck#MIN_GAP} between pieces. */
    public static RowLayout at(int x) {
        return new RowLayout(x, LayoutCheck.MIN_GAP);
    }

    /** Starts the row again at {@code x} with {@code gap} between pieces; returns this. */
    public RowLayout start(int x, int gap) {
        this.start = x;
        this.x = x;
        this.gap = Math.max(0, gap);
        return this;
    }

    /** The x for the next piece {@code width} wide; the row then moves on by its width and the gap. */
    public int next(int width) {
        int at = x;
        x += Math.max(0, width) + gap;
        return at;
    }

    /** Leaves {@code pixels} empty before the next piece (on top of the gap already after the last one). */
    public RowLayout skip(int pixels) {
        x += pixels;
        return this;
    }

    /** Where the next piece goes. */
    public int x() {
        return x;
    }

    /** How wide the pieces placed so far are, gaps between them included and the gap after the last left out. */
    public int used() {
        return x == start ? 0 : x - start - gap;
    }

    /** The room left for the next piece in a row that ends at {@code right} (exclusive); never negative. */
    public int room(int right) {
        return Math.max(0, right - x);
    }

    /**
     * The width that shows the widest of {@code texts} whole at the current text size with {@code pad} pixels on each
     * side. Pass every text a changing piece can show so it keeps one width.
     */
    public static int width(Font font, int pad, Component... texts) {
        int widest = 0;
        for (Component text : texts) {
            widest = Math.max(widest, TextScale.width(font, text));
        }
        return widest + 2 * Math.max(0, pad);
    }

    /**
     * Shares {@code room} among pieces that want {@code wants} wide, {@code gap} apart, writing each piece's width into
     * {@code out}: every piece gets what it wants when the row fits; otherwise the widest pieces shrink first, to one
     * common width, so short ones stay whole, and none goes below its entry in {@code mins} (the piece then cuts its
     * text with an ellipsis). Returns the row's width with the gaps; more than {@code room} only when even the minimums
     * do not fit. Allocates nothing.
     *
     * @throws IllegalArgumentException
     *             when the arrays differ in length
     */
    public static int share(int room, int gap, int[] wants, int[] mins, int[] out) {
        int n = wants.length;
        if (mins.length != n || out.length != n) {
            throw new IllegalArgumentException(
                    "wants, mins and out must be as long: " + n + ", " + mins.length + ", " + out.length);
        }
        int gaps = n == 0 ? 0 : (n - 1) * Math.max(0, gap);
        int widest = 0;
        for (int want : wants) {
            widest = Math.max(widest, want);
        }
        int whole = total(wants, mins, widest) + gaps;
        if (whole <= room) {
            System.arraycopy(wants, 0, out, 0, n);
            return whole;
        }
        // The largest cap at which the capped widths fit; a binary search on it, as the total only grows with it.
        int low = 0;
        int high = widest;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (total(wants, mins, mid) + gaps <= room) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        int used = gaps;
        for (int i = 0; i < n; i++) {
            out[i] = capped(wants[i], mins[i], low);
            used += out[i];
        }
        // What the whole-pixel cap leaves over goes one pixel each to the pieces it cut, left to right.
        for (int i = 0; i < n && used < room; i++) {
            if (out[i] == low && wants[i] > low) {
                out[i]++;
                used++;
            }
        }
        return used;
    }

    private static int total(int[] wants, int[] mins, int cap) {
        int sum = 0;
        for (int i = 0; i < wants.length; i++) {
            sum += capped(wants[i], mins[i], cap);
        }
        return sum;
    }

    private static int capped(int want, int min, int cap) {
        return Math.max(Math.min(want, min), Math.min(want, cap));
    }

    /**
     * A frame's width or height in a window {@code window} wide or tall: the {@code preferred} size, shrunk to leave
     * {@code margin} on each side, never below {@code min} unless the window itself is smaller, and never above
     * {@code cap} (the size the screen was made with). Never negative.
     */
    public static int frame(int window, int preferred, int min, int cap, int margin) {
        int size = Math.min(preferred, window - 2 * margin);
        if (size < min) {
            size = Math.min(min, window);
        }
        return Math.max(0, Math.min(size, cap));
    }
}
