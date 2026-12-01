package dev.silencebound.maxtech.lib.tool.layer;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * The paths a conduit layer run can take, over an abstract {@link Grid} so they are pure. Every path includes both ends
 * and consecutive positions always touch face to face, so the laid conduits link. The search is deterministic (fixed
 * neighbour order, ties broken by insertion), so a client previewing a run and the server laying it find the same path
 * in the same world. Any thread.
 */
public final class LayerPaths {
    /** How far a searched path may stray outside the box spanned by its ends, in blocks. */
    public static final int MARGIN = 8;
    /** Most cells one search looks at before giving up. */
    public static final int MAX_VISITS = 65_536;
    private static final int[][] STEPS = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};
    private static final int FLAT_STEPS = 4;

    private LayerPaths() {
    }

    /** What a search may pass through. */
    @FunctionalInterface
    public interface Grid {
        /** The cost of putting the run through cell {@code (x, y, z)}, at least 1, or negative when it cannot. */
        int cost(int x, int y, int z);
    }

    /** The straight path from {@code from} to {@code to}: along X, then Z, then Y. */
    public static List<BlockPos> straight(BlockPos from, BlockPos to) {
        List<BlockPos> path = new ArrayList<>(from.distManhattan(to) + 1);
        int x = from.getX();
        int y = from.getY();
        int z = from.getZ();
        path.add(new BlockPos(x, y, z));
        while (x != to.getX()) {
            x += Integer.signum(to.getX() - x);
            path.add(new BlockPos(x, y, z));
        }
        while (z != to.getZ()) {
            z += Integer.signum(to.getZ() - z);
            path.add(new BlockPos(x, y, z));
        }
        while (y != to.getY()) {
            y += Integer.signum(to.getY() - y);
            path.add(new BlockPos(x, y, z));
        }
        return path;
    }

    /**
     * The cheapest path from {@code from} to {@code to} through cells {@code grid} lets through, of at most
     * {@code maxCells} cells, within {@link #MARGIN} of the box the two ends span; with {@code flat} it stays on
     * {@code from}'s level ({@code to} must be on it too). Null when there is none, either end is closed, or the search
     * looked at {@link #MAX_VISITS} cells.
     */
    public static @Nullable List<BlockPos> search(BlockPos from, BlockPos to, Grid grid, boolean flat, int maxCells) {
        if (flat && from.getY() != to.getY()) {
            return null;
        }
        if (grid.cost(from.getX(), from.getY(), from.getZ()) < 0 || grid.cost(to.getX(), to.getY(), to.getZ()) < 0
                || from.distManhattan(to) + 1 > maxCells) {
            return null;
        }
        int minX = Math.min(from.getX(), to.getX()) - MARGIN;
        int maxX = Math.max(from.getX(), to.getX()) + MARGIN;
        int minY = flat ? from.getY() : Math.min(from.getY(), to.getY()) - MARGIN;
        int maxY = flat ? from.getY() : Math.max(from.getY(), to.getY()) + MARGIN;
        int minZ = Math.min(from.getZ(), to.getZ()) - MARGIN;
        int maxZ = Math.max(from.getZ(), to.getZ()) + MARGIN;
        long goal = to.asLong();
        Long2IntOpenHashMap costs = new Long2IntOpenHashMap();
        costs.defaultReturnValue(Integer.MAX_VALUE);
        Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        Long2LongOpenHashMap previous = new Long2LongOpenHashMap();
        PriorityQueue<Node> open = new PriorityQueue<>(
                Comparator.comparingInt(Node::estimate).thenComparingInt(Node::order));
        long start = from.asLong();
        costs.put(start, 0);
        cells.put(start, 1);
        int order = 0;
        open.add(new Node(start, from.distManhattan(to), order++));
        int visits = 0;
        int steps = flat ? FLAT_STEPS : STEPS.length;
        while (!open.isEmpty() && visits < MAX_VISITS) {
            Node node = open.poll();
            long pos = node.pos();
            if (pos == goal) {
                return walkBack(previous, start, goal);
            }
            int cost = costs.get(pos);
            if (node.estimate() > cost + distance(pos, to)) {
                continue;
            }
            visits++;
            int x = BlockPos.getX(pos);
            int y = BlockPos.getY(pos);
            int z = BlockPos.getZ(pos);
            int count = cells.get(pos);
            for (int i = 0; i < steps; i++) {
                int nx = x + STEPS[i][0];
                int ny = y + STEPS[i][1];
                int nz = z + STEPS[i][2];
                if (nx < minX || nx > maxX || ny < minY || ny > maxY || nz < minZ || nz > maxZ) {
                    continue;
                }
                long next = BlockPos.asLong(nx, ny, nz);
                int rest = Math.abs(to.getX() - nx) + Math.abs(to.getY() - ny) + Math.abs(to.getZ() - nz);
                if (count + 1 + rest > maxCells) {
                    continue;
                }
                int step = grid.cost(nx, ny, nz);
                if (step < 0) {
                    continue;
                }
                int total = cost + Math.max(1, step);
                if (total < costs.get(next)) {
                    costs.put(next, total);
                    cells.put(next, count + 1);
                    previous.put(next, pos);
                    open.add(new Node(next, total + rest, order++));
                }
            }
        }
        return null;
    }

    private static int distance(long pos, BlockPos to) {
        return Math.abs(to.getX() - BlockPos.getX(pos)) + Math.abs(to.getY() - BlockPos.getY(pos))
                + Math.abs(to.getZ() - BlockPos.getZ(pos));
    }

    private static List<BlockPos> walkBack(Long2LongOpenHashMap previous, long start, long goal) {
        List<BlockPos> path = new ArrayList<>();
        long at = goal;
        path.add(BlockPos.of(at));
        while (at != start) {
            at = previous.get(at);
            path.add(BlockPos.of(at));
        }
        Collections.reverse(path);
        return path;
    }

    private record Node(long pos, int estimate, int order) {
    }
}
