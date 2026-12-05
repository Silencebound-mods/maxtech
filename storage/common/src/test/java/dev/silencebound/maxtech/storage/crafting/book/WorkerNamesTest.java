package dev.silencebound.maxtech.storage.crafting.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.terminal.encoding.EncodingLayout;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The "runs on" tag's text is a name, never a raw recipe type id, and never wider than the room under Save. */
class WorkerNamesTest {
    private static ResourceLocation mc(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    @Test
    void recipeTypeFindsTheBlockRunningIt() {
        Map<ResourceLocation, List<ResourceLocation>> table = Map.of(mc("furnace"), List.of(mc("smelting")),
                mc("blast_furnace"), List.of(mc("blasting")), mc("zfurnace"), List.of(mc("smelting")));
        assertEquals(Optional.of(mc("furnace")), WorkerNames.blockRunning(mc("smelting"), table));
        assertEquals(Optional.empty(), WorkerNames.blockRunning(mc("unknown"), table));
    }

    @Test
    void recipeTypeNamespaceBlockWinsOverEarlierIds() {
        ResourceLocation factory = ResourceLocation.fromNamespaceAndPath("mekanism", "advanced_smelting_factory");
        ResourceLocation aaa = ResourceLocation.fromNamespaceAndPath("aaa", "a_smelter");
        Map<ResourceLocation, List<ResourceLocation>> table = Map.of(factory, List.of(mc("smelting")), aaa,
                List.of(mc("smelting")), mc("furnace"), List.of(mc("smelting")));
        assertEquals(Optional.of(mc("furnace")), WorkerNames.blockRunning(mc("smelting"), table));
        Map<ResourceLocation, List<ResourceLocation>> foreign = Map.of(factory, List.of(mc("smelting")), aaa,
                List.of(mc("smelting")));
        assertEquals(Optional.of(aaa), WorkerNames.blockRunning(mc("smelting"), foreign));
    }

    @Test
    void prettyNamesNeverShowTheId() {
        assertEquals("Campfire Cooking", WorkerNames.pretty(mc("campfire_cooking")));
        assertEquals("Press", WorkerNames.pretty(ResourceLocation.fromNamespaceAndPath("mod", "machine/press")));
    }

    @Test
    void clipKeepsTheTagInsideTheRoom() {
        int room = EncodingLayout.TAG_WIDTH - 8;
        String clipped = WorkerNames.clip("Modern Industrialization Electric Blast Furnace Mk II Deluxe", room,
                String::length);
        assertTrue(clipped.length() <= room, clipped);
        assertTrue(clipped.endsWith("…"), clipped);
        assertEquals("Furnace", WorkerNames.clip("Furnace", room, String::length));
        assertEquals("", WorkerNames.clip("Furnace", 0, String::length));
    }
}
