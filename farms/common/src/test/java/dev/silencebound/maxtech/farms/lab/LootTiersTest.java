package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Loot entries split into common, conditional and player-kill drops, with the player and killer conditions replaced so
 * the logic around them keeps its meaning.
 */
class LootTiersTest {
    private static final String TRUE = "{\"condition\":\"minecraft:all_of\",\"terms\":[]}";
    private static final String FALSE = "{\"condition\":\"minecraft:any_of\",\"terms\":[]}";

    /** Shaped like the wither skeleton's: coal and bones, and a skull behind a player kill and its own chance. */
    private static final String WITHER_SKELETON = """
            {"type":"minecraft:entity","pools":[
              {"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:coal"}]},
              {"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:bone"}]},
              {"rolls":1,"conditions":[{"condition":"minecraft:killed_by_player"},
                {"condition":"minecraft:random_chance_with_enchanted_bonus","unenchanted_chance":0.025}],
               "entries":[{"type":"minecraft:item","name":"minecraft:wither_skeleton_skull"}]}]}
            """;

    /** Shaped like the creeper's: gunpowder, and discs only when a skeleton killed it. */
    private static final String CREEPER = """
            {"type":"minecraft:entity","pools":[
              {"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:gunpowder"}]},
              {"rolls":1,"conditions":[{"condition":"minecraft:entity_properties","entity":"attacker",
                 "predicate":{"type":"#minecraft:skeletons"}}],
               "entries":[{"type":"minecraft:tag","name":"minecraft:creeper_drop_music_discs","expand":true}]}]}
            """;

    private static boolean skull(String id) {
        return id.endsWith("_skull") || id.endsWith("_head");
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void skullIsPlayerKillAndTheRestCommon() {
        LootTiers.Split split = LootTiers.split(json(WITHER_SKELETON), LootTiersTest::skull);
        assertEquals(
                List.of(new LootTiers.Classified("minecraft:coal", LootTiers.Tier.COMMON),
                        new LootTiers.Classified("minecraft:bone", LootTiers.Tier.COMMON),
                        new LootTiers.Classified("minecraft:wither_skeleton_skull", LootTiers.Tier.PLAYER_KILL)),
                split.entries());
        assertFalse(split.empty());
        // The skull's pool, now empty, is gone from the common table; the skull has a pool of its own without the
        // player and chance conditions.
        assertEquals(2, split.common().getAsJsonArray("pools").size());
        assertEquals(1, split.playerKill().size());
        JsonObject pool = split.playerKill().get(0);
        assertFalse(pool.has("conditions"), pool.toString());
        assertEquals("minecraft:wither_skeleton_skull",
                pool.getAsJsonArray("entries").get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test
    void playerKillPoolsRollAtTheCardChanceAfterTheCommonOnes() {
        LootTiers.Split split = LootTiers.split(json(WITHER_SKELETON), LootTiersTest::skull);
        assertEquals(split.common(), LootTiers.withPlayerKill(split, 0), "no card: the common table only");
        JsonObject withCard = LootTiers.withPlayerKill(split, 4);
        JsonArray pools = withCard.getAsJsonArray("pools");
        assertEquals(3, pools.size());
        assertEquals(split.common().getAsJsonArray("pools").get(0), pools.get(0), "common pools first, unchanged");
        JsonArray conditions = pools.get(2).getAsJsonObject().getAsJsonArray("conditions");
        assertEquals(1, conditions.size());
        assertEquals("minecraft:random_chance", conditions.get(0).getAsJsonObject().get("condition").getAsString());
        assertEquals(0.04F, conditions.get(0).getAsJsonObject().get("chance").getAsFloat());
    }

    @Test
    void killerConditionsMakeAnEntryConditionalAndNeverHold() {
        LootTiers.Split split = LootTiers.split(json(CREEPER), LootTiersTest::skull);
        assertEquals(
                List.of(new LootTiers.Classified("minecraft:gunpowder", LootTiers.Tier.COMMON),
                        new LootTiers.Classified("minecraft:creeper_drop_music_discs", LootTiers.Tier.CONDITIONAL)),
                split.entries());
        assertTrue(split.playerKill().isEmpty());
        JsonObject discs = split.common().getAsJsonArray("pools").get(1).getAsJsonObject();
        assertEquals(json(FALSE), discs.getAsJsonArray("conditions").get(0));
    }

    @Test
    void namedPredicateCountsAsKillerAndNeverHolds() {
        String table = """
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:reference","name":"some:predicate"}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:blaze_rod"}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(table), LootTiersTest::skull);
        assertEquals(List.of(new LootTiers.Classified("minecraft:blaze_rod", LootTiers.Tier.CONDITIONAL)),
                split.entries());
        JsonObject pool = split.common().getAsJsonArray("pools").get(0).getAsJsonObject();
        assertEquals(json(FALSE), pool.getAsJsonArray("conditions").get(0));
    }

    @Test
    void killedByPlayerHoldsForOtherDrops() {
        String blaze = """
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:killed_by_player"}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:blaze_rod"}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(blaze), LootTiersTest::skull);
        assertEquals(List.of(new LootTiers.Classified("minecraft:blaze_rod", LootTiers.Tier.COMMON)), split.entries());
        JsonObject pool = split.common().getAsJsonArray("pools").get(0).getAsJsonObject();
        assertEquals(json(TRUE), pool.getAsJsonArray("conditions").get(0));
    }

    @Test
    void invertedKillerConditionStaysCommonAndHolds() {
        // A slime's balls drop unless a frog killed it; the frog's drop is conditional.
        String slime = """
                {"pools":[{"rolls":1,"entries":[
                  {"type":"minecraft:item","name":"minecraft:slime_ball","conditions":[{"condition":"minecraft:inverted",
                    "term":{"condition":"minecraft:damage_source_properties","predicate":{}}}]},
                  {"type":"minecraft:item","name":"minecraft:pearlescent_froglight","conditions":[
                    {"condition":"minecraft:damage_source_properties","predicate":{}}]}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(slime), LootTiersTest::skull);
        assertEquals(
                List.of(new LootTiers.Classified("minecraft:slime_ball", LootTiers.Tier.COMMON),
                        new LootTiers.Classified("minecraft:pearlescent_froglight", LootTiers.Tier.CONDITIONAL)),
                split.entries());
        JsonObject ball = split.common().getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries")
                .get(0).getAsJsonObject();
        JsonObject inverted = ball.getAsJsonArray("conditions").get(0).getAsJsonObject();
        assertEquals(json(FALSE), inverted.get("term"), "not (never) holds");
    }

    @Test
    void anyOfNeedsAKillerOnlyWhenEveryTermDoes() {
        JsonArray oneWay = JsonParser
                .parseString(
                        """
                                [{"condition":"minecraft:any_of","terms":[{"condition":"minecraft:entity_properties","entity":"attacker"},
                                  {"condition":"minecraft:entity_properties","entity":"this"}]}]
                                """)
                .getAsJsonArray();
        JsonArray onlyKiller = JsonParser
                .parseString(
                        """
                                [{"condition":"minecraft:any_of","terms":[{"condition":"minecraft:entity_properties","entity":"attacker"},
                                  {"condition":"minecraft:damage_source_properties"}]}]
                                """)
                .getAsJsonArray();
        assertFalse(LootTiers.needsKiller(oneWay));
        assertTrue(LootTiers.needsKiller(onlyKiller));
    }

    @Test
    void conditionalWinsOverPlayerKill() {
        String charged = """
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:entity_properties","entity":"attacker"}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:zombie_head"}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(charged), LootTiersTest::skull);
        assertEquals(List.of(new LootTiers.Classified("minecraft:zombie_head", LootTiers.Tier.CONDITIONAL)),
                split.entries());
        assertTrue(split.playerKill().isEmpty());
    }

    @Test
    void nestedPlayerKillDropIsBlocked() {
        String nested = """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:alternatives","children":[
                  {"type":"minecraft:item","name":"minecraft:skeleton_skull"},
                  {"type":"minecraft:item","name":"minecraft:bone"}]}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(nested), LootTiersTest::skull);
        assertTrue(split.entries()
                .contains(new LootTiers.Classified("minecraft:skeleton_skull", LootTiers.Tier.CONDITIONAL)));
        JsonObject skull = split.common().getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries")
                .get(0).getAsJsonObject().getAsJsonArray("children").get(0).getAsJsonObject();
        assertEquals(json(FALSE), skull.getAsJsonArray("conditions").get(0));
    }

    @Test
    void noPoolsIsEmpty() {
        assertTrue(LootTiers.split(json("{\"type\":\"minecraft:entity\"}"), LootTiersTest::skull).empty());
        assertTrue(LootTiers.split(json("{\"pools\":[]}"), LootTiersTest::skull).empty());
        assertFalse(LootTiers.split(json(CREEPER), LootTiersTest::skull).empty());
    }

    @Test
    void sourceIsLeftUnchanged() {
        JsonObject source = json(WITHER_SKELETON);
        JsonObject copy = source.deepCopy();
        LootTiers.split(source, LootTiersTest::skull);
        assertEquals(copy, source);
    }

    // ---- catalysts

    /** The discs pool's conditions as a catalyst of {@code percent} rolls the creeper. */
    private static JsonArray creeperDiscConditions(int percent) {
        LootTiers.Split split = LootTiers.split(json(CREEPER), LootTiersTest::skull);
        return LootTiers.withCatalyst(split, percent, 0).getAsJsonArray("pools").get(1).getAsJsonObject()
                .getAsJsonArray("conditions");
    }

    private static JsonObject chance(float chance) {
        JsonObject condition = new JsonObject();
        condition.addProperty("condition", "minecraft:random_chance");
        condition.addProperty("chance", chance);
        return condition;
    }

    @Test
    void catalystTiersRollTheKillerPoolAtTheirChance() {
        assertTrue(LootTiers.split(json(CREEPER), LootTiersTest::skull).opens());
        // Tier I and II (25 and 50 % by default): the killer condition holds and the chance stands beside it.
        assertEquals(List.of(json(TRUE), chance(0.25F)), creeperDiscConditions(25).asList());
        assertEquals(List.of(json(TRUE), chance(0.5F)), creeperDiscConditions(50).asList());
        // Tier III (100 %): certain, no random number drawn.
        assertEquals(List.of(json(TRUE), json(TRUE)), creeperDiscConditions(100).asList());
    }

    @Test
    void noCatalystKeepsTheCommonTable() {
        LootTiers.Split split = LootTiers.split(json(CREEPER), LootTiersTest::skull);
        assertEquals(LootTiers.withPlayerKill(split, 0), LootTiers.withCatalyst(split, 0, 0));
        assertEquals(List.of(json(FALSE)), creeperDiscConditions(0).asList());
        // The common pool is the same with and without a catalyst.
        assertEquals(split.common().getAsJsonArray("pools").get(0),
                LootTiers.withCatalyst(split, 100, 0).getAsJsonArray("pools").get(0));
    }

    @Test
    void catalystChanceGoesOnAConditionalEntryAndLeavesCommonOnesAlone() {
        String slime = """
                {"pools":[{"rolls":1,"entries":[
                  {"type":"minecraft:item","name":"minecraft:slime_ball","conditions":[{"condition":"minecraft:inverted",
                    "term":{"condition":"minecraft:damage_source_properties","predicate":{}}}]},
                  {"type":"minecraft:item","name":"minecraft:pearlescent_froglight","conditions":[
                    {"condition":"minecraft:damage_source_properties","predicate":{}}]}]}]}
                """;
        LootTiers.Split split = LootTiers.split(json(slime), LootTiersTest::skull);
        assertTrue(split.opens());
        JsonObject pool = LootTiers.withCatalyst(split, 50, 0).getAsJsonArray("pools").get(0).getAsJsonObject();
        assertFalse(pool.has("conditions"), "the pool itself needs no killer");
        JsonArray entries = pool.getAsJsonArray("entries");
        assertEquals(split.common().getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").get(0),
                entries.get(0), "the slime ball's inverted condition still holds");
        assertEquals(List.of(json(TRUE), chance(0.5F)),
                entries.get(1).getAsJsonObject().getAsJsonArray("conditions").asList());
    }

    @Test
    void tableWithoutConditionalDropsIsNotOpened() {
        LootTiers.Split split = LootTiers.split(json(WITHER_SKELETON), LootTiersTest::skull);
        assertFalse(split.opens());
        assertEquals(LootTiers.withPlayerKill(split, 4), LootTiers.withCatalyst(split, 100, 4));
    }

    @Test
    void placeholderNeverLeavesAndLuckyLeavesTheCatalystChance() {
        LootTiers.Split lucky = LootTiers.lucky(LootTiers.split(json(CREEPER), LootTiersTest::skull), 1.5);
        assertTrue(lucky.opens());
        for (int percent : new int[]{5, 25, 100}) {
            String rolled = LootTiers.withCatalyst(lucky, percent, 0).toString();
            assertFalse(rolled.contains(LootTiers.CATALYST), rolled);
        }
        JsonArray conditions = LootTiers.withCatalyst(lucky, 5, 0).getAsJsonArray("pools").get(1).getAsJsonObject()
                .getAsJsonArray("conditions");
        assertEquals(chance(0.05F), conditions.get(1), "a catalyst's chance is not a rare drop Lucky raises");
    }
}
