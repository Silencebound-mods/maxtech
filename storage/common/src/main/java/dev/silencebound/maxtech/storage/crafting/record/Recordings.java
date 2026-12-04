package dev.silencebound.maxtech.storage.crafting.record;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.iface.InterfaceCraft;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The server's recordings (batch D decisions 7 and 8): at most one running per player, and the last finished one kept
 * per player as a draft until the player saves it from the Recipe Book of an encoding terminal or records again. A
 * recording is cancelled when its player logs out or its interface is broken or unloaded. Kept drafts live in memory
 * and are gone after a server restart. Server thread.
 */
public final class Recordings {
    private static final Map<UUID, Recording> RUNNING = new HashMap<>();
    private static final Map<UUID, Recipe> KEPT = new HashMap<>();

    /** How {@link #start} went. */
    public enum Start {
        STARTED,
        /** No side of the interface faces a machine. */
        NO_MACHINE,
        /** The interface is on no network, whose scheduler would run the recording. */
        NO_NETWORK
    }

    private Recordings() {
    }

    static void init() {
        Platform.get().lifecycle().onServerStopped(server -> {
            RUNNING.clear();
            KEPT.clear();
        });
        Platform.get().lifecycle().onServerTickEnd(Recordings::timeOut);
    }

    /**
     * Ends the recordings past their deadline. Runs every server tick, not on the network's scheduler, so a recording
     * on an interface that logic, redstone or load shedding stopped still times out; does nothing while none runs.
     */
    private static void timeOut(MinecraftServer server) {
        if (RUNNING.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (Recording recording : List.copyOf(RUNNING.values())) {
            if (now >= recording.deadline) {
                recording.craft.device().deviceLink().cancel(recording.task);
                ended(recording, Recording.End.TIMED_OUT);
            }
        }
    }

    /** Moves {@code player}'s recording's deadline to {@code ticks} server ticks from now; for tests. */
    public static void timeOutInForTests(ServerPlayer player, int ticks) {
        Recording recording = RUNNING.get(player.getUUID());
        if (recording != null) {
            recording.deadline = (long) player.server.getTickCount() + ticks;
        }
    }

    /**
     * Starts recording the machines {@code craft}'s interface faces for {@code player}, ending the player's running
     * recording first (cancelled, nothing kept). The player is told how it went.
     */
    public static Start start(ServerPlayer player, InterfaceCraft craft) {
        DeviceLink link = craft.device().deviceLink();
        List<MachineWorker> sides = new ArrayList<>();
        for (MachineWorker side : craft.sides()) {
            if (side.active()) {
                sides.add(side);
            }
        }
        Start result = sides.isEmpty() ? Start.NO_MACHINE : link.network() == null ? Start.NO_NETWORK : Start.STARTED;
        if (result != Start.STARTED) {
            tell(player,
                    Component.translatable(
                            result == Start.NO_MACHINE ? RecordContent.NO_MACHINE_KEY : RecordContent.NO_NETWORK_KEY),
                    true);
            return result;
        }
        Recording old = RUNNING.remove(player.getUUID());
        if (old != null) {
            old.craft.device().deviceLink().cancel(old.task);
        }
        Recording recording = new Recording(player, craft, sides);
        RUNNING.put(player.getUUID(), recording);
        link.schedule(recording.task);
        tell(player, Component.translatable(RecordContent.STARTED_KEY), true);
        return result;
    }

    /** Stops {@code player}'s recording and keeps what it saw; false when none runs. */
    public static boolean stop(ServerPlayer player) {
        Recording recording = RUNNING.get(player.getUUID());
        if (recording == null) {
            return false;
        }
        recording.craft.device().deviceLink().cancel(recording.task);
        ended(recording, Recording.End.STOPPED);
        return true;
    }

    /** Whether {@code player} records on {@code craft}'s interface now. */
    public static boolean recordingOn(UUID player, InterfaceCraft craft) {
        Recording recording = RUNNING.get(player);
        return recording != null && recording.craft == craft;
    }

    /** Whether {@code player} records anywhere now. */
    public static boolean recording(UUID player) {
        return RUNNING.containsKey(player);
    }

    /** The draft kept for {@code player} from their last recording, if any. */
    public static Optional<Recipe> kept(UUID player) {
        return Optional.ofNullable(KEPT.get(player));
    }

    /** Drops {@code player}'s kept draft: they saved it. */
    public static void dropKept(UUID player) {
        KEPT.remove(player);
    }

    /** {@code craft}'s machines changed: its recordings look again on the next scheduler pass. */
    public static void wake(InterfaceCraft craft) {
        if (RUNNING.isEmpty()) {
            return;
        }
        for (Recording recording : RUNNING.values()) {
            if (recording.craft == craft) {
                craft.device().deviceLink().wake(recording.task);
            }
        }
    }

    /** {@code craft}'s interface was broken or unloaded: its recordings are cancelled. */
    public static void interfaceGone(InterfaceCraft craft) {
        if (RUNNING.isEmpty()) {
            return;
        }
        for (Recording recording : List.copyOf(RUNNING.values())) {
            if (recording.craft == craft) {
                craft.device().deviceLink().cancel(recording.task);
                cancel(recording);
            }
        }
    }

    /** {@code player} logged out: their recording is cancelled; a kept draft stays. */
    public static void loggedOut(UUID player) {
        Recording recording = RUNNING.remove(player);
        if (recording != null) {
            recording.craft.device().deviceLink().cancel(recording.task);
        }
    }

    static void cancel(Recording recording) {
        if (RUNNING.remove(recording.player.getUUID(), recording)) {
            tell(recording.player, Component.translatable(RecordContent.CANCELLED_KEY));
        }
    }

    /** {@code recording} ended: what it saw is kept for its player when it makes a recipe. */
    static void ended(Recording recording, Recording.End end) {
        if (!RUNNING.remove(recording.player.getUUID(), recording)) {
            return;
        }
        Optional<Recipe> recipe = recording.recipe();
        Component message = recipe.isPresent()
                ? Component.translatable(RecordContent.DONE_KEY)
                : Component.translatable(RecordContent.NOTHING_KEY);
        if (recipe.isPresent() && recording.outputsCut()) {
            message = message.copy().append(" ").append(Component.translatable(RecordContent.OUTPUTS_CUT_KEY));
        }
        if (end == Recording.End.TIMED_OUT) {
            message = Component.translatable(RecordContent.TIMED_OUT_KEY).append(": ").append(message);
        }
        recipe.ifPresent(found -> KEPT.put(recording.player.getUUID(), found));
        tell(recording.player, message);
    }

    private static void tell(ServerPlayer player, Component message) {
        tell(player, message, false);
    }

    /** Tells {@code player} {@code message}, above the hotbar when {@code bar}; a player without a connection not. */
    // A player made without a connection (a test's) has none; vanilla's field is not annotated.
    @SuppressWarnings("NullAway")
    static void tell(ServerPlayer player, Component message, boolean bar) {
        if (player.connection != null && !player.hasDisconnected()) {
            player.displayClientMessage(message, bar);
        }
    }
}
