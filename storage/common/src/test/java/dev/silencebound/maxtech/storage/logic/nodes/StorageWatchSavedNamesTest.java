package dev.silencebound.maxtech.storage.logic.nodes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.logic.WatchKind;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * A controller saves its rules' last values of other networks under keys that name the watch kind by its enum constant
 * ({@code ITEM_COUNT|...}, {@code LogicWorker.remoteValueKey}). The kinds were one enum, {@code WatchKind}, before
 * Storage's moved to {@link StorageWatch}; these are that enum's names, so a rename would lose saved values.
 */
class StorageWatchSavedNamesTest {
    @Test
    void storageKindsKeepTheirSavedNames() {
        assertEquals(Set.of("ITEM_COUNT", "POWER", "JOB_FINISHED", "SENSOR", "DEVICE", "LOAD", "DEVICE_COUNT", "FULL",
                "ENERGY", "ENERGY_CAPACITY", "BYTES_USED", "BYTES_TOTAL", "CRAFT_JOBS", "CRAFT_CPUS", "ITEM_MOVES",
                "CRAFT_FAILED", "TERMINAL_OPENED", "STOCK", "POOL", "POOL_IDLE", "SHED_LEVEL", "TASK", "ALARMS",
                "HOLOGRAM_CLICKED", "HOLOGRAM_PLAYERS"), names(StorageWatch.values()));
    }

    @Test
    void coreKindsKeepTheirSavedNames() {
        assertEquals(Set.of("REDSTONE", "DAYTIME", "WEATHER", "PLAYERS_NEAR", "VARIABLE", "RULE_CALLED", "CHANNEL"),
                names(WatchKind.values()));
    }

    private static Set<String> names(Enum<?>[] kinds) {
        Set<String> names = new TreeSet<>();
        for (Enum<?> kind : kinds) {
            names.add(kind.name());
        }
        return names;
    }
}
