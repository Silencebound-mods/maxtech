package dev.silencebound.maxtech.storage.crafting.crafter;

import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import dev.silencebound.maxtech.storage.crafting.worker.BoundedWorker;
import dev.silencebound.maxtech.storage.crafting.worker.MachineRun;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerPlace;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import dev.silencebound.maxtech.storage.port.PortSpeed;
import dev.silencebound.maxtech.storage.research.ResearchGates;
import dev.silencebound.maxtech.storage.world.WorldGate;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
// PLATFORM-LEAK: the run pulls the results from the core's buffer, a NeoForge transfer handler (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

/**
 * The Crafter as a Recipe Book worker (recipe book PR 6): it runs crafting-table, smithing and stonecutting recipes
 * whose worker type is {@link WorkerType.Crafter} without a label, or with its own device label (case-insensitively),
 * so Crafters with one label form a group. A pushed batch is crafted at once by its {@link CrafterCore} into the
 * buffer, paying the network {@code crafting.crafterEnergyPerCraft} MU per craft in the same transaction; the shared
 * {@link MachineRun} then pulls the results into the network and counts them. It takes at most
 * {@code crafting.crafterCraftsAtOnce} crafts until those are in the network, times
 * {@code crafting.crafterSpeedCards.multiplier} once per speed card in its {@link CrafterCards}, so more Crafters or
 * more cards craft more in parallel.
 *
 * <p>
 * It works only while its owner's team has the Interface research, the same gate as the interface's craft role; without
 * it the Crafter registers no worker and wakes when the research completes. Its status is pushed to the network on
 * change, never polled. A recipe that no longer gives its output (a datapack changed it) leaves it stuck until a check
 * after {@link MachineRun#MAX_LEFTOVER_TICKS}. Never ticks; server thread.
 */
public final class CrafterWorker implements BoundedWorker, WorkerPlace {
    private static final String CARDS = "cards";
    private static final String SAVED_AT = "saved_at";
    private static final String SAVED_IN = "saved_in";
    /** {@link #savedAt} when the save named no place. */
    private static final long NOWHERE = Long.MIN_VALUE;

    private final DeviceLink link;
    private final CrafterCore core;
    private final MachineRun run;
    private final CrafterCards cards;
    private final WorldGate gate;
    private final Supplier<BlockPos> pos;
    private @Nullable ServerLevel level;
    /** The status last pushed to the network. */
    private Status shown = Status.IDLE;
    /** Whether the last {@link #available()} answer was yes, so a later no tells the network. */
    private boolean available;
    /** Game time a changed recipe is tried again, or -1. */
    private long retryAt = -1;
    private @Nullable Recipe lastRecipe;
    private @Nullable CraftingPattern lastPattern;
    /** Where the loaded batches were saved (a block position), or {@link #NOWHERE}; see {@link #dropIfMoved}. */
    private long savedAt = NOWHERE;
    /** The dimension the loaded batches were saved in, or null. */
    private @Nullable String savedIn;

    /**
     * @param facing
     *            the side of the Crafter's window; the run works no block
     * @param saved
     *            marks the Crafter for saving
     */
    public CrafterWorker(NetworkDevice device, Supplier<BlockPos> pos, Supplier<Direction> facing, CrafterCore core,
            Runnable saved) {
        this.link = device.deviceLink();
        this.core = core;
        this.pos = pos;
        this.run = new MachineRun(device, pos, facing, new RunHost(saved));
        this.cards = new CrafterCards(() -> {
            saved.run();
            cardsChanged();
        });
        this.gate = new WorldGate(ResearchGates.INTERFACE, device, link::workersChanged);
    }

    /** Starts work in {@code level}: schedules the run's task, which pulls what the buffer holds. */
    public void start(ServerLevel level) {
        this.level = level;
        dropIfMoved(level);
        run.start(level);
        run.wake();
    }

    /** The shared pull; tests read it. */
    public MachineRun run() {
        return run;
    }

    /**
     * Whether the Crafter may work: its owner's team has the Interface research. Without it the Crafter waits for the
     * research; a Crafter that lost it (the research was revoked) tells the network, which drops its worker.
     */
    public boolean available() {
        ServerLevel current = level;
        boolean now = current != null && gate.open(current);
        if (available && !now) {
            available = false;
            link.workersChanged();
        }
        available = now;
        return now;
    }

    @Override
    public boolean runs(WorkerType type) {
        if (!(type instanceof WorkerType.Crafter crafter)) {
            return false;
        }
        if (crafter.label().isEmpty()) {
            return true;
        }
        String label = link.label().text();
        return !label.isEmpty() && label.equalsIgnoreCase(crafter.label().get());
    }

    @Override
    public List<WorkerType> offers() {
        List<WorkerType> types = new ArrayList<>(2);
        types.add(WorkerType.crafter());
        WorkerPlace.groupLabel(link.label().text())
                .ifPresent(label -> types.add(new WorkerType.Crafter(Optional.of(label))));
        return types;
    }

    @Override
    public Status status() {
        if (stuck() != null) {
            return Status.STUCK;
        }
        return run.inFlight() > 0 || !core.isEmpty() ? Status.BUSY : Status.IDLE;
    }

    /** The Crafter's position. */
    @Override
    public BlockPos pos() {
        return pos.get();
    }

    /** Why it cannot go on, or null: storage takes none of its results, or a recipe no longer gives its output. */
    @Override
    public @Nullable StuckReason stuck() {
        StuckReason output = run.outputStuck();
        return output != null ? output : run.dispatchStuck();
    }

    /** {@code crafting.crafterCraftsAtOnce} times the card multiplier once per speed card that counts. */
    @Override
    public int parallel() {
        return (int) PortSpeed.rate(StorageServerConfig.CRAFTING_CRAFTER_CRAFTS_AT_ONCE.getAsInt(), cards.active(),
                StorageServerConfig.CRAFTING_CRAFTER_SPEED_CARD_MULTIPLIER.getAsDouble());
    }

    /** The speed cards; changing a slot saves the Crafter and wakes the jobs that wait for room. */
    public CrafterCards cards() {
        return cards;
    }

    private void cardsChanged() {
        if (level == null) {
            return;
        }
        statusUpdate();
        NetworkState network = link.network();
        if (network != null) {
            CraftingRuns.wakeHeld(network);
        }
    }

    @Override
    public int inFlight() {
        return run.inFlight();
    }

    @Override
    public int room() {
        return Math.max(0, parallel() - run.inFlight());
    }

    @Override
    public boolean canAccept(Recipe recipe) {
        return !link.stopped() && recipe.mode() != Recipe.Mode.PROCESSING && runs(recipe.worker()) && run.ready()
                && stuck() == null && room() > 0 && core.hasRoom() && available();
    }

    @Override
    public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs) {
        ServerLevel current = level;
        NetworkState network = link.network();
        if (crafts < 1 || crafts > room() || current == null || network == null || !canAccept(recipe)) {
            return false;
        }
        CraftingPattern pattern = pattern(recipe);
        // Crafted, paid for and put into the buffer in one transaction, or nothing at all.
        if (!core.craft(current, pattern, crafts, inputs, network, link)) {
            if (core.recipeChanged()) {
                run.setDispatchStuck(StuckReason.RECIPE_CHANGED);
                retryAt = current.getGameTime() + MachineRun.MAX_LEFTOVER_TICKS;
                run.wake();
                statusUpdate();
            }
            return false;
        }
        run.pushed(pattern, crafts, current.getGameTime());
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
        }
        return known;
    }

    /** Works out the status and pushes it to the network when it moved; a status that frees wakes waiting jobs. */
    void statusUpdate() {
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

    /** The Crafter is gone: it no longer waits for research. */
    public void removed() {
        gate.removed();
    }

    /**
     * The Crafter was broken or replaced (never on chunk unload): its batches' results drop with it, so the jobs that
     * sent them count them as lost and send them again (recipe book: lost-batch retry).
     */
    public void broken() {
        if (run.inFlight() > 0) {
            run.clearPending(true);
        }
    }

    /** Writes the crafts in flight with where they are, and the card count. */
    public void save(ValueOutput output) {
        run.save(output);
        if (run.inFlight() > 0) {
            output.putLong(SAVED_AT, pos.get().asLong());
            ServerLevel current = level;
            if (current != null) {
                output.putString(SAVED_IN, current.dimension().location().toString());
            }
        }
        if (cards.held() > 0) {
            output.putInt(CARDS, cards.held());
        }
    }

    /** Reads what {@link #save} wrote, the cards straight into their slots without saving or waking. */
    public void load(ValueInput input) {
        run.load(input);
        cards.fill(Nbt.getIntOr(input, CARDS, 0));
        savedAt = input.getLongOr(SAVED_AT, NOWHERE);
        savedIn = input.getString(SAVED_IN).orElse(null);
    }

    /**
     * Forgets the loaded batches when they were saved at another position or in another dimension: a mover that ignores
     * {@code PushReaction.BLOCK} carried the Crafter's data along, while breaking it at the old place told the jobs to
     * send the batches again. The results it holds stay in its buffer and go to storage uncounted, so nothing is
     * counted twice. {@code current} is null while the Crafter is in no level yet; the dimension is checked once it is.
     */
    public void dropIfMoved(@Nullable Level current) {
        long at = savedAt;
        String in = savedIn;
        if (at == NOWHERE) {
            return;
        }
        boolean moved = at != pos.get().asLong()
                || (current != null && in != null && !in.equals(current.dimension().location().toString()));
        if (current != null) {
            savedAt = NOWHERE;
            savedIn = null;
        }
        if (moved && run.inFlight() > 0) {
            run.clearPending(false);
        }
    }

    private final class RunHost implements MachineRun.Host {
        private final Runnable saved;

        RunHost(Runnable saved) {
            this.saved = saved;
        }

        @Override
        public void saved() {
            saved.run();
        }

        @Override
        public void freed() {
            statusUpdate();
            NetworkState network = link.network();
            if (network != null) {
                CraftingRuns.wakeHeld(network);
            }
        }

        @Override
        public boolean facesBlock() {
            return false;
        }

        @Override
        public @Nullable ResourceHandler<ItemResource> ownOutput() {
            return core.output();
        }

        @Override
        public boolean everything() {
            return true;
        }

        @Override
        public boolean bufferEmpty() {
            return core.isEmpty();
        }

        @Override
        public int runTask(MachineRun machine, StorageTransfer transfer, long gameTime) {
            int next = machine.pull(transfer, gameTime);
            if (machine.dispatchStuck() != null) {
                if (retryAt >= 0 && gameTime >= retryAt) {
                    // A datapack may have brought the recipe back: the next dispatch tries again.
                    machine.setDispatchStuck(null);
                    retryAt = -1;
                } else if (retryAt >= 0) {
                    int wait = (int) Math.max(2, retryAt - gameTime);
                    // IDLE comes back on Lib's own backoff timer; WAIT and DONE have none and become the wait.
                    if (next == StorageTask.WAIT || next == StorageTask.DONE) {
                        next = wait;
                    } else if (next != StorageTask.IDLE) {
                        next = Math.min(next, wait);
                    }
                }
            }
            statusUpdate();
            return next;
        }
    }
}
