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
 * A group lead's energy draw: a task on its network's scheduler that, every {@link #INTERVAL_TICKS}, takes the MU owed
 * since the last payment from the network ({@link #drawPerSecond}: a flat amount per projector plus an amount per block
 * of panel area, {@code holograms.energyPerProjector} and {@code holograms.energyPerPanelBlock}). The panel is lit only
 * while the network pays in full and the owner's team has the {@code hologram_projector} unlock (Holographic Displays
 * research); otherwise it goes dark. Off a network the task waits until the network changes and owes nothing for the
 * time between; without the research it waits until research may have completed. Members other than the lead pay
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
        if (paidUntil < 0 || gameTime < paidUntil) {
            // First run since joining a network: light up if the network has any energy, pay from the next run on.
            paidUntil = gameTime;
            carry = 0;
            projector.setLit(hasEnergy(transfer.network()));
            return INTERVAL_TICKS;
        }
        long ticks = gameTime - paidUntil;
        long rate = drawPerSecond();
        long twentieths = rate > 0 && ticks > (Long.MAX_VALUE - carry) / rate ? Long.MAX_VALUE : ticks * rate + carry;
        long owed = twentieths / 20;
        carry = twentieths % 20;
        paidUntil = gameTime;
        boolean paid = owed <= 0;
        if (!paid) {
            FeBuffer buffer = transfer.network().energyBuffer();
            paid = buffer != null && buffer.tryConsume(owed);
            if (paid) {
                drained += owed;
            }
        }
        projector.setLit(paid);
        return INTERVAL_TICKS;
    }

    private static boolean hasEnergy(NetworkState network) {
        FeBuffer buffer = network.energyBuffer();
        return buffer != null && buffer.stored() > 0;
    }
}
