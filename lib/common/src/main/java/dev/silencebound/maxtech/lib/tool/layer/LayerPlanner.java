package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.ConduitConnections;
import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.facade.Facades;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Works out a {@link LayerPlan} from the world: the path for the layer's {@link LayerSettings}, and per cell whether
 * the conduit goes into free space, a dug-out block, a covered block or is already there. Reads blocks only, never
 * loads a chunk and changes nothing, so the client previews with the same code the server lays with. Client or server
 * thread of {@code level}.
 */
public final class LayerPlanner {
    /** Cost of a free cell that touches no floor or wall, for {@link LayerSettings.PathMode#FOLLOW_WALL}. */
    static final int OPEN_AIR_COST = 4;
    private static final int NO_SURFACE = Integer.MIN_VALUE;

    private LayerPlanner() {
    }

    /**
     * The run of {@code type} from {@code from} to {@code to} as {@code settings} route it, at most {@code maxCells}.
     */
    public static LayerPlan lay(Level level, BlockPos from, BlockPos to, LayerSettings settings, ConduitType type,
            int maxCells) {
        if (from.distManhattan(to) + 1 > maxCells) {
            return LayerPlan.failed(LayerPlan.Problem.TOO_LONG, null);
        }
        for (BlockPos end : new BlockPos[]{from, to}) {
            if (!level.isLoaded(end)) {
                return LayerPlan.failed(LayerPlan.Problem.UNLOADED, end);
            }
        }
        List<BlockPos> path = switch (settings.route()) {
            case SURFACE -> surfacePath(level, from, to, settings.path(), type, maxCells);
            case DEEP -> deepPath(level, from, to, settings, type, maxCells);
            case COVERED -> coveredPath(level, from, to, settings.path(), type, maxCells);
        };
        if (path == null) {
            return LayerPlan.failed(LayerPlan.Problem.NO_PATH, null);
        }
        if (path.size() > maxCells) {
            return LayerPlan.failed(LayerPlan.Problem.TOO_LONG, null);
        }
        List<LayerPlan.Cell> cells = new ArrayList<>(path.size());
        for (BlockPos pos : path) {
            if (!level.isLoaded(pos)) {
                return new LayerPlan(cells, LayerPlan.Problem.UNLOADED, pos);
            }
            LayerPlan.Step step = classify(level, pos, type, settings.route());
            if (step == null) {
                return new LayerPlan(cells, LayerPlan.Problem.BLOCKED, pos);
            }
            cells.add(new LayerPlan.Cell(pos, step, level.getBlockState(pos)));
        }
        return new LayerPlan(cells, LayerPlan.Problem.NONE, null);
    }

    /**
     * The conduits to pick up between {@code from} and {@code to}, both conduits: the fewest linked conduits that join
     * them, at most {@code maxCells}.
     */
    public static LayerPlan pickUp(Level level, BlockPos from, BlockPos to, int maxCells) {
        for (BlockPos end : new BlockPos[]{from, to}) {
            if (!level.isLoaded(end)) {
                return LayerPlan.failed(LayerPlan.Problem.UNLOADED, end);
            }
            if (!(level.getBlockEntity(end) instanceof ConduitBlockEntity)) {
                return LayerPlan.failed(LayerPlan.Problem.NOT_A_CONDUIT, end);
            }
        }
        long start = from.asLong();
        long goal = to.asLong();
        Long2LongOpenHashMap previous = new Long2LongOpenHashMap();
        Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        cells.put(start, 1);
        queue.enqueue(start);
        int visits = 0;
        boolean found = start == goal;
        while (!found && !queue.isEmpty() && visits < LayerPaths.MAX_VISITS) {
            long pos = queue.dequeueLong();
            visits++;
            int count = cells.get(pos);
            if (count >= maxCells) {
                continue;
            }
            BlockPos at = BlockPos.of(pos);
            if (!(level.getBlockEntity(at) instanceof ConduitBlockEntity conduit)) {
                continue;
            }
            int links = conduit.connections();
            for (Direction side : Direction.values()) {
                if (!ConduitConnections.isConnected(links, side)) {
                    continue;
                }
                BlockPos next = at.relative(side);
                long key = next.asLong();
                if (cells.containsKey(key) || !level.isLoaded(next)) {
                    continue;
                }
                cells.put(key, count + 1);
                previous.put(key, pos);
                if (key == goal) {
                    found = true;
                    break;
                }
                queue.enqueue(key);
            }
        }
        if (!found) {
            return LayerPlan.failed(
                    cells.size() >= maxCells ? LayerPlan.Problem.TOO_LONG : LayerPlan.Problem.NOT_CONNECTED, null);
        }
        List<LayerPlan.Cell> path = new ArrayList<>();
        long at = goal;
        while (true) {
            BlockPos pos = BlockPos.of(at);
            path.add(new LayerPlan.Cell(pos, LayerPlan.Step.REMOVE, level.getBlockState(pos)));
            if (at == start) {
                break;
            }
            at = previous.get(at);
        }
        Collections.reverse(path);
        return new LayerPlan(path, LayerPlan.Problem.NONE, null);
    }

    /**
     * What the layer would do at {@code pos} for a run of {@code type} on {@code route}, or null when the cell is in
     * the way.
     */
    static LayerPlan.@Nullable Step classify(Level level, BlockPos pos, ConduitType type, LayerSettings.Route route) {
        BlockState state = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof ConduitBlockEntity conduit) {
            return conduit.type().equals(type) ? LayerPlan.Step.KEEP : null;
        }
        if (state.canBeReplaced()) {
            return LayerPlan.Step.PLACE;
        }
        if (route == LayerSettings.Route.SURFACE || !diggable(level, pos, state)) {
            return null;
        }
        return route == LayerSettings.Route.COVERED && Facades.canMimic(state)
                ? LayerPlan.Step.COVER
                : LayerPlan.Step.DIG;
    }

    /**
     * Whether the layer may take out {@code state}: no block entity, not unbreakable, no fluid in it, its item places
     * it (a real block, not fire or a portal), and not one part of a block of several (a door or tall plant half, a
     * bed, an extended piston or its head), whose other part would vanish with it.
     */
    public static boolean diggable(Level level, BlockPos pos, BlockState state) {
        return !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0 && state.getFluidState().isEmpty()
                && state.getBlock().asItem() instanceof BlockItem item && item.getBlock().equals(state.getBlock())
                && !multiPart(state);
    }

    private static boolean multiPart(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || state.hasProperty(BlockStateProperties.BED_PART)
                || state.hasProperty(BlockStateProperties.PISTON_TYPE)
                || (state.hasProperty(BlockStateProperties.EXTENDED) && state.getValue(BlockStateProperties.EXTENDED));
    }

    private static @Nullable List<BlockPos> surfacePath(Level level, BlockPos from, BlockPos to,
            LayerSettings.PathMode mode, ConduitType type, int maxCells) {
        if (mode == LayerSettings.PathMode.STRAIGHT) {
            return LayerPaths.straight(from, to);
        }
        boolean walls = mode == LayerSettings.PathMode.FOLLOW_WALL;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        return LayerPaths.search(from, to, (x, y, z) -> {
            cursor.set(x, y, z);
            if (!level.isLoaded(cursor) || classify(level, cursor, type, LayerSettings.Route.SURFACE) == null) {
                return -1;
            }
            return !walls || touchesSolid(level, cursor) ? 1 : OPEN_AIR_COST;
        }, false, maxCells);
    }

    private static boolean touchesSolid(Level level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (level.isLoaded(next) && level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite())) {
                return true;
            }
        }
        return false;
    }

    /** Down from {@code from}, along at the run's depth, up to {@code to}. */
    private static @Nullable List<BlockPos> deepPath(Level level, BlockPos from, BlockPos to, LayerSettings settings,
            ConduitType type, int maxCells) {
        int depthY = Math.min(from.getY(), to.getY()) - settings.depth().blocks();
        if (depthY < level.getMinBuildHeight()) {
            return null;
        }
        BlockPos down = new BlockPos(from.getX(), depthY, from.getZ());
        BlockPos up = new BlockPos(to.getX(), depthY, to.getZ());
        int vertical = from.getY() - depthY + to.getY() - depthY;
        List<BlockPos> along;
        if (settings.path() == LayerSettings.PathMode.STRAIGHT) {
            along = LayerPaths.straight(down, up);
        } else {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            along = LayerPaths.search(down, up, (x, y, z) -> {
                cursor.set(x, y, z);
                return level.isLoaded(cursor) && classify(level, cursor, type, LayerSettings.Route.DEEP) != null
                        ? 1
                        : -1;
            }, true, maxCells - vertical);
        }
        if (along == null) {
            return null;
        }
        List<BlockPos> path = new ArrayList<>(along.size() + vertical);
        for (int y = from.getY(); y > depthY; y--) {
            path.add(new BlockPos(from.getX(), y, from.getZ()));
        }
        path.addAll(along);
        for (int y = depthY + 1; y <= to.getY(); y++) {
            path.add(new BlockPos(to.getX(), y, to.getZ()));
        }
        return path;
    }

    /**
     * Through the top block of the ground of every column between the ends' columns; where the ground steps, the run
     * climbs or drops inside the higher column, below its top block, so it stays hidden. Each column's top is looked
     * for from the level of the column before it, so a roof or an overhang above the run does not count as ground.
     */
    private static @Nullable List<BlockPos> coveredPath(Level level, BlockPos from, BlockPos to,
            LayerSettings.PathMode mode, ConduitType type, int maxCells) {
        Long2IntOpenHashMap surfaces = new Long2IntOpenHashMap();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos start = new BlockPos(from.getX(), from.getY(), from.getZ());
        BlockPos end = new BlockPos(to.getX(), from.getY(), to.getZ());
        List<BlockPos> columns;
        if (mode == LayerSettings.PathMode.STRAIGHT) {
            columns = LayerPaths.straight(start, end);
        } else {
            // The search judges every column from the start's level; the run itself follows the ground below.
            columns = LayerPaths.search(start, end, (x, y, z) -> {
                long key = BlockPos.asLong(x, 0, z);
                int surface = surfaces.containsKey(key) ? surfaces.get(key) : surface(level, x, z, from.getY(), cursor);
                surfaces.put(key, surface);
                if (surface == NO_SURFACE) {
                    return -1;
                }
                cursor.set(x, surface, z);
                return classify(level, cursor, type, LayerSettings.Route.COVERED) != null ? 1 : -1;
            }, true, maxCells);
        }
        if (columns == null) {
            return null;
        }
        List<BlockPos> path = new ArrayList<>(columns.size() * 2);
        Long2IntOpenHashMap index = new Long2IntOpenHashMap();
        int lastY = NO_SURFACE;
        for (int i = 0; i < columns.size(); i++) {
            BlockPos column = columns.get(i);
            int y = surface(level, column.getX(), column.getZ(), i == 0 ? from.getY() : lastY + 1, cursor);
            if (y == NO_SURFACE) {
                return null;
            }
            if (i > 0) {
                BlockPos previous = columns.get(i - 1);
                // Climb inside this column up to its top, or drop inside the previous one down to this level.
                for (int step = lastY - 1; step >= y; step--) {
                    append(path, index, new BlockPos(previous.getX(), step, previous.getZ()));
                }
                for (int step = lastY; step < y; step++) {
                    append(path, index, new BlockPos(column.getX(), step, column.getZ()));
                }
            }
            append(path, index, new BlockPos(column.getX(), y, column.getZ()));
            lastY = y;
            if (path.size() > maxCells) {
                return path;
            }
        }
        return path;
    }

    /**
     * Adds {@code pos} to {@code path}; a cell already in it cuts out the loop back to it, as where the run climbs a
     * one-block bump and drops again inside the same column.
     */
    private static void append(List<BlockPos> path, Long2IntOpenHashMap index, BlockPos pos) {
        long key = pos.asLong();
        if (index.containsKey(key)) {
            int keep = index.get(key) + 1;
            for (int i = path.size() - 1; i >= keep; i--) {
                index.remove(path.remove(i).asLong());
            }
            return;
        }
        index.put(key, path.size());
        path.add(pos);
    }

    /**
     * The y of the top block of the ground in column {@code (x, z)} near {@code airY}, the level just above the ground
     * of the column before: down from there through free space to the first block that is neither air nor replaceable,
     * or up from there through solid blocks to the last one below free space. {@link #NO_SURFACE} when neither ends
     * within {@link LayerPaths#MARGIN} blocks or the column is not loaded.
     */
    private static int surface(Level level, int x, int z, int airY, BlockPos.MutableBlockPos cursor) {
        cursor.set(x, airY, z);
        if (!level.isLoaded(cursor)) {
            return NO_SURFACE;
        }
        if (free(level, cursor)) {
            for (int y = airY - 1; y >= airY - LayerPaths.MARGIN; y--) {
                cursor.setY(y);
                if (!free(level, cursor)) {
                    return y;
                }
            }
            return NO_SURFACE;
        }
        for (int y = airY + 1; y <= airY + LayerPaths.MARGIN; y++) {
            cursor.setY(y);
            if (free(level, cursor)) {
                return y - 1;
            }
        }
        return NO_SURFACE;
    }

    /** Whether {@code pos} is free space above the ground: replaceable and not a conduit. */
    private static boolean free(Level level, BlockPos pos) {
        return level.getBlockState(pos).canBeReplaced() && !(level.getBlockEntity(pos) instanceof ConduitBlockEntity);
    }
}
