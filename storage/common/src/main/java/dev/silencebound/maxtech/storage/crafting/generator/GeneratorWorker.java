package dev.silencebound.maxtech.storage.crafting.generator;

import java.util.List;
import java.util.ArrayList;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerPlace;
import net.minecraft.core.BlockPos;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * A generator provider as a Recipe Book worker (recipe book PR 6): it runs generator recipes, which have no inputs,
 * whose worker type names the block it faces or its device label as the group, and whose main output is the output the
 * generator is set to make. A push orders the recipe's main output times the crafts for the job being dispatched, as a
 * generator step of a pattern plan does, so a job's end or cancel withdraws the order. Busy while an order is open,
 * stuck while the generator names a reason. Its status is pushed on change, never polled. Server thread.
 */
public final class GeneratorWorker implements WorkerPlace {
    private final GeneratorLogic logic;
    private final DeviceLink link;
    private Status shown = Status.IDLE;

    GeneratorWorker(GeneratorLogic logic, DeviceLink link) {
        this.logic = logic;
        this.link = link;
    }

    @Override
    public boolean runs(WorkerType type) {
        if (!(type instanceof WorkerType.Generator generator)) {
            return false;
        }
        return switch (generator.target()) {
            case WorkerType.Target.Block wanted -> wanted.id().equals(logic.facedId());
            case WorkerType.Target.Group group -> {
                String label = link.label().text();
                yield !label.isEmpty() && label.equalsIgnoreCase(group.label());
            }
            case WorkerType.Target.RecipeType wanted -> false;
        };
    }

    @Override
    public List<WorkerType> offers() {
        List<WorkerType> types = new ArrayList<>(2);
        ResourceLocation id = logic.facedId();
        if (id != null) {
            types.add(new WorkerType.Generator(new WorkerType.Target.Block(id)));
        }
        WorkerPlace.groupLabel(link.label().text())
                .ifPresent(label -> types.add(new WorkerType.Generator(new WorkerType.Target.Group(label))));
        return types;
    }

    @Override
    public Status status() {
        if (logic.stuck() != null) {
            return Status.STUCK;
        }
        return logic.busy() ? Status.BUSY : Status.IDLE;
    }

    /** The generator provider's position. */
    @Override
    public BlockPos pos() {
        return logic.pos();
    }

    @Override
    public @Nullable StuckReason stuck() {
        return logic.stuck();
    }

    @Override
    public int parallel() {
        return 1;
    }

    @Override
    public int inFlight() {
        return logic.busy() ? 1 : 0;
    }

    @Override
    public boolean canAccept(Recipe recipe) {
        if (!runs(recipe.worker()) || !logic.canGenerate() || logic.stuck() != null) {
            return false;
        }
        StoredKey<?> made = logic.output().orElse(null);
        return made != null && made.equals(recipe.outputs().get(0).key());
    }

    @Override
    public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs) {
        UUID job = WorkerDispatch.job();
        if (crafts < 1 || job == null || !inputs.isEmpty() || !canAccept(recipe)) {
            return false;
        }
        PatternOutput main = recipe.outputs().get(0);
        long amount = main.amount() * crafts;
        return logic.order(job, amount) == amount;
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

    /** The faced block's id as {@link GeneratorLogic} last saw it; for tests. */
    public @Nullable ResourceLocation faced() {
        return logic.facedId();
    }
}
