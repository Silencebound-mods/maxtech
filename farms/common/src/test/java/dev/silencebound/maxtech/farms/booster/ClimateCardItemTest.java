package dev.silencebound.maxtech.farms.booster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Which of a biome's tags a card records, and the names of tags without a lang entry. */
class ClimateCardItemTest {
    private static ResourceLocation c(String path) {
        return ResourceLocation.fromNamespaceAndPath("c", path);
    }

    @Test
    void recordsOnlyCommonIsTagsWithoutSlash() {
        assertTrue(ClimateCardItem.isClimateTag(c("is_desert")));
        assertFalse(ClimateCardItem.isClimateTag(c("is_hot/overworld")));
        assertFalse(ClimateCardItem.isClimateTag(c("hidden_from_locator_selection")));
        assertFalse(ClimateCardItem.isClimateTag(ResourceLocation.withDefaultNamespace("is_overworld")));
    }

    @Test
    void fewestBiomesWinsThenLowestId() {
        assertTrue(ClimateCardItem.better(c("is_desert"), 1, c("is_hot"), 20));
        assertFalse(ClimateCardItem.better(c("is_overworld"), 60, c("is_plains"), 3));
        assertTrue(ClimateCardItem.better(c("is_a"), 3, c("is_b"), 3));
        assertFalse(ClimateCardItem.better(c("is_b"), 3, c("is_a"), 3));
    }

    @Test
    void fallbackNameInWords() {
        assertEquals("Snowy Plains", ClimateCardItem.fallbackName("is_snowy_plains"));
        assertEquals("Hot Overworld", ClimateCardItem.fallbackName("is_hot/overworld"));
    }
}
