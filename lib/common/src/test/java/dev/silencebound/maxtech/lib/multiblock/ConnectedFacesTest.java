package dev.silencebound.maxtech.lib.multiblock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.multiblock.ConnectedFaces;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** The connected-texture maths, as Storage's controller face and CPU connections use it. */
class ConnectedFacesTest {
    private static final LongPredicate LOADED = ConnectedFacesTest::loaded;
    private static final long CORE_A = BlockPos.asLong(0, 0, 0);
    private static final long CORE_B = BlockPos.asLong(-1, 0, 0);
    private static final long PART = BlockPos.asLong(1, 0, 0);

    private static boolean loaded(long key) {
        return true;
    }

    private static int bit(Direction side) {
        return ConnectedFaces.bit(side.getStepX(), side.getStepY(), side.getStepZ());
    }

    private static int bit(Direction side, Direction face) {
        return ConnectedFaces.bit(side.getStepX() + face.getStepX(), side.getStepY() + face.getStepY(),
                side.getStepZ() + face.getStepZ());
    }

    private static int connections(Direction... sides) {
        int mask = 0;
        for (Direction side : sides) {
            mask |= ConnectedFaces.connection(side);
        }
        return mask;
    }

    @Test
    void loneBlockFramesEveryEdge() {
        for (Direction face : Direction.values()) {
            assertEquals(ConnectedFaces.ALL, ConnectedFaces.edges(face, 0), face.getName());
        }
    }

    /** All 16 neighbour combinations in each face's plane: the frame stays only on the sides without a neighbour. */
    @Test
    void frameOnlyOnOpenSides() {
        for (Direction face : Direction.values()) {
            for (int present = 0; present < 16; present++) {
                int occupancy = 0;
                for (int i = 0; i < 4; i++) {
                    if ((present & (1 << i)) != 0) {
                        occupancy |= bit(ConnectedFaces.edge(face, i));
                    }
                }
                occupancy |= bit(face.getOpposite());
                assertEquals(ConnectedFaces.ALL & ~present, ConnectedFaces.edges(face, occupancy),
                        face.getName() + " neighbours " + present);
            }
        }
    }

    @Test
    void coveredNeighbourKeepsTheFrame() {
        for (Direction face : Direction.values()) {
            for (int i = 0; i < 4; i++) {
                Direction side = ConnectedFaces.edge(face, i);
                assertEquals(0, ConnectedFaces.edges(face, bit(side)) & (1 << i), face.getName());
                int covered = ConnectedFaces.edges(face, bit(side) | bit(side, face));
                assertEquals(1 << i, covered & (1 << i), face.getName() + " inner corner to the " + side.getName());
            }
        }
    }

    /** The edge table matches vanilla's full-face UVs: edges lie in the face's plane and sides have their top up. */
    @Test
    void edgesFollowTheTextureOrientation() {
        for (Direction face : Direction.values()) {
            Direction top = ConnectedFaces.edge(face, 0);
            Direction right = ConnectedFaces.edge(face, 1);
            Direction bottom = ConnectedFaces.edge(face, 2);
            assertEquals(top.getOpposite(), bottom, face.getName());
            assertEquals(right.getOpposite(), ConnectedFaces.edge(face, 3), face.getName());
            assertTrue(top.getAxis() != face.getAxis() && right.getAxis() != face.getAxis(), face.getName());
            int cx = right.getStepY() * bottom.getStepZ() - right.getStepZ() * bottom.getStepY();
            int cy = right.getStepZ() * bottom.getStepX() - right.getStepX() * bottom.getStepZ();
            int cz = right.getStepX() * bottom.getStepY() - right.getStepY() * bottom.getStepX();
            assertEquals(face.getOpposite().getStepX(), cx, face.getName());
            assertEquals(face.getOpposite().getStepY(), cy, face.getName());
            assertEquals(face.getOpposite().getStepZ(), cz, face.getName());
            if (face.getAxis().isHorizontal()) {
                assertEquals(Direction.UP, top, face.getName());
            }
        }
        assertEquals(Direction.NORTH, ConnectedFaces.edge(Direction.UP, 0));
        assertEquals(Direction.SOUTH, ConnectedFaces.edge(Direction.DOWN, 0));
    }

    @Test
    void sameMultiblockConnects() {
        Long2LongOpenHashMap cores = new Long2LongOpenHashMap();
        cores.put(CORE_A, CORE_A);
        cores.put(PART, CORE_A);
        cores.put(BlockPos.asLong(1, 1, 0), CORE_A);
        assertEquals(connections(Direction.EAST), ConnectedFaces.connections(CORE_A, cores, LOADED, 0));
        assertEquals(connections(Direction.WEST, Direction.UP), ConnectedFaces.connections(PART, cores, LOADED, 0));
    }

    @Test
    void anotherMultiblockDoesNotConnect() {
        Long2LongOpenHashMap cores = new Long2LongOpenHashMap();
        cores.put(CORE_A, CORE_A);
        cores.put(PART, CORE_A);
        cores.put(CORE_B, CORE_B);
        assertEquals(connections(Direction.EAST), ConnectedFaces.connections(CORE_A, cores, LOADED, 0));
        assertEquals(0, ConnectedFaces.connections(CORE_B, cores, LOADED, connections(Direction.EAST)));
    }

    @Test
    void looseBlocksConnectToNothing() {
        Long2LongOpenHashMap cores = new Long2LongOpenHashMap();
        assertEquals(0, ConnectedFaces.connections(PART, cores, LOADED, connections(Direction.WEST, Direction.UP)));
        cores.put(CORE_A, CORE_A);
        assertEquals(0, ConnectedFaces.connections(PART, cores, LOADED, 0));
    }

    @Test
    void unloadedSidesKeepTheirBits() {
        Long2LongOpenHashMap cores = new Long2LongOpenHashMap();
        cores.put(PART, CORE_A);
        long north = BlockPos.offset(PART, Direction.NORTH);
        int current = connections(Direction.NORTH, Direction.SOUTH);
        assertEquals(connections(Direction.NORTH),
                ConnectedFaces.connections(PART, cores, key -> key != north, current));
    }

    private static int at(int dx, int dy, int dz) {
        return ConnectedFaces.bit(dx, dy, dz);
    }

    /** The inside of an L on a floor: the top face draws the frame's corner pixel where the diagonal is missing. */
    @Test
    void innerCornerOfAnLDrawsTheCorner() {
        // Up's texture: top is north, right is east.
        int occupancy = at(1, 0, 0) | at(0, 0, -1);
        assertEquals(ConnectedFaces.BOTTOM | ConnectedFaces.LEFT, ConnectedFaces.edges(Direction.UP, occupancy));
        assertEquals(ConnectedFaces.TOP_RIGHT, ConnectedFaces.corners(Direction.UP, occupancy));
    }

    @Test
    void filledDiagonalDrawsNoCorner() {
        int occupancy = at(1, 0, 0) | at(0, 0, -1) | at(1, 0, -1);
        assertEquals(0, ConnectedFaces.corners(Direction.UP, occupancy));
    }

    /** A diagonal whose top face is covered by a block above shows no top face, so the corner is drawn. */
    @Test
    void coveredDiagonalDrawsTheCorner() {
        int occupancy = at(1, 0, 0) | at(0, 0, -1) | at(1, 0, -1) | at(1, 1, -1);
        assertEquals(ConnectedFaces.TOP_RIGHT, ConnectedFaces.corners(Direction.UP, occupancy));
    }

    /** A drawn edge covers its corners; a flat 3 x 3 floor's middle block draws nothing on top. */
    @Test
    void cornersOnlyBetweenOpenEdges() {
        assertEquals(0, ConnectedFaces.corners(Direction.UP, 0));
        int floor = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    floor |= at(dx, 0, dz);
                }
            }
        }
        assertEquals(0, ConnectedFaces.corners(Direction.UP, floor));
        int plus = at(1, 0, 0) | at(-1, 0, 0) | at(0, 0, 1) | at(0, 0, -1);
        assertEquals(ConnectedFaces.TOP_RIGHT | ConnectedFaces.BOTTOM_RIGHT | ConnectedFaces.BOTTOM_LEFT
                | ConnectedFaces.TOP_LEFT, ConnectedFaces.corners(Direction.UP, plus));
    }

    /**
     * The occupancy cube follows connections: the diagonal of an L counts only when a connected neighbour connects to
     * it.
     */
    @Test
    void occupancyFollowsConnections() {
        int east = connections(Direction.EAST);
        int north = connections(Direction.NORTH);
        int west = connections(Direction.WEST);
        int south = connections(Direction.SOUTH);
        // The centre connects east and north; those connect back only, so the diagonal is not reached.
        ConnectedFaces.Connections lShape = (dx, dy,
                dz) -> dx == 1 && dz == 0 ? west : dx == 0 && dz == -1 ? south : north | east | west | south;
        int l = ConnectedFaces.occupancy(east | north, lShape);
        assertEquals(at(1, 0, 0) | at(0, 0, -1), l);
        assertEquals(ConnectedFaces.TOP_RIGHT, ConnectedFaces.corners(Direction.UP, l));
        // A ring: the east block connects north to the diagonal too.
        ConnectedFaces.Connections ring = (dx, dy, dz) -> dx == 1 && dz == 0
                ? west | north
                : dx == 1 && dz == -1 ? south | west : dx == 0 && dz == -1 ? south | east : 0;
        int full = ConnectedFaces.occupancy(east | north, ring);
        assertEquals(at(1, 0, 0) | at(0, 0, -1) | at(1, 0, -1), full);
        assertEquals(0, ConnectedFaces.corners(Direction.UP, full));
    }
}
