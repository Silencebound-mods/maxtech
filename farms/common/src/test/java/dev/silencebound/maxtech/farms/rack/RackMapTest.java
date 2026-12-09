package dev.silencebound.maxtech.farms.rack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RackMapTest {
    /**
     * Plots 0 to 3 on layer 0 at x 1..2, z 0..1; plot 4 on layer 1 at x 2, z 1 (a 2 by 2 map; layer 1 has one plot).
     */
    private static RackMap map() {
        int[] offsets = {1, 0, 0, 2, 0, 0, 1, 0, 1, 2, 0, 1, 2, 2, 1};
        RackSync sync = new RackSync(1, new RackSync.Shape(7, -1, offsets), List.of(), new int[0], new int[5],
                new int[5]);
        RackView view = new RackView();
        view.apply(sync);
        RackMap map = new RackMap();
        map.update(view);
        return map;
    }

    @Test
    void sizeAndCell() {
        RackMap map = map();
        assertEquals(2, map.spanX());
        assertEquals(2, map.spanZ());
        assertEquals(12, map.cellSize(200, 200));
        assertEquals(5, map.cellSize(10, 12));
        assertEquals(RackMap.MIN_CELL, map.cellSize(1, 1));
    }

    @Test
    void plotUnderAPixel() {
        RackMap map = map();
        assertEquals(0, map.plotAt(0, 1, 1, 8));
        assertEquals(1, map.plotAt(0, 9, 1, 8));
        assertEquals(2, map.plotAt(0, 1, 9, 8));
        assertEquals(3, map.plotAt(0, 15, 15, 8));
        assertEquals(-1, map.plotAt(0, 16, 1, 8));
        assertEquals(-1, map.plotAt(0, -1, 1, 8));
        assertEquals(-1, map.plotAt(1, 1, 1, 8));
        assertEquals(4, map.plotAt(1, 9, 9, 8));
        assertEquals(-1, map.plotAt(2, 1, 1, 8));
    }

    @Test
    void rectangleSelectsTouchedCells() {
        RackMap map = map();
        IntArrayList out = new IntArrayList();
        assertEquals(4, map.collect(0, -20, -20, 100, 100, 8, out));
        out.clear();
        assertEquals(2, map.collect(0, 9, 6, 2, 1, 8, out));
        assertEquals(0, out.getInt(0));
        assertEquals(1, out.getInt(1));
        out.clear();
        assertEquals(1, map.collect(1, 0, 0, 100, 100, 8, out));
        assertEquals(4, out.getInt(0));
    }
}
