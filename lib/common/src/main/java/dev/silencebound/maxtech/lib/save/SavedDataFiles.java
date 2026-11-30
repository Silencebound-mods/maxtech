package dev.silencebound.maxtech.lib.save;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Keeps MaxTech's saved data files recoverable. NeoForge already writes each file atomically (temp file, fsync, rename;
 * see the neoforge-1-21-1 skill), so a cut-off save leaves the old file whole. On top of that:
 *
 * <ul>
 * <li>Before a save replaces {@code <name>.dat}, the file it replaces becomes {@code <name>.dat.bak} ({@link #backUp}),
 * so one good save survives a file that is later damaged on disk or written broken.</li>
 * <li>When {@code <name>.dat} is missing or cannot be loaded whole, the data loads from the backup if that loads whole
 * ({@link #computeIfAbsent}), with a warning in the log.</li>
 * <li>A file that could not be loaded is copied to {@code <name>.dat.broken-<time>} before the first save replaces it
 * ({@link #keepBroken}); it is never deleted, and if the copy fails the data is not saved at all.</li>
 * </ul>
 *
 * <p>
 * Works per file, so data split over several files gets the same for each. Server thread only, like the storage.
 */
public final class SavedDataFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Suffix of the previous good save of a file. */
    public static final String BACKUP = ".bak";
    /** Suffix, before a time stamp, of the copy kept of a file that could not be loaded. */
    public static final String BROKEN = ".broken-";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    static {
        install();
    }

    private SavedDataFiles() {
    }

    /** Makes every {@link CodecSavedData} save call {@link #beforeSave}; Lib's init calls it, lookups load it too. */
    public static void install() {
        CodecSavedData.installBeforeSave(SavedDataFiles::beforeSave);
    }

    /** {@return the backup of {@code file}: {@code <file>.bak}} */
    public static Path backupOf(Path file) {
        return file.resolveSibling(file.getFileName() + BACKUP);
    }

    /**
     * Makes {@code file}, as it is now, its backup before a save replaces it; nothing when there is no file. The backup
     * is a hard link where the file system has them (NeoForge replaces the file by a rename, so the linked contents
     * stay as they are), else a copy, and is put in place by a rename, so a cut-off backup never replaces the last one.
     */
    public static void backUp(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Path backup = backupOf(file);
        Path temp = backup.resolveSibling(backup.getFileName() + ".tmp");
        Files.deleteIfExists(temp);
        try {
            Files.createLink(temp, file);
        } catch (IOException | UnsupportedOperationException noLink) {
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            Files.move(temp, backup, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, backup, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Copies {@code file}, which could not be loaded, to {@code <file>.broken-<time>} (with {@code -<n>} when that name
     * is taken); {@return the copy, or empty when there is no file}
     */
    public static Optional<Path> keepBroken(Path file) throws IOException {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        String name = file.getFileName() + BROKEN + LocalDateTime.now(ZoneId.systemDefault()).format(STAMP);
        Path copy = file.resolveSibling(name);
        for (int n = 1; Files.exists(copy); n++) {
            copy = file.resolveSibling(name + "-" + n);
        }
        Files.copy(file, copy, StandardCopyOption.COPY_ATTRIBUTES);
        return Optional.of(copy);
    }

    /**
     * What a save of dirty data does before NeoForge writes {@code file}: copies a file that could not be loaded aside
     * ({@code broken}), else backs the file up. {@return false when the broken file could not be copied, so it must not
     * be replaced} A failed backup is logged and the save goes on: the write itself is still atomic.
     */
    public static boolean beforeSave(Path file, boolean broken) {
        if (broken) {
            try {
                keepBroken(file).ifPresent(copy -> LOGGER
                        .error("Saved data {} could not be loaded; kept it as {} before saving over it", file, copy));
                return true;
            } catch (IOException e) {
                LOGGER.error("Saved data {} could not be loaded nor copied aside; not saving over it", file, e);
                return false;
            }
        }
        try {
            backUp(file);
        } catch (IOException e) {
            LOGGER.warn("Could not back up saved data {} to {} before saving", file, backupOf(file), e);
        }
        return true;
    }

    /**
     * {@code type}'s data in {@code storage}, whose files are in {@code folder}: the loaded data, else the backup's
     * when the file is missing or could not be loaded whole and the backup loads whole, else new data the storage keeps
     * and saves (or what could be read of the file). Data that does not come from the file it will be saved to is
     * marked dirty, so the next save writes that file again.
     *
     * <p>
     * Only the first lookup after a load does more than the storage's own lookup.
     */
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, Path folder,
            HolderLookup.Provider registries, SavedDataType<T> type) {
        T loaded = SavedDataType.get(storage, type);
        if (loaded != null && !((CodecSavedData) loaded).loadedUnchecked()) {
            return loaded;
        }
        return settle(storage, folder.resolve(type.fileName() + ".dat"), registries, type, loaded);
    }

    private static <T extends SavedData> T settle(DimensionDataStorage storage, Path file,
            HolderLookup.Provider registries, SavedDataType<T> type, @Nullable T loaded) {
        if (loaded != null) {
            ((CodecSavedData) loaded).markChecked();
            if (!((CodecSavedData) loaded).keepsUnreadableFile()) {
                return loaded;
            }
        }
        boolean fileThere = Files.exists(file);
        T backup = readBackup(file, registries, type);
        if (backup != null) {
            if (fileThere) {
                LOGGER.warn("Saved data '{}' ({}) could not be loaded whole; loaded its backup {} from the save before",
                        type.id(), file, backupOf(file));
                ((CodecSavedData) backup).markUnreadable();
            } else {
                LOGGER.warn("Saved data '{}' ({}) is missing; loaded its backup {} from the save before", type.id(),
                        file, backupOf(file));
            }
            storage.set(type.fileName(), backup);
            backup.setDirty();
            return backup;
        }
        if (loaded != null) {
            return loaded;
        }
        T fresh = type.bind(type.constructor().get());
        if (fileThere) {
            LOGGER.error(
                    "Saved data '{}' ({}) could not be loaded and has no usable backup; it starts empty and the file"
                            + " is kept as {}<time> before the first save",
                    type.id(), file, file.getFileName() + BROKEN);
            ((CodecSavedData) fresh).markUnreadable();
        }
        storage.set(type.fileName(), fresh);
        return fresh;
    }

    /** The backup of {@code file} loaded through {@code type}, or null when there is none or it is not whole. */
    private static <T extends SavedData> @Nullable T readBackup(Path file, HolderLookup.Provider registries,
            SavedDataType<T> type) {
        Path backup = backupOf(file);
        if (!Files.isRegularFile(backup)) {
            return null;
        }
        CompoundTag tag;
        try {
            tag = NbtIo.readCompressed(backup, NbtAccounter.unlimitedHeap());
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Backup {} of saved data '{}' could not be read", backup, type.id(), e);
            return null;
        }
        T data = type.factory().deserializer().apply(tag.getCompound("data"), registries);
        if (data == null || ((CodecSavedData) data).keepsUnreadableFile()) {
            LOGGER.error("Backup {} of saved data '{}' could not be loaded whole; not using it", backup, type.id());
            return null;
        }
        ((CodecSavedData) data).markChecked();
        return data;
    }
}
