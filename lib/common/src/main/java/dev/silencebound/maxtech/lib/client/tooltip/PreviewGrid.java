package dev.silencebound.maxtech.lib.client.tooltip;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipStack;

/**
 * The layout of a content preview: 18 pixel cells, {@link TooltipBuilder#PREVIEW_COLUMNS} to a row, a pixel above the
 * grid, and a text line under it for the kinds not shown. Amount labels are short ("1.2k", fluids "16B" or "500m") and
 * cached by amount, so drawing a preview every frame builds no strings.
 */
final class PreviewGrid {
    /** A cell's size: a 16 pixel icon in a one pixel bevel. */
    static final int CELL = 18;
    private static final int LABELS = 64;
    private static final long[] AMOUNTS = new long[LABELS];
    private static final boolean[] FLUIDS = new boolean[LABELS];
    private static final String[] TEXTS = new String[LABELS];

    private PreviewGrid() {
    }

    /** Cells in the widest row of {@code count}. */
    static int columns(int count) {
        return Math.min(count, TooltipBuilder.PREVIEW_COLUMNS);
    }

    /** Rows of {@code count} cells. */
    static int rows(int count) {
        return (count + TooltipBuilder.PREVIEW_COLUMNS - 1) / TooltipBuilder.PREVIEW_COLUMNS;
    }

    /** The grid's width in pixels. */
    static int width(int count) {
        return columns(count) * CELL;
    }

    /** The row's height: a pixel of space, the grid and, with {@code more}, a text line under it. */
    static int height(int count, boolean more) {
        return 1 + rows(count) * CELL + (more ? ClientRowTooltip.LINE : 0);
    }

    /** Cell {@code index}'s left edge from the grid's. */
    static int x(int index) {
        return index % TooltipBuilder.PREVIEW_COLUMNS * CELL;
    }

    /** Cell {@code index}'s top edge from the row's. */
    static int y(int index) {
        return 1 + index / TooltipBuilder.PREVIEW_COLUMNS * CELL;
    }

    /** The short amount label of {@code stack}; render thread. */
    static String label(TooltipStack stack) {
        long amount = stack.amount();
        boolean fluid = stack.isFluid();
        int slot = (int) ((amount ^ amount >>> 32) * 31 + (fluid ? 1 : 0)) & (LABELS - 1);
        String text = TEXTS[slot];
        if (text == null || AMOUNTS[slot] != amount || FLUIDS[slot] != fluid) {
            text = format(amount, fluid);
            TEXTS[slot] = text;
            AMOUNTS[slot] = amount;
            FLUIDS[slot] = fluid;
        }
        return text;
    }

    /** Items as {@link InfoFormat#compact}; millibuckets in buckets with a "B" from one bucket on, else with "m". */
    static String format(long amount, boolean fluid) {
        if (!fluid) {
            return InfoFormat.compact(amount);
        }
        return amount >= 1000 ? InfoFormat.compact(amount / 1000) + "B" : InfoFormat.compact(amount) + "m";
    }
}
