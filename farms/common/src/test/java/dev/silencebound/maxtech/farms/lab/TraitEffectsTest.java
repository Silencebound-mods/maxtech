package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/**
 * Values and traits (Farms PRD 7.1): Gain's bonus roll chance and rolls, Lucky's rewrite of rare chances, Frugal's
 * count and the saved runs.
 */
class TraitEffectsTest {
    @Test
    void gainChanceIsLinearFromZeroAtOne() {
        assertEquals(0, CycleNumbers.gainChance(1, 45));
        assertEquals(500, CycleNumbers.gainChance(2, 45));
        assertEquals(2500, CycleNumbers.gainChance(6, 45));
        assertEquals(4500, CycleNumbers.gainChance(10, 45));
        // Out of range values are clamped; so is the config.
        assertEquals(0, CycleNumbers.gainChance(0, 45));
        assertEquals(4500, CycleNumbers.gainChance(11, 45));
        assertEquals(SuccessCurve.CERTAIN, CycleNumbers.gainChance(10, 150));
    }

    @Test
    void gainRollsAddBonusRollsPerRoll() {
        // No chance draws nothing, so Gain 1 leaves the pass's random as it was.
        RandomSource random = RandomSource.create(3);
        assertEquals(8, CycleNumbers.gainRolls(8, 0, random));
        assertEquals(RandomSource.create(3).nextLong(), random.nextLong());
        assertEquals(16, CycleNumbers.gainRolls(8, SuccessCurve.CERTAIN, RandomSource.create(3)));
        long total = 0;
        RandomSource seeded = RandomSource.create(7);
        for (int i = 0; i < 10_000; i++) {
            total += CycleNumbers.gainRolls(4, 4500, seeded);
        }
        // 4 rolls each, 45 % of them rolled once more: about 5.8 a cycle.
        assertTrue(total > 57_000 && total < 59_000, "rolls " + total);
    }

    @Test
    void luckyRaisesOnlyChancesUnderTenPercent() {
        assertEquals(750, CycleNumbers.luckyChance(500, 1.5));
        assertEquals(1000, CycleNumbers.luckyChance(1000, 1.5));
        assertEquals(2000, CycleNumbers.luckyChance(2000, 1.5));
        assertEquals(500, CycleNumbers.luckyChance(500, 1.0));
        assertEquals(SuccessCurve.CERTAIN, CycleNumbers.luckyChance(999, 20.0));
    }

    @Test
    void luckyTableRewritesRareRandomChances() {
        JsonObject table = JsonParser.parseString("""
                {"pools": [
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:bone_meal"}],
                   "conditions": [{"condition": "minecraft:random_chance", "chance": 0.05}]},
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:feather"}],
                   "conditions": [{"condition": "minecraft:random_chance", "chance": 0.2}]},
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:iron_ingot",
                   "conditions": [{"condition": "minecraft:random_chance_with_enchanted_bonus",
                     "unenchanted_chance": 0.025, "enchanted_chance": 0.035,
                     "enchantment": "minecraft:looting"}]}]},
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:carrot"}],
                   "conditions": [{"condition": "minecraft:random_chance",
                     "chance": {"type": "minecraft:constant", "value": 0.04}}]},
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:stick"}],
                   "conditions": [{"condition": "minecraft:random_chance", "chance": 0.1}]}
                ]}""").getAsJsonObject();
        JsonObject lucky = LootTiers.lucky(table, 1.5).getAsJsonObject();
        assertEquals(0.075F, chance(lucky, 0).get("chance").getAsFloat(), 1e-6);
        assertEquals(0.2F, chance(lucky, 1).get("chance").getAsFloat(), 1e-6);
        JsonObject iron = lucky.getAsJsonArray("pools").get(2).getAsJsonObject().getAsJsonArray("entries").get(0)
                .getAsJsonObject().getAsJsonArray("conditions").get(0).getAsJsonObject();
        assertEquals(0.0375F, iron.get("unenchanted_chance").getAsFloat(), 1e-6);
        assertEquals(0.035F, iron.get("enchanted_chance").getAsFloat(), 1e-6);
        assertEquals(0.06F, chance(lucky, 3).getAsJsonObject("chance").get("value").getAsFloat(), 1e-6);
        // 10 % is not under 10 %.
        assertEquals(0.1F, chance(lucky, 4).get("chance").getAsFloat(), 1e-6);
        // The source is left unchanged.
        assertEquals(0.05F, chance(table, 0).get("chance").getAsFloat(), 1e-6);
    }

    @Test
    void luckySplitKeepsThePlayerKillCardChance() {
        JsonObject table = JsonParser.parseString("""
                {"pools": [
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:bone_meal"}],
                   "conditions": [{"condition": "minecraft:random_chance", "chance": 0.05}]},
                  {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:wither_skeleton_skull",
                   "conditions": [{"condition": "minecraft:killed_by_player"},
                     {"condition": "minecraft:random_chance", "chance": 0.025}]}]}
                ]}""").getAsJsonObject();
        LootTiers.Split split = LootTiers.split(table, "minecraft:wither_skeleton_skull"::equals);
        JsonObject rolled = LootTiers.withPlayerKill(LootTiers.lucky(split, 1.5), 2);
        assertEquals(2, rolled.getAsJsonArray("pools").size());
        // The common pool's 5 % is raised to the Lucky value; the card's 2 % is the card's, not Lucky's.
        assertEquals(0.075F, chance(rolled, 0).get("chance").getAsFloat(), 1e-6);
        assertEquals(0.02F, chance(rolled, 1).get("chance").getAsFloat(), 1e-6);
        // Without Lucky the same table keeps both.
        JsonObject plain = LootTiers.withPlayerKill(split, 2);
        assertEquals(0.05F, chance(plain, 0).get("chance").getAsFloat(), 1e-6);
        assertEquals(0.02F, chance(plain, 1).get("chance").getAsFloat(), 1e-6);
    }

    @Test
    void resetForgetsTheCountAndTheTier() {
        int[] changes = new int[1];
        TraitRuns runs = new TraitRuns(() -> changes[0]++);
        runs.reset();
        assertEquals(0, changes[0]);
        runs.paid(MediumTier.BASIC, true, 4);
        runs.paid(MediumTier.BASIC, true, 4);
        int before = changes[0];
        runs.reset();
        assertEquals(0, runs.frugalCount());
        assertNull(runs.lastMedium());
        assertEquals(before + 1, changes[0]);
    }

    @Test
    void frugalFreesEveryNthPaidCycle() {
        int[] changes = new int[1];
        TraitRuns runs = new TraitRuns(() -> changes[0]++);
        StringBuilder free = new StringBuilder();
        for (int cycle = 1; cycle <= 9; cycle++) {
            free.append(runs.frugalFree(4) ? 'F' : '.');
            runs.paid(MediumTier.BASIC, true, 4);
        }
        assertEquals("...F...F.", free.toString());
        assertEquals(9, changes[0]);
        // A specimen that is not Frugal leaves the count alone.
        int count = runs.frugalCount();
        runs.paid(MediumTier.BASIC, false, 4);
        assertEquals(count, runs.frugalCount());
    }

    @Test
    void runsKeepTheirCountAndTierOverASave() {
        TraitRuns runs = new TraitRuns(() -> {
        });
        assertNull(runs.lastMedium());
        runs.paid(MediumTier.ENRICHED, true, 4);
        runs.paid(MediumTier.ENRICHED, true, 4);
        // A dry cycle keeps the last tier.
        runs.paid(null, true, 4);
        CompoundTag tag = new CompoundTag();
        runs.save(tag);
        TraitRuns loaded = new TraitRuns(() -> {
        });
        loaded.load(tag);
        assertEquals(3, loaded.frugalCount());
        assertEquals(MediumTier.ENRICHED, loaded.lastMedium());
        assertTrue(loaded.frugalFree(4));
        CompoundTag empty = new CompoundTag();
        new TraitRuns(() -> {
        }).save(empty);
        assertTrue(empty.isEmpty());
        assertFalse(new TraitRuns(() -> {
        }).frugalFree(4));
    }

    private static JsonObject chance(JsonObject table, int pool) {
        return table.getAsJsonArray("pools").get(pool).getAsJsonObject().getAsJsonArray("conditions").get(0)
                .getAsJsonObject();
    }
}
