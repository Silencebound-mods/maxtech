package dev.silencebound.maxtech.lib.save;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Looks up saved data and takes over what a 1.21.1 world saved (owner decision 2026-11-28): MaxTech's saved data looks
 * itself up through {@link #computeIfAbsent(MinecraftServer, SavedDataType)} (the overworld's storage) or
 * {@link #computeIfAbsent(ServerLevel, SavedDataType)} (a level's own) instead of the storage's
 * {@code computeIfAbsent}.
 *
 * <p>
 * 1.21.1 names a file {@code <namespace>_<path>.dat} ({@link #legacyName}) in the dimension's data folder, for the
 * overworld the world's {@code data} ({@link #legacyFolder}). 26.1 reads
 * {@code dimensions/<dimension namespace>/<dimension path>/data/<namespace>/<path>.dat}, and its world upgrade moves
 * only vanilla's files there, so a MaxTech file stays where 1.21.1 wrote it. When the new file is missing and the old
 * one exists, the old one is parsed with the type's codec (the data inside carries its {@code data_version}, so
 * {@link SaveFormat}'s steps run as usual), written to the new place, and then renamed to {@code <name>.dat.migrated}.
 * The rename keeps a stale copy from being loaded again later (a lost new file or a world taken back to 1.21.1 would
 * otherwise bring back old cell contents) while the old data stays on disk. Nothing is renamed before the new file is
 * written; a file that does not parse (strictly, a partial result is not used) is left as it is, with an error in the
 * log, and the data starts fresh, so the owner can recover it by hand. A {@code .migrated} file that exists already is
 * never overwritten; the new one gets {@code .migrated.1}, {@code .2} and so on. When the new file exists it always
 * wins, the old one is not touched and a warning says so.
 *
 * <p>
 * Server thread only, like the storage. After the first lookup the data is cached by the storage, so a lookup costs the
 * storage's own map lookup.
 */
public final class LegacySavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Where the 1.21.1 port keeps a codec result that is not a compound (a list, say) inside the file's {@code data}
     * compound; 26.1 saves such a result as {@code data} itself.
     */
    static final String PORT_VALUE = "port_value";
    /** What a taken-over 1.21.1 file's name gets appended. */
    public static final String MIGRATED_SUFFIX = ".migrated";

    private LegacySavedData() {
    }

    /**
     * The server's {@code type} from the overworld's storage: the loaded data, else the data a 1.21.1 world saved, else
     * new data the storage keeps and saves.
     */
    public static <T extends SavedData> T computeIfAbsent(MinecraftServer server, SavedDataType<T> type) {
        return computeIfAbsent(server.overworld(), type);
    }

    /**
     * {@code level}'s {@code type} from the level's own storage: the loaded data, else the data a 1.21.1 world saved
     * for this dimension ({@link #legacyFolder}), else new data the storage keeps and saves.
     */
    public static <T extends SavedData> T computeIfAbsent(ServerLevel level, SavedDataType<T> type) {
        SavedDataStorage storage = level.getDataStorage();
        T data = storage.get(type);
        if (data != null) {
            return data;
        }
        Path root = level.getServer().getWorldPath(LevelResource.ROOT).normalize();
        return computeIfAbsent(storage, level, DimensionType.getStorageFolder(level.dimension(), root).resolve("data"),
                legacyFolder(level.dimension(), root), type);
    }

    /**
     * The folder 1.21.1 kept {@code dimension}'s saved data in, under the world folder {@code root}: {@code data} for
     * the overworld, {@code DIM-1/data} and {@code DIM1/data} for the nether and the end, else the same
     * {@code dimensions/<namespace>/<path>/data} 26.1 uses. 26.1's world upgrade moves only vanilla's files out of the
     * first three, and leaves a folder that still holds other files in place.
     */
    public static Path legacyFolder(ResourceKey<Level> dimension, Path root) {
        Path folder;
        if (dimension.equals(Level.OVERWORLD)) {
            folder = root;
        } else if (dimension.equals(Level.NETHER)) {
            folder = root.resolve("DIM-1");
        } else if (dimension.equals(Level.END)) {
            folder = root.resolve("DIM1");
        } else {
            folder = DimensionType.getStorageFolder(dimension, root);
        }
        return folder.resolve("data");
    }

    /**
     * {@link #computeIfAbsent(MinecraftServer, SavedDataType)} for any storage: {@code dataFolder} is the folder
     * {@code storage} reads from, {@code legacyFolder} the folder 1.21.1 wrote the same data to, and {@code level} the
     * level the storage belongs to (it decodes level-aware codecs). Tests use it with a storage of their own.
     */
    public static <T extends SavedData> T computeIfAbsent(SavedDataStorage storage, ServerLevel level, Path dataFolder,
            Path legacyFolder, SavedDataType<T> type) {
        T data = storage.get(type);
        if (data != null) {
            return data;
        }
        Path file = type.id().withSuffix(".dat").resolveAgainst(dataFolder);
        Path legacy = legacyFolder.resolve(legacyName(type.id()) + ".dat");
        if (Files.exists(file) && Files.isRegularFile(legacy)) {
            LOGGER.warn(
                    "Saved data {} has a new file {} and a 1.21.1 file {}; the new one wins, the old one is ignored",
                    type.id(), file, legacy);
        } else if (Files.isRegularFile(legacy)) {
            T loaded = load(storage, level, type, legacy);
            if (loaded != null) {
                storage.set(type, loaded);
                if (write(level, type, loaded, file)) {
                    retire(legacy);
                }
                LOGGER.info("Loaded saved data {} from the 1.21.1 file {}", type.id(), legacy);
                return loaded;
            }
        }
        return storage.computeIfAbsent(type);
    }

    /** The name, without {@code .dat}, 1.21.1 gives the file of the saved data {@code id}. */
    public static String legacyName(Identifier id) {
        return id.getNamespace() + "_" + id.getPath().replace('/', '_');
    }

    private static <T extends SavedData> @Nullable T load(SavedDataStorage storage, ServerLevel level,
            SavedDataType<T> type, Path legacy) {
        try {
            CompoundTag tag = storage.readTagFromDisk(legacy, type.dataFixType(),
                    SharedConstants.getCurrentVersion().dataVersion().version());
            Tag body = tag.get("data");
            if (body instanceof CompoundTag compound && compound.size() == 1 && compound.contains(PORT_VALUE)) {
                body = compound.get(PORT_VALUE);
            }
            if (body == null) {
                LOGGER.error("The 1.21.1 file {} of saved data {} has no data; leaving it as it is, starting fresh",
                        legacy, type.id());
                return null;
            }
            RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            DataResult<T> parsed = type.codecFactory().create(level).parse(ops, body);
            if (parsed.result().isEmpty()) {
                LOGGER.error("Failed to parse the 1.21.1 saved data {} in {}; leaving it as it is, starting fresh: {}",
                        type.id(), legacy, parsed.error().map(DataResult.Error::message).orElse("unknown error"));
                return null;
            }
            return parsed.result().get();
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not read the 1.21.1 file {} of saved data {}; leaving it as it is, starting fresh",
                    legacy, type.id(), e);
            return null;
        }
    }

    /** Writes {@code data} to {@code file} as the storage would, through a temporary file; true when it is there. */
    private static <T extends SavedData> boolean write(ServerLevel level, SavedDataType<T> type, T data, Path file) {
        try {
            RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            CompoundTag out = new CompoundTag();
            out.put("data", type.codecFactory().create(level).encodeStart(ops, data).getOrThrow());
            NbtUtils.addCurrentDataVersion(out);
            Path folder = Objects.requireNonNull(file.getParent());
            Files.createDirectories(folder);
            Path temp = Files.createTempFile(folder, file.getFileName().toString(), ".tmp");
            try {
                NbtIo.writeCompressed(out, temp);
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
            removeStrayTemps(folder, file.getFileName().toString());
            return Files.isRegularFile(file);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not write saved data {} to {}; keeping the 1.21.1 file", type.id(), file, e);
            return false;
        }
    }

    /** Deletes temporary files an earlier crash left next to {@code name}; a failure is only logged. */
    private static void removeStrayTemps(Path folder, String name) {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder,
                path -> path.getFileName().toString().startsWith(name) && path.toString().endsWith(".tmp"))) {
            for (Path stray : stream) {
                Files.deleteIfExists(stray);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not remove stray temporary files next to {}", name, e);
        }
    }

    /**
     * Renames {@code legacy} to {@code <name>.migrated}; when that exists already (a file of an earlier take-over is
     * never overwritten) to {@code <name>.migrated.1}, {@code .2} and so on.
     */
    private static void retire(Path legacy) {
        Path migrated = legacy.resolveSibling(legacy.getFileName() + MIGRATED_SUFFIX);
        for (int n = 1; Files.exists(migrated, LinkOption.NOFOLLOW_LINKS) && n < 1000; n++) {
            migrated = legacy.resolveSibling(legacy.getFileName() + MIGRATED_SUFFIX + "." + n);
        }
        try {
            Files.move(legacy, migrated);
        } catch (IOException e) {
            LOGGER.warn("Could not rename the taken-over 1.21.1 file {} to {}; the new file wins anyway", legacy,
                    migrated, e);
        }
    }
}
