package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A mineral vat's part of the lab's pass and the numbers its screen shows: the cycle ({@code minerals.cycleTicks}, by
 * Boost, the speed cards and Growth, as a gel vat's), the price ({@code minerals.nutrientPerCycle} and
 * {@code minerals.muPerCycle}, times the batch cards' rolls, Boost for nutrient and Strength) and the outputs. A paid
 * cycle that succeeds rolls the culture's table once per roll of its batch cards (scaled by
 * {@code limits.yieldMultiplier} and raised by the cluster's bonus, {@link MineralCluster#bonusPercent()}); each output
 * adds up its hits into one stack, and the drop filter discards what it does not pass; an output whose unlock the
 * owner's team has not researched is skipped. A crystal seed rolls the crystal table of the hub's tier the same way.
 * Gain adds bonus rolls ({@link LabPass#gainRolls}) and Lucky raises the chances under 10 %
 * ({@link CycleNumbers#luckyChance}). Server thread only.
 */
final class MineralRolls {
    private MineralRolls() {
    }

    /** One cycle of {@code vat} in ticks at its current rate, at least {@code floorTicks}. */
    static int cycleTicks(MineralVatBlockEntity vat, int floorTicks) {
        return cycleTicks(vat, vat.isBoosting(), floorTicks);
    }

    /** One cycle of {@code vat} in ticks, boosted or not, at least {@code floorTicks}. */
    static int cycleTicks(MineralVatBlockEntity vat, boolean boosted, int floorTicks) {
        return Math.max(floorTicks,
                CycleNumbers.cycleTicks(FarmsServerConfig.mineralsCycleTicks(),
                        boosted ? FarmsServerConfig.ratesBoostSpeedPercent() : 100, vat.speedPercent(),
                        CycleNumbers.traitPercent(vat.growth(), FarmsServerConfig.traitsGrowthPercentAt10())));
    }

    /** Nutrient in mB one cycle of {@code vat} takes, boosted or not. */
    static long nutrient(MineralVatBlockEntity vat, boolean boosted, int boostPercent, int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.mineralsNutrientPerCycle(), vat.kills(), 100,
                boosted ? boostPercent : 100, CycleNumbers.traitPercent(vat.strength(), strengthAtTen));
    }

    /** MU one cycle of {@code vat} takes; the same boosted or not. */
    static long mu(MineralVatBlockEntity vat, int strengthAtTen) {
        return CycleNumbers.cost(FarmsServerConfig.mineralsMuPerCycle(), vat.kills(), 100, 100,
                CycleNumbers.traitPercent(vat.strength(), strengthAtTen));
    }

    /**
     * Quotes one cycle of {@code vat}; false when it has no culture or the hub's medium is below the culture's. A
     * crystal seed's culture is the crystal table of the hub's tier, so it grows in any tier that has one.
     */
    static boolean quote(MineralVatBlockEntity vat, LabPass pass) {
        MineralCulture culture = vat.culture(pass.medium());
        if (culture == null || !MineralVatBlockEntity.grows(culture, pass.medium())) {
            return false;
        }
        pass.quote(nutrient(vat, vat.isBoosting(), pass.boostNutrientPercent(), pass.strengthPercentAt10()),
                mu(vat, pass.strengthPercentAt10()));
        return true;
    }

    /** Rolls {@code vat}'s culture into the pass: once per roll of its batch cards, under the yield limit. */
    static void roll(MineralVatBlockEntity vat, LabPass pass) {
        MineralCulture culture = vat.culture(pass.medium());
        if (culture == null) {
            return;
        }
        RandomSource random = pass.random();
        // A cluster's bonus scales the rolls as the yield limit does (FM7 item 6).
        long yield = MineralCluster.withBonus(pass.baseYield(), vat.clusterBonusPercent());
        int rolls = pass.gainRolls(CycleNumbers.scaledKills(vat.kills(), yield, random), vat.gain());
        if (rolls <= 0) {
            return;
        }
        double lucky = pass.lucky(vat.traits());
        List<MineralOutput> outputs = culture.outputs();
        boolean keepAll = vat.keepsEveryDrop();
        // A seed's crystal table is not the culture the gates were picked for, and has no gated outputs.
        int locked = vat.isSeed() ? 0 : vat.lockedOutputs();
        for (int i = 0; i < outputs.size(); i++) {
            MineralOutput output = outputs.get(i);
            Item item = (locked >> i & 1) != 0 ? null : output.resolve();
            if (item == null) {
                continue;
            }
            int count = 0;
            int spread = output.max() - output.min() + 1;
            int chance = CycleNumbers.luckyChance(output.chance(), lucky);
            for (int roll = 0; roll < rolls; roll++) {
                if (chance < SuccessCurve.CERTAIN && random.nextInt(SuccessCurve.CERTAIN) >= chance) {
                    continue;
                }
                count += spread > 1 ? output.min() + random.nextInt(spread) : output.min();
            }
            if (count <= 0) {
                continue;
            }
            ItemStack stack = new ItemStack(item, count);
            if (keepAll || vat.filter().test(ItemKey.of(stack))) {
                pass.drop(stack);
            } else {
                pass.discarded(count);
            }
        }
    }
}
