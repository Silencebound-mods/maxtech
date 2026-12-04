package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.lib.energy.FeBuffer;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import dev.silencebound.maxtech.storage.research.ResearchGates;
import dev.silencebound.maxtech.storage.world.WorldGate;
import net.minecraft.server.level.ServerLevel;

/**
 * A group lead's energy draw: a task on its network's scheduler that runs once every {@link #INTERVAL_TICKS} per lead
 * and takes the MU owed since the last payment from the network ({@link #drawPerSecond}: a flat amount per projector
 * plus an amount per block of panel area, {@code holograms.energyPerProjector} and
 * {@code holograms.energyPerPanelBlock}). A dark panel lights only once the powered network pays its first interval in
 * advance, so there is no free first second; it stays lit while the network pays in full and the owner's team has the
 * {@code hologram_projector} unlock (Holographic Displays research), and goes dark otherwise. A failed payment starts
 * over with the advance. Off a network or stopped, the task waits and owes nothing for the time between
 * ({@link #reset}); without the research it waits until research may have completed. Members other than the lead pay
 * nothing. Server thread.
 */
final class ProjectorPower implements StorageTask {
    /** Ticks between payments. */
    static final int INTERVAL_TICKS = 20;

    private final HologramProjectorBlockEntity projector;
    private final WorldGate gate;
    /** Game time paid up to; negative while not drawing. */
    private long paidUntil = -1;
    /** MU owed below a whole unit, carried to the next payment ({@code ticks x rate} in twentieths). */
    private long carry;
    private long drained;

    ProjectorPower(HologramProjectorBlockEntity projector) {
        this.projector = projector;
        this.gate = new WorldGate(ResearchGates.HOLOGRAM_PROJECTOR, projector, this::wake);
    }

    /**
     * MU per second a group of {@code projectors} projecting a panel of {@code area} blocks draws, from the config
     * values {@code perProjector} and {@code perBlock}. Pure.
     */
    static long drawPerSecond(int projectors, int area, long perProjector, long perBlock) {
        return Math.max(0, projectors) * Math.max(0, perProjector) + Math.max(0, area) * Math.max(0, perBlock);
    }

    /** MU per second this projector's group draws now, by the config. */
    long drawPerSecond() {
        return drawPerSecond(projector.groupColumns() * projector.groupRows(), projector.projector().area(),
                StorageServerConfig.HOLOGRAM_ENERGY_PER_PROJECTOR.getAsLong(),
                StorageServerConfig.HOLOGRAM_ENERGY_PER_PANEL_BLOCK.getAsLong());
    }

    void start() {
        projector.schedule(this);
    }

    /** The network, the group or research may have changed: look again on the next pass. */
    void wake() {
        projector.wake(this);
    }

    /** The network changed or the projector was stopped: the next run pays the first interval in advance again. */
    void reset() {
        paidUntil = -1;
        carry = 0;
    }

    /** The projector is gone: it no longer waits for research. */
    void removed() {
        gate.removed();
    }

    /** MU drawn since the block entity was made; for tests. */
    long drained() {
        return drained;
    }

    @Override
    public int run(StorageTransfer transfer, long gameTime) {
        if (!projector.isLead() || !(projector.getLevel() instanceof ServerLevel level)) {
            paidUntil = -1;
            return WAIT;
        }
        if (!gate.open(level)) {
            paidUntil = -1;
            projector.setLit(false);
            return WAIT;
        }
        NetworkState network = transfer.network();
        if (paidUntil < 0) {
            // Dark until the network pays the first interval in advance.
            carry = 0;
            boolean paid = network.isPowered() && pay(network, owed(INTERVAL_TICKS));
            paidUntil = paid ? gameTime + INTERVAL_TICKS : -1;
            projector.setLit(paid);
            return INTERVAL_TICKS;
        }
        if (gameTime < paidUntil) {
            // Woken inside an interval already paid for.
            return (int) Math.min(INTERVAL_TICKS, paidUntil - gameTime);
        }
        boolean paid = network.isPowered() && pay(network, owed(gameTime - paidUntil));
        paidUntil = paid ? gameTime : -1;
        if (!paid) {
            carry = 0;
        }
        projector.setLit(paid);
        return INTERVAL_TICKS;
    }

    /** MU owed for {@code ticks} at the current rate, keeping the part below a whole unit in {@link #carry}. */
    private long owed(long ticks) {
        long rate = drawPerSecond();
        long twentieths = rate > 0 && ticks > (Long.MAX_VALUE - carry) / rate ? Long.MAX_VALUE : ticks * rate + carry;
        carry = twentieths % 20;
        return twentieths / 20;
    }

    /** Takes {@code owed} MU from the network's buffer, all or nothing. */
    private boolean pay(NetworkState network, long owed) {
        if (owed <= 0) {
            return true;
        }
        FeBuffer buffer = network.energyBuffer();
        if (buffer == null || !buffer.tryConsume(owed)) {
            return false;
        }
        drained += owed;
        return true;
    }
}
