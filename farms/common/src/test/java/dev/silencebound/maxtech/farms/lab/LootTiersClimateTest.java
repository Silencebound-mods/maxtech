package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/**
 * Biome conditions as a climate card decides them (open choice 12a): they hold when the card's biomes meet theirs and
 * never otherwise, the rest of their predicate is kept, and other conditions are untouched.
 */
class LootTiersClimateTest {
    private static final String TRUE = "{\"condition\":\"minecraft:all_of\",\"terms\":[]}";
    private static final String FALSE = "{\"condition\":\"minecraft:any_of\",\"terms\":[]}";

    /** Bones always, sand only in a desert, and a position check without biomes. */
    private static final String TABLE = """
            {"type":"minecraft:entity","pools":[
              {"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:bone"}]},
              {"rolls":1,"conditions":[{"condition":"minecraft:location_check",
                 "predicate":{"biomes":"minecraft:desert"}}],
               "entries":[{"type":"minecraft:item","name":"minecraft:sand"}]},
              {"rolls":1,"conditions":[{"condition":"minecraft:location_check",
                 "predicate":{"position":{"y":{"min":0}}}}],
               "entries":[{"type":"minecraft:item","name":"minecraft:dirt"}]}]}
            """;

    private static boolean desert(JsonElement biomes) {
        return "minecraft:desert".equals(biomes.getAsString());
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static LootTiers.Split split(String text) {
        return LootTiers.split(json(text), id -> false);
    }

    private static JsonElement poolCondition(LootTiers.Split split, int pool) {
        return split.common().getAsJsonArray("pools").get(pool).getAsJsonObject().getAsJsonArray("conditions").get(0);
    }

    @Test
    void matchingCardHolds() {
        LootTiers.Split decided = LootTiers.withClimate(split(TABLE), LootTiersClimateTest::desert);
        assertEquals(json(TRUE), poolCondition(decided, 1));
    }

    @Test
    void noCardOrAnotherNeverHolds() {
        assertEquals(json(FALSE), poolCondition(LootTiers.withClimate(split(TABLE), biomes -> false), 1));
        LootTiers.Split ocean = LootTiers.withClimate(split(TABLE),
                biomes -> "minecraft:ocean".equals(biomes.getAsString()));
        assertEquals(json(FALSE), poolCondition(ocean, 1));
    }

    @Test
    void locationChecksWithoutBiomesAreKept() {
        LootTiers.Split split = split(TABLE);
        assertEquals(poolCondition(split, 2), poolCondition(LootTiers.withClimate(split, biomes -> false), 2));
    }

    @Test
    void restOfThePredicateIsKept() {
        LootTiers.Split split = split("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:location_check",
                  "predicate":{"biomes":"minecraft:desert","light":{"light":{"min":8}}}}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:sand"}]}]}
                """);
        JsonObject kept = poolCondition(LootTiers.withClimate(split, LootTiersClimateTest::desert), 0)
                .getAsJsonObject();
        assertEquals("minecraft:location_check", kept.get("condition").getAsString());
        assertFalse(kept.getAsJsonObject("predicate").has("biomes"));
        assertTrue(kept.getAsJsonObject("predicate").has("light"));
    }

    @Test
    void entityLocationOnThisCounts() {
        LootTiers.Split split = split("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:entity_properties","entity":"this",
                  "predicate":{"location":{"biomes":"minecraft:desert"},"flags":{"is_on_fire":false}}}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:sand"}]}]}
                """);
        assertTrue(LootTiers.hasBiomeCondition(split));
        JsonObject kept = poolCondition(LootTiers.withClimate(split, LootTiersClimateTest::desert), 0)
                .getAsJsonObject();
        assertFalse(kept.getAsJsonObject("predicate").has("location"));
        assertTrue(kept.getAsJsonObject("predicate").has("flags"));
        assertEquals(json(FALSE), poolCondition(LootTiers.withClimate(split, biomes -> false), 0));
    }

    @Test
    void invertedBiomeHoldsWithoutCard() {
        LootTiers.Split split = split("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:inverted","term":
                  {"condition":"minecraft:location_check","predicate":{"biomes":"minecraft:desert"}}}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:sand"}]}]}
                """);
        JsonObject inverted = poolCondition(LootTiers.withClimate(split, biomes -> false), 0).getAsJsonObject();
        assertEquals(json(FALSE), inverted.get("term"));
    }

    @Test
    void tablesWithoutBiomesHaveNone() {
        assertFalse(LootTiers.hasBiomeCondition(split("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:location_check",
                  "predicate":{"position":{"y":{"min":0}}}}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:dirt"}]}]}
                """)));
        assertTrue(LootTiers.hasBiomeCondition(split(TABLE)));
    }
}
