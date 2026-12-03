package dev.silencebound.maxtech.storage.iface;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FluidAmountsTest {
    @Test
    void fluidAmountsUseMillibucketsBelowABucketAndBucketsAbove() {
        assertEquals("0", FluidAmounts.number(0));
        assertEquals("500", FluidAmounts.number(500));
        assertEquals("999", FluidAmounts.number(999));
        assertEquals("1", FluidAmounts.number(1000));
        assertEquals("1.5", FluidAmounts.number(1500));
        assertEquals("16", FluidAmounts.number(16_000));
        assertEquals("16.2", FluidAmounts.number(16_250));
        assertEquals("120", FluidAmounts.number(120_000));
        assertEquals("1.2k", FluidAmounts.number(1_234_000));
    }
}
