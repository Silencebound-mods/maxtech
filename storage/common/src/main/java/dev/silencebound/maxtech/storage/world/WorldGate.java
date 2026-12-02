package dev.silencebound.maxtech.storage.world;

import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.security.Owned;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * One world device's research gate: the device works only while its owner's team has the unlock (an unowned device
 * always, as for every unowned thing), as the machines and tier-2 ports do. Gating work rather than crafting or
 * placement covers every way a device gets into the world. The answer is cached ({@link Gate.Cache}) until the owner,
 * the owner's team or its research changes; a device without the research sleeps on {@link Waiters}, which wakes
 * exactly those devices instead of their polling. Server thread.
 */
public final class WorldGate {
    private final Gate gate;
    private final Gate.Cache cache;
    private final Owned device;
    private final Runnable wake;
    private final Runnable woken = this::woken;
    private boolean asked;
    private boolean unlocked;
    private boolean waiting;

    /**
     * @param wake
     *            runs when research may have completed for the device's owner (its task should run again)
     */
    public WorldGate(ResourceLocation unlock, Owned device, Runnable wake) {
        this.gate = StorageResearch.gate(unlock);
        this.cache = gate.cache();
        this.device = device;
        this.wake = wake;
    }

    /** The unlock id this gate checks. */
    public ResourceLocation unlock() {
        return gate.unlock();
    }

    /** Whether the owner's team has the unlock; a device without it waits until research may have given it. */
    public boolean open(ServerLevel level) {
        OwnerRecord owner = device.ownerRecord();
        asked = true;
        unlocked = !owner.isOwned() || cache.test(level, owner);
        if (unlocked) {
            if (waiting) {
                waiting = false;
                Waiters.remove(gate, device);
            }
        } else if (!waiting) {
            waiting = true;
            Waiters.add(gate, device, woken);
        }
        return unlocked;
    }

    private void woken() {
        waiting = false;
        wake.run();
    }

    /** The last answer without asking again; true until first asked. */
    public boolean lastAnswer() {
        return !asked || unlocked;
    }

    /** The device is gone: it no longer waits. */
    public void removed() {
        if (waiting) {
            waiting = false;
            Waiters.remove(gate, device);
        }
    }
}
