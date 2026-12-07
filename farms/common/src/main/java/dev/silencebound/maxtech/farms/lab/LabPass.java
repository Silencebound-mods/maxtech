package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.research.CultureCredit;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.jspecify.annotations.Nullable;

/**
 * What a lab's batched pass ({@link LabRolls}) hands its specimens ({@link LabSpecimen}): the config it read once for
 * the pass, the hub's medium, the seeded random and where drops go. One per lab, reused every pass, so a pass allocates
 * nothing for it. Server thread only.
 */
public final class LabPass {
    final ServerLevel level;
    final RandomSource random = new XoroshiroRandomSource(0);
    /** The pass's drops, before they are merged into stacks. */
    final ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
    final Consumer<ItemStack> collect = loot::add;
    /** The research points and counters the pass's successful cycles earn their owners. */
    final CultureCredit credit = new CultureCredit();
    /** The server limits, read once per pass. */
    int floorTicks;
    long baseYield = CycleNumbers.CERTAIN_YIELD;
    boolean xpDrops;
    boolean playerKillDrops = true;
    /** The roll prices, read once per pass. */
    long nutrientPerKill;
    long muPerKill;
    int boostNutrient;
    int strengthAtTen;
    /** The hub's medium tier and the highest danger class it allows; null without a medium. */
    @Nullable
    MediumTier medium;
    @Nullable
    DangerClass maxClass;
    /** The success and drop config, read once a pass has paid. */
    @Nullable
    SuccessCurve curve;
    int maxPercent;
    VirtualKills.Mode virtualKills = VirtualKills.Mode.OFF;
    /** The last {@link #quote}. */
    long quotedNutrient;
    long quotedMu;
    /** Experience the pass's kills give. */
    long xp;
    /** Items the specimens' drop filters discarded, over every pass. */
    long discarded;

    LabPass(ServerLevel level) {
        this.level = level;
    }

    /** The lab's level. */
    public ServerLevel level() {
        return level;
    }

    /** The shortest cycle the server allows, in ticks; 0 for no floor. */
    public int floorTicks() {
        return floorTicks;
    }

    /** The price of one cycle of the specimen being quoted: {@code nutrient} mB of medium and {@code mu} MU. */
    public void quote(long nutrient, long mu) {
        quotedNutrient = nutrient;
        quotedMu = mu;
    }

    /** Adds a drop of a successful cycle; the pass merges the drops into stacks and puts them into the hub. */
    public void drop(ItemStack stack) {
        loot.add(stack);
    }

    /** Clears what one pass left; the counters over every pass stay. */
    void endPass() {
        loot.clear();
        credit.endPass();
        xp = 0;
    }
}
