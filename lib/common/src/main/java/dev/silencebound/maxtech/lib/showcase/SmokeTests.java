package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * The smoke test: builds each station in turn on its pad, runs the checks of its checklist steps in order and records
 * pass, fail (with the failing step and why) or not run (a required mod is missing) in the hall's data. One test runs
 * at a time; it advances on the server tick, one check per tick, and keeps the pad's chunks and the level ticking while
 * it works there. Without a running test the tick costs one null check. Server thread.
 */
public final class SmokeTests {
    /** Ticket distance that makes the centre chunk and its neighbours entity-ticking. */
    private static final int TICKET_DISTANCE = 3;
    /** Ticks the ticket outlives its last renewal. */
    private static final int TICKET_LIFESPAN = 200;
    /**
     * Keeps a pad's chunks entity-ticking while its checks run: renewed every tick of the run and left to expire after
     * it. A GameTest server has hung in the chunk unload pass (a holder that never became ready for saving), once right
     * after a ticket was removed and at shutdown with built stations still in the level; the cause is not understood.
     * Letting the ticket expire and clearing the pad after a test are what the tests do about it.
     */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("maxtech_lib_showcase",
            Comparator.comparingLong(ChunkPos::toLong), TICKET_LIFESPAN);

    private static @Nullable Run run;

    private SmokeTests() {
    }

    /** A running test. */
    private static final class Run {
        final Showroom.Hall hall;
        final @Nullable UUID requester;
        final List<ShowcaseStation> queue;
        final long started;
        int index;
        Pads.@Nullable Pad pad;
        @Nullable
        ChunkPos ticket;
        int step;
        int ticks;
        int passed;
        int failed;
        int skipped;

        Run(Showroom.Hall hall, @Nullable UUID requester, List<ShowcaseStation> queue) {
            this.hall = hall;
            this.requester = requester;
            this.queue = queue;
            this.started = hall.level().getGameTime();
        }
    }

    /** Whether a test is running. */
    public static boolean running() {
        return run != null;
    }

    /** How far the running test is: stations done and stations queued; empty without a test. */
    static Optional<int[]> progress() {
        Run current = run;
        return current == null ? Optional.empty() : Optional.of(new int[]{current.index, current.queue.size()});
    }

    /**
     * Starts a test of {@code stations} in {@code hall} for {@code requester} (told when it is done; null for none).
     * False if a test is running already.
     */
    public static boolean start(Showroom.Hall hall, List<ShowcaseStation> stations, @Nullable ServerPlayer requester) {
        if (run != null) {
            return false;
        }
        Showroom.ensure(hall);
        run = new Run(hall, requester == null ? null : requester.getUUID(), List.copyOf(stations));
        return true;
    }

    /** Advances the running test by one step; the server tick calls it. */
    public static void tick(MinecraftServer server) {
        Run current = run;
        if (current == null) {
            return;
        }
        if (!current.hall.level().getServer().equals(server)) {
            run = null;
            return;
        }
        advance(current);
    }

    private static void advance(Run current) {
        if (current.index >= current.queue.size()) {
            finish(current);
            return;
        }
        // A level with no player stops ticking block entities after 300 ticks, and a block entity placed then never
        // loads (NeoForge calls onLoad from that tick): a test started from the console, with nobody in the showroom,
        // would find no network. The ticket keeps the pad loaded; this keeps the level ticking.
        current.hall.level().resetEmptyTime();
        ChunkPos held = current.ticket;
        if (held != null) {
            current.hall.level().getChunkSource().addRegionTicket(TICKET, held, TICKET_DISTANCE, held);
        }
        ShowcaseStation station = current.queue.get(current.index);
        HallData data = current.hall.data();
        long now = current.hall.level().getGameTime();
        Pads.Pad pad = current.pad;
        if (pad == null) {
            if (!Showcases.available(station)) {
                data.result(station.id(), new HallData.Result(HallData.Result.NOT_RUN, 0,
                        Component.literal(String.join(", ", station.requiredMods())), now));
                current.skipped++;
                current.index++;
                return;
            }
            BlockPos origin = current.hall.pad(station.id()).orElseThrow();
            ChunkPos chunk = new ChunkPos(origin.offset(PadTemplate.SIZE / 2, 0, PadTemplate.SIZE / 2));
            current.hall.level().getChunkSource().addRegionTicket(TICKET, chunk, TICKET_DISTANCE, chunk);
            current.ticket = chunk;
            Showroom.Built built = Showroom.build(current.hall, station, null);
            if (built.error() != null) {
                end(current, station, new HallData.Result(HallData.Result.FAIL, 0,
                        Component.translatable(ShowcaseTexts.FAIL_BUILD, String.valueOf(built.error().getMessage())),
                        now));
                return;
            }
            current.pad = built.pad();
            current.step = 0;
            current.ticks = 0;
            return;
        }
        List<ChecklistStep> steps = station.steps();
        while (current.step < steps.size() && steps.get(current.step).check().isEmpty()) {
            current.step++;
        }
        if (current.step >= steps.size()) {
            end(current, station, new HallData.Result(HallData.Result.PASS, 0, Component.empty(), now));
            return;
        }
        StepCheck check = steps.get(current.step).check().orElseThrow();
        StepResult result;
        try {
            result = check.check(pad, current.ticks);
        } catch (RuntimeException e) {
            result = StepResult.fail(Component.translatable(ShowcaseTexts.FAIL_ERROR, String.valueOf(e.getMessage())));
        }
        if (result.passed()) {
            current.step++;
            current.ticks = 0;
        } else if (result.isWaiting()) {
            current.ticks++;
            if (current.ticks >= StepCheck.TIMEOUT_TICKS) {
                end(current, station, new HallData.Result(HallData.Result.FAIL, current.step + 1,
                        Component.translatable(ShowcaseTexts.FAIL_TIMEOUT, StepCheck.TIMEOUT_TICKS), now));
            }
        } else {
            end(current, station, new HallData.Result(HallData.Result.FAIL, current.step + 1,
                    result.failure().orElse(Component.empty()), now));
        }
    }

    private static void end(Run current, ShowcaseStation station, HallData.Result result) {
        current.hall.data().result(station.id(), result);
        if (result.status() == HallData.Result.PASS) {
            current.passed++;
        } else {
            current.failed++;
        }
        // The ticket is left to expire (TICKET_LIFESPAN).
        current.ticket = null;
        current.pad = null;
        current.index++;
    }

    private static void finish(Run current) {
        run = null;
        long now = current.hall.level().getGameTime();
        current.hall.data().lastRun(now);
        UUID requester = current.requester;
        ServerPlayer player = requester == null
                ? null
                : current.hall.level().getServer().getPlayerList().getPlayer(requester);
        if (player != null) {
            long seconds = (now - current.started) / 20;
            player.sendSystemMessage(Component.translatable(ShowcaseTexts.TEST_DONE, seconds, current.passed,
                    current.failed, current.skipped));
            ShowcaseServer.sendState(player, ShowcaseState.RESULTS);
        }
    }

    /** Drops a running test without results; the server stopping calls it. */
    public static void stop() {
        run = null;
    }
}
