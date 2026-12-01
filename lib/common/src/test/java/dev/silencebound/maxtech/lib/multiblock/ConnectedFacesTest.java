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
}
