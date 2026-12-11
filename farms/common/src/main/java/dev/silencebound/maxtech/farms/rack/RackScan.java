package dev.silencebound.maxtech.farms.rack;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The forming rule of a soil rack (owner 2026-12-09, FM5 open choices 8a and 9a; a rack is shelf units plus one
 * controller). A unit is a tray with its frame on the block above. Rack cells (trays, frames and the controller) are
 * linked to the rack cell straight above or below (a tray to its frame, a frame to the unit stacked on it, the next
 * layer) and to the nearest rack cell along each horizontal side within {@code aisle + 1} steps at the same height (an
 * aisle of up to {@code aisle} cells of anything else between them; at the frames' height that is where the beams
 * bridge it). The controller links like a tray. The rack is every rack cell linked to the controller; it forms with
 * exactly one controller, at least one tray, the trays and the controller an even number of blocks above the lowest
 * tray (a layer every two blocks, so a unit standing one block off its neighbours makes it {@link Result#MISALIGNED}),
 * at most {@code crops.maxPlotsPerRack} trays and at most {@code crops.maxLayersPerRack} layers. Trays are the plots;
 * frames belong to the rack but are not plots. A cell in an unloaded chunk that the walk looks at keeps the rack from
 * forming until it loads. A stall row (FM6 item 3a, owner 2026-12-10) also lets its controller stand diagonal to a tray
 * or frame at the same height, in the mouth of the aisle between two rows ({@code diagonal}). Pure logic over a
 * {@link Cells} view, so the rule is tested without a level; the walk is bounded ({@link #blockLimit}). A Gene Bridge
 * cell (FM7 item 4, open choice 7a) links like a tray but is no plot: it counts for no plot limit, and its upper half
 * is a {@link Cell#FILLER}, so units stack on it. Each call allocates its own state; any thread that may read the view.
 */
public final class RackScan {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int[] DIAGONAL_X = {1, 1, -1, -1};
    private static final int[] DIAGONAL_Z = {1, -1, 1, -1};

    /** What a cell holds, for the scan. */
    public enum Cell {
        /** No rack block: air (an aisle) or anything else. */
        NONE,
        /** A unit's lower half, the plot; counts only with its frame above it. */
        TRAY,
        /** A unit's upper half: part of the rack, not a plot; counts only with its tray below it. */
        FRAME,
        /**
         * Part of the rack but neither plot nor frame, with no partner above or below: the second block of a wide stall
         * (FM6 item 3e), so the row stays linked across it.
         */
        FILLER, CONTROLLER,
        /**
         * A Gene Bridge cell's lower half (FM7 item 4): part of the rack, linked like a tray, but no plot; its upper
         * half above is a {@link #FILLER}.
         */
        BRIDGE,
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
     * {@link Result#FORMED}), the Gene Bridge cells' lower halves (in the order found; empty unless formed), the layer
     * count (0 unless formed) and how many rack blocks the walk saw.
     */
    public record Shape(Result result, LongArrayList plots, LongArrayList bridges, int layers, int blocks) {
        /** Whether the rack formed. */
        public boolean formed() {
            return result == Result.FORMED;
        }
    }

    private RackScan() {
    }

    /**
     * Most rack blocks one walk visits for a cap of {@code maxPlots} trays: the trays, their frames, a wide stall's two
     * fillers, a bridge cell's two halves beside each, the controller and a margin for misplaced ones. A larger linked
     * set of blocks does not form.
     */
    public static int blockLimit(int maxPlots) {
        return (int) Math.min(Integer.MAX_VALUE / 2, 6L * maxPlots + 64);
    }

    /** An empty outcome, before any scan. */
    public static Shape none() {
        return failed(Result.NO_TRAYS, 0);
    }

    /**
     * Walks the rack of the controller at {@code controller}, with aisles of up to {@code aisle} cells, and applies the
     * forming rule.
     */
    public static Shape scan(Cells cells, long controller, int maxPlots, int maxLayers, int aisle) {
        return scan(cells, controller, maxPlots, maxLayers, aisle, false);
    }

    /**
     * As {@link #scan(Cells, long, int, int, int)}; with {@code diagonal} the controller also links to a tray or frame
     * diagonal to it at the same height (the stall row's aisle mouth).
     */
    public static Shape scan(Cells cells, long controller, int maxPlots, int maxLayers, int aisle, boolean diagonal) {
        LongArrayList plots = new LongArrayList();
        LongArrayList bridges = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongArrayList linked = new LongArrayList();
        int limit = blockLimit(maxPlots);
        seen.add(controller);
        queue.enqueue(controller);
        int controllers = 0;
        while (!queue.isEmpty()) {
            long pos = queue.dequeueLong();
            Cell cell = read(cells, pos);
            if (cell == Cell.TRAY) {
                plots.add(pos);
            } else if (cell == Cell.BRIDGE) {
                bridges.add(pos);
            } else if (cell == Cell.CONTROLLER) {
                controllers++;
            }
            if (controllers > 1) {
                return failed(Result.TWO_CONTROLLERS, seen.size());
            }
            if (plots.size() > maxPlots || seen.size() > limit) {
                return failed(Result.TOO_MANY_PLOTS, seen.size());
            }
            if (!links(cells, pos, aisle, diagonal, linked)) {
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
        return new Shape(Result.FORMED, plots, bridges, layers, seen.size());
    }

    /**
     * Fills {@code out} with the rack cells linked to the cell at {@code pos}, read as if it were a rack cell (the rule
     * in the class comment). False when a cell it looked at is unloaded; {@code out} then holds the links found.
     */
    static boolean links(Cells cells, long pos, int aisle, LongArrayList out) {
        return links(cells, pos, aisle, false, out);
    }

    /**
     * As {@link #links(Cells, long, int, LongArrayList)}; with {@code diagonal} a controller also links to the trays
     * and frames diagonal to it at its height and they to it. A changed cell of unknown kind ({@link Cell#NONE}) links
     * to both, so a block placed or broken there finds the controllers it may join or leave.
     */
    static boolean links(Cells cells, long pos, int aisle, boolean diagonal, LongArrayList out) {
        out.clear();
        boolean loaded = true;
        loaded &= add(cells, BlockPos.offset(pos, 0, 1, 0), out);
        loaded &= add(cells, BlockPos.offset(pos, 0, -1, 0), out);
        for (Direction side : HORIZONTAL) {
            int dx = side.getStepX();
            int dz = side.getStepZ();
            for (int step = 1; step <= aisle + 1; step++) {
                long at = BlockPos.offset(pos, dx * step, 0, dz * step);
                Cell found = read(cells, at);
                if (found == Cell.UNLOADED) {
                    loaded = false;
                    break;
                }
                if (isRack(found)) {
                    out.add(at);
                    break;
                }
            }
        }
        if (diagonal) {
            Cell self = read(cells, pos);
            for (int i = 0; i < DIAGONAL_X.length; i++) {
                long at = BlockPos.offset(pos, DIAGONAL_X[i], 0, DIAGONAL_Z[i]);
                Cell found = read(cells, at);
                if (found == Cell.UNLOADED) {
                    loaded = false;
                } else if (isRack(found)
                        && (self == Cell.NONE || (found == Cell.CONTROLLER) != (self == Cell.CONTROLLER))) {
                    out.add(at);
                }
            }
        }
        return loaded;
    }

    private static boolean add(Cells cells, long at, LongArrayList out) {
        Cell found = read(cells, at);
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
        return controllersNear(cells, changed, limit, aisle, false);
    }

    /** As {@link #controllersNear(Cells, long, int, int)}, with the {@code diagonal} links of a stall row. */
    public static LongArrayList controllersNear(Cells cells, long changed, int limit, int aisle, boolean diagonal) {
        LongArrayList found = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongArrayList starts = new LongArrayList();
        LongArrayList linked = new LongArrayList();
        seen.add(changed);
        links(cells, changed, aisle, diagonal, starts);
        for (int s = 0; s < starts.size(); s++) {
            long first = starts.getLong(s);
            if (!seen.add(first)) {
                continue;
            }
            queue.enqueue(first);
            int walked = 0;
            while (!queue.isEmpty() && walked++ < limit) {
                long pos = queue.dequeueLong();
                if (read(cells, pos) == Cell.CONTROLLER) {
                    found.add(pos);
                }
                links(cells, pos, aisle, diagonal, linked);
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

    /**
     * The cell at {@code pos} as the rack sees it: a tray without its frame above, or a frame without its tray below,
     * is an incomplete unit and counts as {@link Cell#NONE}; an unloaded partner makes the cell unloaded.
     */
    private static Cell read(Cells cells, long pos) {
        Cell cell = cells.at(pos);
        if (cell != Cell.TRAY && cell != Cell.FRAME) {
            return cell;
        }
        boolean tray = cell == Cell.TRAY;
        Cell partner = cells.at(BlockPos.offset(pos, 0, tray ? 1 : -1, 0));
        if (partner == Cell.UNLOADED) {
            return Cell.UNLOADED;
        }
        return partner == (tray ? Cell.FRAME : Cell.TRAY) ? cell : Cell.NONE;
    }

    private static boolean isRack(Cell cell) {
        return cell == Cell.TRAY || cell == Cell.FRAME || cell == Cell.FILLER || cell == Cell.CONTROLLER
                || cell == Cell.BRIDGE;
    }

    private static Shape failed(Result result, int blocks) {
        return new Shape(result, new LongArrayList(), new LongArrayList(), 0, blocks);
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
