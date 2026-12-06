package dev.silencebound.maxtech.farms.vat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VatSizeTest {
    @Test
    void hitboxesRoundUpToWholeBlocks() {
        // Vanilla hitboxes, as floats the way entity types hold them.
        assertEquals(new VatSize(1, 1), VatSize.of(0.4F, 0.7F), "chicken");
        assertEquals(new VatSize(1, 2), VatSize.of(0.6F, 1.7F), "creeper");
        assertEquals(new VatSize(1, 3), VatSize.of(0.6F, 2.9F), "enderman");
        assertEquals(new VatSize(3, 1), VatSize.of(1.4F, 0.9F), "spider");
        assertEquals(new VatSize(5, 4), VatSize.of(4.0F, 4.0F), "ghast");
        assertEquals(new VatSize(1, 1), VatSize.of(0.3F, 0.975F), "baby zombie");
    }

    @Test
    void widthsRoundUpToOddBlocks() {
        assertEquals(1, VatSize.oddBlocks(0.9));
        assertEquals(3, VatSize.oddBlocks(1.4));
        assertEquals(5, VatSize.oddBlocks(4.0));
        assertEquals(3, VatSize.oddBlocks(2.0));
        assertEquals(3, VatSize.oddBlocks(3.0));
        assertEquals(1, VatSize.oddBlocks(1.0F), "a whole block adds none");
        assertEquals(new VatSize(3, 2), VatSize.of(2.0, 1.4), "only the width is odd");
    }

    @Test
    void aWholeSideAddsNoBlock() {
        assertEquals(new VatSize(1, 2), VatSize.of(1.0F, 2.0F));
        assertEquals(new VatSize(1, 1), VatSize.of(0.0, 0.0), "a box is at least one block");
    }

    @Test
    void bigMobsShrinkEvenlyUntilTheirLargestSideFits() {
        assertEquals(new VatSize(5, 3), VatSize.shrunk(16.0F, 8.0F, 5), "ender dragon");
        // A giant, 3.6 x 12: scaled by 5/12 to 1.5 x 5.
        assertEquals(new VatSize(3, 5), VatSize.shrunk(3.6F, 12.0F, 5), "giant");
        assertEquals(new VatSize(3, 3), VatSize.shrunk(4.0F, 4.0F, 3), "ghast at cap 3");
        assertEquals(new VatSize(5, 4), VatSize.shrunk(4.0F, 4.0F, 5), "fits already");
        assertEquals(new VatSize(3, 4), VatSize.shrunk(4.0F, 4.0F, 4), "an even cap keeps the width odd");
        // 3.5 wide is a 5-wide box, over cap 4, but no side of the mob is: it is not scaled up (to 4 x 2.29).
        assertEquals(new VatSize(3, 2), VatSize.shrunk(3.5, 2.0, 4), "a mob under an even cap is not scaled up");
        assertEquals(new VatSize(1, 1), VatSize.shrunk(1.5, 1.0, 2), "a mob under cap 2 is not scaled up");
    }

    @Test
    void modelsScaleOnlyToFitTheirBox() {
        assertEquals(1F, VatSize.modelScale(1, 3, 1, 0.6F, 2.9F), "enderman fits");
        assertEquals(1F, VatSize.modelScale(1, 1, 1, 0F, 0F), "no size");
        // The shrunk dragon: 16 x 8 in its 5 x 5 x 3 box, by the factor the box was shrunk by, 5 / 16.
        assertEquals(5F / 16F, VatSize.modelScale(5, 3, 5, 16F, 8F), 1.0E-6F, "dragon");
        // A giant, 3.6 x 12, in its 3 x 3 x 5 box: 5 / 12.
        assertEquals(5F / 12F, VatSize.modelScale(3, 5, 3, 3.6F, 12F), 1.0E-6F, "giant");
        assertEquals(0.5F, VatSize.modelScale(1, 1, 1, 0.9F, 2F), 1.0E-6F,
                "a pack's override box smaller than the mob");
    }

    @Test
    void fitsComparesEverySide() {
        assertTrue(new VatSize(5, 5).fits(5));
        assertFalse(new VatSize(6, 1).fits(5));
        assertFalse(new VatSize(1, 6).fits(5));
    }

    @Test
    void matchesTheBoxAcrossBothWidthsAndHeight() {
        VatSize spider = new VatSize(3, 1);
        assertTrue(spider.matches(3, 1, 3));
        assertFalse(spider.matches(3, 2, 3));
        assertFalse(spider.matches(1, 1, 3));
        assertEquals("3x3x1", spider.text());
    }

    @Test
    void overrideTagsParseTheirSize() {
        assertEquals(new VatSize(1, 3), VatSizes.parse("1x1x3"));
        assertEquals(new VatSize(2, 1), VatSizes.parse("2x2x1"));
        assertNull(VatSizes.parse("1x2x3"), "two widths");
        assertNull(VatSizes.parse("0x0x1"));
        assertNull(VatSizes.parse("big"));
        assertNull(VatSizes.parse("1x1"));
    }

    @Test
    void aBoxIsAtLeastOneBlock() {
        assertThrows(IllegalArgumentException.class, () -> new VatSize(0, 1));
    }
}
