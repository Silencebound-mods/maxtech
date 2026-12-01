package dev.silencebound.maxtech.lib.api.multiblock;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;

/**
 * Connected-texture maths for multiblock members: which sides of a member touch a member of the same multiblock (six
 * bits, for block states or model data) and which edges and inner corners of a face draw the frame, so the frame shows
 * only on the multiblock's outer edges. Pure; allocation-free apart from {@link #occupancy}; any thread, chunk meshing
 * included.
 *
 * <p>
 * Connections: bit {@link #connection(Direction)} is set where the neighbour on that side belongs to the same formed
 * multiblock. Face edges are numbered as the face's texture shows them with the full-face UVs vanilla's
 * {@code FaceBakery} gives a cube: {@link #TOP} 1, {@link #RIGHT} 2, {@link #BOTTOM} 4, {@link #LEFT} 8. A set edge bit
 * means the edge is drawn: the block next to it in the face's plane is no member, or one whose own face on this side is
 * covered by another member (an inner corner). Neighbours come as a 27-bit occupancy cube: bit
 * {@link #bit(int, int, int)} is set where the block at that offset (each -1 to 1) is a member. Inner corners
 * ({@link #corners}) are numbered between the edges: {@link #TOP_RIGHT} 1, {@link #BOTTOM_RIGHT} 2,
 * {@link #BOTTOM_LEFT} 4, {@link #TOP_LEFT} 8.
 */
@ApiStatus.Experimental
public final class ConnectedFaces {
    /** The face texture's top edge. */
    public static final int TOP = 1;
    /** The face texture's right edge. */
    public static final int RIGHT = 2;
    /** The face texture's bottom edge. */
    public static final int BOTTOM = 4;
    /** The face texture's left edge. */
    public static final int LEFT = 8;
    /** Every edge drawn: a face with no member neighbours, as on a lone block. */
    public static final int ALL = 15;
    /** The face texture's top right corner, between {@link #TOP} and {@link #RIGHT}. */
    public static final int TOP_RIGHT = 1;
    /** The face texture's bottom right corner, between {@link #RIGHT} and {@link #BOTTOM}. */
    public static final int BOTTOM_RIGHT = 2;
    /** The face texture's bottom left corner, between {@link #BOTTOM} and {@link #LEFT}. */
    public static final int BOTTOM_LEFT = 4;
    /** The face texture's top left corner, between {@link #LEFT} and {@link #TOP}. */
    public static final int TOP_LEFT = 8;
    private static final int CENTRE = 13;

    private static final Direction[] SIDES = Direction.values();
    /**
     * Per face (by {@link Direction#get3DDataValue()}): the directions of the texture's top, right, bottom and left
     * edge.
     */
    private static final Direction[][] EDGES = {
            // DOWN: u = x, v = 16 - z, so the texture's top is south.
            {Direction.SOUTH, Direction.EAST, Direction.NORTH, Direction.WEST},
            // UP: u = x, v = z.
            {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST},
            // NORTH: u = 16 - x, v = 16 - y.
            {Direction.UP, Direction.WEST, Direction.DOWN, Direction.EAST},
            // SOUTH: u = x.
            {Direction.UP, Direction.EAST, Direction.DOWN, Direction.WEST},
            // WEST: u = z.
            {Direction.UP, Direction.SOUTH, Direction.DOWN, Direction.NORTH},
            // EAST: u = 16 - z.
            {Direction.UP, Direction.NORTH, Direction.DOWN, Direction.SOUTH}};

    private ConnectedFaces() {
    }

    /** The bit of {@code side} in a connection mask: {@code 1 << side.get3DDataValue()}. */
    public static int connection(Direction side) {
        return 1 << side.get3DDataValue();
    }

    /**
     * The connection mask the member at {@code pos} should have: a side is connected when the block there belongs to
     * the same formed multiblock ({@code cores} maps every member of a formed multiblock to its core's position; a
     * block missing from it connects to nothing). A side whose block is not {@code loaded} keeps its bit from
     * {@code current}, so a multiblock across a chunk border keeps its look while one side is unloaded.
     */
    public static int connections(long pos, Long2LongMap cores, LongPredicate loaded, int current) {
        boolean member = cores.containsKey(pos);
        long core = cores.get(pos);
        int mask = 0;
        for (Direction side : SIDES) {
            long next = BlockPos.offset(pos, side);
            int bit = connection(side);
            if (!loaded.test(next)) {
                mask |= current & bit;
            } else if (member && cores.containsKey(next) && cores.get(next) == core) {
                mask |= bit;
            }
        }
        return mask;
    }

    /** The occupancy bit of the block at offset ({@code dx}, {@code dy}, {@code dz}), each -1 to 1. */
    public static int bit(int dx, int dy, int dz) {
        return 1 << ((dx + 1) + 3 * (dy + 1) + 9 * (dz + 1));
    }

    /** The texture edge {@code index} (0 top, 1 right, 2 bottom, 3 left) of {@code face}, as a world direction. */
    public static Direction edge(Direction face, int index) {
        return EDGES[face.get3DDataValue()][index];
    }

    /**
     * The inner corners of {@code face} that draw the frame's corner pixel, given the {@code occupancy} cube: where
     * neither edge beside the corner is drawn but the block diagonally beside it in the face's plane is no member, or
     * one whose own face on this side is covered (the inner corner of an L). Corner {@code i} (bit {@code 1 << i}) lies
     * between edge {@code i} and edge {@code i + 1}: {@link #TOP_RIGHT}, {@link #BOTTOM_RIGHT}, {@link #BOTTOM_LEFT},
     * {@link #TOP_LEFT}. An edge that is drawn covers its corners already.
     */
    public static int corners(Direction face, int occupancy) {
        int edges = edges(face, occupancy);
        Direction[] sides = EDGES[face.get3DDataValue()];
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) & 3;
            if ((edges & ((1 << i) | (1 << next))) != 0) {
                continue;
            }
            Direction a = sides[i];
            Direction b = sides[next];
            int dx = a.getStepX() + b.getStepX();
            int dy = a.getStepY() + b.getStepY();
            int dz = a.getStepZ() + b.getStepZ();
            boolean diagonal = (occupancy & bit(dx, dy, dz)) != 0;
            boolean covered = (occupancy & bit(dx + face.getStepX(), dy + face.getStepY(), dz + face.getStepZ())) != 0;
            if (!diagonal || covered) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /**
     * The occupancy cube of a member whose connections are {@code own}: every block of the 26 around it that is reached
     * from it over connections without leaving the cube, so only members of the same formed multiblock count. Reads
     * each reached block's connections once through {@code connections}, at most 26 reads; the centre's own bit is
     * never set.
     */
    public static int occupancy(int own, Connections connections) {
        int[] queue = new int[27];
        int[] masks = new int[27];
        int head = 0;
        int tail = 0;
        queue[tail++] = CENTRE;
        masks[CENTRE] = own;
        int seen = 1 << CENTRE;
        while (head < tail) {
            int index = queue[head++];
            int x = index % 3 - 1;
            int y = index / 3 % 3 - 1;
            int z = index / 9 - 1;
            int mask = masks[index];
            for (Direction side : SIDES) {
                if ((mask & connection(side)) == 0) {
                    continue;
                }
                int nx = x + side.getStepX();
                int ny = y + side.getStepY();
                int nz = z + side.getStepZ();
                if (nx < -1 || nx > 1 || ny < -1 || ny > 1 || nz < -1 || nz > 1) {
                    continue;
                }
                int next = (nx + 1) + 3 * (ny + 1) + 9 * (nz + 1);
                if ((seen & (1 << next)) != 0) {
                    continue;
                }
                seen |= 1 << next;
                masks[next] = connections.at(nx, ny, nz);
                queue[tail++] = next;
            }
        }
        return seen & ~(1 << CENTRE);
    }

    /** Reads the connections of the block at an offset from the centre (each -1 to 1), for {@link #occupancy}. */
    @ApiStatus.Experimental
    @FunctionalInterface
    public interface Connections {
        /** The connection mask of the block at offset ({@code dx}, {@code dy}, {@code dz}); 0 for no member. */
        int at(int dx, int dy, int dz);
    }

    /** The edges of {@code face} that draw the frame, given the {@code occupancy} cube around the block. */
    public static int edges(Direction face, int occupancy) {
        int mask = 0;
        Direction[] sides = EDGES[face.get3DDataValue()];
        for (int i = 0; i < 4; i++) {
            Direction side = sides[i];
            boolean neighbour = (occupancy & bit(side.getStepX(), side.getStepY(), side.getStepZ())) != 0;
            boolean covered = (occupancy & bit(side.getStepX() + face.getStepX(), side.getStepY() + face.getStepY(),
                    side.getStepZ() + face.getStepZ())) != 0;
            if (!neighbour || covered) {
                mask |= 1 << i;
            }
        }
        return mask;
    }
}
