package dev.silencebound.maxtech.farms.rack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The soil rack's forming rule on a map of cells. */
final class RackScanTest {
    private final Long2ObjectOpenHashMap<RackScan.Cell> cells = new Long2ObjectOpenHashMap<>();
    private static final long CONTROLLER = BlockPos.asLong(-1, 0, 0);

    private void put(int x, int y, int z, RackScan.Cell cell) {
        cells.put(BlockPos.asLong(x, y, z), cell);
    }

    private RackScan.Shape scan(int maxPlots, int maxLayers) {
        return RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, maxPlots, maxLayers);
    }

    /** Trays of a w x d footprint on {@code layers} layers, posts between them, the controller at (-1, 0, 0). */
    private void rack(int width, int depth, int layers) {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        for (int layer = 0; layer < layers; layer++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    put(x, 2 * layer, z, RackScan.Cell.TRAY);
                    put(x, 2 * layer + 1, z, RackScan.Cell.POST);
                }
            }
        }
    }

    @Test
    void oneTrayAndAControllerForm() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        put(0, 0, 0, RackScan.Cell.TRAY);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size());
        assertEquals(1, shape.layers());
    }

    @Test
    void layersAndPlotsAreCounted() {
        rack(3, 2, 3);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(18, shape.plots().size());
        assertEquals(3, shape.layers());
        LongArrayList plots = shape.plots();
        assertTrue(BlockPos.getY(plots.getLong(0)) <= BlockPos.getY(plots.getLong(plots.size() - 1)), "layer order");
    }

    @Test
    void anAisleBridgedByPostsJoinsBothSides() {
        rack(1, 1, 1);
        // An aisle at x 1 (no tray), the post layer bridging it, a second row of trays at x 2.
        put(1, 1, 0, RackScan.Cell.POST);
        put(2, 1, 0, RackScan.Cell.POST);
        put(2, 0, 0, RackScan.Cell.TRAY);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(2, shape.plots().size());
    }

    @Test
    void noTrays() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        put(0, 0, 0, RackScan.Cell.POST);
        assertEquals(RackScan.Result.NO_TRAYS, scan(256, 8).result());
    }

    @Test
    void twoControllers() {
        rack(2, 1, 1);
        put(2, 0, 0, RackScan.Cell.CONTROLLER);
        assertEquals(RackScan.Result.TWO_CONTROLLERS, scan(256, 8).result());
    }

    @Test
    void aTrayOneBlockUpIsMisaligned() {
        rack(2, 1, 1);
        put(2, 1, 0, RackScan.Cell.TRAY);
        assertEquals(RackScan.Result.MISALIGNED, scan(256, 8).result());
    }

    @Test
    void overThePlotCap() {
        rack(3, 3, 1);
        assertEquals(RackScan.Result.FORMED, scan(9, 8).result());
        assertEquals(RackScan.Result.TOO_MANY_PLOTS, scan(8, 8).result());
    }

    @Test
    void overTheLayerCap() {
        rack(1, 1, 3);
        assertEquals(RackScan.Result.FORMED, scan(256, 3).result());
        assertEquals(RackScan.Result.TOO_MANY_LAYERS, scan(256, 2).result());
    }

    @Test
    void anUnloadedNeighbourKeepsTheRackFromForming() {
        rack(2, 1, 1);
        put(2, 0, 0, RackScan.Cell.UNLOADED);
        assertEquals(RackScan.Result.NOT_LOADED, scan(256, 8).result());
    }

    @Test
    void controllersNearFindsBothSidesOfABrokenPost() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        put(0, 0, 0, RackScan.Cell.TRAY);
        put(0, 1, 0, RackScan.Cell.POST);
        // The post at (1, 1, 0) was broken; beyond it another tray and controller.
        put(2, 1, 0, RackScan.Cell.POST);
        put(2, 0, 0, RackScan.Cell.TRAY);
        put(3, 0, 0, RackScan.Cell.CONTROLLER);
        LongArrayList found = RackScan.controllersNear(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE),
                BlockPos.asLong(1, 1, 0), 100);
        assertEquals(2, found.size());
        assertTrue(found.contains(CONTROLLER) && found.contains(BlockPos.asLong(3, 0, 0)));
    }
}
