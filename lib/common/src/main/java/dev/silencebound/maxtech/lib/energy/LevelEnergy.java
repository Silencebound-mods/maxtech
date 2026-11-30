package dev.silencebound.maxtech.lib.energy;

import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.energy.EnergyScheduler;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.platform.Platform;
import net.minecraft.server.level.ServerLevel;

/**
 * Owns one {@link EnergyScheduler} per server level and ticks it at the end of the level tick, after the task
 * scheduler, so energy passes see the declarations every block entity and task made this tick (MLE). Schedulers die
 * with their level ({@link LevelState}). Server thread only; a tick with no network to run costs one map lookup and two
 * compares.
 */
public final class LevelEnergy {
    private static final LevelState.Slot<EnergyScheduler> LEVELS = LevelState
            .slot(level -> new EnergyScheduler(level::getGameTime));

    private LevelEnergy() {
    }

    /** Hooks the schedulers into the level tick and {@link EnergyNetworks}; called once from Lib's init. */
    public static void bootstrap() {
        EnergyNetworks.setLevelSource(LevelEnergy::of);
        Platform.get().lifecycle().onServerLevelTickEnd(LevelEnergy::tickLevel);
    }

    /** The level's energy scheduler, made on first use. */
    public static EnergyScheduler of(ServerLevel level) {
        return LEVELS.get(level);
    }

    private static void tickLevel(ServerLevel level) {
        EnergyScheduler scheduler = LEVELS.getIfPresent(level);
        if (scheduler != null) {
            scheduler.tick();
        }
    }
}
