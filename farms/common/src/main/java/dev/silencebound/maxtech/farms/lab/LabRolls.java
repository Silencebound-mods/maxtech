package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
// PLATFORM-LEAK: NeoForge's transfer transaction: nutrient out and loot in commit together (root CLAUDE.md: transfers).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jetbrains.annotations.VisibleForTesting;

/**
 * A lab's rolls: one task in Farms' task group that rolls the lab's specimen blocks ({@link LabSpecimen}, every kind in
 * one list in placement order) in one batched pass. Each specimen has its own cycle, set by its kind (a gel vat's by
 * its mob's danger class, {@link MobRolls}) and kept on its block ({@link LabSpecimen#nextRoll()}, saved with the
 * block, so a reload goes on mid-cycle); a pass rolls every specimen that is due and sleeps until the next one is. A
 * specimen that is not ready ({@link LabSpecimen#readyToRoll}, asked once per specimen and pass; a gel vat's class not
 * researched, say) is left out of the pass and waits for its own change, with no timer; one the hub's medium does not
 * allow ({@link LabSpecimen#quote}) pays nothing. Each rolled specimen pays {@link RollCost} from the hub's tank and MU
 * store, then succeeds with its chance ({@link LabSpecimen#successChance}, from a {@link SuccessCurve}); a failed cycle
 * pays too and drops nothing. A success puts its output into the pass ({@link LabSpecimen#succeed}), and the pass
 * merges every drop into stacks for the hub's output buffer. A gel vat's batch kills count as one slice of the task
 * group's budget. The success rolls use a random seeded from the world seed, the hub's position and the pass's game
 * time, so the same pass rolls the same. The nutrient comes out in a transaction, the MU right after its commit from a
 * store checked before; only then the specimens roll and their drops go in. What does not fit waits in the hub's roll
 * overflow (saved with the hub), so no drop is lost. A lab short of nutrient or MU rolls the due specimens it can pay,
 * in placement order, and the others wait for their next cycle.
 * <p>
 * Each cycle runs at the rate its block's {@link dev.silencebound.maxtech.farms.vat.RateMode} gives when the cycle
 * starts ({@link LabSpecimen#updateBoost}, from the hub tank's fill at that pass, so a tank change never wakes the lab)
 * and pays that rate at its end: a boosted cycle is shorter and takes more nutrient ({@link CycleNumbers}).
 * <p>
 * Nothing runs between passes: the task sleeps on a timer until the next specimen is due. Without a hub or without
 * specimens it waits for an event (a vat or the hub joining, a specimen put in) with no timer. A full output, or drops
 * waiting in the roll overflow, pause the lab: it does not roll at all and waits for the output to change (an
 * extraction), never polling; the overflow goes into the output before the next roll. The hub keeps the game time of
 * the lab's next pass ({@link LabHubBlockEntity#nextRoll()}). Server thread only.
 * <p>
 * Server limits (Farms PRD 9; all off by default, read once per pass): a lab rolls only its first
 * {@code limits.maxVatsPerLab} vats, all kinds together, and its first {@code limits.maxPlotsPerLab} soil rack plots;
 * no cycle is shorter than {@code limits.minCycleSeconds}; a success's kills are scaled by
 * {@code limits.yieldMultiplier} ({@link CycleNumbers#yieldBasisPoints}), the cost unchanged; {@code limits.xpDrops}
 * stores each kill's vanilla experience in the hub, and {@code limits.playerKillDrops} off turns the player-kill
 * upgrades off.
 * <p>
 * Traits (Farms PRD 7.1, owner 2026-12-11): a Frugal specimen's every {@code traits.frugalEvery}-th paid cycle quotes
 * no nutrient, counted on its block ({@link TraitRuns}). A Hardy specimen runs dry when the hub's tank cannot pay its
 * nutrient (empty or too little): it pays MU only and runs at the medium tier it last ran on (saved on its block; one
 * that never ran waits), its cycles at {@code traits.hardySpeedPercent} of the speed. A cycle's speed is set when it
 * starts, from the tank as the pass left it. Gain and Lucky act in each kind's own rolls.
 */
public final class LabRolls extends ScheduledTask {
    private final LabNetwork lab;
    private final ServerLevel level;
    private final ObjectArrayList<LabSpecimen> rolling = new ObjectArrayList<>();
    /** The specimens of {@link #rolling} whose cycle has ended. */
    private final ObjectArrayList<LabSpecimen> due = new ObjectArrayList<>();
    /** The specimens of {@link #due} the pass pays for. */
    private final ObjectArrayList<LabSpecimen> paid = new ObjectArrayList<>();
    /** Whether each of {@link #paid} is a Hardy specimen running dry: no nutrient, at the tier it last ran on. */
    private final BooleanArrayList paidDry = new BooleanArrayList();
    /** What the pass hands its specimens; its loot holds the pass's drops. */
    private final LabPass pass;
    /** The pass's drops merged into full stacks, so the output is searched once per stack, not once per drop. */
    private final ObjectArrayList<ItemStack> merged = new ObjectArrayList<>();
    /** The stacks of {@link #merged} that are not full yet, while {@link #mergeLoot} runs. */
    private final ObjectArrayList<ItemStack> open = new ObjectArrayList<>();
    /** Auto's thresholds, read once per pass. */
    private int boostAbove;
    private int normalBelow;
    /** The server limit on specimens per lab, read once per pass. */
    private int maxVats;
    /** The server limit on soil rack plots per lab, read once per pass. */
    private int maxPlots;
    /** The server limit on stalls per lab, read once per pass. */
    private int maxStalls;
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

    LabRolls(LabNetwork lab, ServerLevel level) {
        super(TaskPriority.BACKGROUND);
        this.lab = lab;
        this.level = level;
        this.pass = new LabPass(level);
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
        return pass.discarded;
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
        ObjectArrayList<LabSpecimen> specimens = lab.specimens();
        for (int i = 0; i < specimens.size(); i++) {
            specimens.get(i).setNextRoll(gameTime);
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
    @SuppressWarnings("ReferenceEquality") // paid holds the same specimen objects as due; identity is the point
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
            readTank(hub);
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
            readTank(hub);
            int fill = fillPercent(hub);
            // The paid vats are a subsequence of the due ones, in order.
            int paidNext = 0;
            for (int i = 0; i < due.size(); i++) {
                LabSpecimen vat = due.get(i);
                boolean rolledNow = paidNext < paid.size() && paid.get(paidNext) == vat;
                if (rolledNow) {
                    paidNext++;
                }
                // A vat that could not roll keeps its run (a pulse is not used up) and tries again next cycle.
                if (rolledNow && !vat.continueCycle()) {
                    vat.setNextRoll(-1);
                    vat.refreshLook();
                    continue;
                }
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
            hub.setNextRoll(earliest == Long.MAX_VALUE ? -1 : earliest);
            // Drops that did not fit wait in the hub's roll overflow; the lab pauses until they are in.
            paused = hub.storage().hasRollOverflow();
            return paused ? WAIT : sleep(earliest, gameTime);
        } finally {
            rolling.clear();
            due.clear();
            paid.clear();
            paidDry.clear();
            merged.clear();
            open.clear();
            pass.endPass();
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
        ObjectArrayList<LabSpecimen> specimens = lab.specimens();
        for (int i = 0; i < specimens.size(); i++) {
            specimens.get(i).refreshLook();
        }
    }

    /** Reads the server limits for this pass. */
    private void readLimits() {
        maxVats = FarmsServerConfig.limitsMaxVatsPerLab();
        maxPlots = FarmsServerConfig.limitsMaxPlotsPerLab();
        maxStalls = FarmsServerConfig.limitsMaxStallsPerLab();
        pass.floorTicks = FarmsServerConfig.limitsMinCycleTicks();
        pass.baseYield = CycleNumbers.yieldBasisPoints(FarmsServerConfig.limitsYieldMultiplier());
        pass.xpDrops = FarmsServerConfig.limitsXpDrops();
        pass.playerKillDrops = FarmsServerConfig.limitsPlayerKillDrops();
        pass.gainAtTen = FarmsServerConfig.traitsGainPercentAt10();
        pass.luckyMultiplier = FarmsServerConfig.traitsLuckyMultiplier();
        pass.frugalEvery = FarmsServerConfig.traitsFrugalEvery();
        pass.hardySpeed = FarmsServerConfig.traitsHardySpeedPercent();
        for (int tier = 1; tier < pass.catalystPercent.length; tier++) {
            pass.catalystPercent[tier] = FarmsServerConfig.boostersCatalystPercent(tier);
        }
        pass.catalystCycles = FarmsServerConfig.boostersCatalystCycles();
        // The prices, which a Hardy specimen's cycle length asks for before the pass pays.
        pass.nutrientPerKill = FarmsServerConfig.rollsNutrientPerRoll();
        pass.muPerKill = FarmsServerConfig.rollsMuPerRoll();
        pass.boostNutrient = FarmsServerConfig.ratesBoostNutrientPercent();
        pass.strengthAtTen = FarmsServerConfig.traitsStrengthPercentAt10();
    }

    /** Reads the hub tank's nutrient and medium tier into the pass, and has the specimens see that tier. */
    private void readTank(LabHubBlockEntity hub) {
        FluidTank tank = hub.storage().tank();
        boolean media = tank.resource().map(key -> key.fluid().is(NutrientTags.MEDIA)).orElse(false);
        pass.hubMedium = media ? hub.storage().mediumTier().orElse(null) : null;
        pass.nutrientLeft = pass.hubMedium == null ? 0 : tank.amount();
        pass.useMedium(pass.hubMedium);
    }

    /**
     * The cycle {@code vat} starts now: its own, or at {@code traits.hardySpeedPercent} of the speed for a Hardy
     * specimen that would run dry ({@link #runsDry}).
     */
    private int cycleOf(LabSpecimen vat) {
        int cycle = vat.cycleTicks(pass);
        if (pass.hardySpeed >= 100 || !runsDry(vat)) {
            return cycle;
        }
        return (int) Math.clamp((long) cycle * 100 / pass.hardySpeed, 1, Integer.MAX_VALUE);
    }

    /**
     * Prices one cycle of {@code vat} at the medium the pass shows ({@link LabSpecimen#quote}), the free cycle of a
     * Frugal specimen at no nutrient; whether it quoted.
     */
    private boolean quote(LabSpecimen vat) {
        if (!vat.quote(pass)) {
            return false;
        }
        if ((vat.traits() & SpecimenTrait.FRUGAL.bit()) != 0 && vat.traitRuns().frugalFree(pass.frugalEvery)) {
            pass.quotedNutrient = 0;
        }
        return true;
    }

    /**
     * Whether {@code vat} is a Hardy specimen that runs dry now: the hub's tank cannot pay its nutrient (empty or too
     * little), and it runs at the tier it last ran on, which allows it (owner 2026-12-11). A medium of another tier is
     * not dry: the specimen waits as any other.
     */
    private boolean runsDry(LabSpecimen vat) {
        if ((vat.traits() & SpecimenTrait.HARDY.bit()) == 0) {
            return false;
        }
        MediumTier last = vat.traitRuns().lastMedium();
        if (last == null) {
            return false;
        }
        if (pass.hubMedium != null) {
            if (!quote(vat)) {
                return false;
            }
            if (pass.quotedNutrient <= pass.nutrientLeft) {
                return false;
            }
        }
        pass.useMedium(last);
        boolean quoted = quote(vat);
        pass.useMedium(pass.hubMedium);
        return quoted;
    }

    /**
     * Fills {@link #rolling} with the lab's specimen blocks that are ready to roll, the first
     * {@code limits.maxVatsPerLab} vats whatever their kind, the first {@code limits.maxPlotsPerLab} soil rack plots
     * and the first {@code limits.maxStallsPerLab} stalls; whether there is any.
     */
    private boolean collectSpecimens() {
        ObjectArrayList<LabSpecimen> specimens = lab.specimens();
        int vats = 0;
        int plots = 0;
        int stalls = 0;
        for (int i = 0; i < specimens.size(); i++) {
            LabSpecimen specimen = specimens.get(i);
            int group = specimen.limitGroup();
            boolean over = group == LabSpecimen.PLOTS
                    ? maxPlots > 0 && plots++ >= maxPlots
                    : group == LabSpecimen.STALLS
                            ? maxStalls > 0 && stalls++ >= maxStalls
                            : maxVats > 0 && vats++ >= maxVats;
            if (over) {
                continue;
            }
            if (specimen.isAlive() && specimen.readyToRoll(pass)) {
                rolling.add(specimen);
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
            LabSpecimen vat = rolling.get(i);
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
        long nutrient = pass.nutrientLeft;
        long mu = hub.energy().stored();
        // Each specimen asks whether the tier allows it; without a medium only Hardy specimens run, dry.
        MediumTier hubMedium = pass.hubMedium;
        long nutrientCost = 0;
        long muCost = 0;
        for (int i = 0; i < due.size(); i++) {
            LabSpecimen vat = due.get(i);
            boolean quoted = hubMedium != null && quote(vat);
            long nutrientEach = pass.quotedNutrient;
            long muEach = pass.quotedMu;
            if (quoted && RollCost.fits(nutrientCost, nutrientEach, nutrient) && RollCost.fits(muCost, muEach, mu)) {
                paid.add(vat);
                paidDry.add(false);
                nutrientCost += nutrientEach;
                muCost += muEach;
                continue;
            }
            // Hardy: the tank cannot pay its nutrient, so it runs on MU alone at the tier it last ran on.
            boolean dry = quoted ? !RollCost.fits(nutrientCost, nutrientEach, nutrient) : hubMedium == null;
            MediumTier last = vat.traitRuns().lastMedium();
            if (!dry || last == null || (vat.traits() & SpecimenTrait.HARDY.bit()) == 0) {
                continue;
            }
            pass.useMedium(last);
            quoted = quote(vat);
            pass.useMedium(hubMedium);
            muEach = pass.quotedMu;
            if (quoted && RollCost.fits(muCost, muEach, mu)) {
                paid.add(vat);
                paidDry.add(true);
                muCost += muEach;
            }
        }
        if (paid.isEmpty()) {
            return;
        }
        // A vat's batch kills are one slice: they roll in this pass, however many there are.
        // The yield limits multiply a vat's rolls: each whole multiple above one is another slice.
        int slices = pass.baseYield <= CycleNumbers.CERTAIN_YIELD ? paid.size() : slices();
        group.spendOps(slices);
        slicesSpent += slices;
        if (hub.energy().stored() < muCost) {
            return;
        }
        if (nutrientCost > 0) {
            try (Transaction transaction = Transaction.openRoot()) {
                if (medium == null || !HubHandlers.extractExactly(tank, medium, nutrientCost, transaction)) {
                    return;
                }
                transaction.commit();
            }
        }
        hub.useEnergy(muCost);
        for (int i = 0; i < paid.size(); i++) {
            LabSpecimen vat = paid.get(i);
            vat.traitRuns().paid(paidDry.getBoolean(i) ? null : hubMedium,
                    (vat.traits() & SpecimenTrait.FRUGAL.bit()) != 0, pass.frugalEvery);
        }
        // Paid: only now the specimens roll, so a pass that could not pay never rolls.
        pass.random.setSeed(passSeed(level.getSeed(), hub.getBlockPos().asLong(), gameTime));
        pass.curve = FarmsServerConfig.successCurve();
        pass.virtualKills = FarmsServerConfig.dropsVirtualKills();
        pass.maxPercent = FarmsServerConfig.successMaxPercent();
        for (int i = 0; i < paid.size(); i++) {
            LabSpecimen vat = paid.get(i);
            boolean dry = paidDry.getBoolean(i);
            if (dry) {
                pass.useMedium(vat.traitRuns().lastMedium());
            }
            int chance = vat.successChance(pass);
            if (chance >= 0 && pass.random.nextInt(SuccessCurve.CERTAIN) < chance) {
                vat.succeed(pass);
                succeeded++;
            }
            if (dry) {
                pass.useMedium(hubMedium);
            }
        }
        mergeLoot();
        for (int i = 0; i < merged.size(); i++) {
            hub.storage().insertRollDrop(merged.get(i));
        }
        if (pass.xp > 0) {
            xpAwarded += pass.xp;
            hub.addXp(pass.xp);
        }
        rolled += paid.size();
    }

    /** Fills {@link #merged} with the pass's loot, same items and components stacked up to their max size. */
    private void mergeLoot() {
        ObjectArrayList<ItemStack> loot = pass.loot;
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
                * Math.max(1, (pass.baseYield + CycleNumbers.CERTAIN_YIELD - 1) / CycleNumbers.CERTAIN_YIELD);
        return (int) Math.min(slices, Integer.MAX_VALUE);
    }
}
