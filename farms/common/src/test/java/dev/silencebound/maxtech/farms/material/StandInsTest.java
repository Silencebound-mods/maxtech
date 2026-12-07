package dev.silencebound.maxtech.farms.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.Test;

/** The stand-in files' format: a tag or an item instead of a Farms material's tag, and bad files left out. */
class StandInsTest {
    private static final TagKey<Item> ZINC = tag("c:ingots/zinc");

    @Test
    void readsATagStandIn() {
        StandIn standIn = parse("{\"replaces\": \"c:ingots/zinc\", \"stand_in\": \"#c:ingots/copper\"}");
        assertEquals(StandIn.tag(ZINC, tag("c:ingots/copper")), standIn);
        assertTrue(standIn.tag());
    }

    @Test
    void readsAnItemStandIn() {
        StandIn standIn = parse("{\"replaces\": \"c:gems/phosphorite\", \"stand_in\": \"minecraft:bone_meal\"}");
        assertEquals(StandIn.item(tag("c:gems/phosphorite"), ResourceLocation.parse("minecraft:bone_meal")), standIn);
    }

    @Test
    void writesWhatItReads() {
        for (String text : new String[]{"{\"replaces\":\"c:ingots/zinc\",\"stand_in\":\"#c:ingots/copper\"}",
                "{\"replaces\":\"c:gems/void_salt\",\"stand_in\":\"minecraft:chorus_fruit\"}"}) {
            JsonElement json = JsonParser.parseString(text);
            assertEquals(json, StandIn.CODEC.encodeStart(JsonOps.INSTANCE, parse(text)).getOrThrow());
        }
    }

    @Test
    void refusesBadFiles() {
        for (String text : new String[]{"{\"replaces\": \"c:ingots/zinc\"}", "{\"stand_in\": \"#c:ingots/copper\"}",
                "{\"replaces\": \"c:ingots/zinc\", \"stand_in\": \"#Not Valid\"}",
                "{\"replaces\": \"c:ingots/zinc\", \"stand_in\": 3}"}) {
            assertTrue(StandIns.parse(JsonParser.parseString(text)).isError(), text);
        }
    }

    @Test
    void skipsBadFilesAndTheGreaterIdWins() {
        Map<TagKey<Item>, StandIn> parsed = StandIns.parseAll(Map.of(ResourceLocation.parse("maxtech_farms:zinc"),
                JsonParser.parseString("{\"replaces\": \"c:ingots/zinc\", \"stand_in\": \"#c:ingots/copper\"}"),
                ResourceLocation.parse("pack:zinc"),
                JsonParser.parseString("{\"replaces\": \"c:ingots/zinc\", \"stand_in\": \"minecraft:iron_ingot\"}"),
                ResourceLocation.parse("pack:broken"), JsonParser.parseString("{\"replaces\": \"c:ingots/tin\"}")));
        assertEquals(Map.of(ZINC, StandIn.item(ZINC, ResourceLocation.parse("minecraft:iron_ingot"))), parsed);
    }

    private static StandIn parse(String text) {
        return StandIns.parse(JsonParser.parseString(text)).getOrThrow();
    }

    private static TagKey<Item> tag(String id) {
        return TagKey.create(Registries.ITEM, ResourceLocation.parse(id));
    }
}
