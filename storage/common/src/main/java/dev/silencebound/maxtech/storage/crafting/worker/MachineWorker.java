package dev.silencebound.maxtech.storage.crafting.worker;

import java.util.List;
import java.util.ArrayList;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * An interface's craft role on one side (recipe book PR 5): a {@link Worker} for the machine on that side, running
 * Recipe Book recipes through the shared {@link MachineRun}. The interface block has one per side, the part one for the
 * block it faces; only the sides that face a machine are registered with the network.
 *
 * <p>
 * It runs a machine worker type when the type names the faced block, a recipe type that block is known to run, or the
 * interface's group label (its device label, case-insensitively). Its blocking mode comes from the interface. Its
 * status (idle, busy, stuck) is worked out after every change it sees and pushed to the network's
 * {@code NetworkRecipes} when it moves, never polled; a status that frees it wakes the jobs waiting for a worker.
 *
 * <p>
 * Stuck for a full machine (inputs it does not work off, or a refused batch) is checked again after a wait that doubles
 * up to {@link MachineRun#MAX_LEFTOVER_TICKS}: no event says that a machine used up its inputs. The wait ends with the
 * next accepted batch. Never ticks; server thread.
 */
public final class MachineWorker implements WorkerPlace {
    /**
     * Batches a worker loses in a row (its machine broke, or took the inputs and gave nothing back) before it is stuck
     * with {@link StuckReason#MACHINE_LOST}; each loss is sent to the group again (owner decision 2026-12-02).
     */
    public static final int MAX_LOST = 3;
    private final NetworkDevice device;
    private final DeviceLink link;
    private final Direction side;
    private final Supplier<BlockingMode> mode;
    private final Runnable saved;
    private final BooleanSupplier researched;
    private final MachineRun run;
    private @Nullable ServerLevel level;
    /** The block on the side as last seen, whatever it is; null before the first look. */
    private @Nullable Block seen;
    /** A handler of the side changed (the machine was replaced, or its chunk loaded): the next task run looks again. */
    private boolean relook;
    /** The block faced as last seen, null while none or not a machine. */
    private @Nullable Block block;
    private @Nullable ResourceLocation blockId;
    /** The status last pushed to the network. */
    private Status shown = Status.IDLE;
    /** {@link BlockingMode#UNTIL_RESULT}: the main output the last batch owes, or null. */
    private @Nullable StoredKey<?> resultKey;
    private long resultOwed;
    /** The network's recipes this worker's result hold is counted in (deliveries look only while one is), or null. */
    private @Nullable NetworkRecipes counted;
    /** Game time a dispatch stuck reason is checked again, and the wait before the next such check. */
    private long retryAt = -1;
    private int stuckDelay;
    /** Batches lost in a row since the last one whose output came back, or since the machine changed. */
    private int lostInRow;
    /** The last recipe converted, its pattern and the pattern with the machine's faces filled in. */
    private @Nullable Recipe lastRecipe;
    private @Nullable CraftingPattern lastPattern;
    private @Nullable CraftingPattern lastFilled;

    /**
     * @param pos
     *            the interface's block position (a part's cable)
     * @param side
     *            the side the machine is on
     * @param mode
     *            the interface's blocking mode
     * @param saved
     *            marks the interface for saving
     * @param researched
     *            whether the owner's team still has the Interface research; asked on every dispatch, so a revoked
     *            research drops the worker
     */
    public MachineWorker(NetworkDevice device, Supplier<BlockPos> pos, Direction side, Supplier<BlockingMode> mode,
            Runnable saved, BooleanSupplier researched) {
        this.device = device;
        this.link = device.deviceLink();
        this.side = side;
        this.mode = mode;
        this.saved = saved;
        this.researched = researched;
        this.run = new MachineRun(device, pos, () -> side, new RunHost());
    }

    /** Starts work in {@code level}: schedules the run's task, whose first run looks at the machine. */
    public void start(ServerLevel level) {
        this.level = level;
        run.start(level);
    }

    /** The side the machine is on. */
    public Direction side() {
        return side;
    }

    /** The shared push and pull; tests read it. */
    public MachineRun run() {
        return run;
    }

    /** The block faced as last seen, or null while it is no machine. */
    public @Nullable Block block() {
        return block;
    }

    /** The block on the side as last seen, machine or not, for auto-detection; null before the first look. */
    public @Nullable Block faced() {
        return seen;
    }

    /** Whether the side faces a machine, as last seen. */
    public boolean active() {
        return block != null;
    }

    /**
     * Looks at the side again (a neighbour changed): returns whether the side's machine came, went or changed. A block
     * in an unloaded chunk keeps the last answer. One block state read when nothing changed.
     */
    public boolean look() {
        ServerLevel current = level;
        if (current == null) {
            return false;
        }
        BlockPos target = run.target();
        if (!current.isLoaded(target)) {
            return false;
        }
        BlockState state = current.getBlockState(target);
        Block now = state.getBlock();
        if (Objects.equals(now, seen)) {
            return false;
        }
        seen = now;
        // A new block gets a fresh claim check before its handlers are asked for.
        run.access().targetChanged();
        Block next = machine(current, target, state) ? now : null;
        if (Objects.equals(next, block)) {
            return false;
        }
        block = next;
        blockId = next == null ? null : BuiltInRegistries.BLOCK.getKey(next);
        lastRecipe = null;
        lastPattern = null;
        lastFilled = null;
        if (next == null && (run.inFlight() > 0 || !run.idle())) {
            // The machine is gone with what it held: its jobs send the batches again.
            run.clearPending();
        }
        if (next != null) {
            // Another machine: what the last one lost says nothing about it.
            lostInRow = 0;
            if (run.dispatchStuck() == StuckReason.MACHINE_LOST) {
                run.setDispatchStuck(null);
            }
        }
        run.access().targetChanged();
        statusUpdate();
        return true;
    }

    /**
     * Whether the block at {@code target} is a machine: not air, not part of a storage network, and it has an item,
     * fluid or other kind's handler (a chemical tank) on the face touching the interface, as a pattern provider took
     * any of them.
     */
    private boolean machine(ServerLevel current, BlockPos target, BlockState state) {
        if (state.isAir() || current.getBlockEntity(target) instanceof NetworkDevice
                || state.getBlock() instanceof ConduitBlock) {
            return false;
        }
        return run.items(run.deviceFace()) != null || run.fluids(run.deviceFace()) != null
                || run.anyOtherKind(run.deviceFace());
    }

    @Override
    public boolean runs(WorkerType type) {
        ResourceLocation id = blockId;
        if (id == null || !(type instanceof WorkerType.Machine machine)) {
            return false;
        }
        return switch (machine.target()) {
            case WorkerType.Target.Block wanted -> wanted.id().equals(id);
            case WorkerType.Target.RecipeType wanted -> runsRecipeType(id, wanted.id());
            case WorkerType.Target.Group group -> {
                String label = device.deviceLink().label().text();
                yield !label.isEmpty() && label.equalsIgnoreCase(group.label());
            }
        };
    }

    @Override
    public List<WorkerType> offers() {
        List<WorkerType> types = new ArrayList<>(2);
        ResourceLocation id = blockId;
        if (id != null) {
            types.add(new WorkerType.Machine(new WorkerType.Target.Block(id)));
        }
        WorkerPlace.groupLabel(device.deviceLink().label().text())
                .ifPresent(label -> types.add(new WorkerType.Machine(new WorkerType.Target.Group(label))));
        return types;
    }

    /** Whether the faced block runs recipes of {@code type}, as auto-detection's table knows it. */
    static boolean runsRecipeType(@Nullable ResourceLocation machine, ResourceLocation type) {
        return WorkerRecipeTypes.runs(machine, type);
    }

    @Override
    public Status status() {
        if (stuck() != null) {
            return Status.STUCK;
        }
        return run.inFlight() > 0 || resultKey != null ? Status.BUSY : Status.IDLE;
    }

    /** The machine worked. */
    @Override
    public BlockPos pos() {
        return run.target();
    }

    /** Why the worker cannot go on, or null: output blocked, a machine without power, a short or refused batch. */
    @Override
    public @Nullable StuckReason stuck() {
        StuckReason output = run.outputStuck();
        if (output != null) {
            return output;
        }
        if (run.shortBatch()) {
            return StuckReason.SHORT_BATCH;
        }
        return run.dispatchStuck();
    }

    @Override
    public int parallel() {
        return 1;
    }

    @Override
    public int inFlight() {
        return run.inFlight();
    }

    /** Batches lost in a row; tests read it. */
    public int lostInRow() {
        return lostInRow;
    }

    /** The wait in ticks before a full machine is checked again; 0 while not stuck as full. Tests read it. */
    public int stuckDelay() {
        return stuckDelay;
    }

    /** The interface's blocking mode. */
    public BlockingMode blocking() {
        return mode.get();
    }

    @Override
    public boolean canAccept(Recipe recipe) {
        if (link.stopped() || recipe.mode() != Recipe.Mode.PROCESSING || !runs(recipe.worker()) || !run.ready()
                || stuck() != null || !researched.getAsBoolean()) {
            return false;
        }
        CraftingPattern filled = filled(recipe);
        if (!run.anyHandler(filled)) {
            return false;
        }
        return switch (mode.get()) {
            case OFF -> true;
            case UNTIL_EMPTY -> !run.holdsInput(filled) || held();
            case FULL_SETS -> run.wholeSets(filled) || held();
            case UNTIL_RESULT -> resultKey == null;
        };
    }

    /**
     * The blocking mode holds the batch. With nothing in flight the machine is not working its inputs off: it is stuck
     * as full until a later check. Returns false.
     */
    private boolean held() {
        if (run.inFlight() == 0) {
            stuckFull();
        }
        return false;
    }

    private void stuckFull() {
        if (run.dispatchStuck() != null) {
            // Already stuck: the wait doubles once per transition into stuck, not on every look.
            return;
        }
        run.setDispatchStuck(StuckReason.MACHINE_FULL);
        ServerLevel current = level;
        int base = Math.max(1, StorageServerConfig.CRAFTING_PROVIDER_PULL_TICKS.getAsInt());
        stuckDelay = stuckDelay == 0 ? base : Math.min(MachineRun.MAX_LEFTOVER_TICKS, stuckDelay * 2);
        retryAt = current == null ? 0 : current.getGameTime() + stuckDelay;
        run.wake();
        statusUpdate();
    }

    @Override
    public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs) {
        ServerLevel current = level;
        if (crafts < 1 || current == null || !canAccept(recipe)) {
            return false;
        }
        CraftingPattern filled = filled(recipe);
        StoredKey<?>[] keys = run.insertAll(filled, crafts, inputs);
        if (keys == null) {
            // Every input had somewhere to go, yet the machine refused some of the batch.
            stuckFull();
            return false;
        }
        CraftingPattern pattern = pattern(recipe);
        if (mode.get() == BlockingMode.UNTIL_RESULT) {
            PatternOutput main = pattern.mainOutput();
            // A main output that is only a chance lets go with the first one that comes.
            setResult(main.key(), main.guaranteed() ? main.amount() * crafts : 1);
        }
        run.pushed(pattern, crafts, current.getGameTime());
        run.expectReturns(filled, crafts, keys);
        stuckDelay = 0;
        retryAt = -1;
        statusUpdate();
        return true;
    }

    // The same recipe object comes back from the job on every dispatch; another one is converted again.
    @SuppressWarnings("ReferenceEquality")
    private CraftingPattern pattern(Recipe recipe) {
        CraftingPattern known = lastPattern;
        if (known == null || lastRecipe != recipe) {
            known = RecipePatterns.of(recipe);
            lastRecipe = recipe;
            lastPattern = known;
            lastFilled = run.fill(known);
        }
        return known;
    }

    private CraftingPattern filled(Recipe recipe) {
        pattern(recipe);
        CraftingPattern filled = lastFilled;
        return filled != null ? filled : pattern(recipe);
    }

    private void setResult(@Nullable StoredKey<?> key, long owed) {
        resultKey = key;
        resultOwed = owed;
        recount();
    }

    /** Its interface joined a network: a result hold read from a save counts there at once. */
    public void joined() {
        recount();
    }

    /** Keeps the network's count of result holds right: counted in the network it is in while it holds. */
    private void recount() {
        NetworkRecipes now = null;
        if (resultKey != null) {
            NetworkState network = link.network();
            now = network == null ? null : network.recipes();
        }
        if (now == counted) {
            return;
        }
        if (counted != null) {
            counted.resultWaiting(-1);
        }
        if (now != null) {
            now.resultWaiting(1);
        }
        counted = now;
    }

    /** Whether this worker's {@link BlockingMode#UNTIL_RESULT} hold waits for {@code key}. */
    public boolean awaitsResult(StoredKey<?> key) {
        StoredKey<?> waiting = resultKey;
        return waiting != null && waiting.equals(key);
    }

    /** {@code amount} of {@code key} entered the network: counts against the result the worker waits for. */
    void resultDelivered(StoredKey<?> key, long amount) {
        if (amount <= 0 || !awaitsResult(key)) {
            return;
        }
        long left = resultOwed - amount;
        if (left <= 0) {
            setResult(null, 0);
        } else {
            resultOwed = left;
        }
        saved.run();
        statusUpdate();
    }

    /** The blocking mode changed: a result hold of the old mode lets go. */
    public void modeChanged() {
        if (resultKey != null && mode.get() != BlockingMode.UNTIL_RESULT) {
            setResult(null, 0);
        }
        if (run.dispatchStuck() != null) {
            run.setDispatchStuck(null);
        }
        statusUpdate();
        wakeHeld();
    }

    /** Works out the status and pushes it to the network when it moved; a status that frees wakes waiting jobs. */
    private void statusUpdate() {
        Status now = status();
        if (now == shown) {
            return;
        }
        Status from = shown;
        shown = now;
        NetworkState network = link.network();
        if (network != null) {
            network.recipes().statusChanged(this, from, now);
            if (now != Status.STUCK) {
                CraftingRuns.wakeHeld(network);
            }
        }
    }

    private void wakeHeld() {
        NetworkState network = link.network();
        if (network != null) {
            CraftingRuns.wakeHeld(network);
        }
    }

    /** The worker is dropped (its interface left or its machine went); what it waits for is let go. */
    public void stopped() {
        if (resultKey != null) {
            setResult(null, 0);
        }
    }

    /** Writes the batches in flight and the result it waits for. */
    public void save(ValueOutput output) {
        run.save(output);
        StoredKey<?> waiting = resultKey;
        if (waiting != null) {
            output.store("lock_result", MachineRun.Expected.CODEC, new MachineRun.Expected(waiting, resultOwed));
        }
    }

    /** Reads what {@link #save} wrote. */
    public void load(ValueInput input) {
        run.load(input);
        MachineRun.Expected result = input.read("lock_result", MachineRun.Expected.CODEC).orElse(null);
        setResult(result == null ? null : result.key(), result == null ? 0 : result.amount());
    }

    /** A delay in ticks or a task code, whichever wants the task back sooner than {@code ticks} from now. */
    private static int sooner(int next, long ticks) {
        int wait = (int) Math.max(2, Math.min(Integer.MAX_VALUE, ticks));
        // IDLE already comes back on Lib's own backoff timer, so it stays; WAIT and DONE have no timer and would
        // never run the retry, so they become the retry wait.
        if (next == StorageTask.WAIT || next == StorageTask.IDLE || next == StorageTask.DONE) {
            return next == StorageTask.IDLE ? next : wait;
        }
        return Math.min(next, wait);
    }

    private final class RunHost implements MachineRun.Host {
        @Override
        public void saved() {
            saved.run();
        }

        @Override
        public void freed() {
            statusUpdate();
            wakeHeld();
        }

        @Override
        public void targetChanged() {
            relook = true;
            run.wake();
        }

        @Override
        public boolean cleared() {
            boolean held = resultKey != null;
            setResult(null, 0);
            return held;
        }

        @Override
        public void lost(int batches) {
            lostInRow += batches;
            if (lostInRow >= MAX_LOST && block != null) {
                // The group's other workers take the retries; this one waits for another machine.
                run.setDispatchStuck(StuckReason.MACHINE_LOST);
                retryAt = -1;
            }
            statusUpdate();
        }

        @Override
        public void batchDone() {
            lostInRow = 0;
        }

        @Override
        public int runTask(MachineRun machine, StorageTransfer transfer, long gameTime) {
            if (relook) {
                relook = false;
                seen = null;
            }
            recount();
            if (look()) {
                // The first run, or one after the machine came or went: the interface registers its workers again.
                link.workersChanged();
            }
            int next = machine.pull(transfer, gameTime);
            if (machine.dispatchStuck() != null && machine.dispatchStuck() != StuckReason.MACHINE_LOST) {
                if (retryAt >= 0 && gameTime >= retryAt) {
                    // Nothing says when a machine used up its inputs: the next dispatch looks again.
                    machine.setDispatchStuck(null);
                    retryAt = -1;
                } else {
                    next = sooner(next, retryAt < 0 ? 1 : retryAt - gameTime);
                }
            }
            statusUpdate();
            return next;
        }
    }
}
