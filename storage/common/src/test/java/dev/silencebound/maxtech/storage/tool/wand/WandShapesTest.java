package dev.silencebound.maxtech.storage.tool.wand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class WandShapesTest {
    private static final BlockPos A = new BlockPos(2, 64, -3);
    private static final BlockPos B = new BlockPos(6, 66, -1);

    /** Each shape lists exactly {@link WandShapes#size} distinct positions, all inside the corners' box. */
    @Test
    void positionsMatchSize() {
        for (WandMode mode : WandMode.values()) {
            if (!mode.twoCorners()) {
                continue;
            }
            List<BlockPos> positions = WandShapes.positions(mode, A, B);
            assertEquals(WandShapes.size(mode, A, B), positions.size(), mode.getSerializedName());
            assertEquals(positions.size(), new HashSet<>(positions).size(), mode + " lists a position twice");
            for (BlockPos pos : positions) {
                assertTrue(pos.getX() >= 2 && pos.getX() <= 6 && pos.getY() >= 64 && pos.getY() <= 66
                        && pos.getZ() >= -3 && pos.getZ() <= -1, mode + " leaves the box at " + pos);
            }
        }
    }

    @Test
    void counts() {
        // 5 x 3 x 3 between the corners.
        assertEquals(5, WandShapes.size(WandMode.LINE, A, B));
        assertEquals(15, WandShapes.size(WandMode.WALL, A, B));
        assertEquals(15, WandShapes.size(WandMode.FLOOR, A, B));
        assertEquals(45, WandShapes.size(WandMode.BOX, A, B));
        assertEquals(45, WandShapes.size(WandMode.REPLACE, A, B));
        assertEquals(1, WandShapes.positions(WandMode.BOX, A, A).size());
    }

    @Test
    void lineRunsFromFirstToSecond() {
        List<BlockPos> line = WandShapes.positions(WandMode.LINE, B, A);
        assertEquals(B, line.getFirst());
        assertEquals(A, line.getLast());
    }

    @Test
    void floorStaysAtFirstCornerHeight() {
        for (BlockPos pos : WandShapes.positions(WandMode.FLOOR, B, A)) {
            assertEquals(66, pos.getY());
        }
    }

    @Test
    void shapesStartAtTheBottom() {
        List<BlockPos> box = WandShapes.positions(WandMode.BOX, B, A);
        assertEquals(64, box.getFirst().getY());
        assertEquals(66, box.getLast().getY());
    }

    @Test
    void hugeSizeDoesNotOverflow() {
        BlockPos far = new BlockPos(30_000_000, 300, 30_000_000);
        assertTrue(WandShapes.size(WandMode.BOX, BlockPos.ZERO, far) > Integer.MAX_VALUE);
    }
}
