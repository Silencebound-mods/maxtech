package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** One kill's drops read from a loot table's JSON: counts, chances and weights, and nothing for what it cannot read. */
class DropSummaryTest {
    /** Vanilla 1.21.1's cow table as shipped. */
    private static final String COW = """
            {"type":"minecraft:entity","pools":[{"bonus_rolls":0.0,"entries":[{"type":"minecraft:item","functions":[{"add":false,"count":{"type":"minecraft:uniform","max":2.0,"min":0.0},"function":"minecraft:set_count"},{"count":{"type":"minecraft:uniform","max":1.0,"min":0.0},"enchantment":"minecraft:looting","function":"minecraft:enchanted_count_increase"}],"name":"minecraft:leather"}],"rolls":1.0},{"bonus_rolls":0.0,"entries":[{"type":"minecraft:item","functions":[{"add":false,"count":{"type":"minecraft:uniform","max":3.0,"min":1.0},"function":"minecraft:set_count"},{"conditions":[{"condition":"minecraft:any_of","terms":[{"condition":"minecraft:entity_properties","entity":"this","predicate":{"flags":{"is_on_fire":true}}},{"condition":"minecraft:entity_properties","entity":"direct_attacker","predicate":{"equipment":{"mainhand":{"predicates":{"minecraft:enchantments":[{"enchantments":"#minecraft:smelts_loot"}]}}}}}]}],"function":"minecraft:furnace_smelt"},{"count":{"type":"minecraft:uniform","max":1.0,"min":0.0},"enchantment":"minecraft:looting","function":"minecraft:enchanted_count_increase"}],"name":"minecraft:beef"}],"rolls":1.0}],"random_sequence":"minecraft:entities/cow"}
            """;

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static List<DropSummary.Drop> of(String table) {
        return DropSummary.of(json(table), id -> null);
    }

    @Test
    void cowDropsLeatherAndBeef() {
        // The vat's common tier of the cow is the table itself: no player or killer conditions in it.
        LootTiers.Split split = LootTiers.split(json(COW), id -> false);
        assertEquals(List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 1F - 1F / 3F),
                new DropSummary.Drop("minecraft:beef", 1, 3, 1F)), DropSummary.of(split.common(), id -> null));
    }

    @Test
    void chanceAndConstantCountsAreRead() {
        assertEquals(List.of(new DropSummary.Drop("minecraft:feather", 2, 2, 0.25F)), of("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:random_chance","chance":0.25}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:feather",
                    "functions":[{"function":"minecraft:set_count","count":2}]}]}]}
                """));
        assertEquals(List.of(new DropSummary.Drop("minecraft:iron_ingot", 1, 1, 0.025F)), of("""
                {"pools":[{"rolls":1,"conditions":[{"condition":"minecraft:random_chance_with_enchanted_bonus",
                    "unenchanted_chance":0.025,"enchanted_chance":0.01,"enchantment":"minecraft:looting"}],
                  "entries":[{"type":"minecraft:item","name":"minecraft:iron_ingot"}]}]}
                """));
    }

    @Test
    void zeroCountsAreTheChanceOfAnyAtAll() {
        String zeroToTwo = "{\"function\":\"minecraft:set_count\",\"count\":{\"type\":\"minecraft:uniform\","
                + "\"min\":0,\"max\":2}}";
        String oneToThree = zeroToTwo.replace("\"min\":0,\"max\":2", "\"min\":1,\"max\":3");
        String half = "\"conditions\":[{\"condition\":\"minecraft:random_chance\",\"chance\":0.5}],";
        assertEquals(List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 1F - 1F / 3F)), of(item(zeroToTwo, "")));
        assertEquals(List.of(new DropSummary.Drop("minecraft:leather", 1, 3, 1F)), of(item(oneToThree, "")));
        assertEquals(List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 0.5F * (1F - 1F / 3F))),
                of(item(zeroToTwo, half)));
    }

    @Test
    void binomialCountsKeepTheirChanceOfAny() {
        String binomial = "{\"function\":\"minecraft:set_count\",\"count\":{\"type\":\"minecraft:binomial\","
                + "\"n\":2,\"p\":0.5}}";
        assertEquals(List.of(new DropSummary.Drop("minecraft:leather", 1, 2, 0.75F)), of(item(binomial, "")));
    }

    private static String item(String function, String poolExtra) {
        return "{\"pools\":[{\"rolls\":1," + poolExtra + "\"entries\":[{\"type\":\"minecraft:item\","
                + "\"name\":\"minecraft:leather\",\"functions\":[" + function + "]}]}]}";
    }

    @Test
    void weightsShareAPool() {
        assertEquals(List.of(new DropSummary.Drop("minecraft:carrot", 1, 1, 0.75F)), of("""
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:carrot","weight":3},
                  {"type":"minecraft:empty","weight":1}]}]}
                """));
    }

    @Test
    void whatCannotBeReadIsLeftOut() {
        // A pool behind a condition on the mob itself, and one rolling a tag: no rows rather than wrong ones.
        assertEquals(List.of(new DropSummary.Drop("minecraft:bone", 1, 1, 1F)), of("""
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:bone"}]},
                  {"rolls":1,"conditions":[{"condition":"minecraft:entity_properties","entity":"this",
                    "predicate":{"flags":{"is_baby":true}}}],
                   "entries":[{"type":"minecraft:item","name":"minecraft:slime_ball"}]},
                  {"rolls":1,"entries":[{"type":"minecraft:tag","name":"minecraft:music_discs","expand":true}]},
                  {"rolls":{"type":"minecraft:uniform","min":1,"max":3},
                   "entries":[{"type":"minecraft:item","name":"minecraft:stick"}]}]}
                """));
    }

    @Test
    void nestedTablesAreFollowed() {
        // The sheep's colour table names the shared one for its mutton.
        String sheep = """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:white_wool"}]},
                  {"rolls":1,"entries":[{"type":"minecraft:loot_table","value":"minecraft:entities/sheep"}]}]}
                """;
        Map<String, JsonObject> tables = Map.of("minecraft:entities/sheep",
                json("""
                        {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:mutton",
                          "functions":[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":1,"max":2}}]}]}]}
                        """));
        assertEquals(List.of(new DropSummary.Drop("minecraft:white_wool", 1, 1, 1F),
                new DropSummary.Drop("minecraft:mutton", 1, 2, 1F)), DropSummary.of(json(sheep), tables::get));
    }

    @Test
    void playerKillItemsInNestedTablesAreNotNormalDrops() {
        // The vat rolls a nested table as it is, without a player: its killed_by_player entries never drop there.
        String outer = """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:loot_table","value":"test:nested"}]}]}
                """;
        Map<String, JsonObject> tables = Map.of("test:nested", json("""
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:bone"}]},
                  {"rolls":1,"conditions":[{"condition":"minecraft:killed_by_player"}],
                   "entries":[{"type":"minecraft:item","name":"minecraft:skeleton_skull"}]},
                  {"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:arrow",
                     "conditions":[{"condition":"minecraft:killed_by_player"}]},{"type":"minecraft:empty"}]}]}
                """));
        assertEquals(List.of(new DropSummary.Drop("minecraft:bone", 1, 1, 1F)),
                DropSummary.of(json(outer), tables::get));
    }
}
