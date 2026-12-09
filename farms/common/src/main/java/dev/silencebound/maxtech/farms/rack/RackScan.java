package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The forming rule of a soil rack (owner 2026-12-09, FM5 open choices 8a and 9a; since the tray carries its own frame,
 * a rack is trays plus one controller). Rack cells (trays and the controller) are linked: to the rack cell straight
 * above or below (a tray one block up shares a face and makes the rack {@link Result#MISALIGNED}), to the one two
 * blocks above or below (the next layer; the block between is the plant's room), to the nearest rack cell along each
 * horizontal side within {@code aisle + 1} steps at the same height (an aisle of up to {@code aisle} cells of anything
 * else between them), and to rack cells two blocks above or below that stand up to {@code aisle} steps aside along one
 * horizontal axis. The controller links like a tray. The rack is every rack cell linked to the controller; it forms
 * with exactly one controller, at least one tray, the trays and the controller an even number of blocks above the
 * lowest tray (a layer every two blocks), at most {@code crops.maxPlotsPerRack} trays and at most
 * {@code crops.maxLayersPerRack} tray layers. A cell in an unloaded chunk that the walk looks at keeps the rack from
 * forming until it loads. Pure logic over a {@link Cells} view, so the rule is tested without a level; the walk is
 * bounded ({@link #blockLimit}). Each call allocates its own state; any thread that may read the view.
 */
public final class RackScan {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** What a cell holds, for the scan. */
    public enum Cell {
        /** No rack block: air (an aisle, a plant's room) or anything else. */
        NONE, TRAY, CONTROLLER,
        /** In a chunk that is not loaded. */
        UNLOADED
    }

    /** A view of the level's cells by packed position. */
    @FunctionalInterface
    public interface Cells {
        /** What the cell at {@code pos} ({@link BlockPos#asLong()}) holds. */
        Cell at(long pos);
    }

    /** Whether a rack formed, or the first reason it did not. */
    public enum Result {
        FORMED, NOT_LOADED, TWO_CONTROLLERS, TOO_MANY_PLOTS, NO_TRAYS, MISALIGNED, TOO_MANY_LAYERS;

        private final String key = "gui.maxtech_farms.soil_rack.status." + name().toLowerCase(Locale.ROOT);

        /** The lang key of the controller's status line. */
        public String translationKey() {
            return key;
        }
    }

    /**
     * One scan's outcome: the result, the trays' positions (lowest layer first, then by x and z; empty unless
     * {@link Result#FORMED}), the layer count (0 unless formed) and how many rack blocks the walk saw.
     */
    public record Shape(Result result, LongArrayList plots, int layers, int blocks) {
        /** Whether the rack formed. */
        public boolean formed() {
            return result == Result.FORMED;
        }
    }

    private RackScan() {
    }

    /**
     * Most rack blocks one walk visits for a cap of {@code maxPlots} trays: the trays, the controller and a margin for
     * misplaced ones. A larger linked set of blocks does not form.
     */
    public static int blockLimit(int maxPlots) {
        return (int) Math.min(Integer.MAX_VALUE / 2, (long) maxPlots + 64);
    }

    /**
     * Walks the rack of the controller at {@code controller}, with aisles of up to {@code aisle} cells, and applies the
     * forming rule.
     */
    public static Shape scan(Cells cells, long controller, int maxPlots, int maxLayers, int aisle) {
        LongArrayList plots = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongArrayList linked = new LongArrayList();
        int limit = blockLimit(maxPlots);
        seen.add(controller);
        queue.enqueue(controller);
        int controllers = 0;
        while (!queue.isEmpty()) {
            long pos = queue.dequeueLong();
            Cell cell = cells.at(pos);
            if (cell == Cell.TRAY) {
                plots.add(pos);
            } else if (cell == Cell.CONTROLLER) {
                controllers++;
            }
            if (controllers > 1) {
                return failed(Result.TWO_CONTROLLERS, seen.size());
            }
            if (plots.size() > maxPlots || seen.size() > limit) {
                return failed(Result.TOO_MANY_PLOTS, seen.size());
            }
            if (!links(cells, pos, aisle, linked)) {
                return failed(Result.NOT_LOADED, seen.size());
            }
            for (int i = 0; i < linked.size(); i++) {
                long next = linked.getLong(i);
                if (seen.add(next)) {
                    queue.enqueue(next);
                }
            }
        }
        if (plots.isEmpty()) {
            return failed(Result.NO_TRAYS, seen.size());
        }
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int i = 0; i < plots.size(); i++) {
            int y = BlockPos.getY(plots.getLong(i));
            lowest = Math.min(lowest, y);
            highest = Math.max(highest, y);
        }
        for (int i = 0; i < plots.size(); i++) {
            if (((BlockPos.getY(plots.getLong(i)) - lowest) & 1) != 0) {
                return failed(Result.MISALIGNED, seen.size());
            }
        }
        if (((BlockPos.getY(controller) - lowest) & 1) != 0) {
            return failed(Result.MISALIGNED, seen.size());
        }
        int layers = (highest - lowest) / 2 + 1;
        if (layers > maxLayers) {
            return failed(Result.TOO_MANY_LAYERS, seen.size());
        }
        plots.sort(RackScan::compare);
        return new Shape(Result.FORMED, plots, layers, seen.size());
    }

    /**
     * Fills {@code out} with the rack cells linked to the cell at {@code pos}, read as if it were a rack cell (the rule
     * in the class comment). False when a cell it looked at is unloaded; {@code out} then holds the links found.
     */
    static boolean links(Cells cells, long pos, int aisle, LongArrayList out) {
        out.clear();
        boolean loaded = true;
        for (int dy = -2; dy <= 2; dy++) {
            if (dy != 0) {
                loaded &= add(cells, BlockPos.offset(pos, 0, dy, 0), out);
            }
        }
        for (Direction side : HORIZONTAL) {
            int dx = side.getStepX();
            int dz = side.getStepZ();
            for (int step = 1; step <= aisle + 1; step++) {
                long at = BlockPos.offset(pos, dx * step, 0, dz * step);
                Cell found = cells.at(at);
                if (found == Cell.UNLOADED) {
                    loaded = false;
                    break;
                }
                if (isRack(found)) {
                    out.add(at);
                    break;
                }
            }
            for (int step = 1; step <= aisle; step++) {
                loaded &= add(cells, BlockPos.offset(pos, dx * step, 2, dz * step), out);
                loaded &= add(cells, BlockPos.offset(pos, dx * step, -2, dz * step), out);
            }
        }
        return loaded;
    }

    private static boolean add(Cells cells, long at, LongArrayList out) {
        Cell found = cells.at(at);
        if (isRack(found)) {
            out.add(at);
        }
        return found != Cell.UNLOADED;
    }

    /**
     * The controllers linked to the rack cells that a rack cell at {@code changed} would link to (not through it), each
     * walked at most {@code limit} blocks: the racks that a block placed or broken at {@code changed} may have changed.
     * Unloaded cells are skipped. A formed rack has at most {@link #blockLimit} blocks, so a walk of that many from any
     * of its blocks reaches its controller.
     */
    public static LongArrayList controllersNear(Cells cells, long changed, int limit, int aisle) {
        LongArrayList found = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongArrayList starts = new LongArrayList();
        LongArrayList linked = new LongArrayList();
        seen.add(changed);
        links(cells, changed, aisle, starts);
        for (int s = 0; s < starts.size(); s++) {
            long first = starts.getLong(s);
            if (!seen.add(first)) {
                continue;
            }
            queue.enqueue(first);
            int walked = 0;
            while (!queue.isEmpty() && walked++ < limit) {
                long pos = queue.dequeueLong();
                if (cells.at(pos) == Cell.CONTROLLER) {
                    found.add(pos);
                }
                links(cells, pos, aisle, linked);
                for (int i = 0; i < linked.size(); i++) {
                    long next = linked.getLong(i);
                    if (seen.add(next)) {
                        queue.enqueue(next);
                    }
                }
            }
            queue.clear();
        }
        return found;
    }

    private static boolean isRack(Cell cell) {
        return cell == Cell.TRAY || cell == Cell.CONTROLLER;
    }

    private static Shape failed(Result result, int blocks) {
        return new Shape(result, new LongArrayList(), 0, blocks);
    }

    /** Lowest layer first, then by x, then by z. */
    private static int compare(long a, long b) {
        int y = Integer.compare(BlockPos.getY(a), BlockPos.getY(b));
        if (y != 0) {
            return y;
        }
        int x = Integer.compare(BlockPos.getX(a), BlockPos.getX(b));
        return x != 0 ? x : Integer.compare(BlockPos.getZ(a), BlockPos.getZ(b));
    }
}
