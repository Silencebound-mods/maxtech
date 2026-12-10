package dev.silencebound.maxtech.farms.animal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;

/** The products data map's value format: defaults, cards, containers, fluids and colours, bad products refused. */
class AnimalProductTest {
    private static DataResult<List<AnimalProduct>> parse(String json) {
        return AnimalProduct.LIST_CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    @Test
    void readsProducts() {
        List<AnimalProduct> products = parse("[{\"item\": \"minecraft:egg\"},"
                + " {\"item\": \"minecraft:milk_bucket\", \"card\": \"maxtech_farms:bucket_card\","
                + " \"container\": \"minecraft:bucket\", \"fluid\": {\"id\": \"minecraft:milk\", \"amount\": 1000}},"
                + " {\"item\": \"minecraft:white_wool\", \"min\": 1, \"max\": 3,"
                + " \"colours\": {\"black\": \"minecraft:black_wool\"}}]").getOrThrow();
        AnimalProduct egg = products.get(0);
        assertEquals(AnimalProduct.of(ResourceLocation.parse("minecraft:egg"), 1, 1), egg);
        assertNull(egg.card());
        AnimalProduct milk = products.get(1);
        assertEquals(ResourceLocation.parse("maxtech_farms:bucket_card"), milk.card());
        assertEquals(ResourceLocation.parse("minecraft:bucket"), milk.container());
        assertEquals(new AnimalProduct.FluidAmount(ResourceLocation.parse("minecraft:milk"), 1000), milk.fluid());
        AnimalProduct wool = products.get(2);
        assertEquals(3, wool.max());
        assertEquals(Map.of(DyeColor.BLACK, ResourceLocation.parse("minecraft:black_wool")), wool.colours());
    }

    @Test
    void refusesBadProducts() {
        assertTrue(parse("[{\"item\": \"minecraft:egg\", \"min\": 3, \"max\": 2}]").error().isPresent(),
                "max below min");
        assertTrue(
                parse("[{\"item\": \"minecraft:milk_bucket\","
                        + " \"fluid\": {\"id\": \"minecraft:milk\", \"amount\": 1000}}]").error().isPresent(),
                "a fluid without its container");
        assertTrue(parse("[{\"item\": \"minecraft:egg\", \"max\": 65}]").error().isPresent(), "above the count cap");
    }

    @Test
    void writesWhatItReads() {
        AnimalProduct stew = new AnimalProduct(ResourceLocation.parse("minecraft:mushroom_stew"), 1, 1,
                ResourceLocation.parse("maxtech_farms:bowl_card"), ResourceLocation.parse("minecraft:bowl"), null,
                Map.of());
        assertEquals(stew,
                AnimalProduct.CODEC
                        .parse(JsonOps.INSTANCE, AnimalProduct.CODEC.encodeStart(JsonOps.INSTANCE, stew).getOrThrow())
                        .getOrThrow());
    }
}
