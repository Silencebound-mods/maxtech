package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubHandlers;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
// PLATFORM-LEAK: NeoForge's transfer transaction: nutrient out and loot in commit together (root CLAUDE.md: transfers).
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jetbrains.annotations.VisibleForTesting;

/**
 * A lab's rolls: one task in Farms' task group that rolls every specimen of the lab in one batched pass per cycle
 * ({@code rolls.cycleTicks}). Each specimen rolls its mob's loot table once, as a kill by a generic damage source with
 * no player (so no player-kill drops, looting or XP); the pass takes {@link RollCost} from the hub's tank and MU store
 * and puts every drop into the hub's output buffer as stacks. The nutrient comes out in a transaction, the MU right
 * after its commit from a store checked before; only then the specimens roll and their drops go in. What does not fit
 * waits in the hub's roll overflow (saved with the hub), so no drop is lost. A lab short of nutrient or MU rolls as
 * many specimens as it can pay and tries again next cycle.
 * <p>
 * Nothing runs between cycles: the task sleeps on a timer until the next roll. Without a hub or without specimens it
 * waits for an event (a vat or the hub joining, a specimen put in) with no timer. A full output, or drops waiting in
 * the roll overflow, pause the lab: it does not roll at all and waits for the output to change (an extraction), never
 * polling; the overflow goes into the output before the next roll. The next roll's game time lives on the hub
 * ({@link LabHubBlockEntity#nextRoll()}), so it is saved with the hub and a reload goes on mid-cycle. Server thread
 * only.
 */
public final class LabRolls extends ScheduledTask {
    /** Kills each specimen rolls per cycle; batch upgrades multiply it later (FM2). */
    static final int KILLS_PER_SPECIMEN = 1;

    private final LabNetwork lab;
    private final ServerLevel level;
    private final ObjectArrayList<GelVatBlockEntity> rolling = new ObjectArrayList<>();
    private final ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
    private final Consumer<ItemStack> collect = loot::add;
    /** The pass's drops merged into full stacks, so the output is searched once per stack, not once per drop. */
    private final ObjectArrayList<ItemStack> merged = new ObjectArrayList<>();
    private boolean paused;
    /** Set while the task runs, so its own output changes do not wake it. */
    private boolean working;
    private long runs;
    private long rolled;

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

    /** Specimen rolls so far, for tests. */
    @VisibleForTesting
    public long rolled() {
        return rolled;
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
            int cycle = FarmsServerConfig.rollsCycleTicks();
            long next = hub.nextRoll();
            if (next < 0) {
                hub.setNextRoll(gameTime + cycle);
                return cycle;
            }
            if (gameTime < next) {
                return (int) Math.min(next - gameTime, Integer.MAX_VALUE);
            }
            if (outputFull(hub.storage().slots())) {
                paused = true;
                return WAIT;
            }
            rollBatch(hub, group);
            // The cadence follows the schedule, so a run the scheduler deferred a tick does not shift later cycles;
            // after
            // a pause the next cycle counts from now.
            long following = next + cycle;
            hub.setNextRoll(following > gameTime ? following : gameTime + cycle);
            // Drops that did not fit wait in the hub's roll overflow; the lab pauses until they are in.
            paused = hub.storage().hasRollOverflow();
            return paused ? WAIT : cycle;
        } finally {
            rolling.clear();
            loot.clear();
            merged.clear();
            working = false;
        }
    }

    /** Fills {@link #rolling} with the lab's vats that hold a mob that can be rolled; whether there is any. */
    private boolean collectSpecimens() {
        ObjectArrayList<GelVatBlockEntity> vats = lab.vats();
        for (int i = 0; i < vats.size(); i++) {
            GelVatBlockEntity vat = vats.get(i);
            if (!vat.isRemoved() && vat.rollEntity(level) != null) {
                rolling.add(vat);
            }
        }
        return !rolling.isEmpty();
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
     * Rolls the specimens the lab can pay, takes their cost and puts every drop into the hub's output; drops that do
     * not fit go to the hub's roll overflow, never lost. Nothing happens when the lab can pay for none.
     */
    private void rollBatch(LabHubBlockEntity hub, TaskGroup group) {
        FluidTank tank = hub.storage().tank();
        FluidKey medium = tank.resource().filter(key -> key.fluid().is(NutrientTags.MEDIA)).orElse(null);
        long nutrient = medium == null ? 0 : tank.amount();
        long nutrientPerKill = FarmsServerConfig.rollsNutrientPerRoll();
        long muPerKill = FarmsServerConfig.rollsMuPerRoll();
        int count = RollCost.affordable(rolling.size(), KILLS_PER_SPECIMEN, nutrientPerKill, nutrient, muPerKill,
                hub.energy().stored());
        if (count == 0) {
            return;
        }
        long kills = (long) count * KILLS_PER_SPECIMEN;
        long nutrientCost = RollCost.scaled(nutrientPerKill, kills);
        long muCost = RollCost.scaled(muPerKill, kills);
        group.spendOps(count);
        if (hub.energy().stored() < muCost) {
            return;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            if (nutrientCost > 0
                    && (medium == null || !HubHandlers.extractExactly(tank, medium, nutrientCost, transaction))) {
                return;
            }
            transaction.commit();
        }
        hub.useEnergy(muCost);
        // Paid: only now the specimens roll, so a pass that could not pay never rolls.
        for (int i = 0; i < count; i++) {
            roll(rolling.get(i));
        }
        mergeLoot();
        for (int i = 0; i < merged.size(); i++) {
            hub.storage().insertRollDrop(merged.get(i));
        }
        rolled += count;
    }

    /** Fills {@link #merged} with {@link #loot}, same items and components stacked up to their max size. */
    private void mergeLoot() {
        for (int i = 0; i < loot.size(); i++) {
            ItemStack drop = loot.get(i);
            int left = drop.getCount();
            for (int j = 0; j < merged.size() && left > 0; j++) {
                ItemStack into = merged.get(j);
                int room = into.getMaxStackSize() - into.getCount();
                if (room > 0 && ItemStack.isSameItemSameComponents(into, drop)) {
                    int moved = Math.min(room, left);
                    into.grow(moved);
                    left -= moved;
                }
            }
            if (left > 0) {
                merged.add(drop.copyWithCount(left));
            }
        }
    }

    /** Rolls {@code vat}'s mob loot table once into {@link #loot}. */
    private void roll(GelVatBlockEntity vat) {
        Entity mob = vat.rollEntity(level);
        ResourceKey<LootTable> key = mob == null ? null : mob.getLootTable().orElse(null);
        if (mob == null || key == null) {
            return;
        }
        // A missing table is LootTable.EMPTY, which rolls nothing.
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob)
                .withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        table.getRandomItems(params, collect);
    }
}
