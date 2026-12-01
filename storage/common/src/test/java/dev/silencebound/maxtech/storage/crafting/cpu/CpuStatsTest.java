package dev.silencebound.maxtech.storage.crafting.cpu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CpuStatsTest {
    private static final CpuStats.Caps CAPS = new CpuStats.Caps(64, 4, 8, 5);
    private static final CpuStats.Parts PARTS = new CpuStats.Parts(8, 16, 4);

    @Test
    void coreAloneHasBaseNumbers() {
        assertEquals(new CpuStats(8, 1, 1, 5), CpuStats.of(CAPS, PARTS, 0, 0, 0));
    }

    @Test
    void partsFillTheCaps() {
        assertEquals(new CpuStats(40, 3, 5, 5), CpuStats.of(CAPS, PARTS, 2, 2, 1));
    }

    @Test
    void tierCapsBound() {
        assertEquals(new CpuStats(64, 4, 8, 5), CpuStats.of(CAPS, PARTS, 100, 100, 100));
    }

    @Test
    void hugeCountsSaturateInsteadOfOverflowing() {
        CpuStats stats = CpuStats.of(new CpuStats.Caps(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, 0),
                new CpuStats.Parts(1, Integer.MAX_VALUE, Integer.MAX_VALUE), Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, stats.steps());
        assertEquals(Integer.MAX_VALUE, stats.lanes());
        assertEquals(Integer.MAX_VALUE, stats.batch());
    }

    @Test
    void negativeCountsCountAsNone() {
        assertEquals(CpuStats.of(CAPS, PARTS, 0, 0, 0), CpuStats.of(CAPS, PARTS, -3, -1, -7));
    }

    private static final CpuStats.CoProcessors CO = new CpuStats.CoProcessors(1, 4, 16, 64);

    @Test
    void coProcessorLanesPerTier() {
        assertEquals(1, CO.lanes(1, 0, 0));
        assertEquals(4, CO.lanes(0, 1, 0));
        assertEquals(16, CO.lanes(0, 0, 1));
    }

    @Test
    void coProcessorLanesSumOverParts() {
        // 2 basic + 3 advanced + 1 elite = 2 + 12 + 16.
        assertEquals(30, CO.lanes(2, 3, 1));
    }

    @Test
    void coProcessorLanesStopAtTheirCap() {
        assertEquals(64, CO.lanes(0, 0, 5));
        assertEquals(80, CO.uncapped(0, 0, 5));
        assertEquals(0, new CpuStats.CoProcessors(1, 4, 16, 0).lanes(3, 3, 3));
    }

    @Test
    void coProcessorLanesGoPastTheTierCap() {
        // The tier caps lanes at 4: three lane blocks reach it, co-processors add on top.
        CpuStats stats = CpuStats.of(CAPS, PARTS, 0, 10, 0, CO.lanes(1, 0, 1));
        assertEquals(new CpuStats(8, 4 + 17, 1, 5, 17), stats);
    }

    @Test
    void coProcessorCountsSaturate() {
        assertEquals(64, CO.lanes(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, CpuStats
                .of(new CpuStats.Caps(64, Integer.MAX_VALUE, 8, 5), PARTS, 0, Integer.MAX_VALUE, 0, Integer.MAX_VALUE)
                .lanes());
        assertEquals(CpuStats.of(CAPS, PARTS, 0, 0, 0), CpuStats.of(CAPS, PARTS, 0, 0, 0, -5));
    }
}
