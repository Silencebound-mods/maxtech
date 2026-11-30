package dev.silencebound.maxtech.farms.lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/**
 * Cycle math: Boost, the speed upgrade and Growth shorten the cycle in turn, never under a tick; the batch upgrade's
 * kills, Boost and Strength scale the cost in turn; the presets' tier tables; the fill is a clamped whole percent.
 */
class CycleNumbersTest {
    @Test
    void boostSpeedAndGrowthShortenTheCycle() {
        assertEquals(400, CycleNumbers.cycleTicks(400, 100, 100, 100));
        assertEquals(200, CycleNumbers.cycleTicks(400, 200, 100, 100));
        assertEquals(133, CycleNumbers.cycleTicks(400, 300, 100, 100));
        assertEquals(160, CycleNumbers.cycleTicks(400, 100, 250, 100));
        // Boost, then speed, then Growth, each rounded down: 400 -> 200 -> 80 -> 44.
        assertEquals(44, CycleNumbers.cycleTicks(400, 200, 250, 55));
        assertEquals(1, CycleNumbers.cycleTicks(20, 10_000, 100, 100));
        assertEquals(1, CycleNumbers.cycleTicks(20, 200, 2000, 55));
    }

    @Test
    void yieldLimitsOffKeepTheKills() {
        assertEquals(CycleNumbers.CERTAIN_YIELD, CycleNumbers.yieldBasisPoints(1.0, 100, 0));
        assertEquals(CycleNumbers.CERTAIN_YIELD, CycleNumbers.yieldBasisPoints(1.0, 100, 7));
        // No fraction draws nothing from the random, so the limits off leave the pass's rolls as they were.
        RandomSource random = RandomSource.create(1);
        long before = RandomSource.create(1).nextLong();
        assertEquals(16, CycleNumbers.scaledKills(16, CycleNumbers.CERTAIN_YIELD, random));
        assertEquals(before, random.nextLong());
    }

    @Test
    void diminishingReturnsAreGeometricPerVatBefore() {
        assertEquals(10_000, CycleNumbers.yieldBasisPoints(1.0, 80, 0));
        assertEquals(8_000, CycleNumbers.yieldBasisPoints(1.0, 80, 1));
        assertEquals(6_400, CycleNumbers.yieldBasisPoints(1.0, 80, 2));
        assertEquals(12_800, CycleNumbers.yieldBasisPoints(2.0, 80, 2));
        assertEquals(0, CycleNumbers.yieldBasisPoints(0.0, 100, 0));
    }

    @Test
    void scaledKillsRollTheFraction() {
        RandomSource random = RandomSource.create(42);
        assertEquals(32, CycleNumbers.scaledKills(16, 20_000, random));
        assertEquals(0, CycleNumbers.scaledKills(16, 0, random));
        // 1 kill at 50 %: about half the cycles get one.
        int total = 0;
        for (int i = 0; i < 10_000; i++) {
            total += CycleNumbers.scaledKills(1, 5_000, random);
        }
        assertTrue(total > 4_500 && total < 5_500, "kills at 50 %: " + total);
        // 4 kills at 1.25: 5 whole, never more.
        assertEquals(5, CycleNumbers.scaledKills(4, 12_500, random));
    }

    private static final int[] SPEED = {150, 250, 500, 1000, 2000};
    private static final int[] KILLS = {2, 4, 8, 16};

    @Test
    void upgradesOfOneKindStackByBonus() {
        assertEquals(100, CycleNumbers.stackedSpeedPercent(new int[]{0, 0, 0, 0}, SPEED), "no upgrades");
        assertEquals(1, CycleNumbers.stackedKills(new int[]{0, 0, 0, 0}, KILLS), "no upgrades");
        assertEquals(250, CycleNumbers.stackedSpeedPercent(new int[]{0, 2, 0, 0}, SPEED), "one speed II");
        assertEquals(400, CycleNumbers.stackedSpeedPercent(new int[]{2, 0, 2, 0}, SPEED), "two speed II");
        // Mixed tiers: 100 + 50 + 400 + 1900.
        assertEquals(2450, CycleNumbers.stackedSpeedPercent(new int[]{1, 3, 5, 0}, SPEED));
        assertEquals(8, CycleNumbers.stackedKills(new int[]{2, 0, 0, 2}, KILLS), "batch x4 + x4");
        // Mixed tiers: 2 + 8 + 16.
        assertEquals(26, CycleNumbers.stackedKills(new int[]{1, 3, 4, 0}, KILLS));
        assertEquals(64, CycleNumbers.stackedKills(new int[]{4, 4, 4, 4}, KILLS), "four batch IV");
        assertEquals(CycleNumbers.MAX_KILLS,
                CycleNumbers.stackedKills(new int[]{1, 1, 1, 1}, new int[]{1000, 1000, 1000, 1000}),
                "kills are capped");
    }

    @Test
    void speedAndBatchInOneVatCountApart() {
        // Slots: speed II, batch II, empty, speed I; each kind sums only its own slots.
        int[] speedTiers = {2, 0, 0, 1};
        int[] batchTiers = {0, 2, 0, 0};
        assertEquals(300, CycleNumbers.stackedSpeedPercent(speedTiers, SPEED));
        assertEquals(4, CycleNumbers.stackedKills(batchTiers, KILLS), "one batch II");
        assertEquals(133, CycleNumbers.cycleTicks(400, 100, 300, 100), "class I at 300 %");
    }

    @Test
    void traitsAreLinearFromOneToTen() {
        assertEquals(100, CycleNumbers.traitPercent(1, 55));
        assertEquals(95, CycleNumbers.traitPercent(2, 55));
        assertEquals(75, CycleNumbers.traitPercent(6, 55));
        assertEquals(55, CycleNumbers.traitPercent(10, 55));
        assertEquals(100, CycleNumbers.traitPercent(1, 64));
        assertEquals(96, CycleNumbers.traitPercent(2, 64));
        assertEquals(64, CycleNumbers.traitPercent(10, 64));
        assertEquals(55, CycleNumbers.traitPercent(99, 55), "clamped to 10");
        assertEquals(100, CycleNumbers.traitPercent(0, 55), "clamped to 1");
    }

    @Test
    void costScalesWithKillsThenBoostThenStrength() {
        assertEquals(100, CycleNumbers.cost(100, 1, 100, 100, 100));
        assertEquals(800, CycleNumbers.cost(100, 8, 100, 100, 100), "eight kills cost eight times");
        assertEquals(2400, CycleNumbers.cost(100, 8, 300, 100, 100), "class IV");
        assertEquals(2000, CycleNumbers.cost(100, 8, 100, 250, 100), "boosted");
        // 200 x 16 = 3200, x 150 % = 4800, x 64 % = 3072.
        assertEquals(3072, CycleNumbers.cost(200, 16, 150, 100, 64));
        // 100 x 1 x 150 % = 150, x 250 % = 375, x 96 % = 360.
        assertEquals(360, CycleNumbers.cost(100, 1, 150, 250, 96));
        assertEquals(0, CycleNumbers.cost(0, 16, 100, 250, 64), "a free roll stays free");
    }

    @ParameterizedTest
    @ValueSource(strings = {"standalone", "pack"})
    void presetTierTables(String preset) throws IOException {
        JsonObject values = preset(preset);
        int[] speed = new int[CycleNumbers.SPEED_TIERS];
        for (int tier = 1; tier <= speed.length; tier++) {
            speed[tier - 1] = values.get("upgrades.speedPercentTier" + tier).getAsInt();
            assertTrue(tier == 1 ? speed[0] > 100 : speed[tier - 1] > speed[tier - 2], "speed rises by tier");
        }
        assertEquals(150, speed[0]);
        assertEquals(2000, speed[4]);
        // The top speed tier takes class I's 20 s cycle down to a second.
        assertEquals(20, CycleNumbers.cycleTicks(values.get("rolls.cycleTicksI").getAsInt(), 100, speed[4], 100));
        int[] batch = new int[CycleNumbers.BATCH_TIERS];
        for (int tier = 1; tier <= batch.length; tier++) {
            batch[tier - 1] = values.get("upgrades.batchKillsTier" + tier).getAsInt();
        }
        assertEquals(2, batch[0]);
        assertEquals(4, batch[1]);
        assertEquals(8, batch[2]);
        assertEquals(16, batch[3]);
        assertEquals(2, values.get("upgrades.playerKillPercent").getAsInt());
        assertEquals("empty_tables", values.get("drops.virtualKills").getAsString());
        assertEquals(55, values.get("traits.growthPercentAt10").getAsInt());
        assertEquals(64, values.get("traits.strengthPercentAt10").getAsInt());
        int[] cycles = {400, 500, 600, 800, 1000};
        int[] costs = {100, 150, 200, 300, 400};
        String[] classes = {"I", "II", "III", "IV", "V"};
        for (int i = 0; i < classes.length; i++) {
            assertEquals(cycles[i], values.get("rolls.cycleTicks" + classes[i]).getAsInt(), "cycle " + classes[i]);
            assertEquals(costs[i], values.get("rolls.costPercent" + classes[i]).getAsInt(), "cost " + classes[i]);
        }
    }

    @Test
    void playerKillCardsAddUpToTheCap() {
        assertEquals(0, CycleNumbers.stackedPlayerKillPercent(0, 2), "no card");
        assertEquals(2, CycleNumbers.stackedPlayerKillPercent(1, 2));
        assertEquals(8, CycleNumbers.stackedPlayerKillPercent(4, 2), "four cards add their bonus");
        assertEquals(CycleNumbers.PLAYER_KILL_CAP, CycleNumbers.stackedPlayerKillPercent(3, 5), "capped");
        assertEquals(10, CycleNumbers.PLAYER_KILL_CAP);
    }

    @Test
    void fillPercent() {
        assertEquals(50, CycleNumbers.fillPercent(8000, 16_000));
        assertEquals(59, CycleNumbers.fillPercent(9599, 16_000));
        assertEquals(100, CycleNumbers.fillPercent(16_000, 16_000));
        assertEquals(0, CycleNumbers.fillPercent(0, 16_000));
        assertEquals(0, CycleNumbers.fillPercent(100, 0));
    }

    private static JsonObject preset(String name) throws IOException {
        try (InputStream in = CycleNumbersTest.class.getResourceAsStream("/maxtech_farms/presets/" + name + ".json")) {
            assertNotNull(in, name + " preset");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
