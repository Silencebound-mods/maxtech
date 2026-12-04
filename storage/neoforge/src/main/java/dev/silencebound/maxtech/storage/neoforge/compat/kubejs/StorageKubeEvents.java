package dev.silencebound.maxtech.storage.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.event.EventResult;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.event.KubeStartupEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.hooks.CraftingHooks;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * The {@code MaxtechStorageEvents} KubeJS group:
 * <ul>
 * <li>{@code craftingJobStarted} (server, cancellable): a crafting job is about to be queued. {@code event.cancel()}
 * refuses it before anything is stored or taken from storage; the requester sees "refused".</li>
 * <li>{@code craftingJobFinished} (server): a job ended done, or partial with something missing.</li>
 * <li>{@code craftingJobCancelled} (server): a job was cancelled.</li>
 * <li>{@code recipeBookChanged} (server, cancellable): a Recipe Book is about to add, edit, enable, disable or remove a
 * recipe; {@code event.cancel()} refuses the change.</li>
 * <li>{@code registerRecipeMappings} (startup): {@code event.add(block, recipeType)} tells auto-detection that a block
 * runs a recipe type; merged with the datapack map ({@code worker_recipe_types}).</li>
 * </ul>
 * Events carry plain values (ids, names, numbers), never live objects. Handlers run on the server thread inside the
 * change, so a slow script stalls the tick. A listener that throws is logged and counts as not cancelling.
 */
public final class StorageKubeEvents {
    static final EventGroup GROUP = EventGroup.of("MaxtechStorageEvents");
    static final EventHandler JOB_STARTED = GROUP.server("craftingJobStarted", () -> JobEvent.class).hasResult();
    static final EventHandler JOB_FINISHED = GROUP.server("craftingJobFinished", () -> JobEvent.class);
    static final EventHandler JOB_CANCELLED = GROUP.server("craftingJobCancelled", () -> JobEvent.class);
    static final EventHandler BOOK_CHANGED = GROUP.server("recipeBookChanged", () -> BookEvent.class).hasResult();
    static final EventHandler REGISTER_RECIPE_MAPPINGS = GROUP.startup("registerRecipeMappings",
            () -> RecipeMappingsEvent.class);

    private StorageKubeEvents() {
    }

    /** Posts {@code registerRecipeMappings} after the startup scripts ran; each run adds, nothing is removed. */
    static void registerRecipeMappings() {
        if (REGISTER_RECIPE_MAPPINGS.hasListeners()) {
            REGISTER_RECIPE_MAPPINGS.post(ScriptType.STARTUP, new RecipeMappingsEvent());
        }
    }

    /** The listener {@link CraftingHooks} calls; builds an event only when a script listens. */
    static final class Listener implements CraftingHooks.Listener {
        @Override
        public boolean jobStarting(ServerLevel level, CraftingJob job, UUID team) {
            return !JOB_STARTED.hasListeners()
                    || !post(JOB_STARTED, new JobEvent(level, job, JobState.PLANNED, null, team)).interruptFalse();
        }

        @Override
        public void jobFinished(ServerLevel level, CraftingJob job, JobState state, UUID team) {
            if (JOB_FINISHED.hasListeners()) {
                post(JOB_FINISHED, new JobEvent(level, job, state, null, team));
            }
        }

        @Override
        public void jobCancelled(ServerLevel level, CraftingJob job, @Nullable UUID by, UUID team) {
            if (JOB_CANCELLED.hasListeners()) {
                post(JOB_CANCELLED, new JobEvent(level, job, JobState.CANCELLED, by, team));
            }
        }

        @Override
        public boolean bookChanging(ServerLevel level, UUID library, CraftingHooks.BookChange change, Recipe recipe,
                UUID team) {
            return !BOOK_CHANGED.hasListeners()
                    || !post(BOOK_CHANGED, new BookEvent(level, library, change, recipe, team)).interruptFalse();
        }

        private static EventResult post(EventHandler handler, KubeEvent event) {
            try {
                return handler.post(ScriptType.SERVER, event);
            } catch (RuntimeException e) {
                // A broken listener script must never stop a job or a book edit; it counts as not cancelling.
                ScriptType.SERVER.console.error("A MaxtechStorageEvents listener failed", e);
                return EventResult.PASS;
            }
        }
    }

    /**
     * One output of a job or recipe: the resource's id, its resource type and the amount. A class with getters, not a
     * record: Rhino shows a record's {@code id()} to scripts as a function, so {@code o.id} never equalled a string.
     */
    public static final class Output {
        private final String id;
        private final String type;
        private final long amount;

        private Output(String id, String type, long amount) {
            this.id = id;
            this.type = type;
            this.amount = amount;
        }

        static Output of(StoredKey<?> key, long amount) {
            // ResourceDescriptions covers other types only; an item or fluid key is no registry object itself.
            ResourceLocation id = switch (key.key()) {
                case ItemKey item -> BuiltInRegistries.ITEM.getKey(item.item());
                case FluidKey fluid -> BuiltInRegistries.FLUID.getKey(fluid.fluid());
                default -> ResourceDescriptions.id(key);
            };
            return new Output(id == null ? "" : id.toString(), key.typeId().toString(), amount);
        }

        /** The resource's id, such as {@code minecraft:stick}; empty when it has none. */
        public String getId() {
            return id;
        }

        /** The id of the resource's type (items, fluids or another mod's type). */
        public String getType() {
            return type;
        }

        /** The amount (items, or millibuckets for fluids). */
        public long getAmount() {
            return amount;
        }
    }

    /** {@code craftingJobStarted}, {@code craftingJobFinished} and {@code craftingJobCancelled}. */
    public static final class JobEvent implements KubeEvent {
        private final String dimension;
        private final UUID job;
        private final String state;
        private final @Nullable UUID requester;
        private final @Nullable UUID cancelledBy;
        private final UUID team;
        private final List<Output> outputs;

        JobEvent(ServerLevel level, CraftingJob job, JobState state, @Nullable UUID by, UUID team) {
            this.dimension = level.dimension().location().toString();
            this.job = job.id();
            this.state = state.getSerializedName();
            this.requester = job.requester().orElse(null);
            this.cancelledBy = by;
            this.team = team;
            List<Output> list = new ArrayList<>(1 + job.more().size());
            list.add(Output.of(job.key(), job.amount()));
            for (CraftingPlanner.Root root : job.more()) {
                list.add(Output.of(root.key(), root.amount()));
            }
            this.outputs = List.copyOf(list);
        }

        /** The id of the dimension the job's network is in. */
        public String getDimension() {
            return dimension;
        }

        /** The job's id, the same in every event of one job. */
        public UUID getJob() {
            return job;
        }

        /** {@code planned} when it starts, {@code done} or {@code partial} when it finished, {@code cancelled}. */
        public String getState() {
            return state;
        }

        /** The player who asked for it; null for stock keeping and other automation. */
        public @Nullable UUID getRequester() {
            return requester;
        }

        /** Who cancelled a cancelled job; null for logic, automation or a command, and for the other events. */
        public @Nullable UUID getCancelledBy() {
            return cancelledBy;
        }

        /** The requester's Lib team, else the network owner's; the nil UUID for neither. */
        public UUID getTeam() {
            return team;
        }

        /** What the job makes: its request, then an order list's further requests. */
        public List<Output> getOutputs() {
            return outputs;
        }
    }

    /** {@code recipeBookChanged}. */
    public static final class BookEvent implements KubeEvent {
        private final String dimension;
        private final UUID library;
        private final String change;
        private final UUID recipe;
        private final String source;
        private final boolean enabled;
        private final UUID team;
        private final List<Output> outputs;

        BookEvent(ServerLevel level, UUID library, CraftingHooks.BookChange change, Recipe recipe, UUID team) {
            this.dimension = level.dimension().location().toString();
            this.library = library;
            this.change = change.id();
            this.recipe = recipe.id();
            this.source = recipe.source().name().toLowerCase(Locale.ROOT);
            this.enabled = recipe.enabled();
            this.team = team;
            List<Output> list = new ArrayList<>(recipe.outputs().size());
            for (PatternOutput output : recipe.outputs()) {
                list.add(Output.of(output.key(), output.amount()));
            }
            this.outputs = List.copyOf(list);
        }

        public String getDimension() {
            return dimension;
        }

        /** The library's id; one per network's Recipe Library. */
        public UUID getLibrary() {
            return library;
        }

        /** {@code added}, {@code edited}, {@code enabled}, {@code disabled} or {@code removed}. */
        public String getChange() {
            return change;
        }

        /** The recipe's id in the book. */
        public UUID getRecipe() {
            return recipe;
        }

        /** {@code manual}, {@code detected} or {@code recorded}. */
        public String getSource() {
            return source;
        }

        /** Whether the recipe is on after the change. */
        public boolean isEnabled() {
            return enabled;
        }

        /** The network owner's Lib team; the nil UUID for none. */
        public UUID getTeam() {
            return team;
        }

        /** The recipe's outputs, after the change ({@code removed}: as held). */
        public List<Output> getOutputs() {
            return outputs;
        }
    }

    /** {@code MaxtechStorageEvents.registerRecipeMappings}: {@code event.add('mymod:kiln', 'mymod:firing')}. */
    public static final class RecipeMappingsEvent implements KubeStartupEvent {
        /** Auto-detection treats block {@code block} as running recipe type {@code recipeType}. */
        public void add(ResourceLocation block, ResourceLocation recipeType) {
            WorkerRecipeTypes.registerScripted(block, recipeType);
        }
    }
}
