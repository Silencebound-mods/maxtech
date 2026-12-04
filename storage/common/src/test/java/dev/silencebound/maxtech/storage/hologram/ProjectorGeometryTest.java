package dev.silencebound.maxtech.storage.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class ProjectorGeometryTest {
    private final float[] hit = new float[2];

    @Test
    void southFacingPanelHangsAboveAndIsHitFromTheFront() {
        ProjectorGeometry geometry = new ProjectorGeometry().set(BlockPos.ZERO, Direction.SOUTH, 1, 1,
                ProjectorSettings.DEFAULT);
        assertEquals(0.5, geometry.anchorX(), 1e-6);
        assertEquals(1.5, geometry.anchorY(), 1e-6, "half a block above the projector");
        assertEquals(0.5, geometry.anchorZ(), 1e-6);
        double distance = geometry.hit(0.5, 2.0, 3.0, 0, 0, -1, hit);
        assertEquals(2.5, distance, 1e-6);
        assertEquals(1.0F, hit[0], 1e-5F, "the middle of a 2 wide panel");
        assertEquals(0.5F, hit[1], 1e-5F);
        assertEquals(-1, geometry.hit(0.5, 2.0, -3.0, 0, 0, 1, hit), "the back takes no clicks");
        assertEquals(-1, geometry.hit(0.5, 4.0, 3.0, 0, 0, -1, hit), "above the panel misses");
        assertEquals(-1, geometry.hit(0.5, 2.0, 3.0, 0, 0, 1, hit), "looking away misses");
    }

    @Test
    void northFacingPanelFacesNorthAndKeepsItsLeftOnTheEast() {
        ProjectorGeometry geometry = new ProjectorGeometry().set(BlockPos.ZERO, Direction.NORTH, 1, 1,
                ProjectorSettings.DEFAULT);
        assertTrue(geometry.hit(0.9, 2.0, -3.0, 0, 0, 1, hit) > 0, "seen from the north");
        assertTrue(hit[0] < 1.0F, "east of the middle is the viewer's left: " + hit[0]);
    }

    @Test
    void groupsRotationAndFacePlayerMoveThePanel() {
        ProjectorSettings turned = ProjectorSettings.DEFAULT.with(ProjectorSettings.Field.YAW, 90);
        ProjectorGeometry geometry = new ProjectorGeometry().set(BlockPos.ZERO, Direction.SOUTH, 3, 2, turned);
        // Three wide, two high: the panel hangs over the middle projector, east of the lead, two rows up.
        assertEquals(1.5, geometry.anchorX(), 1e-6, "the viewer's right of a south-facing group is east");
        assertEquals(2.5, geometry.anchorY(), 1e-6);
        assertTrue(geometry.hit(3.0, 3.0, 1.0, -1, 0, 0, hit) > 0, "turned 90 degrees it faces east");
        assertTrue(hit[0] < 1.0F, "south of the middle is the left of a viewer looking west: " + hit[0]);
        ProjectorGeometry facing = new ProjectorGeometry().set(BlockPos.ZERO, Direction.SOUTH, 1, 1,
                ProjectorSettings.DEFAULT.withFacePlayer(true));
        assertTrue(facing.hit(0.5, 2.0, -3.0, 0, 0, 1, hit) > 0, "face-player turns to a viewer behind");
    }
}
