package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.research.CultureCredit;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
// PLATFORM-LEAK: NeoForge's transfer transaction: nutrient out and loot in commit together (root CLAUDE.md: transfers).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * A lab's rolls: one task in Farms' task group that rolls the lab's specimens in one batched pass. Each specimen has
 * its own cycle, set by its mob's danger class ({@code rolls.cycleTicksI} to {@code V}) and kept on its vat
 * ({@link GelVat#nextRoll()}, saved with the vat, so a reload goes on mid-cycle); a pass rolls every specimen that is
 * due and sleeps until the next one is. A specimen above the class the hub's medium allows ({@link ClassGate}) does not
 * roll, nor does one whose class its vat's team has not researched ({@link GelVat#refreshResearch}, asked once per vat
 * and pass): that vat is left out of the pass and waits for the research, with no timer. Each rolled specimen pays
 * {@link RollCost} from the hub's tank and MU store, then succeeds with the chance of its generation and class
 * ({@link SuccessCurve}); a failed cycle pays too and drops nothing. A success earns the vat's owner research points
 * and counts towards the Mobs tab's milestones, once per vat and pass whatever its batch ({@link CultureCredit}). A
 * success rolls the mob's loot table once per kill (one, or the vat's batch upgrade's kills, which the cycle pays for
 * and which count as one slice of the task group's budget), as a kill by a generic damage source with no killer, in its
 * drop tiers ({@link DropTiers}: common drops as if a player killed the mob, conditional drops never, player-kill drops
 * only at the vat's player-kill card chance; no looting, and XP only with the server limit below), with the
 * virtual-kill fallback for drops added in code ({@link VirtualKills}), and every drop the vat's filter passes goes
 * into the hub's output buffer as stacks (the others are discarded; the cost stays the same). The success rolls use a
 * random seeded from the world seed, the hub's position and the pass's game time, so the same pass rolls the same. The
 * nutrient comes out in a transaction, the MU right after its commit from a store checked before; only then the
 * specimens roll and their drops go in. What does not fit waits in the hub's roll overflow (saved with the hub), so no
 * drop is lost. A lab short of nutrient or MU rolls the due specimens it can pay, in order, and the others wait for
 * their next cycle.
 * <p>
 * Each cycle runs at the rate its vat's {@link dev.silencebound.maxtech.farms.vat.RateMode} gives when the cycle starts
 * ({@link GelVat#updateBoost}, from the hub tank's fill at that pass, so a tank change never wakes the lab) and pays
 * that rate at its end: a boosted cycle is shorter and takes more nutrient ({@link CycleNumbers}). The vat's speed
 * upgrade and the specimen's Growth shorten the cycle, its Strength lowers the cost.
 * <p>
 * Nothing runs between passes: the task sleeps on a timer until the next specimen is due. Without a hub or without
 * specimens it waits for an event (a vat or the hub joining, a specimen put in) with no timer. A full output, or drops
 * waiting in the roll overflow, pause the lab: it does not roll at all and waits for the output to change (an
 * extraction), never polling; the overflow goes into the output before the next roll. The hub keeps the game time of
 * the lab's next pass ({@link LabHubBlockEntity#nextRoll()}). Server thread only.
 * <p>
 * Server limits (Farms PRD 9; all off by default, read once per pass): a lab rolls only its first
 * {@code limits.maxVatsPerLab} vats; no cycle is shorter than {@code limits.minCycleSeconds}; a success's kills are
 * scaled by {@code limits.yieldMultiplier} ({@link CycleNumbers#yieldBasisPoints}), the cost unchanged;
 * {@code limits.xpDrops} stores each kill's vanilla experience in the hub, and {@code limits.playerKillDrops} off turns
 * the player-kill upgrades off.
 */
public final class LabRolls extends ScheduledTask {
    private final LabNetwork lab;
    private final ServerLevel level;
    private final ObjectArrayList<GelVat> rolling = new ObjectArrayList<>();
    /** The specimens of {@link #rolling} whose cycle has ended. */
    private final ObjectArrayList<GelVat> due = new ObjectArrayList<>();
    /** The specimens of {@link #due} the pass pays for. */
    private final ObjectArrayList<GelVat> paid = new ObjectArrayList<>();
    private final RandomSource random = new XoroshiroRandomSource(0);
    private final ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
    private final Consumer<ItemStack> collect = loot::add;
    /** The pass's drops merged into full stacks, so the output is searched once per stack, not once per drop. */
    private final ObjectArrayList<ItemStack> merged = new ObjectArrayList<>();
    /** The stacks of {@link #merged} that are not full yet, while {@link #mergeLoot} runs. */
    private final ObjectArrayList<ItemStack> open = new ObjectArrayList<>();
    /** The research points and counters the pass's successful cycles earn their vats' owners. */
    private final CultureCredit credit = new CultureCredit();
    /** Auto's thresholds, read once per pass. */
    private int boostAbove;
    private int normalBelow;
    /** When the pass kills mobs virtually, read once per pass. */
    private VirtualKills.Mode virtualKills = VirtualKills.Mode.OFF;
    /** The server limits, read once per pass. */
    private int maxVats;
    private int floorTicks;
    private long baseYield = CycleNumbers.CERTAIN_YIELD;
    private double yieldMultiplier = 1.0;
    private boolean xpDrops;
    private boolean playerKillDrops = true;
    /** Experience the pass's kills give. */
    private long xp;
    private long xpAwarded;
    private long slicesSpent;
    private boolean paused;
    /** What the vats' looks last showed of the lab: hub, pause and medium bits; -1 before. */
    private int lookState = -1;
    /** Set while the task runs, so its own output changes do not wake it. */
    private boolean working;
    private long runs;
    private long rolled;
    private long succeeded;
    private long discarded;

    LabRolls(LabNetwork lab, ServerLevel level) {
        super(TaskPriority.BACKGROUND);
        this.lab = lab;
        this.level = level;
    }

    /** Whether a full output keeps the lab from rolling until something is taken out. */
    public boolean isPaused() {
        return paused;
    }

    /** Runs of the task so far, for tests: a sleeping lab adds none. */
    @VisibleForTesting
    public long runs() {
        return runs;
    }

    /** Specimen cycles paid so far, failed ones included, for tests. */
    @VisibleForTesting
    public long rolled() {
        return rolled;
    }

    /** Specimen cycles that succeeded and rolled loot so far, for tests. */
    @VisibleForTesting
    public long succeeded() {
        return succeeded;
    }

    /** Items the vats' drop filters discarded so far, for tests. */
    @VisibleForTesting
    public long discarded() {
        return discarded;
    }

    /** Task slices the lab's passes charged their group beyond one run each, for tests. */
    @VisibleForTesting
    public long slicesSpent() {
        return slicesSpent;
    }

    /** Experience the lab's kills gave so far, for tests. */
    @VisibleForTesting
    public long xpAwarded() {
        return xpAwarded;
    }

    /**
     * Runs the task once now, outside its group's pass, as the scheduler would at {@code gameTime}; for perf tests that
     * time one batched pass. Returns what the run returned, or {@link #DONE} when the task is in no group.
     */
    @VisibleForTesting
    public int runNow(long gameTime) {
        TaskGroup current = group();
        return current == null ? DONE : run(current, gameTime);
    }

    /** Sets the next roll of every vat of the lab to {@code gameTime}; for tests that time or repeat one pass. */
    @VisibleForTesting
    public void setNextRolls(long gameTime) {
        ObjectArrayList<GelVat> vats = lab.vats();
        for (int i = 0; i < vats.size(); i++) {
            vats.get(i).setNextRoll(gameTime);
        }
    }

    /** The hub's output changed: room may have opened for a paused lab. */
    void outputChanged() {
        if (paused && !working) {
            wake();
        }
    }

    /** The specimens, the hub or the vats changed: look again (a running cycle keeps its time). */
    void changed() {
        if (!working) {
            wake();
        }
    }

    @Override
    protected int run(TaskGroup group, long gameTime) {
        runs++;
        working = true;
        try {
            if (!lab.isAlive()) {
                return DONE;
            }
            readLimits();
            LabHubBlockEntity hub = lab.hub().orElse(null);
            if (hub == null || !collectSpecimens()) {
                paused = false;
                if (hub != null) {
                    hub.setNextRoll(-1);
                }
                return WAIT;
            }
            if (hub.storage().hasRollOverflow() && !hub.storage().flushRollOverflow()) {
                // Drops of an earlier pass still wait for room: no roll until they are all in the output.
                paused = true;
                return WAIT;
            }
            paused = false;
            boostAbove = FarmsServerConfig.ratesAutoBoostAbovePercent();
            normalBelow = FarmsServerConfig.ratesAutoNormalBelowPercent();
            long earliest = collectDue(gameTime, fillPercent(hub));
            if (due.isEmpty()) {
                hub.setNextRoll(earliest);
                return sleep(earliest, gameTime);
            }
            if (outputFull(hub.storage().slots())) {
                paused = true;
                return WAIT;
            }
            rollBatch(hub, group, gameTime);
            int fill = fillPercent(hub);
            for (int i = 0; i < due.size(); i++) {
                GelVat vat = due.get(i);
                // Each cycle runs and pays at the rate chosen when it starts, from the tank as this pass left it.
                vat.updateBoost(fill, boostAbove, normalBelow);
                int cycle = cycleOf(vat);
                // The cadence follows the schedule, so a run the scheduler deferred a tick does not shift later
                // cycles; after a pause the next cycle counts from now.
                long following = vat.nextRoll() + cycle;
                long next = following > gameTime ? following : gameTime + cycle;
                vat.setNextRoll(next);
                // Sends the panel only when the cycle's phase or length changed, not each cycle.
                vat.refreshLook();
                earliest = Math.min(earliest, next);
            }
            hub.setNextRoll(earliest);
            // Drops that did not fit wait in the hub's roll overflow; the lab pauses until they are in.
            paused = hub.storage().hasRollOverflow();
            return paused ? WAIT : sleep(earliest, gameTime);
        } finally {
            rolling.clear();
            due.clear();
            paid.clear();
            loot.clear();
            merged.clear();
            open.clear();
            credit.endPass();
            xp = 0;
            working = false;
            showLooks();
        }
    }

    /**
     * Has the vats' cages show their state again when what every vat's state depends on changed in this run: the hub,
     * the pause and whether the hub holds a medium. A vat's own changes show themselves.
     */
    private void showLooks() {
        if (!lab.isAlive()) {
            return;
        }
        LabHubBlockEntity hub = lab.hub().orElse(null);
        int state = hub == null
                ? 0
                : 1 | (paused ? 2 : 0)
                        | (hub.storage().tank().amount() > 0 && hub.storage().mediumTier().isPresent() ? 4 : 0);
        if (state == lookState) {
            return;
        }
        lookState = state;
        ObjectArrayList<GelVat> vats = lab.vats();
        for (int i = 0; i < vats.size(); i++) {
            vats.get(i).refreshLook();
        }
    }

    /** Reads the server limits for this pass. */
    private void readLimits() {
        maxVats = FarmsServerConfig.limitsMaxVatsPerLab();
        floorTicks = FarmsServerConfig.limitsMinCycleTicks();
        yieldMultiplier = FarmsServerConfig.limitsYieldMultiplier();
        baseYield = CycleNumbers.yieldBasisPoints(yieldMultiplier);
        xpDrops = FarmsServerConfig.limitsXpDrops();
        playerKillDrops = FarmsServerConfig.limitsPlayerKillDrops();
    }

    /**
     * Fills {@link #rolling} with the lab's vats, the first {@code limits.maxVatsPerLab} of them, that hold a mob that
     * can be rolled and whose class is researched; whether there is any.
     */
    private boolean collectSpecimens() {
        ObjectArrayList<GelVat> vats = lab.vats();
        int count = maxVats > 0 ? Math.min(maxVats, vats.size()) : vats.size();
        for (int i = 0; i < count; i++) {
            GelVat vat = vats.get(i);
            Entity mob = vat.isAlive() ? vat.rollEntity(level) : null;
            // A specimen whose class the vat's team has not researched does not roll: its vat waits for the research.
            // Nor does one whose cage is not its size: the vat looks again when the cage or its slots change.
            if (mob != null && DangerClasses.classOf(mob.getType()) != null && vat.fits()
                    && vat.refreshResearch(level)) {
                rolling.add(vat);
            }
        }
        return !rolling.isEmpty();
    }

    /**
     * Fills {@link #due} with the specimens of {@link #rolling} whose cycle has ended, starting a cycle for each
     * specimen without one (or with one longer than its class's, after a config change); returns the earliest next roll
     * of the others, {@link Long#MAX_VALUE} for none.
     */
    private long collectDue(long gameTime, int fill) {
        long earliest = Long.MAX_VALUE;
        for (int i = 0; i < rolling.size(); i++) {
            GelVat vat = rolling.get(i);
            long next = vat.nextRoll();
            if (next < 0) {
                vat.updateBoost(fill, boostAbove, normalBelow);
            }
            int cycle = cycleOf(vat);
            if (next < 0 || next > gameTime + cycle) {
                next = gameTime + cycle;
                vat.setNextRoll(next);
                vat.refreshLook();
            }
            if (next <= gameTime) {
                due.add(vat);
            } else {
                earliest = Math.min(earliest, next);
            }
        }
        return earliest;
    }

    /** Ticks to sleep until {@code earliest}: at least one, {@link #WAIT} without a next roll. */
    private static int sleep(long earliest, long gameTime) {
        if (earliest == Long.MAX_VALUE) {
            return WAIT;
        }
        return (int) Math.clamp(earliest - gameTime, 1, Integer.MAX_VALUE);
    }

    /** The danger class of {@code vat}'s mob, or null when it has none it can be rolled as (empty, gone, a boss). */
    private @Nullable DangerClass dangerOf(GelVat vat) {
        Entity mob = vat.rollEntity(level);
        return mob == null ? null : DangerClasses.classOf(mob.getType());
    }

    /**
     * The cycle of {@code vat}'s specimen at its current rate, in ticks; a specimen without a class gets class I's.
     */
    private int cycleOf(GelVat vat) {
        DangerClass danger = dangerOf(vat);
        return CycleNumbers.cycleTicks(danger == null ? DangerClass.I : danger, vat.isBoosting(), vat.speedPercent(),
                vat.growth(), floorTicks);
    }

    /** The hub tank's fill in percent, which Auto reads; any fluid counts, as the tank holds only media. */
    private static int fillPercent(LabHubBlockEntity hub) {
        FluidTank tank = hub.storage().tank();
        return CycleNumbers.fillPercent(tank.amount(), tank.capacity());
    }

    /** The seed of the success rolls of a pass at {@code gameTime} of the lab whose hub is at {@code hubPos}. */
    @VisibleForTesting
    public static long passSeed(long worldSeed, long hubPos, long gameTime) {
        return worldSeed ^ hubPos * 0x9E3779B97F4A7C15L ^ gameTime * 0xBF58476D1CE4E5B9L;
    }

    /** Whether every output slot is full (or unknown), so no drop can go anywhere. */
    private static boolean outputFull(ItemSlots slots) {
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            ItemStack stack = slots.stack(slot);
            if (!slots.unknown(slot) && (stack.isEmpty() || stack.getCount() < stack.getMaxStackSize())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Pays for the due specimens the lab can afford and allows, then rolls each one's success and the loot of those
     * that succeed into the hub's output; drops that do not fit go to the hub's roll overflow, never lost. Nothing
     * happens when the lab can pay for none.
     */
    private void rollBatch(LabHubBlockEntity hub, TaskGroup group, long gameTime) {
        FluidTank tank = hub.storage().tank();
        FluidKey medium = tank.resource().filter(key -> key.fluid().is(NutrientTags.MEDIA)).orElse(null);
        long nutrient = medium == null ? 0 : tank.amount();
        long mu = hub.energy().stored();
        // The pass's config, read once; the same math as CycleNumbers' public numbers, which the screen shows.
        long nutrientPerKill = FarmsServerConfig.rollsNutrientPerRoll();
        long muPerKill = FarmsServerConfig.rollsMuPerRoll();
        int boostNutrient = FarmsServerConfig.ratesBoostNutrientPercent();
        int strengthAtTen = FarmsServerConfig.traitsStrengthPercentAt10();
        // Without a medium nothing runs; the tier sets the highest class that does.
        DangerClass allowed = ClassGate.maxClass(hub.storage().mediumTier().orElse(null));
        if (medium == null || allowed == null) {
            return;
        }
        long nutrientCost = 0;
        long muCost = 0;
        for (int i = 0; i < due.size(); i++) {
            GelVat vat = due.get(i);
            DangerClass danger = dangerOf(vat);
            if (danger == null || danger.isAbove(allowed)) {
                continue;
            }
            int classPercent = FarmsServerConfig.rollsCostPercent(danger);
            int kills = vat.kills();
            int strength = CycleNumbers.traitPercent(vat.strength(), strengthAtTen);
            long nutrientEach = CycleNumbers.cost(nutrientPerKill, kills, classPercent,
                    vat.isBoosting() ? boostNutrient : 100, strength);
            long muEach = CycleNumbers.cost(muPerKill, kills, classPercent, 100, strength);
            if (RollCost.fits(nutrientCost, nutrientEach, nutrient) && RollCost.fits(muCost, muEach, mu)) {
                paid.add(vat);
                nutrientCost += nutrientEach;
                muCost += muEach;
            }
        }
        if (paid.isEmpty()) {
            return;
        }
        // A vat's batch kills are one slice: they roll in this pass, however many there are.
        // The yield limits multiply a vat's rolls: each whole multiple above one is another slice.
        int slices = baseYield <= CycleNumbers.CERTAIN_YIELD ? paid.size() : slices();
        group.spendOps(slices);
        slicesSpent += slices;
        if (hub.energy().stored() < muCost) {
            return;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            if (nutrientCost > 0 && !HubHandlers.extractExactly(tank, medium, nutrientCost, transaction)) {
                return;
            }
            transaction.commit();
        }
        hub.useEnergy(muCost);
        // Paid: only now the specimens roll, so a pass that could not pay never rolls.
        random.setSeed(passSeed(level.getSeed(), hub.getBlockPos().asLong(), gameTime));
        SuccessCurve curve = FarmsServerConfig.successCurve();
        virtualKills = FarmsServerConfig.dropsVirtualKills();
        int maxPercent = FarmsServerConfig.successMaxPercent();
        for (int i = 0; i < paid.size(); i++) {
            GelVat vat = paid.get(i);
            DangerClass danger = dangerOf(vat);
            Specimen specimen = SpecimenItem.data(vat.specimen());
            if (danger == null || specimen == null) {
                continue;
            }
            int chance = curve.chance(specimen.generation(), danger, FarmsServerConfig.successStart(danger),
                    maxPercent);
            if (random.nextInt(SuccessCurve.CERTAIN) < chance) {
                roll(vat);
                succeeded++;
                Entity mob = vat.rollEntity(level);
                if (mob != null) {
                    credit.cycle(level.getServer(), vat.ownerRecord(), mob.getType(), danger);
                }
            }
        }
        mergeLoot();
        for (int i = 0; i < merged.size(); i++) {
            hub.storage().insertRollDrop(merged.get(i));
        }
        if (xp > 0) {
            xpAwarded += xp;
            hub.addXp(xp);
        }
        rolled += paid.size();
    }

    /** Fills {@link #merged} with {@link #loot}, same items and components stacked up to their max size. */
    private void mergeLoot() {
        for (int i = 0; i < loot.size(); i++) {
            ItemStack drop = loot.get(i);
            int left = drop.getCount();
            // Only the stacks with room are searched: at most one per item, so a batch's many drops stay cheap.
            for (int j = 0; j < open.size() && left > 0; j++) {
                ItemStack into = open.get(j);
                if (ItemStack.isSameItemSameComponents(into, drop)) {
                    int max = into.getMaxStackSize();
                    int moved = Math.min(max - into.getCount(), left);
                    into.grow(moved);
                    left -= moved;
                    if (into.getCount() >= max) {
                        open.set(j, open.top());
                        open.pop();
                        j--;
                    }
                }
            }
            while (left > 0) {
                int max = drop.getMaxStackSize();
                int count = Math.min(left, max);
                ItemStack stack = drop.copyWithCount(count);
                merged.add(stack);
                left -= count;
                if (count < max) {
                    open.add(stack);
                }
            }
        }
        open.clear();
    }

    /** Task slices of the paid vats under the yield limits: one per vat and one per whole multiple above one. */
    private int slices() {
        long slices = (long) paid.size()
                * Math.max(1, (baseYield + CycleNumbers.CERTAIN_YIELD - 1) / CycleNumbers.CERTAIN_YIELD);
        return (int) Math.min(slices, Integer.MAX_VALUE);
    }

    /**
     * Rolls {@code vat}'s mob loot table once per kill of its batch upgrade into {@link #loot}, in its drop tiers
     * ({@link DropTiers}: common drops as if a player killed the mob, conditional ones never, player-kill ones at the
     * vat's card chance), adds the virtual kills {@link #virtualKills} asks for, and keeps only the drops its filter
     * passes; the others are discarded, as the player chose (PRD 9).
     */
    private void roll(GelVat vat) {
        Entity mob = vat.rollEntity(level);
        ResourceKey<LootTable> key = mob == null
                ? null
                : (mob instanceof LivingEntity living ? living.getLootTable() : null);
        if (mob == null || key == null) {
            return;
        }
        // A missing table is LootTable.EMPTY, which rolls nothing.
        DropTiers.Tables tiers = DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key));
        int kills = CycleNumbers.scaledKills(vat.kills(), baseYield, random);
        if (kills <= 0) {
            return;
        }
        if (xpDrops && vat.storesXp() && mob instanceof LivingEntity living) {
            xp += (long) Math.max(0, living.getExperienceReward(level, null)) * kills;
        }
        LootTable table = tiers.table(level, playerKillDrops ? vat.playerKillPercent() : 0);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob)
                .withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        int first = loot.size();
        for (int kill = 0; kill < kills; kill++) {
            table.getRandomItems(params, collect);
        }
        if (virtualKills == VirtualKills.Mode.EVERY_ROLL
                || (virtualKills == VirtualKills.Mode.EMPTY_TABLES && tiers.isEmpty())) {
            VirtualKills.kill(level, mob.getType(), mob.position(), kills, virtualKills == VirtualKills.Mode.EVERY_ROLL,
                    collect);
        }
        if (vat.keepsEveryDrop()) {
            return;
        }
        SlotFilter<ItemKey> filter = vat.filter();
        int kept = first;
        for (int i = first; i < loot.size(); i++) {
            ItemStack drop = loot.get(i);
            // Loot functions can leave a stack at 0 (a cow's leather); it is nothing, so it is neither kept nor
            // counted.
            if (drop.isEmpty()) {
                continue;
            }
            if (filter.test(ItemKey.of(drop))) {
                loot.set(kept++, drop);
            } else {
                discarded += drop.getCount();
            }
        }
        loot.size(kept);
    }
}
