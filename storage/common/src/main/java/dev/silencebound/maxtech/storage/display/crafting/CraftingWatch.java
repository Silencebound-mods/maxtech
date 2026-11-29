package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;

/**
 * Tells the crafting status screens of a level that one of its crafting jobs was submitted, started, ended or resumed.
 * One {@link JobQueue#listen} for all screens; a job change in a level without screens costs one map lookup. A screen
 * only marks its rows changed; it reads them itself when someone sees it. Server thread only.
 */
final class CraftingWatch {
    private static final Reference2ObjectOpenHashMap<ServerLevel, ObjectArrayList<Runnable>> LEVELS = new Reference2ObjectOpenHashMap<>();

    private CraftingWatch() {
    }

    /** Hooks into the job queue; called once from the display content's init. */
    static void init() {
        JobQueue.listen(CraftingWatch::jobChanged);
        Platform.get().lifecycle().onServerStopped(server -> LEVELS.clear());
    }

    /** Runs {@code listener} on each job change in {@code level}; one already added is not added twice. */
    static void listen(ServerLevel level, Runnable listener) {
        ObjectArrayList<Runnable> listeners = LEVELS.computeIfAbsent(level, l -> new ObjectArrayList<>(1));
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    static void unlisten(ServerLevel level, Runnable listener) {
        ObjectArrayList<Runnable> listeners = LEVELS.get(level);
        if (listeners != null) {
            listeners.remove(listener);
            if (listeners.isEmpty()) {
                LEVELS.remove(level);
            }
        }
    }

    private static void jobChanged(ServerLevel level, CraftingJob job) {
        ObjectArrayList<Runnable> listeners = LEVELS.get(level);
        if (listeners != null) {
            for (int i = 0; i < listeners.size(); i++) {
                listeners.get(i).run();
            }
        }
    }
}
