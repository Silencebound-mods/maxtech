package dev.silencebound.maxtech.storage.crafting.record;

import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerPlace;
import dev.silencebound.maxtech.storage.iface.InterfaceCraft;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * One player's recording on one interface (batch D): every side of the interface that faced a machine when it started
 * is watched through that side's cached handlers ({@link MachineLook}) and tallied ({@link RecordTally}).
 *
 * <p>
 * Its task runs on the interface's network scheduler: when the machine's contents change (the interface hears its
 * comparator update) and otherwise every {@code crafting.providerPullTicks}, only while the recording runs. It ends
 * once outputs were seen and nothing changed for {@link #IDLE_TICKS}, when the player stops it, or after
 * {@code crafting.recordTimeoutSeconds}, which {@link Recordings} checks each server tick, since the scheduler skips
 * the task while the interface is stopped; then {@link Recordings} keeps what it saw. Nothing is moved. Server thread.
 */
final class Recording {
    /** Ticks without a change, once outputs were seen, before the machine counts as done; a cadence, not balance. */
    static final int IDLE_TICKS = 40;

    /** How a recording ended. */
    enum End {
        IDLE, STOPPED, TIMED_OUT
    }

    final ServerPlayer player;
    final InterfaceCraft craft;
    private final List<MachineWorker> sides;
    private final List<RecordTally<StoredKey<?>>> tallies = new ArrayList<>();
    private final MachineLook look = new MachineLook();
    final Task task = new Task();
    private boolean started;
    /** Whether the last {@link #recipe()} left outputs out over {@link PatternCodecs#MAX_OUTPUTS}. */
    private boolean outputsCut;
    private long lastChange;
    /** The server tick at which it times out, checked every server tick so a stopped interface cannot hold it. */
    long deadline;

    Recording(ServerPlayer player, InterfaceCraft craft, List<MachineWorker> sides) {
        this.player = player;
        this.craft = craft;
        this.sides = List.copyOf(sides);
        this.deadline = player.server.getTickCount() + 20L * StorageServerConfig.RECORD_TIMEOUT_SECONDS.getAsInt();
        for (int i = 0; i < sides.size(); i++) {
            tallies.add(new RecordTally<>());
        }
    }

    /** One look at every watched machine; returns how the recording ended, or null while it goes on. */
    @Nullable
    End look(long gameTime) {
        boolean changed = false;
        for (int i = 0; i < sides.size(); i++) {
            look.read(sides.get(i).run());
            changed |= tallies.get(i).observe(look.inputs, look.outputs);
        }
        if (!started) {
            started = true;
            lastChange = gameTime;
            return null;
        }
        if (changed) {
            lastChange = gameTime;
        }
        return outputsSeen() && gameTime - lastChange >= IDLE_TICKS ? End.IDLE : null;
    }

    private boolean outputsSeen() {
        for (RecordTally<StoredKey<?>> tally : tallies) {
            if (tally.outputsSeen()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The recorded recipe: the first watched machine that took inputs and gave outputs, one craft's worth, for the
     * interface's group label or else that machine; empty when no machine did both.
     */
    Optional<Recipe> recipe() {
        outputsCut = false;
        for (int i = 0; i < sides.size(); i++) {
            Optional<Recipe> recipe = recipe(tallies.get(i), sides.get(i));
            if (recipe.isPresent()) {
                return recipe;
            }
        }
        return Optional.empty();
    }

    private Optional<Recipe> recipe(RecordTally<StoredKey<?>> tally, MachineWorker side) {
        List<PatternInput> inputs = new ArrayList<>();
        List<StoredKey<?>> picked = new ArrayList<>();
        for (Map.Entry<StoredKey<?>, Long> entry : tally.inputs()) {
            if (inputs.size() < RecipeDraft.MAX_INPUTS && usable(entry.getKey())) {
                inputs.add(new PatternInput(new PatternIngredient.Exact(entry.getKey()), amount(entry.getValue()),
                        Optional.empty(), false));
                picked.add(entry.getKey());
            }
        }
        List<PatternOutput> outputs = new ArrayList<>();
        boolean cut = false;
        for (Map.Entry<StoredKey<?>, Long> entry : tally.outputs()) {
            if (!usable(entry.getKey())) {
                continue;
            }
            if (outputs.size() < PatternCodecs.MAX_OUTPUTS) {
                outputs.add(new PatternOutput(entry.getKey(), amount(entry.getValue()), 1f));
            } else {
                cut = true;
            }
        }
        Optional<WorkerType> worker = worker(side);
        if (inputs.isEmpty() || outputs.isEmpty() || worker.isEmpty()) {
            return Optional.empty();
        }
        outputsCut = cut;
        return Optional.of(new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, inputs, picked, outputs,
                Optional.empty(), Optional.empty(), worker.get(), 0, true, Recipe.Source.RECORDED,
                Recipe.Substitutes.NONE, Map.of()));
    }

    /** Whether the last {@link #recipe()} kept only the first {@link PatternCodecs#MAX_OUTPUTS} outputs. */
    boolean outputsCut() {
        return outputsCut;
    }

    /** The interface's group label (batch D decision 5), or the machine on {@code side}. */
    private Optional<WorkerType> worker(MachineWorker side) {
        Optional<String> label = WorkerPlace.groupLabel(craft.device().deviceLink().label().text());
        if (label.isPresent()) {
            return Optional.of(new WorkerType.Machine(new WorkerType.Target.Group(label.get())));
        }
        Block block = side.block();
        return block == null
                ? Optional.empty()
                : Optional
                        .of(new WorkerType.Machine(new WorkerType.Target.Block(BuiltInRegistries.BLOCK.getKey(block))));
    }

    private static boolean usable(StoredKey<?> key) {
        return !key.isUnknown() && (key.type() == ResourceTypes.ITEM || key.type() == ResourceTypes.FLUID);
    }

    private static long amount(long amount) {
        return Math.clamp(amount, 1, PatternCodecs.MAX_AMOUNT);
    }

    /** The recording's work on the interface's network scheduler. */
    final class Task implements StorageTask {
        @Override
        public int run(StorageTransfer transfer, long gameTime) {
            if (craft.device().isRemoved()) {
                Recordings.cancel(Recording.this);
                return DONE;
            }
            End end = look(gameTime);
            if (end != null) {
                Recordings.ended(Recording.this, end);
                return DONE;
            }
            int pull = Math.max(2, StorageServerConfig.CRAFTING_PROVIDER_PULL_TICKS.getAsInt());
            if (outputsSeen()) {
                pull = (int) Math.min(pull, Math.max(2, lastChange + IDLE_TICKS - gameTime));
            }
            return pull;
        }
    }
}
