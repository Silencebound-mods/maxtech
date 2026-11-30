package dev.silencebound.maxtech.lib.save;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Keeps MaxTech's saved data files recoverable. Every {@link CodecSavedData} save comes here ({@link #install}): the
 * file's tag is built on the server thread, and the rest runs as one task on the write queue, which on NeoForge is the
 * IO worker chain the game's own saved data uses ({@link #useWriteQueue}), so the tasks of all saves run in order and a
 * stopping server waits for them. A task:
 *
 * <ul>
 * <li>copies a file that could not be loaded to {@code <name>.dat.broken-<time>} ({@link #keepBroken}), once; it is
 * never deleted, and while the copy fails the file is not written;</li>
 * <li>else makes the file it replaces {@code <name>.dat.bak} ({@link #backUp}). Only a file that is good is backed up:
 * one that loaded whole or that a task here wrote whole; a file that could not be loaded stays bad until a write over
 * it succeeds, so it never replaces the backup;</li>
 * <li>writes the file atomically ({@link #writeAtomically}): a temp file, fsync, rename over the file.</li>
 * </ul>
 *
 * <p>
 * When {@code <name>.dat} is missing or cannot be loaded whole, the data loads from the backup if that loads whole
 * ({@link #computeIfAbsent}), with a warning in the log.
 *
 * <p>
 * Works per file, so data split over several files gets the same for each. Lookups on the server thread, like the
 * storage; the write tasks on the queue.
 */
public final class SavedDataFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Suffix of the previous good save of a file. */
    public static final String BACKUP = ".bak";
    /** Suffix, before a time stamp, of the copy kept of a file that could not be loaded. */
    public static final String BROKEN = ".broken-";
    /** Suffix of the file a write goes to before it is renamed over the real one. */
    public static final String TEMP = ".tmp";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    /** Files that could not be loaded and are not yet written over; true once the broken copy is kept. Queue only. */
    private static final Map<Path, Boolean> BAD = new ConcurrentHashMap<>();
    private static volatile Executor queue = Runnable::run;
    private static volatile boolean failAfterTemp;

    static {
        install();
    }

    private SavedDataFiles() {
    }

    /** Makes every {@link CodecSavedData} save go through {@link #save}; Lib's init calls it, lookups load it too. */
    public static void install() {
        CodecSavedData.installWriter(SavedDataFiles::save);
    }

    /**
     * Runs the write tasks on {@code writeQueue}, which must run them one after another in order; Lib's NeoForge side
     * sets NeoForge's IO worker. Until then they run at once on the saving thread.
     */
    public static void useWriteQueue(Executor writeQueue) {
        queue = writeQueue;
    }

    /**
     * Runs {@code task} on the write queue, after every task queued before it, for file work in a saved data folder
     * that must not race the queue (NeoForge's temp file cleanup lists the folder there). {@code task} must not throw:
     * on NeoForge's IO worker chain a task that throws stops every later task.
     */
    public static void runOnWriteQueue(Runnable task) {
        queue.execute(task);
    }

    /** Tests only: the next write fails after its temp file is written, as if the game stopped there. */
    public static void failNextWriteAfterTempForTests() {
        failAfterTemp = true;
    }

    /** {@return the backup of {@code file}: {@code <file>.bak}} */
    public static Path backupOf(Path file) {
        return file.resolveSibling(file.getFileName() + BACKUP);
    }

    /**
     * Saves {@code fileTag}, a copy nothing else holds, to {@code file} on the write queue; {@code broken}: the file
     * there could not be loaded.
     */
    public static void save(Path file, CompoundTag fileTag, boolean broken) {
        if (broken) {
            BAD.putIfAbsent(file, false);
        }
        queue.execute(() -> {
            try {
                write(file, fileTag);
            } catch (Throwable e) {
                // a task that throws would fail every later task on NeoForge's IO worker chain, so nothing else saves
                LOGGER.error("Could not save data {}: the file was not written", file, e);
            }
        });
    }

    private static void write(Path file, CompoundTag fileTag) {
        Boolean bad = BAD.get(file);
        if (bad == null) {
            try {
                backUp(file);
            } catch (IOException e) {
                LOGGER.warn("Could not back up saved data {} to {} before saving", file, backupOf(file), e);
            }
        } else if (!bad) {
            try {
                keepBroken(file).ifPresent(copy -> LOGGER
                        .error("Saved data {} could not be loaded; kept it as {} before saving over it", file, copy));
                BAD.put(file, true);
            } catch (IOException e) {
                LOGGER.error("Saved data {} could not be loaded nor copied aside; not saving over it", file, e);
                return;
            }
        }
        try {
            writeAtomically(file, fileTag);
            BAD.remove(file);
        } catch (IOException e) {
            LOGGER.error("Could not save data {}", file, e);
        }
    }

    /**
     * Writes {@code fileTag} compressed to {@code <file>.tmp}, forces it to disk and renames it over {@code file}, so
     * {@code file} is always either the old or the new file whole.
     */
    public static void writeAtomically(Path file, CompoundTag fileTag) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + TEMP);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temp))) {
            NbtIo.writeCompressed(fileTag, out);
        }
        try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
        if (failAfterTemp) {
            failAfterTemp = false;
            throw new IOException("Test: write stopped after the temp file " + temp);
        }
        move(temp, file);
        forceFolder(file);
    }

    /**
     * Makes {@code file}, as it is now, its backup before a save replaces it; nothing when there is no file. The backup
     * is a hard link where the file system has them (a save replaces the file by a rename, so the linked contents stay
     * as they are), else a copy, and is put in place by a rename, so a cut-off backup never replaces the last one.
     */
    public static void backUp(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Path backup = backupOf(file);
        Path temp = backup.resolveSibling(backup.getFileName() + TEMP);
        Files.deleteIfExists(temp);
        try {
            Files.createLink(temp, file);
        } catch (IOException | UnsupportedOperationException noLink) {
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING);
        }
        move(temp, backup);
        // renaming a link onto another link of the same file does nothing and leaves the temp name
        Files.deleteIfExists(temp);
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Forces the rename in {@code file}'s folder to disk where the system allows it (not on Windows). */
    private static void forceFolder(Path file) {
        Path folder = file.toAbsolutePath().getParent();
        if (folder == null) {
            return;
        }
        try (FileChannel channel = FileChannel.open(folder, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | RuntimeException notSupported) {
            // the rename is atomic either way; only its durability after a power cut depends on this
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
