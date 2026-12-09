package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The forming rule of a soil rack (owner 2026-12-09, FM5 open choices 8a and 9a; the exact rule is the implementer's
 * pick in item 3a): the rack is every soil tray, rack post and controller joined to the controller through their faces.
 * It forms with exactly one controller, at least one tray, every tray an even number of blocks above the lowest tray (a
 * layer is two blocks tall: the tray and the room above it, where posts bridge aisles and carry the next layer's
 * trays), at most {@code crops.maxPlotsPerRack} trays and at most {@code crops.maxLayersPerRack} layers. Posts may
 * stand anywhere in the rack; an aisle is a cell without a rack block, bridged by posts. A cell in an unloaded chunk
 * keeps the rack from forming until it loads. Pure logic over a {@link Cells} view, so the rule is tested without a
 * level; the walk is bounded ({@link #blockLimit}). Each call allocates its own state; any thread that may read the
 * view.
 */
public final class RackScan {
    private static final Direction[] SIDES = Direction.values();

    /** What a cell holds, for the scan. */
    public enum Cell {
        /** No rack block: air (an aisle) or anything else. */
        NONE, TRAY, POST, CONTROLLER,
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
     * Most rack blocks one walk visits for a cap of {@code maxPlots} trays: four per tray (the tray, the post above it,
     * aisles and the controller) plus a margin. A larger joined set of blocks does not form.
     */
    public static int blockLimit(int maxPlots) {
        return (int) Math.min(Integer.MAX_VALUE / 2, 4L * maxPlots + 64);
    }

    /** Walks the rack of the controller at {@code controller} and applies the forming rule. */
    public static Shape scan(Cells cells, long controller, int maxPlots, int maxLayers) {
        LongArrayList plots = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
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
            for (Direction side : SIDES) {
                long next = BlockPos.offset(pos, side);
                if (seen.contains(next)) {
                    continue;
                }
                Cell found = cells.at(next);
                if (found == Cell.UNLOADED) {
                    return failed(Result.NOT_LOADED, seen.size());
                }
                if (found != Cell.NONE) {
                    seen.add(next);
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
        int layers = (highest - lowest) / 2 + 1;
        if (layers > maxLayers) {
            return failed(Result.TOO_MANY_LAYERS, seen.size());
        }
        plots.sort(RackScan::compare);
        return new Shape(Result.FORMED, plots, layers, seen.size());
    }

    /**
     * The controllers joined to the rack blocks beside {@code changed} (not through it), each side walked at most
     * {@code limit} blocks: the racks that a block placed or broken at {@code changed} may have changed. A formed rack
     * has at most {@link #blockLimit} blocks, so a walk of that many from any of its blocks reaches its controller.
     */
    public static LongArrayList controllersNear(Cells cells, long changed, int limit) {
        LongArrayList found = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        seen.add(changed);
        for (Direction start : SIDES) {
            long first = BlockPos.offset(changed, start);
            if (seen.contains(first) || !isRack(cells.at(first))) {
                continue;
            }
            seen.add(first);
            queue.enqueue(first);
            int walked = 0;
            while (!queue.isEmpty() && walked++ < limit) {
                long pos = queue.dequeueLong();
                if (cells.at(pos) == Cell.CONTROLLER) {
                    found.add(pos);
                }
                for (Direction side : SIDES) {
                    long next = BlockPos.offset(pos, side);
                    if (!seen.contains(next) && isRack(cells.at(next))) {
                        seen.add(next);
                        queue.enqueue(next);
                    }
                }
            }
            queue.clear();
        }
        return found;
    }

    private static boolean isRack(Cell cell) {
        return cell == Cell.TRAY || cell == Cell.POST || cell == Cell.CONTROLLER;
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
