package dev.silencebound.maxtech.storage.crafting.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The datapack map's files: their JSON form and how files naming the same block add up. */
class WorkerRecipeTypesListenerTest {
    private static final ResourceLocation KILN = ResourceLocation.fromNamespaceAndPath("pack", "kiln");
    private static final ResourceLocation FIRING = ResourceLocation.fromNamespaceAndPath("pack", "firing");
    private static final ResourceLocation GLAZING = ResourceLocation.fromNamespaceAndPath("pack", "glazing");

    private static WorkerRecipeTypesListener.Entry parse(String json) {
        return WorkerRecipeTypesListener.Entry.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void readsBlocksAndTypes() {
        WorkerRecipeTypesListener.Entry entry = parse(
                "{\"blocks\": [\"pack:kiln\"], \"recipe_types\": [\"pack:firing\", \"pack:glazing\"]}");
        assertEquals(List.of(KILN), entry.blocks());
        assertEquals(List.of(FIRING, GLAZING), entry.recipeTypes());
    }

    @Test
    void refusesAFileWithoutBlocks() {
        assertTrue(WorkerRecipeTypesListener.Entry.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString("{\"blocks\": [], \"recipe_types\": []}")).isError());
    }

    @Test
    void filesForOneBlockAddUp() {
        Map<ResourceLocation, List<ResourceLocation>> byBlock = WorkerRecipeTypesListener
                .byBlock(List.of(new WorkerRecipeTypesListener.Entry(List.of(KILN), List.of(FIRING)),
                        new WorkerRecipeTypesListener.Entry(List.of(KILN), List.of(GLAZING, FIRING))));
        assertEquals(List.of(FIRING, GLAZING), byBlock.get(KILN));
    }
}
