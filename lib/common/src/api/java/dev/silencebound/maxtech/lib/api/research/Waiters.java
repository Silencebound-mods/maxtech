package dev.silencebound.maxtech.lib.api.research;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.security.Owned;
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

/**
 * Machines sleeping until a {@link Gate} may open for their owner, so research wakes exactly those instead of machines
 * polling. A machine whose gate is closed adds itself; when its owner's team completes an entry granting that gate, or
 * its owner changes team, its owner's team takes a legacy team's progress ({@link LegacyImport}), or its tree's mode
 * turns {@link ResearchMode#OFF} ({@link ResearchTrees#modeChanged}), it is removed and its wake action runs once, and
 * it checks its gate again (and adds itself again if still closed). A machine that is broken or unloaded removes
 * itself. Everything is forgotten when the server stops.
 * <p>
 * Threading: server thread only. A wake action runs inside the completing call and must not block.
 */
@ApiStatus.Experimental
public final class Waiters {
    private static final Reference2ObjectLinkedOpenHashMap<Gate, Reference2ObjectLinkedOpenHashMap<Owned, Runnable>> WAITING = new Reference2ObjectLinkedOpenHashMap<>();

    private Waiters() {
    }

    /**
     * {@code device} waits for {@code gate}; {@code wake} runs once when it may have opened. Adding a device again for
     * the same gate replaces its wake action.
     */
    public static void add(Gate gate, Owned device, Runnable wake) {
        Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
        if (devices == null) {
            devices = new Reference2ObjectLinkedOpenHashMap<>();
            WAITING.put(gate, devices);
        }
        devices.put(device, wake);
    }

    /** {@code device} no longer waits for {@code gate}; whether it did. */
    public static boolean remove(Gate gate, Owned device) {
        Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
        if (devices == null || devices.remove(device) == null) {
            return false;
        }
        if (devices.isEmpty()) {
            WAITING.remove(gate);
        }
        return true;
    }

    /** {@code device} no longer waits for any gate (broken or unloaded). */
    public static void removeAll(Owned device) {
        for (Gate gate : WAITING.keySet().toArray(new Gate[0])) {
            remove(gate, device);
        }
    }

    /** Whether {@code device} waits for {@code gate}. */
    public static boolean isWaiting(Gate gate, Owned device) {
        Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
        return devices != null && devices.containsKey(device);
    }

    /** How many devices wait, counted once per gate; for tests. */
    public static int count() {
        int count = 0;
        for (Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices : WAITING.values()) {
            count += devices.size();
        }
        return count;
    }

    /** {@code team} completed {@code entry}: wakes the devices of the team's owners waiting on gates it grants. */
    static void completed(ResearchState team, ResearchTree.Entry entry) {
        if (WAITING.isEmpty()) {
            return;
        }
        ResearchData data = team.data();
        ResearchTree index = data.index();
        List<Runnable> wake = new ArrayList<>();
        // Copied: a woken device may add or remove itself before the loop ends.
        for (Gate gate : WAITING.keySet().toArray(new Gate[0])) {
            if (gate.tree() != team.tree() || !gate.grants(index, entry.index())) {
                continue;
            }
            Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
            if (devices == null) {
                continue;
            }
            for (Owned device : devices.keySet().toArray(new Owned[0])) {
                OwnerRecord owner = device.ownerRecord();
                if (owner.isOwned() && data.stateOf(owner.owner()) == team) {
                    take(gate, devices, device, wake);
                }
            }
        }
        run(wake);
    }

    /** {@code player}'s team may have changed: wakes every device they own, whatever it waits for. */
    static void teamChanged(UUID player) {
        if (WAITING.isEmpty()) {
            return;
        }
        List<Runnable> wake = new ArrayList<>();
        for (Gate gate : WAITING.keySet().toArray(new Gate[0])) {
            Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
            if (devices == null) {
                continue;
            }
            for (Owned device : devices.keySet().toArray(new Owned[0])) {
                if (device.ownerRecord().isOwner(player)) {
                    take(gate, devices, device, wake);
                }
            }
        }
        run(wake);
    }

    /** {@code team} took a legacy team's progress: wakes the devices its owners have waiting in its tree. */
    static void wakeTeam(ResearchState team) {
        if (WAITING.isEmpty()) {
            return;
        }
        ResearchData data = team.data();
        List<Runnable> wake = new ArrayList<>();
        for (Gate gate : WAITING.keySet().toArray(new Gate[0])) {
            Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.get(gate);
            if (devices == null || gate.tree() != team.tree()) {
                continue;
            }
            for (Owned device : devices.keySet().toArray(new Owned[0])) {
                OwnerRecord owner = device.ownerRecord();
                if (owner.isOwned() && data.stateOf(owner.owner()) == team) {
                    take(gate, devices, device, wake);
                }
            }
        }
        run(wake);
    }

    /** Wakes every device waiting on a gate of {@code tree}; its mode turned off, which opens every gate. */
    static void wakeAll(TreeSpec tree) {
        if (WAITING.isEmpty()) {
            return;
        }
        List<Runnable> wake = new ArrayList<>();
        for (Gate gate : WAITING.keySet().toArray(new Gate[0])) {
            if (gate.tree() != tree) {
                continue;
            }
            Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices = WAITING.remove(gate);
            if (devices != null) {
                for (Owned device : devices.keySet().toArray(new Owned[0])) {
                    Runnable action = devices.get(device);
                    if (action != null) {
                        wake.add(action);
                    }
                }
            }
        }
        run(wake);
    }

    private static void take(Gate gate, Reference2ObjectLinkedOpenHashMap<Owned, Runnable> devices, Owned device,
            List<Runnable> wake) {
        Runnable action = devices.remove(device);
        if (action != null) {
            wake.add(action);
        }
        if (devices.isEmpty()) {
            WAITING.remove(gate);
        }
    }

    private static void run(List<Runnable> wake) {
        for (int i = 0; i < wake.size(); i++) {
            wake.get(i).run();
        }
    }

    /** Forgets every waiting device; the server stopped. */
    static void clear() {
        WAITING.clear();
    }
}
