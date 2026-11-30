package dev.silencebound.maxtech.lib.save;

import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.nio.file.Path;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Looks up saved data where the game keeps it, {@code <namespace>_<path>.dat} ({@link #legacyName}) in the dimension's
 * data folder ({@link #legacyFolder}): a lookup is the storage's {@link SavedDataType#computeIfAbsent}, so nothing is
 * moved, written early or renamed to {@link #MIGRATED_SUFFIX}, and a world later opened on a 26.1 build, which takes
 * the file over to its own place, still finds it there. The lookup goes through {@link SavedDataFiles}, which loads the
 * backup when the file is missing or broken.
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
        DimensionDataStorage storage = level.getDataStorage();
        T loaded = SavedDataType.get(storage, type);
        if (loaded instanceof CodecSavedData data && !data.loadedUnchecked()) {
            return loaded;
        }
        Path root = level.getServer().getWorldPath(LevelResource.ROOT).normalize();
        return computeIfAbsent(storage, legacyFolder(level.dimension(), root), level.registryAccess(), type);
    }

    /**
     * {@link #computeIfAbsent(ServerLevel, SavedDataType)} for any storage, whose files are in {@code folder} and which
     * loads with {@code registries}; tests use it with a storage of their own.
     */
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, Path folder,
            HolderLookup.Provider registries, SavedDataType<T> type) {
        return SavedDataFiles.computeIfAbsent(storage, folder, registries, type);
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
