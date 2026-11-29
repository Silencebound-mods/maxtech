// port-override: base=e0e45bf6116b6e60
package dev.silencebound.maxtech.lib.save;

import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.nio.file.Path;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/**
 * Port only (1.21.1): looks up saved data the way main's {@code LegacySavedData} does on 26.1, but takes nothing over.
 * 1.21.1 itself reads and writes {@code <namespace>_<path>.dat} ({@link #legacyName}) in the dimension's data folder
 * ({@link #legacyFolder}), the file main's 26.1 version moves to its own place, so here a lookup is the storage's
 * {@link SavedDataType#computeIfAbsent}: nothing is moved, written early or renamed to {@link #MIGRATED_SUFFIX}, and a
 * world later opened on 26.1 still finds its file there.
 *
 * <p>
 * Server thread only, like the storage.
 */
public final class LegacySavedData {
    /** The suffix 26.1 gives a taken-over 1.21.1 file; 1.21.1 never writes one. */
    public static final String MIGRATED_SUFFIX = ".migrated";

    private LegacySavedData() {
    }

    /** The server's {@code type} from the overworld's storage: the loaded data, else new data the storage saves. */
    public static <T extends SavedData> T computeIfAbsent(MinecraftServer server, SavedDataType<T> type) {
        return computeIfAbsent(server.overworld(), type);
    }

    /** {@code level}'s {@code type} from the level's own storage: the loaded data, else new data the storage saves. */
    public static <T extends SavedData> T computeIfAbsent(ServerLevel level, SavedDataType<T> type) {
        return computeIfAbsent(level.getDataStorage(), type);
    }

    /**
     * {@link #computeIfAbsent(ServerLevel, SavedDataType)} for any storage; tests use it with a storage of their own.
     */
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, SavedDataType<T> type) {
        return SavedDataType.computeIfAbsent(storage, type);
    }

    /**
     * The folder 1.21.1 keeps {@code dimension}'s saved data in, under the world folder {@code root}: {@code data} for
     * the overworld, {@code DIM-1/data} and {@code DIM1/data} for the nether and the end, else
     * {@code dimensions/<namespace>/<path>/data}.
     */
    public static Path legacyFolder(ResourceKey<Level> dimension, Path root) {
        return DimensionType.getStorageFolder(dimension, root).resolve("data");
    }

    /** The name, without {@code .dat}, 1.21.1 gives the file of the saved data {@code id}. */
    public static String legacyName(ResourceLocation id) {
        return id.getNamespace() + "_" + id.getPath().replace('/', '_');
    }
}
