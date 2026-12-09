package dev.silencebound.maxtech.farms.rack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The soil rack's hologram panel: what it counts, how it round-trips and how it reads a damaged tag. */
final class RackPanelTest {
    private static final long A = BlockPos.asLong(1, 4, 1);
    private static final long B = BlockPos.asLong(2, 4, 1);
    private static final long C = BlockPos.asLong(3, 6, 1);

    /** Four plots: running (cycle 400, phase 100), full, idle and empty, on two layers. */
    // The panel's tag holds statuses as their indexes.
    @SuppressWarnings("EnumOrdinal")
    private static CompoundTag tag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("result", RackScan.Result.FORMED.name());
        tag.putLongArray("pos", new long[]{A, B, C, BlockPos.asLong(4, 6, 1)});
        tag.putByteArray("status", new byte[]{(byte) PlotStatus.RUNNING.ordinal(), (byte) PlotStatus.PAUSED.ordinal(),
                (byte) PlotStatus.NEEDS_ENRICHED.ordinal(), (byte) PlotStatus.EMPTY.ordinal()});
        tag.putIntArray("plant", new int[]{0, 0, 1, -1});
        tag.putLongArray("phase", new long[]{100, -1, -1, -1});
        tag.putIntArray("cycle", new int[]{400, 400, 400, 0});
        ListTag plants = new ListTag();
        plants.add(StringTag.valueOf("minecraft:wheat"));
        plants.add(StringTag.valueOf("minecraft:nether_wart"));
        tag.put("plants", plants);
        return tag;
    }

    @Test
    void countsPlotsByState() {
        RackPanel panel = RackPanel.read(tag());
        assertTrue(panel.formed());
        assertEquals(4, panel.plotCount());
        assertEquals(2, panel.layers());
        assertEquals(1, panel.running());
        assertEquals(1, panel.full());
        assertEquals(1, panel.idle());
        assertEquals(1, panel.empty());
    }

    @Test
    void markersOnlyForPlotsNeedingAttention() {
        RackPanel panel = RackPanel.read(tag());
        assertEquals(RackPanel.Marker.NONE, panel.marker(0));
        assertEquals(RackPanel.Marker.FULL, panel.marker(1));
        assertEquals(RackPanel.Marker.IDLE, panel.marker(2));
        assertEquals(RackPanel.Marker.NONE, panel.marker(3));
    }

    @Test
    void findsPlotsAndPlants() {
        RackPanel panel = RackPanel.read(tag());
        assertEquals(2, panel.indexOf(C));
        assertEquals(-1, panel.indexOf(BlockPos.asLong(9, 9, 9)));
        assertEquals(ResourceLocation.parse("minecraft:wheat"), panel.plant(1));
        assertNull(panel.plant(3));
    }

    @Test
    void progressFollowsThePhase() {
        RackPanel panel = RackPanel.read(tag());
        // The cycle ends where the game time meets 100 modulo 400.
        assertEquals(0.5F, panel.progress(0, 300, 0F), 0.001F);
        assertEquals(399F / 400F, panel.progress(0, 99, 0F), 0.001F);
        assertEquals(0F, panel.progress(0, 100, 0F), 0.001F);
        assertEquals(0F, panel.progress(1, 300, 0F));
        assertEquals(10, panel.nextHarvestTicks(90));
        assertEquals(400, panel.nextHarvestTicks(100));
    }

    @Test
    void roundTrips() {
        RackPanel panel = RackPanel.read(tag());
        CompoundTag written = new CompoundTag();
        panel.write(written);
        assertEquals(panel, RackPanel.read(written));
    }

    @Test
    void equalOnlyWhenEverythingMatches() {
        CompoundTag changed = tag();
        changed.putLongArray("phase", new long[]{101, -1, -1, -1});
        assertEquals(RackPanel.read(tag()), RackPanel.read(tag()));
        assertFalse(RackPanel.read(tag()).equals(RackPanel.read(changed)));
    }

    @Test
    void damagedTagReadsAsEmpty() {
        CompoundTag shortArrays = tag();
        shortArrays.putByteArray("status", new byte[]{1});
        assertEquals(RackPanel.EMPTY, RackPanel.read(shortArrays));
        CompoundTag badStatus = tag();
        badStatus.putByteArray("status", new byte[]{99, 0, 0, 0});
        assertEquals(RackPanel.EMPTY, RackPanel.read(badStatus));
        CompoundTag badPlant = tag();
        badPlant.putIntArray("plant", new int[]{5, 0, 0, 0});
        assertEquals(RackPanel.EMPTY, RackPanel.read(badPlant));
        assertEquals(0, RackPanel.EMPTY.plotCount());
        assertEquals(-1, RackPanel.EMPTY.nextHarvestTicks(0));
    }
}
