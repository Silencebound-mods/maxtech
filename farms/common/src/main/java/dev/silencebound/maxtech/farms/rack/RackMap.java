package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Arrays;

/**
 * The layer map of the rack screen (FM5 item 3c, C1 and B4) as plain arithmetic: every layer is drawn on the same grid,
 * the rack's x and z extent, so a plot keeps its place when the layer changes. The map answers which plot is under a
 * pixel and which plots a dragged rectangle touches, from a grid of plot indices per layer that is rebuilt only when
 * the {@link RackView}'s shape changes. Pixel positions are relative to the map's top left corner. Pure; client thread.
 */
public final class RackMap {
    /** The smallest cell edge drawn, in pixels. */
    public static final int MIN_CELL = 2;
    /** The largest cell edge drawn, in pixels. */
    public static final int MAX_CELL = 12;

    private int builtFor = Integer.MIN_VALUE;
    private int builtSize = -1;
    private int spanX;
    private int spanZ;
    private int layers;
    private int[] grid = new int[0];
    private int[] column = new int[0];
    private int[] row = new int[0];

    /** Rebuilds the grid when {@code view}'s shape differs from the one last read. */
    public void update(RackView view) {
        if (view.shapeRevision() == builtFor && view.size() == builtSize) {
            return;
        }
        builtFor = view.shapeRevision();
        builtSize = view.size();
        int size = view.size();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < size; i++) {
            minX = Math.min(minX, view.x(i));
            maxX = Math.max(maxX, view.x(i));
            minZ = Math.min(minZ, view.z(i));
            maxZ = Math.max(maxZ, view.z(i));
        }
        layers = view.layers();
        spanX = size == 0 ? 0 : maxX - minX + 1;
        spanZ = size == 0 ? 0 : maxZ - minZ + 1;
        grid = new int[layers * spanX * spanZ];
        Arrays.fill(grid, -1);
        column = new int[size];
        row = new int[size];
        for (int i = 0; i < size; i++) {
            column[i] = view.x(i) - minX;
            row[i] = view.z(i) - minZ;
            grid[(view.layer(i) * spanZ + row[i]) * spanX + column[i]] = i;
        }
    }

    /** How many plots wide the map is. */
    public int spanX() {
        return spanX;
    }

    /** How many plots deep the map is. */
    public int spanZ() {
        return spanZ;
    }

    /** The grid column of plot {@code index}. */
    public int column(int index) {
        return column[index];
    }

    /** The grid row of plot {@code index}. */
    public int row(int index) {
        return row[index];
    }

    /**
     * The cell edge, in pixels, that fits the whole map into {@code width} by {@code height} pixels, between
     * {@link #MIN_CELL} and {@link #MAX_CELL}.
     */
    public int cellSize(int width, int height) {
        if (spanX == 0 || spanZ == 0) {
            return MAX_CELL;
        }
        return Math.max(MIN_CELL, Math.min(MAX_CELL, Math.min(width / spanX, height / spanZ)));
    }

    /** The plot at pixel ({@code px}, {@code py}) on layer {@code layer}, or -1 for none. */
    public int plotAt(int layer, int px, int py, int cell) {
        if (px < 0 || py < 0 || layer < 0 || layer >= layers) {
            return -1;
        }
        int gx = px / cell;
        int gz = py / cell;
        return gx < spanX && gz < spanZ ? grid[(layer * spanZ + gz) * spanX + gx] : -1;
    }

    /**
     * Adds to {@code out} the plots of layer {@code layer} whose cells the rectangle between the two pixel corners
     * touches (either corner may be the larger); returns how many were added.
     */
    public int collect(int layer, int px0, int py0, int px1, int py1, int cell, IntArrayList out) {
        if (layer < 0 || layer >= layers || spanX == 0) {
            return 0;
        }
        int fromX = Math.max(0, Math.floorDiv(Math.min(px0, px1), cell));
        int toX = Math.min(spanX - 1, Math.floorDiv(Math.max(px0, px1), cell));
        int fromZ = Math.max(0, Math.floorDiv(Math.min(py0, py1), cell));
        int toZ = Math.min(spanZ - 1, Math.floorDiv(Math.max(py0, py1), cell));
        int added = 0;
        for (int gz = fromZ; gz <= toZ; gz++) {
            for (int gx = fromX; gx <= toX; gx++) {
                int index = grid[(layer * spanZ + gz) * spanX + gx];
                if (index >= 0) {
                    out.add(index);
                    added++;
                }
            }
        }
        return added;
    }
}
