package dev.silencebound.maxtech.storage.crafting.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The datapack map merged over the code table and compat entries: the pack wins for its blocks; script entries add to
 * whatever list a block ends up with.
 */
class WorkerRecipeTypesTest {
    private static final ResourceLocation FURNACE = ResourceLocation.withDefaultNamespace("furnace");
    private static final ResourceLocation BASIN = ResourceLocation.fromNamespaceAndPath("create", "basin");
    private static final ResourceLocation SMELTING = ResourceLocation.withDefaultNamespace("smelting");
    private static final ResourceLocation MIXING = ResourceLocation.fromNamespaceAndPath("create", "mixing");
    private static final ResourceLocation COMPACTING = ResourceLocation.fromNamespaceAndPath("create", "compacting");
    private static final ResourceLocation ALLOYING = ResourceLocation.fromNamespaceAndPath("pack", "alloying");

    @Test
    void packReplacesTheListOfItsBlock() {
        Map<ResourceLocation, List<ResourceLocation>> merged = WorkerRecipeTypes.merge(
                Map.of(FURNACE, List.of(SMELTING), BASIN, List.of(MIXING, COMPACTING)),
                Map.of(BASIN, List.of(ALLOYING)), Map.of());
        assertEquals(List.of(ALLOYING), merged.get(BASIN));
        assertEquals(List.of(SMELTING), merged.get(FURNACE));
    }

    @Test
    void packAddsNewBlocksAndAnEmptyListSwitchesABlockOff() {
        ResourceLocation kiln = ResourceLocation.fromNamespaceAndPath("pack", "kiln");
        Map<ResourceLocation, List<ResourceLocation>> merged = WorkerRecipeTypes.merge(
                Map.of(FURNACE, List.of(SMELTING)), Map.of(kiln, List.of(SMELTING), FURNACE, List.of()), Map.of());
        assertEquals(List.of(SMELTING), merged.get(kiln));
        assertFalse(merged.containsKey(FURNACE));
    }

    @Test
    void scriptEntriesMergeWithThePackListOfTheSameBlock() {
        ResourceLocation kiln = ResourceLocation.fromNamespaceAndPath("pack", "kiln");
        Map<ResourceLocation, List<ResourceLocation>> merged = WorkerRecipeTypes.merge(Map.of(BASIN, List.of(MIXING)),
                Map.of(BASIN, List.of(ALLOYING), FURNACE, List.of()),
                Map.of(BASIN, List.of(ALLOYING, COMPACTING), FURNACE, List.of(SMELTING), kiln, List.of(SMELTING)));
        assertEquals(List.of(ALLOYING, COMPACTING), merged.get(BASIN));
        assertEquals(List.of(SMELTING), merged.get(FURNACE), "a script entry brings a switched-off block back");
        assertEquals(List.of(SMELTING), merged.get(kiln));
    }
}
