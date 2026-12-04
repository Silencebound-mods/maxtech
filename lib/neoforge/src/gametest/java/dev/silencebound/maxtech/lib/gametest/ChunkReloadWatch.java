package dev.silencebound.maxtech.lib.gametest;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongFunction;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestTicker;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.util.SortedArraySet;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * GameTest servers only: catches code that loads a chunk again while it unloads, which hangs a dedicated server on stop
 * ({@code ChunkMap.processUnloads} waits forever for the revived chunk).
 * <p>
 * A reload is a chunk reaching a loaded ticket level while it waited in the unload queue or was not in memory at all.
 * It is a finding while the server stops, inside a chunk's unload ({@code ChunkMap.scheduleUnload},
 * {@code ServerLevel.unload}), or when a synchronous read ({@code ServerChunkCache.getChunk}) took the chunk back out
 * of the unload queue. Ticket changes alone (forcing a chunk again, a player walking back) are not. A finding fails
 * every running test, is logged with its stack (and where the chunk's first ticket came from) and makes the run exit
 * with status 1; outside of a stop, one without a MaxTech frame on its stack is only logged as a warning. A server that
 * does not stop within {@link #STOP_LIMIT_MS} is halted with its thread's stack, so a hang fails CI instead of timing
 * out. Costs nothing outside GameTest servers: it does nothing there, and this source set is never in a jar.
 */
@EventBusSubscriber(modid = "maxtech_lib")
public final class ChunkReloadWatch {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long STOP_LIMIT_MS = 120_000;
    private static final long NONE = Long.MIN_VALUE;
    private static final StackWalker WALKER = StackWalker.getInstance();

    private static boolean active;
    private static volatile boolean stopping;
    private static volatile boolean stopped;
    /** The chunk the last {@code ChunkMap.updateChunkScheduling} took back out of the unload queue. */
    private static long revived = NONE;
    private static final List<String> FINDINGS = new ArrayList<>();
    /**
     * Where each chunk with tickets got its first one (and its last one while the server stops): a ticket that a read
     * added takes effect a tick later, out of the reader's stack.
     */
    private static final Long2ObjectOpenHashMap<Throwable> ADDED = new Long2ObjectOpenHashMap<>();
    private static final Map<ServerLevel, Tickets> TICKETS = new WeakHashMap<>();

    private ChunkReloadWatch() {
    }

    /** The unload queue of a level, telling the watch when a chunk is taken back out of it. */
    private static final class Queue extends Long2ObjectLinkedOpenHashMap<ChunkHolder> {
        private static final long serialVersionUID = 1L;

        Queue(Long2ObjectLinkedOpenHashMap<ChunkHolder> pending) {
            super(pending);
        }

        /** Only {@code updateChunkScheduling} removes by key alone; the unload itself removes key and holder. */
        @Override
        public @Nullable ChunkHolder remove(long key) {
            ChunkHolder holder = super.remove(key);
            if (holder != null) {
                revived = key;
            }
            return holder;
        }
    }

    /** A level's tickets, noting where a chunk got its first ticket (and every ticket while the server stops). */
    private static final class Tickets extends Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> {
        private static final long serialVersionUID = 1L;

        Tickets(Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> tickets) {
            super(tickets);
        }

        /** {@code DistanceManager.getTickets}, which adding a ticket goes through: notes a chunk's first ticket. */
        @Override
        public SortedArraySet<Ticket<?>> computeIfAbsent(long key,
                LongFunction<? extends SortedArraySet<Ticket<?>>> mapping) {
            if (active && (stopping || !containsKey(key))) {
                ADDED.put(key, new IllegalStateException("first ticket added here"));
            }
            return super.computeIfAbsent(key, mapping);
        }

        /** The chunk's last ticket went. */
        @Override
        public @Nullable SortedArraySet<Ticket<?>> remove(long key) {
            ADDED.remove(key);
            return super.remove(key);
        }
    }

    @SubscribeEvent
    static void starting(ServerStartingEvent event) {
        active = GameTestHooks.isGametestServer();
        stopping = false;
        stopped = false;
        FINDINGS.clear();
        ADDED.clear();
    }

    @SubscribeEvent
    static void levelLoaded(LevelEvent.Load event) {
        if (!GameTestHooks.isGametestServer() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ChunkMap map = level.getChunkSource().chunkMap;
        // Reflection by Mojang field name (NeoForge 1.21.1 runs with Mojang names, dev and production alike): swaps the
        // private unload queue (ChunkMap.pendingUnloads) and ticket map (DistanceManager.tickets) for subclasses that
        // see revivals and ticket adds, which no event reports. GameTest servers only (checked above); a renamed field
        // fails the run here instead of watching nothing.
        try {
            Field field = ChunkMap.class.getDeclaredField("pendingUnloads");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") // the field's declared type
            Long2ObjectLinkedOpenHashMap<ChunkHolder> pending = (Long2ObjectLinkedOpenHashMap<ChunkHolder>) field
                    .get(map);
            if (!(pending instanceof Queue)) {
                field.set(map, new Queue(pending));
            }
            Field ticketsField = DistanceManager.class.getDeclaredField("tickets");
            ticketsField.setAccessible(true);
            @SuppressWarnings("unchecked") // the field's declared type
            Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>> tickets = (Long2ObjectOpenHashMap<SortedArraySet<Ticket<?>>>) ticketsField
                    .get(map.getDistanceManager());
            Tickets watched = tickets instanceof Tickets known ? known : new Tickets(tickets);
            ticketsField.set(map.getDistanceManager(), watched);
            TICKETS.put(level, watched);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Cannot watch the unload queue of " + level.dimension().location(), e);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void ticketChanged(ChunkTicketLevelUpdatedEvent event) {
        long pos = event.getChunkPos();
        boolean fromQueue = revived == pos;
        revived = NONE;
        if (!active || loaded(event.getOldTicketLevel()) || !loaded(event.getNewTicketLevel())) {
            return;
        }
        Frames frames = WALKER.walk(stream -> {
            Frames found = new Frames();
            stream.forEach(found::add);
            return found;
        });
        // Taken out of the unload queue, or not in memory at all (a fresh holder has no chunk yet): a level change of a
        // holder that stayed in memory (the ticket levels settling within one update) is no reload.
        ChunkHolder holder = event.getChunkHolder();
        boolean reload = fromQueue || holder == null || holder.getLatestChunk() == null;
        String why;
        if (!reload) {
            return;
        } else if (stopping) {
            why = "the server stopped";
        } else if (frames.inUnload) {
            why = "a chunk unloaded";
        } else if (fromQueue && frames.read) {
            why = "it waited to unload";
        } else {
            return;
        }
        String message = "Chunk " + new ChunkPos(pos) + " in " + event.getLevel().dimension().location()
                + " loaded again while " + why + " (" + ticketOf(event.getLevel(), pos) + ")"
                + (frames.ours != null ? ", from " + frames.ours : "");
        Throwable stack = new IllegalStateException(message, ADDED.get(pos));
        if (frames.ours == null && !stopping) {
            LOGGER.warn("{} (not MaxTech code)", message, stack);
            return;
        }
        LOGGER.error("{}", message, stack);
        synchronized (FINDINGS) {
            FINDINGS.add(message);
        }
        for (GameTestInfo info : running()) {
            if (!info.isDone()) {
                info.fail(stack);
            }
        }
    }

    private static String ticketOf(ServerLevel level, long pos) {
        Tickets all = TICKETS.get(level);
        SortedArraySet<Ticket<?>> tickets = all != null ? all.get(pos) : null;
        return tickets == null || tickets.isEmpty() ? "no ticket" : tickets.toString();
    }

    private static boolean loaded(int ticketLevel) {
        return ChunkLevel.fullStatus(ticketLevel).isOrAfter(FullChunkStatus.FULL);
    }

    /** What the stack of a chunk load shows. */
    private static final class Frames {
        boolean inUnload;
        boolean read;
        @Nullable
        String ours;

        void add(StackWalker.StackFrame frame) {
            String type = frame.getClassName();
            String method = frame.getMethodName();
            if ((type.equals("net.minecraft.server.level.ChunkMap") && method.startsWith("lambda$scheduleUnload"))
                    || (type.equals("net.minecraft.server.level.ServerLevel") && method.equals("unload"))) {
                inUnload = true;
            } else if (type.equals("net.minecraft.server.level.ServerChunkCache")
                    && method.equals("getChunkFutureMainThread")) {
                read = true;
            } else if (ours == null && type.startsWith("dev.silencebound.")
                    && !type.startsWith(ChunkReloadWatch.class.getName())) {
                ours = type.substring(type.lastIndexOf('.') + 1) + "." + method + ":" + frame.getLineNumber();
            }
        }
    }

    @SuppressWarnings("unchecked") // GameTestTicker's field type
    private static Collection<GameTestInfo> running() {
        // The ticker's private running tests, by Mojang field name (see levelLoaded); a finding fails them all.
        try {
            Field field = GameTestTicker.class.getDeclaredField("testInfos");
            field.setAccessible(true);
            return List.copyOf((Collection<GameTestInfo>) field.get(GameTestTicker.SINGLETON));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SubscribeEvent
    static void stopping(ServerStoppingEvent event) {
        if (!active) {
            return;
        }
        stopping = true;
        Thread server = event.getServer().getRunningThread();
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(STOP_LIMIT_MS);
            } catch (InterruptedException e) {
                return;
            }
            if (stopped) {
                return;
            }
            Throwable stack = new IllegalStateException("The GameTest server did not stop within "
                    + STOP_LIMIT_MS / 1000 + " s; the server thread's stack follows");
            stack.setStackTrace(server.getStackTrace());
            LOGGER.error("{} Chunk reloads: {}", stack.getMessage(), findings(), stack);
            Runtime.getRuntime().halt(1);
        }, "MaxTech GameTest stop watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        stopped = true;
        if (!active) {
            return;
        }
        List<String> findings = findings();
        if (!findings.isEmpty()) {
            LOGGER.error("{} chunk(s) loaded again while unloading; stacks above:\n  {}", findings.size(),
                    String.join("\n  ", findings));
            // The GameTest server exits with its failed test count right after this event; findings between tests
            // failed none, so exit here.
            System.exit(1);
        }
    }

    private static List<String> findings() {
        synchronized (FINDINGS) {
            return List.copyOf(FINDINGS);
        }
    }
}
