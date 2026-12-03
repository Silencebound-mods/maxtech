package dev.silencebound.maxtech.lib.showcase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Pad assignment: rows by mod and area, pads that never move, and the hall layout's spacing. */
class HallDataTest {
    private static ShowcaseStation station(String mod, String area, String path) {
        return ShowcaseStation.builder(ResourceLocation.fromNamespaceAndPath(mod, path),
                ResourceLocation.fromNamespaceAndPath(mod, area)).title(Component.literal(path)).build(pad -> {
                });
    }

    @Test
    void areasGetTheirOwnRowsAndModsTheirOwnSides() {
        HallData data = new HallData();
        List<ShowcaseStation> stations = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            stations.add(station("alpha", "basics", "b" + i));
        }
        stations.add(station("alpha", "crafting", "c0"));
        stations.add(station("beta", "farms", "f0"));
        assertTrue(data.assign(stations));
        HallData.Slot sixth = data.slot(ResourceLocation.fromNamespaceAndPath("alpha", "b5")).orElseThrow();
        assertEquals(new HallData.Slot(HallLayout.NORTH, 1, 0), sixth, "a full row continues in the next");
        HallData.Slot crafting = data.slot(ResourceLocation.fromNamespaceAndPath("alpha", "c0")).orElseThrow();
        assertEquals(new HallData.Slot(HallLayout.NORTH, 2, 0), crafting, "an area starts its own row");
        HallData.Slot farms = data.slot(ResourceLocation.fromNamespaceAndPath("beta", "f0")).orElseThrow();
        assertEquals(new HallData.Slot(HallLayout.SOUTH, 0, 0), farms, "the second mod goes south");
    }

    @Test
    void padsNeverMove() {
        HallData data = new HallData();
        ShowcaseStation first = station("alpha", "basics", "first");
        data.assign(List.of(first));
        HallData.Slot before = data.slot(first.id()).orElseThrow();
        ShowcaseStation earlier = station("alpha", "basics", "earlier");
        assertTrue(data.assign(List.of(earlier, first)));
        assertEquals(before, data.slot(first.id()).orElseThrow());
        assertNotEquals(before, data.slot(earlier.id()).orElseThrow());
        assertFalse(data.assign(List.of(earlier, first)), "nothing new to assign");
    }

    @Test
    void padsLeaveTheWalkwayAndHubFree() {
        // Neighbouring pads in a row and rows on one side are a walkway apart.
        assertEquals(PadTemplate.SIZE + PadTemplate.WALKWAY,
                HallLayout.pad(HallLayout.NORTH, 0, 1).getX() - HallLayout.pad(HallLayout.NORTH, 0, 0).getX());
        assertEquals(PadTemplate.SIZE + PadTemplate.WALKWAY,
                HallLayout.rowZ(HallLayout.NORTH, 0) - HallLayout.rowZ(HallLayout.NORTH, 1));
        // Row 0 on either side keeps a walkway between itself and the hub.
        assertEquals(-HallLayout.HUB - PadTemplate.WALKWAY - 1,
                HallLayout.rowZ(HallLayout.NORTH, 0) + PadTemplate.SIZE - 1);
        assertEquals(HallLayout.HUB + PadTemplate.WALKWAY + 1, HallLayout.rowZ(HallLayout.SOUTH, 0));
        // The rows are centred on the hub.
        int west = HallLayout.ROW_X;
        int east = HallLayout.pad(HallLayout.NORTH, 0, HallLayout.COLUMNS - 1).getX() + PadTemplate.SIZE - 1;
        assertTrue(Math.abs(west + east) <= 1, "rows off centre: " + west + " to " + east);
    }
}
