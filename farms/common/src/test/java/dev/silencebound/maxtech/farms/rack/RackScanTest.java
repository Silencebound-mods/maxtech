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
    private static final int AISLE = 2;

    private void put(int x, int y, int z, RackScan.Cell cell) {
        cells.put(BlockPos.asLong(x, y, z), cell);
    }

    private RackScan.Shape scan(int maxPlots, int maxLayers) {
        return RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, maxPlots, maxLayers,
                AISLE);
    }

    /** A shelf unit: the tray at (x, y, z) and its frame on the block above. */
    private void unit(int x, int y, int z) {
        put(x, y, z, RackScan.Cell.TRAY);
        put(x, y + 1, z, RackScan.Cell.FRAME);
    }

    /** Units of a w x d footprint on {@code layers} stacked layers, the controller at (-1, 0, 0). */
    private void rack(int width, int depth, int layers) {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        for (int layer = 0; layer < layers; layer++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    unit(x, 2 * layer, z);
                }
            }
        }
    }

    @Test
    void aLoneTrayIsNoPlot() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        put(0, 0, 0, RackScan.Cell.TRAY);
        assertEquals(RackScan.Result.NO_TRAYS, scan(256, 8).result());
        unit(1, 0, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size(), "only the complete unit");
        assertEquals(3, shape.blocks(), "the lone tray is not a rack block");
    }

    @Test
    void aLoneFrameIsNoRackPart() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, 0, 0);
        // A frame on its own, stacked on the unit's frame with no tray below it.
        put(0, 2, 0, RackScan.Cell.FRAME);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(3, shape.blocks(), "the lone frame is not a rack block");
        assertEquals(1, shape.layers());
    }

    @Test
    void oneTrayAndAControllerForm() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, 0, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size(), "the frame is no plot");
        assertEquals(BlockPos.asLong(0, 0, 0), shape.plots().getLong(0));
        assertEquals(1, shape.layers());
        assertEquals(3, shape.blocks(), "controller, tray and frame");
    }

    @Test
    void layersAndPlotsAreCounted() {
        rack(3, 2, 3);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(18, shape.plots().size());
        assertEquals(3, shape.layers());
        for (int i = 0; i < shape.plots().size(); i++) {
            assertEquals(0, BlockPos.getY(shape.plots().getLong(i)) & 1, "plots are the trays");
        }
        LongArrayList plots = shape.plots();
        assertTrue(BlockPos.getY(plots.getLong(0)) <= BlockPos.getY(plots.getLong(plots.size() - 1)), "layer order");
    }

    @Test
    void anAisleUpToTheMaxWidthJoinsBothSides() {
        rack(1, 1, 1);
        // An aisle of two cells at x 1 and 2, a second row of units at x 3.
        unit(3, 0, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(2, shape.plots().size());
    }

    @Test
    void aWiderAisleSplits() {
        rack(1, 1, 1);
        unit(4, 0, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size());
    }

    @Test
    void aUnitOnAUnitIsTheNextLayer() {
        rack(1, 1, 1);
        unit(0, 2, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(2, shape.plots().size());
        assertEquals(2, shape.layers());
    }

    @Test
    void aUnitOverAnAisleDoesNotJoin() {
        rack(1, 1, 1);
        // Nothing under (2, 2, 0), and no unit of its layer beside it.
        unit(2, 2, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size());
    }

    @Test
    void anUpperLayerSpansAnAisle() {
        // A unit of the second layer across an aisle with nothing under it.
        rack(1, 1, 2);
        unit(3, 2, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(3, shape.plots().size());
    }

    @Test
    void aLayerAGapUpDoesNotJoin() {
        rack(1, 1, 1);
        unit(0, 3, 0);
        RackScan.Shape shape = scan(256, 8);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size());
    }

    @Test
    void noTrays() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        assertEquals(RackScan.Result.NO_TRAYS, scan(256, 8).result());
    }

    @Test
    void aControllerBetweenLayersIsMisaligned() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, -1, 0);
        unit(0, 1, 0);
        assertEquals(RackScan.Result.MISALIGNED, scan(256, 8).result());
    }

    @Test
    void twoControllers() {
        rack(2, 1, 1);
        put(2, 0, 0, RackScan.Cell.CONTROLLER);
        assertEquals(RackScan.Result.TWO_CONTROLLERS, scan(256, 8).result());
    }

    @Test
    void aUnitOneBlockUpIsMisaligned() {
        rack(2, 1, 1);
        unit(2, 1, 0);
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
    void controllersNearFindsBothSidesOfABrokenTray() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, 0, 0);
        // The unit at (1, 0, 0) was broken; beyond it, an aisle away, another unit and controller.
        unit(4, 0, 0);
        put(5, 0, 0, RackScan.Cell.CONTROLLER);
        LongArrayList found = RackScan.controllersNear(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE),
                BlockPos.asLong(1, 0, 0), 100, AISLE);
        assertEquals(2, found.size());
        assertTrue(found.contains(CONTROLLER) && found.contains(BlockPos.asLong(5, 0, 0)));
    }

    /**
     * Two rows at z 0 and z 2 with a one-block aisle, the controller at (-1, 0, 1) in the aisle's mouth: diagonal to
     * the first unit of each row. A stall row forms, a soil rack does not; a controller touching nothing does not.
     */
    @Test
    void aisleMouthControllerFormsOnlyDiagonally() {
        put(-1, 0, 1, RackScan.Cell.CONTROLLER);
        for (int x = 0; x < 3; x++) {
            unit(x, 0, 0);
            unit(x, 0, 2);
        }
        long mouth = BlockPos.asLong(-1, 0, 1);
        RackScan.Cells view = pos -> cells.getOrDefault(pos, RackScan.Cell.NONE);
        RackScan.Shape stalls = RackScan.scan(view, mouth, 256, 8, 1, true);
        assertEquals(RackScan.Result.FORMED, stalls.result());
        assertEquals(6, stalls.plots().size(), "both rows");
        assertEquals(RackScan.Result.NO_TRAYS, RackScan.scan(view, mouth, 256, 8, 1, false).result(),
                "a soil rack keeps its rule");
        put(-1, 0, 1, RackScan.Cell.NONE);
        LongArrayList found = RackScan.controllersNear(view, BlockPos.asLong(0, 0, 0), 64, 1, true);
        assertEquals(0, found.size(), "nothing near once the controller is gone");
        long apart = BlockPos.asLong(-2, 0, 1);
        put(-2, 0, 1, RackScan.Cell.CONTROLLER);
        assertEquals(RackScan.Result.NO_TRAYS, RackScan.scan(view, apart, 256, 8, 1, true).result(),
                "a controller one block further out touches nothing");
        put(-2, 0, 1, RackScan.Cell.NONE);
        put(-1, 0, 1, RackScan.Cell.CONTROLLER);
        cells.remove(BlockPos.asLong(0, 0, 0));
        cells.remove(BlockPos.asLong(0, 1, 0));
        found = RackScan.controllersNear(view, BlockPos.asLong(0, 0, 0), 64, 1, true);
        assertTrue(found.contains(mouth), "a stall broken beside the mouth marks the controller");
    }

    @Test
    void aFillerLinksARowAcrossAWideStall() {
        // No aisle: the controller, a wide stall's second column (fillers only) and the stall's own unit, in a line.
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        put(0, 0, 0, RackScan.Cell.FILLER);
        put(0, 1, 0, RackScan.Cell.FILLER);
        unit(1, 0, 0);
        RackScan.Shape shape = RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, 10, 4, 0);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(1, shape.plots().size(), "the filler is no plot");
        cells.remove(BlockPos.asLong(0, 0, 0));
        cells.remove(BlockPos.asLong(0, 1, 0));
        assertEquals(RackScan.Result.NO_TRAYS,
                RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, 10, 4, 0).result(),
                "without it the unit is out of reach");
    }

    /** A Gene Bridge cell: its lower half at (x, y, z) and its upper half, a filler, on the block above. */
    private void bridge(int x, int y, int z) {
        put(x, y, z, RackScan.Cell.BRIDGE);
        put(x, y + 1, z, RackScan.Cell.FILLER);
    }

    @Test
    void aBridgeCellLinksTheRowButIsNoPlot() {
        // No aisle: controller, unit, bridge cell, unit in a line; two plots, the cap two.
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, 0, 0);
        bridge(1, 0, 0);
        unit(2, 0, 0);
        RackScan.Shape shape = RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, 2, 4, 0);
        assertEquals(RackScan.Result.FORMED, shape.result(), "the bridge does not count for the plot cap");
        assertEquals(2, shape.plots().size(), "the bridge is no plot");
        assertEquals(LongArrayList.of(BlockPos.asLong(1, 0, 0)), shape.bridges(), "the cell's lower half");
        assertEquals(7, shape.blocks(), "controller, two units and both halves of the cell");
        cells.remove(BlockPos.asLong(1, 0, 0));
        cells.remove(BlockPos.asLong(1, 1, 0));
        assertEquals(1,
                RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, 2, 4, 0).plots().size(),
                "without it the far unit is out of reach");
    }

    @Test
    void aUnitStacksOnABridgeCell() {
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        unit(0, 0, 0);
        bridge(1, 0, 0);
        unit(1, 2, 0);
        RackScan.Shape shape = RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, 8, 4, 0);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(2, shape.plots().size());
        assertEquals(2, shape.layers(), "the unit on the cell is the next layer");
    }

    @Test
    void aBridgeCellBesideEveryWideStallStaysUnderTheBlockLimit() {
        // A row of wide stalls (a unit and two fillers) and cells taking turns, as many plots as the cap.
        put(-1, 0, 0, RackScan.Cell.CONTROLLER);
        int plots = 64;
        for (int i = 0; i < plots; i++) {
            unit(3 * i, 0, 0);
            put(3 * i + 1, 0, 0, RackScan.Cell.FILLER);
            put(3 * i + 1, 1, 0, RackScan.Cell.FILLER);
            bridge(3 * i + 2, 0, 0);
        }
        RackScan.Shape shape = RackScan.scan(pos -> cells.getOrDefault(pos, RackScan.Cell.NONE), CONTROLLER, plots, 4,
                0);
        assertEquals(RackScan.Result.FORMED, shape.result());
        assertEquals(plots, shape.bridges().size());
        assertTrue(shape.blocks() <= RackScan.blockLimit(plots));
    }
}
