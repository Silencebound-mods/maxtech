package dev.silencebound.maxtech.storage.quest;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.schedule.ScheduledTask;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskPriority;
import dev.silencebound.maxtech.lib.api.schedule.TaskSchedulers;
import dev.silencebound.maxtech.lib.research.ResearchEvents;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageNetworkLogic;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * What quest tasks need from Storage, without any quest mod's classes: how much of a resource a Lib team's networks
 * hold together, and when that may have changed; and when a team completed research. A quest mod's compat
 * ({@code compat.ftbquests}) installs a {@link Sink}; GameTests install a stand-in.
 *
 * <p>
 * Nothing polls. Every committed change of a network's totals reaches {@link #changed}, which returns after one set
 * lookup unless a task tracks the resource. A tracked change marks its team and resource; the mark is handed to the
 * sink at most once every {@link #INTERVAL} ticks per team and resource, by a scheduled task that sleeps while nothing
 * is marked. Counts are read from the networks' cell indexes ({@link NetworkState#nativeAmount}), views left out so a
 * subnet is not counted twice. Server thread.
 */
public final class QuestProgress {
    /** Fewest ticks between two checks of one team and resource. */
    public static final int INTERVAL = 20;

    /** Receives what quest tasks act on. */
    public interface Sink {
        /**
         * The networks of Lib team {@code team} may hold a different amount of {@code key} now; {@code total} is what
         * they hold together, read just now.
         */
        void stockChanged(MinecraftServer server, UUID team, StoredKey<?> key, long total);

        /** Lib team {@code team} completed research entry {@code entry} of tree {@code tree}. */
        void researchCompleted(UUID team, ResourceLocation tree, ResourceLocation entry);
    }

    private record Mark(UUID team, StoredKey<?> key) {
    }

    private static final Set<StoredKey<?>> TRACKED = new ObjectOpenHashSet<>();
    private static final Coalescer<Mark> MARKS = new Coalescer<>(INTERVAL);
    private static final ResearchEvents.Listener RESEARCH = QuestProgress::researched;
    private static @Nullable Sink sink;
    private static @Nullable MinecraftServer server;
    private static @Nullable Flush flush;

    private QuestProgress() {
    }

    /**
     * Installs {@code replacement} (null removes it) and hooks Storage's networks and Lib's research events. During mod
     * construction, or on the server thread in tests.
     */
    public static void setSink(@Nullable Sink replacement) {
        sink = replacement;
        NetworkState.hookContents(replacement == null ? null : QuestProgress::changed);
        if (replacement == null) {
            ResearchEvents.removeListener(RESEARCH);
        } else {
            ResearchEvents.addListener(RESEARCH);
        }
    }

    /** Whether a sink is installed; tests check that none is left over. */
    public static boolean listening() {
        return sink != null;
    }

    /** Starts watching {@code key}: a task needs its count. Adding one twice adds it once. Server thread. */
    public static void track(StoredKey<?> key) {
        TRACKED.add(key);
    }

    /** Stops watching every resource (the quest file was reloaded; its tasks track theirs again). */
    public static void untrackAll() {
        TRACKED.clear();
    }

    /** How much of {@code key} the networks of Lib team {@code team} hold together, in every level. */
    public static long count(MinecraftServer server, UUID team, StoredKey<?> key) {
        long total = 0;
        for (ServerLevel level : server.getAllLevels()) {
            StorageNetworkLogic logic = StorageNetworks.logic(level, StorageNetworks.ID);
            if (logic == null) {
                continue;
            }
            for (NetworkState network : logic.networks()) {
                if (team.equals(network.capTeam())) {
                    total += network.nativeAmount(key);
                }
            }
        }
        return total;
    }

    /** A network's total of {@code key} changed; runs on every committed change, so it must stay cheap. */
    private static void changed(NetworkState network, StoredKey<?> key) {
        if (TRACKED.isEmpty() || !TRACKED.contains(key)) {
            return;
        }
        UUID team = network.capTeam();
        if (team == null) {
            return;
        }
        ServerLevel level = network.level();
        MinecraftServer current = level.getServer();
        if (!current.equals(server)) {
            // A new server (singleplayer worlds share the game): nothing of the last one is pending any more.
            server = current;
            MARKS.clear();
            flush = null;
        }
        if (MARKS.mark(new Mark(team, key), level.getGameTime())) {
            flush(current).wake();
        }
    }

    private static Flush flush(MinecraftServer current) {
        Flush task = flush;
        if (task == null || task.group() == null) {
            task = new Flush();
            TaskGroup group = TaskSchedulers.newGroup(current.overworld());
            group.add(task);
            flush = task;
        }
        return task;
    }

    private static void researched(ResourceLocation tree, ResourceLocation entry, UUID team) {
        Sink current = sink;
        if (current != null) {
            current.researchCompleted(team, tree, entry);
        }
    }

    /** Hands the due marks to the sink; sleeps until the next one is due, or until a new mark wakes it. */
    private static final class Flush extends ScheduledTask {
        Flush() {
            super(TaskPriority.BACKGROUND);
        }

        @Override
        protected int run(TaskGroup group, long gameTime) {
            Sink current = sink;
            MinecraftServer at = server;
            List<Mark> due = MARKS.due(gameTime);
            if (current != null && at != null) {
                for (Mark mark : due) {
                    current.stockChanged(at, mark.team(), mark.key(), count(at, mark.team(), mark.key()));
                }
            }
            long next = MARKS.nextDue();
            if (next < 0) {
                return WAIT;
            }
            long delay = next - gameTime;
            return delay <= 1 ? NEXT_TICK : (int) Math.min(delay, INTERVAL);
        }
    }
}
