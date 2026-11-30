package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.schedule.LevelTasks;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * The started transfer ports of each level by packed position (ADR-0018): a pushing port finds a neighbouring Lib port
 * here, without reading the level, so it can insert into that port's pulling buffers and keep the rules between two
 * ports. A port is in it from {@code start} to {@code stop}. Each level also has Lib's transfer group, where ports run
 * unless their owner gives them a group of its own ({@code Builder.tasks}). A level's entry goes, its group closed,
 * when the level unloads ({@link LevelState}); after a tag reload the ports forget their filters' cached answers.
 * Server thread only.
 */
public final class PortRegistry {
    private static final LevelState.Slot<Ports> LEVELS = LevelState.slot(level -> new Ports(), Ports::close);

    private PortRegistry() {
    }

    /** Hooks the registry into the server's lifecycle; called once from Lib's init. */
    public static void bootstrap() {
        Platform.get().lifecycle().onServerTagsReloaded(PortRegistry::tagsReloaded);
    }

    /** The ports of {@code level}, made on first use; a port keeps it while started, so lookups skip the level map. */
    static Long2ObjectOpenHashMap<LibTransferPort> of(ServerLevel level) {
        return LEVELS.get(level).byPos;
    }

    /**
     * Lib's transfer group of {@code level}, with the configured per-owner budgets: every port without a group of its
     * owner's shares it. Made on first use, and again if it was closed.
     */
    public static TaskGroup group(ServerLevel level) {
        Ports ports = LEVELS.get(level);
        TaskGroup group = ports.group;
        if (group == null || group.isClosed()) {
            group = LevelTasks.newGroup(level);
            ports.group = group;
        }
        return group;
    }

    /** Whether a started port is registered at {@code pos} in {@code level}; for tests. */
    public static boolean has(ServerLevel level, long pos) {
        Ports ports = LEVELS.getIfPresent(level);
        return ports != null && ports.byPos.containsKey(pos);
    }

    /** The started port at {@code pos} in {@code level}, or null; for tests. */
    public static @Nullable LibTransferPort get(ServerLevel level, long pos) {
        Ports ports = LEVELS.getIfPresent(level);
        return ports == null ? null : ports.byPos.get(pos);
    }

    /** Whether {@code level} has an entry (ports or Lib's group); for tests. */
    public static boolean tracks(ServerLevel level) {
        return LEVELS.getIfPresent(level) != null;
    }

    /** Tags may have changed: every started port forgets what its filters answered (a stopped one does on start). */
    static void tagsReloaded() {
        LEVELS.forEach(ports -> {
            for (LibTransferPort port : ports.byPos.values()) {
                port.forgetFilterAnswers();
            }
        });
    }

    private static final class Ports {
        final Long2ObjectOpenHashMap<LibTransferPort> byPos = new Long2ObjectOpenHashMap<>();
        @Nullable
        TaskGroup group;

        // The level unloads; its ports stopped with their chunks.
        void close() {
            if (group != null) {
                group.close();
            }
        }
    }
}
