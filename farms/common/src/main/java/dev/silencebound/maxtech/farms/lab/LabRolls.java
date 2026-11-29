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
 * and puts every drop into the hub's output buffer as stacks. Nutrient out and drops in run in one transaction, all or
 * nothing; the MU follows right after the commit, on the same thread, from a store checked inside it. A lab short of
 * nutrient or MU rolls as many specimens as it can pay and tries again next cycle.
 * <p>
 * Nothing runs between cycles: the task sleeps on a timer until the next roll. Without a hub or without specimens it
 * waits for an event (a vat or the hub joining, a specimen put in) with no timer. A full output pauses the lab: it does
 * not roll at all, and the pass that found no room for its drops is dropped with nothing taken; the task then waits for
 * the output to change (an extraction), never polling. The next roll's game time lives on the hub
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
            int cycle = FarmsServerConfig.rollsCycleTicks();
            long next = hub.nextRoll();
            if (next < 0) {
                hub.setNextRoll(gameTime + cycle);
                return cycle;
            }
            if (gameTime < next) {
                return (int) Math.min(next - gameTime, Integer.MAX_VALUE);
            }
            if (outputFull(hub.storage().slots()) || !rollBatch(hub, group)) {
                paused = true;
                return WAIT;
            }
            paused = false;
            hub.setNextRoll(gameTime + cycle);
            return cycle;
        } finally {
            rolling.clear();
            loot.clear();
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
     * Rolls the specimens the lab can pay and moves cost and drops; false when the drops found no room (nothing was
     * taken), true otherwise, also when the lab could pay for none.
     */
    private boolean rollBatch(LabHubBlockEntity hub, TaskGroup group) {
        FluidTank tank = hub.storage().tank();
        FluidKey medium = tank.resource().filter(key -> key.fluid().is(NutrientTags.MEDIA)).orElse(null);
        long nutrient = medium == null ? 0 : tank.amount();
        long nutrientPerKill = FarmsServerConfig.rollsNutrientPerRoll();
        long muPerKill = FarmsServerConfig.rollsMuPerRoll();
        int count = RollCost.affordable(rolling.size(), KILLS_PER_SPECIMEN, nutrientPerKill, nutrient, muPerKill,
                hub.energy().stored());
        if (count == 0) {
            return true;
        }
        for (int i = 0; i < count; i++) {
            roll(rolling.get(i));
        }
        long kills = (long) count * KILLS_PER_SPECIMEN;
        long nutrientCost = RollCost.scaled(nutrientPerKill, kills);
        long muCost = RollCost.scaled(muPerKill, kills);
        group.spendOps(count);
        try (Transaction transaction = Transaction.openRoot()) {
            if (nutrientCost > 0
                    && (medium == null || !HubHandlers.extractExactly(tank, medium, nutrientCost, transaction))) {
                return true;
            }
            if (!HubHandlers.insertAll(hub.storage().slots(), HubStorage.OUTPUT_FIRST, HubStorage.SAMPLER, loot,
                    transaction)) {
                return false;
            }
            if (hub.energy().stored() < muCost) {
                return true;
            }
            transaction.commit();
        }
        hub.useEnergy(muCost);
        rolled += count;
        return true;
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
