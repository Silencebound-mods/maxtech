package dev.silencebound.maxtech.lib.api.multiblock;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;

/**
 * Connected-texture maths for multiblock members: which sides of a member touch a member of the same multiblock (six
 * bits, for block states or model data) and which edges of a face draw the frame, so the frame shows only on the
 * multiblock's outer edges. Pure and allocation-free; any thread, chunk meshing included.
 *
 * <p>
 * Connections: bit {@link #connection(Direction)} is set where the neighbour on that side belongs to the same formed
 * multiblock. Face edges are numbered as the face's texture shows them with the full-face UVs vanilla's
 * {@code FaceBakery} gives a cube: {@link #TOP} 1, {@link #RIGHT} 2, {@link #BOTTOM} 4, {@link #LEFT} 8. A set edge bit
 * means the edge is drawn: the block next to it in the face's plane is no member, or one whose own face on this side is
 * covered by another member (an inner corner). Neighbours come as a 27-bit occupancy cube: bit
 * {@link #bit(int, int, int)} is set where the block at that offset (each -1 to 1) is a member.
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
