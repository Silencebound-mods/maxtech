package dev.silencebound.maxtech.lib.tool.layer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The layer's paths over a made-up grid: straight lines, the shortest way round, weights, limits and joins. */
class LayerPathsTest {
    /** A wall at x = 5 for z 0..3 on every level. */
    private static final LayerPaths.Grid WALL = (x, y, z) -> x == 5 && z >= 0 && z <= 3 ? -1 : 1;

    @Test
    void straightGoesXThenZThenY() {
        List<BlockPos> path = LayerPaths.straight(new BlockPos(0, 0, 0), new BlockPos(2, 1, -1));
        assertEquals(List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(2, 0, 0),
                new BlockPos(2, 0, -1), new BlockPos(2, 1, -1)), path);
        assertJoined(path);
    }

    @Test
    void shortestGoesRoundTheWall() {
        List<BlockPos> path = LayerPaths.search(new BlockPos(1, 0, 2), new BlockPos(9, 0, 2), WALL, true, 64);
        assertNotNull(path);
        // Two steps out to z = 4, eight along, two back: 13 cells.
        assertEquals(13, path.size());
        assertJoined(path);
        for (BlockPos pos : path) {
            assertTrue(WALL.cost(pos.getX(), pos.getY(), pos.getZ()) > 0, "through the wall at " + pos);
        }
    }

    @Test
    void cheapCellsWinOverFewerCells() {
        // Level 0 costs 1, everything above it 4: from level 2 to level 2 the path dips to level 0.
        LayerPaths.Grid floor = (x, y, z) -> y < 0 ? -1 : y == 0 ? 1 : 4;
        List<BlockPos> path = LayerPaths.search(new BlockPos(0, 2, 0), new BlockPos(9, 2, 0), floor, false, 64);
        assertNotNull(path);
        assertTrue(path.stream().anyMatch(pos -> pos.getY() == 0), "dips to the floor");
        assertEquals(14, path.size());
        assertJoined(path);
    }

    @Test
    void nothingWhenClosedOrTooLong() {
        LayerPaths.Grid closed = (x, y, z) -> x == 5 ? -1 : 1;
        assertNull(LayerPaths.search(new BlockPos(1, 0, 2), new BlockPos(9, 0, 2), closed, true, 256));
        assertNull(LayerPaths.search(new BlockPos(1, 0, 2), new BlockPos(9, 0, 2), WALL, true, 12));
        assertNull(LayerPaths.search(new BlockPos(5, 0, 2), new BlockPos(9, 0, 2), WALL, true, 64));
        assertNull(LayerPaths.search(new BlockPos(1, 0, 2), new BlockPos(9, 1, 2), WALL, true, 64));
    }

    @Test
    void sameAnswerEveryTime() {
        List<BlockPos> first = LayerPaths.search(new BlockPos(0, 0, 0), new BlockPos(6, 3, 6), (x, y, z) -> 1, false,
                64);
        List<BlockPos> second = LayerPaths.search(new BlockPos(0, 0, 0), new BlockPos(6, 3, 6), (x, y, z) -> 1, false,
                64);
        assertEquals(first, second);
        assertNotNull(first);
        assertEquals(16, first.size());
        assertFalse(first.isEmpty());
    }

    private static void assertJoined(List<BlockPos> path) {
        for (int i = 1; i < path.size(); i++) {
            assertEquals(1, path.get(i - 1).distManhattan(path.get(i)), "gap at " + i);
        }
    }
}
