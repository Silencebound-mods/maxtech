package dev.silencebound.maxtech.storage.crafting.hooks;

import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * Lets an optional mod watch crafting jobs and Recipe Book changes, and refuse a job before it is queued or a book
 * change before it is made. KubeJS installs a listener ({@code compat.kubejs}, {@code MaxtechStorageEvents}); tests
 * install a recorder. Without a listener every call returns after one null check and nothing is built. The calls come
 * on state changes only, never per tick; a refusal comes before anything moved, so it can neither lose nor copy items.
 * Server thread only.
 */
public final class CraftingHooks {
    /** What a Recipe Book change does. */
    public enum BookChange {
        /**
         * A recipe goes into the book (saved in the editor, imported, exported from a machine, a detected one enabled).
         */
        ADDED,
        /** A recipe's settings or slots change. */
        EDITED,
        /** A recipe held switched off is switched on again. */
        ENABLED,
        /** A recipe is switched off but kept. */
        DISABLED,
        /** A recipe leaves the book (deleted, or a detected one disabled). */
        REMOVED;

        /** The lower-case name scripts see. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a listener hears. The {@code team} is a Lib team id ({@link Teams#teamOf}), the nil UUID for none. */
    public interface Listener {
        /**
         * Job {@code job} is about to be queued: nothing is stored or moved yet. Return false to refuse it; the caller
         * sees a refusal as for a failed plan.
         */
        boolean jobStarting(ServerLevel level, CraftingJob job, UUID team);

        /** Job {@code job} ended {@code state} ({@code DONE}, or {@code PARTIAL} with something missing). */
        void jobFinished(ServerLevel level, CraftingJob job, JobState state, UUID team);

        /** Job {@code job} was cancelled, by player {@code by} or (null) by logic, automation or a command. */
        void jobCancelled(ServerLevel level, CraftingJob job, @Nullable UUID by, UUID team);

        /**
         * The book of library {@code library} is about to {@code change} {@code recipe} (for {@code REMOVED}, the
         * recipe as held). Return false to refuse the change; nothing changed yet.
         */
        boolean bookChanging(ServerLevel level, UUID library, BookChange change, Recipe recipe, UUID team);
    }

    private static final UUID NIL = new UUID(0L, 0L);
    private static @Nullable Listener listener;

    private CraftingHooks() {
    }

    /** Installs the listener; null removes it. During mod construction, or on the server thread in tests. */
    public static void setListener(@Nullable Listener replacement) {
        listener = replacement;
    }

    /** Whether a listener is installed; tests check that none is left over. */
    public static boolean listening() {
        return listener != null;
    }

    /** The listener, or null; tests put it back after replacing it. */
    public static @Nullable Listener listener() {
        return listener;
    }

    /** Whether job {@code job} of {@code network} may be queued; true without a listener. */
    public static boolean jobStarting(ServerLevel level, CraftingJob job, @Nullable NetworkState network) {
        Listener current = listener;
        return current == null || current.jobStarting(level, job, team(job, network));
    }

    /**
     * Job {@code job} of {@code network} ended {@code state}; {@code by} is who cancelled a cancelled job. Called after
     * the state change was saved and the job's own listeners heard it.
     */
    public static void jobEnded(ServerLevel level, CraftingJob job, JobState state, @Nullable UUID by,
            @Nullable NetworkState network) {
        Listener current = listener;
        if (current == null) {
            return;
        }
        if (state == JobState.CANCELLED) {
            current.jobCancelled(level, job, by, team(job, network));
        } else {
            current.jobFinished(level, job, state, team(job, network));
        }
    }

    /** Whether library {@code library} may make {@code change}; true without a listener. */
    public static boolean bookChanging(ServerLevel level, UUID library, BookChange change, Recipe recipe,
            @Nullable NetworkState network) {
        Listener current = listener;
        return current == null || current.bookChanging(level, library, change, recipe, team(null, network));
    }

    /** The requester's team, else the network owner's; the nil UUID for neither. */
    private static UUID team(@Nullable CraftingJob job, @Nullable NetworkState network) {
        if (job != null && job.requester().isPresent()) {
            return Teams.teamOf(job.requester().get());
        }
        return network == null ? NIL : Teams.teamOf(network.owner().owner());
    }
}
