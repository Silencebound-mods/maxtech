package dev.silencebound.maxtech.storage.cell;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.ListBuilder;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.resource.KeyCounts;
import dev.silencebound.maxtech.lib.resource.KeyPalette;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageProvider;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Every storage cell's contents, in the Overworld's save data, keyed by the id on the cell item (PRD 7.2, Persistence).
 * Cells keep their contents wherever the item goes: into another drive, a chest, another dimension. Each cell is one
 * Lib {@link KeyCounts} (all cells share one registry of stored keys, {@link CellKeys}) and is saved as a
 * {@link KeyPalette} of {@link StoredKey}s (ADR-0017; saves of version 1 named {@code StackKey}s and are migrated on
 * load).
 *
 * <p>
 * The cells are saved in {@link #SHARDS} files, {@code data/maxtech_storage_cells_<n>.dat} ({@link CellShard}), so a
 * damaged file takes only its cells out of use and a save writes only the files whose cells changed. A cell's file
 * follows from its id ({@link #shardOf}): blocks of 8 consecutive ids dealt round the files, so cells made together
 * (one drive's) mostly share a file while one file holds about a sixteenth of the cells. Each file is written through
 * Lib's {@code SavedDataFiles}, with its own backup that loads when the file cannot. A file that neither it nor its
 * backup can load keeps every cell of its ids out of use (they do not mount, and no new id goes to it) and is never
 * written, so it can be repaired by hand. A world saved in the single file {@code maxtech_storage_cells.dat}
 * ({@link #TYPE}, {@link #CODEC}'s format) is split on its first load: all files are written, then the old file is
 * renamed to {@code .migrated} and never deleted.
 *
 * <p>
 * Saving rewrites only the cells that changed: each cell keeps the tag it was last saved or loaded as (and its whole
 * list entry) and reuses it while its counts are clean, so a save costs one palette encoding per changed cell, and each
 * key is encoded once per file saved however many of its cells hold it. The vanilla save encodes on the server thread
 * (a snapshot) and writes the result off it. The palette is read key by key: a key that no longer loads (an item or
 * fluid of a removed mod) is kept as saved with its count ({@link KeptKeys}) and written back unchanged, while
 * everything else in the cell stays usable. Only contents whose palette itself is broken are kept whole and keep the
 * cell out of use, so nothing is deleted.
 *
 * <p>
 * Server thread only.
 */
public final class CellStorage extends CodecSavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** How many files the cells are saved in. Fixed: a cell's file follows from its id. */
    public static final int SHARDS = 16;
    /** Consecutive ids per block dealt to one file: 8. */
    private static final int BLOCK_BITS = 3;
    /**
     * Where new ids start after the single old file was lost: ids are handed out one by one from 1, so every cell item
     * of that world has a smaller id unless it made over four billion cells.
     */
    static final long LOST_FILE_IDS = 1L << 32;
    private static volatile boolean failRename;
    /** How long a split waits for the write queue to start its files. */
    private static final long SPLIT_WAIT_SECONDS = 60;
    static final Codec<KeyPalette<StoredKey<?>>> PALETTE = KeyPalette.codec(StoredKey.CODEC);
    /** The palette with its keys left undecoded, so each key can fail on its own. */
    private static final Codec<KeyPalette<Dynamic<?>>> RAW_PALETTE = KeyPalette.codec(Codec.PASSTHROUGH);
    /** {@link KeyPalette#codec}'s field names, for {@link #encodeContents}. */
    private static final String PALETTE_KEYS = "keys";
    private static final String PALETTE_INDICES = "indices";
    private static final String PALETTE_COUNTS = "counts";
    /**
     * Next to the palette, per entry the bytes it took when saved (-1 when not known), so a kept entry reserves exactly
     * that ({@link KeptKeys}). Written since StoredKey part b1; older saves and builds go without it.
     */
    private static final String PALETTE_BYTES = "bytes";
    static final String NEXT_ID = "next_id";
    static final String CELLS = "cells";
    static final String ID = "id";
    static final String LOST_BELOW = "lost_below";
    private static final String CONTENTS = "contents";
    private static final String HOME_DIMENSION = "home_dimension";
    private static final String HOME_POS = "home_pos";

    /** All cells in one tag: the format of the single file before the split, and of test round trips. */
    public static final Codec<CellStorage> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<T> encode(CellStorage storage, DynamicOps<T> ops, T prefix) {
            return storage.encode(ops, prefix);
        }

        @Override
        public <T> DataResult<Pair<CellStorage, T>> decode(DynamicOps<T> ops, T input) {
            return CellStorage.decode(ops, input).map(storage -> Pair.of(storage, input));
        }
    };
    /** The single file the cells were saved in before the split, {@code data/maxtech_storage_cells.dat}. */
    public static final SavedDataType<CellStorage> TYPE = StorageSaveFormats.savedData(MaxtechStorage.id("cells"),
            CellStorage::new, CODEC);
    private static final List<SavedDataType<CellShard>> SHARD_TYPES = shardTypes();
    private static final LevelState.Slot<CellStorage> LEVELS = LevelState.slot(CellStorage::load);

    private final CellKeys keys = new CellKeys();
    private final CellShard[] shards;
    /** Bit {@code n}: shard {@code n} could not be loaded, so its cells are out of use and it is not written. */
    private int brokenShards;
    /** Saving into the single old file, because splitting it failed; the next load splits it again. */
    private boolean singleFile;
    /** Read from a file (or its backup) by {@link #CODEC}; false for a storage made empty. */
    private boolean decoded;
    /**
     * Ids below this, of cells this storage does not know, belong to a lost single old file: they stay out of use until
     * the file is put back, and new ids start here. 0 when nothing was lost.
     */
    private long lostBelow;
    private long nextId = 1;
    private int lastEncoded;
    /** Per entry bytes of the cell being encoded, reused across cells and saves; the ops copy it out. */
    private long[] entryBytes = new long[16];
    /** Each key's tag by id, kept across saves until a key is released; shared by every cell and file holding it. */
    private final Int2ObjectOpenHashMap<Tag> keyTags = new Int2ObjectOpenHashMap<>();

    /** An empty storage. The game's is the Overworld's ({@link #get}); others are for tests. */
    public CellStorage() {
        shards = new CellShard[SHARDS];
        for (int i = 0; i < SHARDS; i++) {
            shards[i] = new CellShard(i);
            shards[i].owner = this;
        }
    }

    /** A storage of the loaded {@code shards}, whose cells it reads in; shards that were not read are broken. */
    private CellStorage(CellShard[] loaded) {
        shards = loaded;
        for (CellShard shard : loaded) {
            shard.owner = this;
            if (shard.keepsUnreadableFile() && !shard.decoded) {
                brokenShards |= 1 << shard.index;
                LOGGER.error("Storage cell file {} and its backup could not be loaded; its cells cannot be used until"
                        + " it is repaired, and it is not written over", shardFileName(shard.index));
            }
        }
        // Entries in the file of their id first, so a stray copy in another file never replaces one.
        for (int pass = 0; pass < 2; pass++) {
            for (CellShard shard : loaded) {
                List<Dynamic<?>> entries = shard.loaded;
                long[] ids = shard.loadedIds;
                if (entries == null || ids == null) {
                    continue;
                }
                for (int i = 0; i < ids.length; i++) {
                    long id = ids[i];
                    boolean home = id == CellData.NO_ID || shardOf(id) == shard.index;
                    if (pass == 0 && home) {
                        load(entries.get(i));
                    } else if (pass == 1 && !home && !broken(shardOf(id)) && !cells(id).containsKey(id)) {
                        LOGGER.warn("Storage cell {} was saved in file {}; moving it to its own", id,
                                shardFileName(shard.index));
                        load(entries.get(i));
                        // Kept in this file until its own file has been written ({@link CellShard#strays}).
                        shard.strays.add(new CellShard.Stray(id, entries.get(i).convert(NbtOps.INSTANCE).getValue(),
                                shards[shardOf(id)].saves));
                        changed(id);
                    }
                }
                if (pass == 1) {
                    lostBelow = Math.max(lostBelow, shard.loadedLostBelow);
                    nextId = Math.max(nextId, Math.max(shard.loadedNextId, lostBelow));
                    shard.loaded = null;
                    shard.loadedIds = null;
                }
            }
        }
    }

    /** The file of the cell {@code id}: blocks of 8 consecutive ids dealt round the {@link #SHARDS} files. */
    public static int shardOf(long id) {
        return (int) ((id >>> BLOCK_BITS) & (SHARDS - 1));
    }

    /** The name, without {@code .dat}, of shard {@code index}'s file; for tests and repairs. */
    public static String shardFileName(int index) {
        return SHARD_TYPES.get(index).fileName();
    }

    private static List<SavedDataType<CellShard>> shardTypes() {
        List<SavedDataType<CellShard>> types = new ArrayList<>(SHARDS);
        for (int i = 0; i < SHARDS; i++) {
            types.add(CellShard.type(i));
        }
        return List.copyOf(types);
    }

    /** The server's cell storage, from the Overworld's save data. */
    public static CellStorage get(MinecraftServer server) {
        return LEVELS.get(server.overworld());
    }

    private static CellStorage load(ServerLevel level) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT).normalize();
        return load(level.getDataStorage(), LegacySavedData.legacyFolder(level.dimension(), root),
                level.registryAccess());
    }

    /**
     * The cell storage saved in {@code data}, whose files are in {@code folder}: {@link #get} for the Overworld, and
     * tests with a storage of their own. Splits a single old file first. The shards stay in {@code data}, so a second
     * call returns the same storage.
     */
    public static CellStorage load(DimensionDataStorage data, Path folder, HolderLookup.Provider registries) {
        if (Files.isRegularFile(folder.resolve(TYPE.fileName() + ".dat"))) {
            return split(data, folder, registries);
        }
        CellShard[] loaded = loadShards(data, folder, registries);
        CellStorage owner = loaded[0].owner;
        return owner != null ? owner : new CellStorage(loaded);
    }

    private static CellShard[] loadShards(DimensionDataStorage data, Path folder, HolderLookup.Provider registries) {
        CellShard[] loaded = new CellShard[SHARDS];
        for (int i = 0; i < SHARDS; i++) {
            loaded[i] = LegacySavedData.computeIfAbsent(data, folder, registries, SHARD_TYPES.get(i));
        }
        return loaded;
    }

    /**
     * Splits the single old file in {@code folder} (or its backup, when the file cannot be loaded): writes every shard
     * at once, then renames the file and its backup to {@code .migrated}. When neither loads, nothing is split: the ids
     * its cells could have stay out of use ({@link #lostBelow}, saved in every shard) and new ids start above them;
     * putting a readable file back adds its cells to the shards on the next load. When writing or renaming fails, a
     * first split saves into the old file for this session and the next load splits it again, so the old file is never
     * older than the shards; a lost or restored file is split again from the same state on the next load.
     */
    private static CellStorage split(DimensionDataStorage data, Path folder, HolderLookup.Provider registries) {
        CellStorage legacy = LegacySavedData.computeIfAbsent(data, folder, registries, TYPE);
        if (legacy.singleFile) {
            return legacy;
        }
        CellShard[] loaded = loadShards(data, folder, registries);
        CellStorage owner = loaded[0].owner;
        if (owner != null) {
            return owner;
        }
        CellStorage current = new CellStorage(loaded);
        Path file = folder.resolve(TYPE.fileName() + ".dat");
        CellStorage target;
        if (!legacy.decoded) {
            target = current;
            target.lostBelow = Math.max(target.lostBelow, LOST_FILE_IDS);
            target.nextId = Math.max(target.nextId, target.lostBelow);
            LOGGER.error(
                    "The storage cell file {} and its backup could not be loaded; cells saved in it cannot be used"
                            + " until a readable copy is put back as {}. The file is kept as {}",
                    file, file.getFileName(), file.getFileName() + LegacySavedData.MIGRATED_SUFFIX);
        } else if (current.lostBelow > 0) {
            target = current;
            int restored = target.restore(legacy, registries);
            LOGGER.info("Restored {} cells from the storage cell file {}", restored, file);
        } else {
            target = legacy;
        }
        Throwable failure;
        try {
            List<Path> files = new ArrayList<>(SHARDS);
            List<CompoundTag> tags = new ArrayList<>(SHARDS);
            for (CellShard shard : target.shards) {
                if (target.broken(shard.index)) {
                    continue;
                }
                SavedDataType<CellShard> type = SHARD_TYPES.get(shard.index);
                type.bind(shard);
                CompoundTag fileTag = new CompoundTag();
                fileTag.put("data", shard.save(new CompoundTag(), registries));
                NbtUtils.addCurrentDataVersion(fileTag);
                files.add(folder.resolve(type.fileName() + ".dat"));
                tags.add(fileTag);
            }
            failure = writeSplit(file, files, tags).orElse(null);
        } catch (RuntimeException e) {
            failure = e;
        }
        if (failure != null) {
            Throwable e = failure;
            if (target == legacy) {
                LOGGER.error("Could not split the storage cell file {}; saving into it until the next load", file, e);
                legacy.singleFile = true;
                return legacy;
            }
            // The shards hold everything; they save as usual, and the next load does the same from the old file.
            LOGGER.error("Could not finish with the storage cell file {}; trying again on the next load", file, e);
            for (CellShard shard : target.shards) {
                if (!target.broken(shard.index)) {
                    shard.setDirty();
                }
            }
            return target;
        }
        // Data loaded from the backup is marked to be saved; the old file must not be written again.
        legacy.setDirty(false);
        int cells = 0;
        for (CellShard shard : target.shards) {
            cells += shard.cells.size();
            shard.setDirty(false);
            data.set(SHARD_TYPES.get(shard.index).fileName(), shard);
        }
        LOGGER.info("Split the storage cell file {} ({} cells) into {} files; the old file is kept as {}", file, cells,
                SHARDS, file.getFileName() + LegacySavedData.MIGRATED_SUFFIX);
        return target;
    }

    /**
     * Adds the cells of the old single file {@code legacy}, put back after it was lost, that this storage does not
     * know, and ends the lost state. {@return how many cells were added}
     */
    private int restore(CellStorage legacy, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag whole = (CompoundTag) CODEC.encodeStart(ops, legacy).getOrThrow();
        ListTag list = whole.getList(CELLS, Tag.TAG_COMPOUND);
        int restored = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            long id = entry.getLong(ID);
            if (id == CellData.NO_ID || cells(id).containsKey(id)) {
                continue;
            }
            if (broken(shardOf(id))) {
                LOGGER.warn("Storage cell {} of the restored file belongs to a file that could not be loaded; it stays"
                        + " in the old file only", id);
                continue;
            }
            load(ops, entry);
            changed(id);
            restored++;
        }
        lostBelow = 0;
        return restored;
    }

    /**
     * Writes the shard {@code tags} to {@code files}, then renames the old {@code file} and its backup to
     * {@code .migrated}, as one task on Lib's write queue: file work in the data folder must not race the queue, whose
     * temp file cleanup lists the folder. Waits for the task; {@return what failed, or empty when all was done}. A task
     * that has not started within {@link #SPLIT_WAIT_SECONDS} (the queue is stuck) is called off.
     */
    private static Optional<Throwable> writeSplit(Path file, List<Path> files, List<CompoundTag> tags) {
        CompletableFuture<Optional<Throwable>> done = new CompletableFuture<>();
        AtomicBoolean started = new AtomicBoolean();
        SavedDataFiles.runOnWriteQueue(() -> {
            if (!started.compareAndSet(false, true)) {
                return;
            }
            try {
                for (int i = 0; i < files.size(); i++) {
                    // A shard left by a split cut off before the rename; the old file is still the truth.
                    SavedDataFiles.backUp(files.get(i));
                    SavedDataFiles.writeAtomically(files.get(i), tags.get(i));
                }
                if (failRename) {
                    failRename = false;
                    throw new IOException("Test: rename of " + file + " failed");
                }
                Files.move(file, unused(file.resolveSibling(file.getFileName() + LegacySavedData.MIGRATED_SUFFIX)));
                Path backup = SavedDataFiles.backupOf(file);
                if (Files.isRegularFile(backup)) {
                    try {
                        Files.move(backup,
                                unused(backup.resolveSibling(backup.getFileName() + LegacySavedData.MIGRATED_SUFFIX)));
                    } catch (IOException e) {
                        LOGGER.warn("Could not rename the backup {} of the split cell file", backup, e);
                    }
                }
                done.complete(Optional.empty());
            } catch (Throwable e) {
                done.complete(Optional.of(e));
            }
        });
        try {
            return done.get(SPLIT_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            if (started.compareAndSet(false, true)) {
                return Optional.of(e);
            }
            // Running: it ends with its own result.
            return done.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return started.compareAndSet(false, true) ? Optional.of(e) : done.join();
        } catch (ExecutionException e) {
            return Optional.of(e);
        }
    }

    /** Tests only: the next split fails after writing its shards, before renaming the old file. */
    public static void failNextSplitRenameForTests() {
        failRename = true;
    }

    /** {@code path}, or {@code path-<n>} with the first {@code n} not taken. */
    private static Path unused(Path path) {
        Path candidate = path;
        for (int n = 1; Files.exists(candidate); n++) {
            candidate = path.resolveSibling(path.getFileName() + "-" + n);
        }
        return candidate;
    }

    /** The cells of the shard {@code id} belongs to. */
    private Long2ObjectOpenHashMap<StoredCell> cells(long id) {
        return shards[shardOf(id)].cells;
    }

    private boolean broken(int shard) {
        return (brokenShards & (1 << shard)) != 0;
    }

    /**
     * Whether the cell {@code id} cannot be used because the file its contents are in could not be loaded: its shard,
     * or the lost single old file ({@link #lostBelow}).
     */
    public boolean outOfUse(long id) {
        return broken(shardOf(id)) || (id < lostBelow && !cells(id).containsKey(id));
    }

    /** Whether the cell {@code id}'s file is to be written on the next save. */
    public boolean unsaved(long id) {
        return shards[shardOf(id)].isDirty() || (singleFile && isDirty());
    }

    /** The cell {@code id} changed: its file is written on the next save. */
    void changed(long id) {
        shards[shardOf(id)].setDirty();
        if (singleFile) {
            setDirty();
        }
    }

    /** One cell's contents and what it was saved as. */
    static final class StoredCell {
        final long id;
        final KeyCounts<StoredKey<?>> counts;
        /** The contents' tag as last saved or loaded; valid while {@link #counts} is clean. */
        @Nullable
        Tag saved;
        /** Contents that failed to load, kept as they were; the cell cannot be used while set. */
        @Nullable
        Tag unreadable;
        /**
         * The whole cell list entry as last saved; valid while {@link #saved} (or {@link #unreadable}) is reused and
         * the home is unchanged, so an unchanged cell costs no encoding at all.
         */
        @Nullable
        Tag savedEntry;
        /** Palette entries whose keys failed to load, kept as saved; the rest of the cell stays usable. */
        @Nullable
        KeptKeys kept;
        /** The inventory of the drive slot the cell sits in, or {@code null} while it is in none. */
        @Nullable
        CellInventory mount;
        /**
         * The inventory the cell was last mounted in, whose byte rules its saved entry costs are counted by;
         * {@code null} until it is mounted, and the costs of its items and fluids are then saved as not known.
         */
        @Nullable
        CellInventory priced;
        /**
         * The dimension and position of the controller of the network the cell was last in (M7C item 20), where its
         * contents go when the cell item is destroyed; {@code null} while unknown.
         */
        @Nullable
        String homeDimension;
        long homePos;

        StoredCell(long id, KeyCounts<StoredKey<?>> counts) {
            this.id = id;
            this.counts = counts;
        }
    }

    /**
     * A fresh cell id; cells get one when they first enter a drive. Ids of a file that could not be loaded are skipped,
     * as such a cell could not be used; when no file can be written, it is {@link CellData#NO_ID}, which never mounts,
     * so no new cell can be used until a file is repaired.
     */
    public long newId() {
        if (brokenShards == (1 << SHARDS) - 1) {
            LOGGER.error("No storage cell file could be loaded, so no new cell can be used until one is repaired");
            return CellData.NO_ID;
        }
        long id = nextId++;
        while (broken(shardOf(id))) {
            id = nextId++;
        }
        // Its file saves the next id, so it is never handed out twice.
        changed(id);
        return id;
    }

    /**
     * Mounts the cell {@code id} for a drive slot: its contents become reachable through the returned inventory until
     * {@link #unmount}. An id this storage does not know (a cell from another world) starts empty. Returns {@code null}
     * when the cell is already mounted elsewhere (a copied item) or its contents could not be read.
     */
    public @Nullable CellInventory mount(long id, CellType type, CellCasing casing, CellData data, Runnable onCommit) {
        return mount(id, type, data.capacity(casing), casing.bulk(), data, onCommit);
    }

    /**
     * Mounts the cell {@code id} as {@link #mount(long, CellType, CellCasing, CellData, Runnable)} does, for storage
     * that is no cell item: a block with a cell of its own (B09 item 27, the storage block), holding any number of
     * kinds in {@code totalBytes}, with no add-ons and no filter.
     */
    public @Nullable CellInventory mount(long id, CellType type, long totalBytes, Runnable onCommit) {
        // The inventory reads only the add-ons and filter of the data, so the type id in it is a placeholder.
        return mount(id, type, totalBytes, false, CellData.of(CellTypes.REGISTRY_KEY.location(), List.of()), onCommit);
    }

    private @Nullable CellInventory mount(long id, CellType type, long totalBytes, boolean bulk, CellData data,
            Runnable onCommit) {
        if (id == CellData.NO_ID || outOfUse(id)) {
            return null;
        }
        Long2ObjectOpenHashMap<StoredCell> cells = cells(id);
        StoredCell cell = cells.get(id);
        if (cell == null) {
            cell = new StoredCell(id, new KeyCounts<>(keys.registry()));
            cells.put(id, cell);
            if (id >= nextId) {
                nextId = id + 1;
            }
            changed(id);
        }
        if (cell.mount != null || cell.unreadable != null) {
            return null;
        }
        CellInventory inventory = new CellInventory(this, cell, type, totalBytes, bulk, data, onCommit);
        cell.mount = inventory;
        return inventory;
    }

    /**
     * Takes a cell out of use: its inventory refuses everything from now on and stops reporting. A cell left empty is
     * forgotten; its item keeps the id and starts empty again when it next enters a drive.
     */
    public void unmount(CellInventory inventory) {
        StoredCell cell = inventory.cell();
        inventory.close();
        // Identity: the cell may have been mounted again by another inventory in the meantime.
        if (cell.mount == inventory) {
            cell.mount = null;
            Long2ObjectOpenHashMap<StoredCell> cells = cells(cell.id);
            if (cell.counts.kinds() == 0 && cell.unreadable == null && cell.kept == null
                    && cells.get(cell.id) == cell) {
                cells.remove(cell.id);
                changed(cell.id);
            }
        }
    }

    /**
     * Remembers that the cell {@code id} was last in the network of the controller at {@code pos} in {@code dimension},
     * for when its item is destroyed (M7C item 20). Ignored for a cell holding nothing.
     */
    public void setHome(long id, String dimension, long pos) {
        StoredCell cell = cells(id).get(id);
        if (cell == null || (dimension.equals(cell.homeDimension) && pos == cell.homePos)) {
            return;
        }
        cell.homeDimension = dimension;
        cell.homePos = pos;
        cell.savedEntry = null;
        changed(id);
    }

    /** The dimension of the cell's home controller ({@link #setHome}); empty when unknown. */
    public String homeDimension(long id) {
        StoredCell cell = cells(id).get(id);
        String dimension = cell == null ? null : cell.homeDimension;
        return dimension == null ? "" : dimension;
    }

    /** The position of the cell's home controller; meaningful only while {@link #homeDimension} is not empty. */
    public long homePos(long id) {
        StoredCell cell = cells(id).get(id);
        return cell == null ? 0 : cell.homePos;
    }

    /**
     * Empties the cell {@code id}, whose item was destroyed, of its items and fluids into {@code visitor} (each key
     * with its amount), what the network's recovery bin can take, and forgets it once nothing else is left. Does
     * nothing (false) for a cell that is unknown, in a drive (a copied item's twin) or unreadable. Other kinds
     * (chemicals) and kept entries ({@link KeptKeys}) cannot be handed out, so a cell with any stays stored with only
     * those.
     */
    public boolean takeAll(long id, StorageProvider.Visitor visitor) {
        Long2ObjectOpenHashMap<StoredCell> cells = cells(id);
        StoredCell cell = cells.get(id);
        if (cell == null || cell.mount != null || cell.unreadable != null) {
            return false;
        }
        changed(id);
        IntArrayList taken = new IntArrayList();
        boolean othersLeft = false;
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(cell.counts.view());
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            StoredKey<?> key = keys.key(entry.getIntKey());
            if (key == null || entry.getLongValue() <= 0) {
                continue;
            }
            if (StorageKeys.movable(key)) {
                visitor.visit(key, entry.getLongValue());
                taken.add(entry.getIntKey());
            } else {
                othersLeft = true;
            }
        }
        if (cell.kept == null && !othersLeft) {
            cells.remove(id);
        } else if (othersLeft) {
            for (int i = 0; i < taken.size(); i++) {
                int key = taken.getInt(i);
                cell.counts.add(key, -cell.counts.count(key));
            }
        } else {
            cell.counts.clear();
        }
        return true;
    }

    /**
     * Test hook, not for game code: replaces what the cell {@code id} holds with {@code contents} in the saved form (a
     * key palette, as the save data writes it), read exactly as a load reads it, so keys that no longer load are kept
     * ({@link KeptKeys}). GameTests use it to give a live cell an entry of a removed mod. Does nothing (false) while
     * the cell is mounted.
     */
    public boolean restoreForTests(long id, Tag contents) {
        StoredCell current = cells(id).get(id);
        if (id == CellData.NO_ID || (current != null && current.mount != null)) {
            return false;
        }
        CompoundTag entry = new CompoundTag();
        entry.putLong(ID, id);
        entry.put(CONTENTS, contents.copy());
        load(NbtOps.INSTANCE, entry);
        StoredCell loaded = cells(id).get(id);
        if (loaded != null && current != null) {
            loaded.homeDimension = current.homeDimension;
            loaded.homePos = current.homePos;
        }
        // Re-encoded on the next save, so the counts are written from what was loaded, not from the restored tag.
        if (loaded != null) {
            loaded.saved = null;
        }
        changed(id);
        return loaded != null;
    }

    /** The registry the cells' keys are interned in. */
    CellKeys keys() {
        return keys;
    }

    /** How much of {@code key} the cell {@code id} holds; 0 for an unknown cell and for kept keys. */
    public long amount(long id, StoredKey<?> key) {
        StoredCell cell = cells(id).get(id);
        int keyId = keys.id(key);
        return cell == null || keyId < 0 ? 0 : cell.counts.count(keyId);
    }

    /** The content summary of the cell {@code id} for its item's tooltip; empty for an unknown cell. */
    public CellContents summary(long id) {
        StoredCell cell = cells(id).get(id);
        return cell == null ? CellContents.EMPTY : CellContents.of(cell.counts.view(), keys);
    }

    /** Kinds the cell {@code id} holds, kept entries ({@link #keptKinds}) included; 0 for an unknown cell. */
    public int kinds(long id) {
        StoredCell cell = cells(id).get(id);
        return cell == null ? 0 : cell.counts.kinds() + keptKinds(cell);
    }

    /**
     * Kinds the cell {@code id} keeps because their keys no longer load (an item of a removed mod); they are in no view
     * and come back when the mod does. 0 for an unknown cell.
     */
    public int keptKinds(long id) {
        StoredCell cell = cells(id).get(id);
        return cell == null ? 0 : keptKinds(cell);
    }

    static int keptKinds(StoredCell cell) {
        KeptKeys kept = cell.kept;
        return kept == null ? 0 : kept.size();
    }

    /**
     * Bytes the contents of the cell {@code id} need in a cell of {@code type} with the byte numbers in config now; 0
     * for an unknown cell. Kept entries count with the bytes they took. {@link Long#MAX_VALUE} when {@code type}
     * refuses a key the cell holds or the contents could not be read (also when its file could not), so no capacity is
     * ever enough. Walks the cell's kinds: for the workbench, not for hot paths.
     */
    public long requiredBytes(long id, CellType type) {
        if (outOfUse(id)) {
            return Long.MAX_VALUE;
        }
        StoredCell cell = cells(id).get(id);
        if (cell == null) {
            return 0;
        }
        if (cell.unreadable != null) {
            return Long.MAX_VALUE;
        }
        long kindBytes = StorageServerConfig.CELL_KIND_BYTES.getAsLong();
        long componentKindBytes = StorageServerConfig.CELL_COMPONENT_KIND_BYTES.getAsLong();
        KeptKeys kept = cell.kept;
        long total = kept == null ? 0 : kept.bytes(type, kindBytes, componentKindBytes);
        ObjectIterator<Int2LongMap.Entry> it = Int2LongMaps.fastIterator(cell.counts.view());
        while (it.hasNext()) {
            Int2LongMap.Entry entry = it.next();
            StoredKey<?> key = keys.storedKey(entry.getIntKey());
            if (key == null || entry.getLongValue() <= 0) {
                continue;
            }
            if (!type.accepts(key)) {
                return Long.MAX_VALUE;
            }
            long bytes = CellBytes.bytes(entry.getLongValue(),
                    StorageKeys.hasComponents(key) ? componentKindBytes : kindBytes, type.unitsPerByte(key.type()));
            long sum = total + bytes;
            total = sum < total ? Long.MAX_VALUE : sum;
        }
        return total;
    }

    /** Whether the cell {@code id} is known (it holds something or sits in a drive). */
    public boolean contains(long id) {
        return cells(id).containsKey(id);
    }

    /** Whether the cell {@code id} is in a drive now. */
    public boolean isMounted(long id) {
        StoredCell cell = cells(id).get(id);
        return cell != null && cell.mount != null;
    }

    /**
     * Cells whose contents the last encoding (of all cells, or of one file) encoded; the others reused their saved tag.
     * For tests and diagnostics.
     */
    public int lastEncodedCells() {
        return lastEncoded;
    }

    /**
     * Test and perf hook: encodes the files a save would write now (those whose cells changed) as the save does, and
     * marks them saved without writing them. {@return how many files were encoded}
     */
    public int encodeChangedShardsForTests(DynamicOps<Tag> ops) {
        int encoded = 0;
        int cells = 0;
        for (CellShard shard : shards) {
            if (shard.isDirty() && !broken(shard.index)) {
                encodeShard(shard, ops, ops.empty()).getOrThrow();
                cells += lastEncoded;
                shard.setDirty(false);
                encoded++;
            }
        }
        lastEncoded = cells;
        return encoded;
    }

    /** All cells in {@link #CODEC}'s format. */
    private <T> DataResult<T> encode(DynamicOps<T> ops, T prefix) {
        ListBuilder<T> list = ops.listBuilder();
        Int2ObjectOpenHashMap<T> encodedKeys = encodedKeys(ops);
        int encoded = 0;
        for (CellShard shard : shards) {
            DataResult<Integer> result = encodeCells(ops, shard.cells, list, encodedKeys);
            if (result.isError()) {
                return result.map(count -> prefix);
            }
            encoded += result.getOrThrow();
        }
        lastEncoded = encoded;
        return ops.mapBuilder().add(NEXT_ID, ops.createLong(nextId)).add(CELLS, list.build(ops.empty())).build(prefix);
    }

    /** {@code shard}'s cells, in {@link #CODEC}'s format; {@link CellShard}'s codec. */
    <T> DataResult<T> encodeShard(CellShard shard, DynamicOps<T> ops, T prefix) {
        ListBuilder<T> list = ops.listBuilder();
        DataResult<Integer> result = encodeCells(ops, shard.cells, list, encodedKeys(ops));
        if (result.isError()) {
            return result.map(count -> prefix);
        }
        lastEncoded = result.getOrThrow();
        // A stray goes once its own file was encoded in an earlier or this save: that write is queued before this one.
        for (int i = shard.strays.size() - 1; i >= 0; i--) {
            CellShard.Stray stray = shard.strays.get(i);
            if (shards[shardOf(stray.id())].saves > stray.homeSaves()) {
                shard.strays.remove(i);
            } else {
                list.add(NbtOps.INSTANCE.convertTo(ops, stray.entry()));
            }
        }
        shard.saves++;
        RecordBuilder<T> map = ops.mapBuilder().add(NEXT_ID, ops.createLong(nextId)).add(CELLS,
                list.build(ops.empty()));
        if (lostBelow > 0) {
            map.add(LOST_BELOW, ops.createLong(lostBelow));
        }
        return map.build(prefix);
    }

    /** Test hook: encodes shard {@code index} as a save does, without writing it. */
    public Tag encodeShardForTests(int index, DynamicOps<Tag> ops) {
        return encodeShard(shards[index], ops, ops.empty()).getOrThrow();
    }

    /**
     * Releases unused keys, then the encoded keys to share: for NBT the ones kept from earlier encodings (an id names
     * the same key until it is released, and saved tags are never changed), else a new map.
     */
    // ops.empty() is a Tag, so this ops' values are Tags.
    @SuppressWarnings("unchecked")
    private <T> Int2ObjectOpenHashMap<T> encodedKeys(DynamicOps<T> ops) {
        if (keys.releaseUnused() > 0) {
            keyTags.clear();
        }
        return ops.empty() instanceof Tag ? (Int2ObjectOpenHashMap<T>) keyTags : new Int2ObjectOpenHashMap<>();
    }

    // ops.empty() is a Tag, so this ops' values are Tags and a saved Tag is a valid T.
    @SuppressWarnings("unchecked")
    private <T> DataResult<Integer> encodeCells(DynamicOps<T> ops, Long2ObjectOpenHashMap<StoredCell> cells,
            ListBuilder<T> list, Int2ObjectOpenHashMap<T> encodedKeys) {
        boolean nbt = ops.empty() instanceof Tag;
        int encoded = 0;
        for (StoredCell cell : cells.values()) {
            T contents;
            Tag reusable = cell.unreadable != null ? cell.unreadable : cell.counts.isDirty() ? null : cell.saved;
            Tag entryTag = cell.savedEntry;
            if (nbt && reusable != null && entryTag != null) {
                list.add((T) entryTag);
                continue;
            }
            if (reusable != null) {
                contents = nbt ? (T) reusable : NbtOps.INSTANCE.convertTo(ops, reusable);
            } else {
                DataResult<T> result = encodeContents(ops, cell, encodedKeys);
                if (result.isError()) {
                    return result.map(unused -> 0);
                }
                contents = result.getOrThrow();
                encoded++;
                cell.saved = nbt ? (Tag) contents : null;
                cell.counts.markSaved();
            }
            RecordBuilder<T> entry = ops.mapBuilder().add(ID, ops.createLong(cell.id)).add(CONTENTS, contents);
            String home = cell.homeDimension;
            if (home != null) {
                entry.add(HOME_DIMENSION, ops.createString(home)).add(HOME_POS, ops.createLong(cell.homePos));
            }
            DataResult<T> built = entry.build(ops.empty());
            cell.savedEntry = nbt ? (Tag) built.result().orElse(null) : null;
            list.add(built);
        }
        return DataResult.success(encoded);
    }

    private static <T> DataResult<CellStorage> decode(DynamicOps<T> ops, T input) {
        return ops.getMap(input).flatMap(map -> {
            CellStorage storage = new CellStorage();
            T next = map.get(NEXT_ID);
            long nextId = next == null ? 1 : ops.getNumberValue(next).result().map(Number::longValue).orElse(1L);
            T list = map.get(CELLS);
            if (list != null) {
                List<T> entries = new ArrayList<>();
                DataResult<?> read = ops.getList(list).map(consumer -> {
                    consumer.accept(entries::add);
                    return entries;
                });
                if (read.isError()) {
                    return DataResult.error(() -> "Cell list unreadable: " + read);
                }
                for (T entry : entries) {
                    storage.load(ops, entry);
                }
            }
            storage.nextId = Math.max(storage.nextId, nextId);
            storage.decoded = true;
            return DataResult.success(storage);
        });
    }

    /**
     * Test and dev hook, not for game code: loads one saved cell entry (as {@link #CODEC} writes it in its cell list)
     * into this live storage the way a world load does, so its unknown keys become kept entries. A cell of the same id
     * is replaced; it must not be mounted. Server thread only.
     */
    public <T> void loadSavedCellForTests(DynamicOps<T> ops, T entry) {
        load(ops, entry);
    }

    private <T> void load(Dynamic<T> entry) {
        load(entry.getOps(), entry.getValue());
    }

    private <T> void load(DynamicOps<T> ops, T entry) {
        MapLike<T> map = ops.getMap(entry).result().orElse(null);
        T idValue = map == null ? null : map.get(ID);
        T contents = map == null ? null : map.get(CONTENTS);
        long id = idValue == null
                ? CellData.NO_ID
                : ops.getNumberValue(idValue).result().map(Number::longValue).orElse(CellData.NO_ID);
        if (id == CellData.NO_ID || contents == null) {
            LOGGER.error("Skipping a stored cell without an id or contents: {}", entry);
            return;
        }
        StoredCell cell = new StoredCell(id, new KeyCounts<>(keys.registry()));
        DataResult<KeyPalette<Dynamic<?>>> palette = RAW_PALETTE.parse(ops, contents);
        if (palette.isSuccess()) {
            loadPalette(id, cell, palette.getOrThrow(), savedBytes(ops, contents, palette.getOrThrow().entries()));
            cell.saved = contents instanceof Tag tag ? tag : null;
        } else {
            LOGGER.error("Contents of storage cell {} could not be read and are kept unchanged: {}", id,
                    palette.error().map(DataResult.Error::message).orElse(""));
            cell.unreadable = contents instanceof Tag tag ? tag : ops.convertTo(NbtOps.INSTANCE, contents);
        }
        T home = map == null ? null : map.get(HOME_DIMENSION);
        T homePos = map == null ? null : map.get(HOME_POS);
        if (home != null && homePos != null) {
            cell.homeDimension = ops.getStringValue(home).result().orElse(null);
            cell.homePos = ops.getNumberValue(homePos).result().map(Number::longValue).orElse(0L);
        }
        cells(id).put(id, cell);
        nextId = Math.max(nextId, id + 1);
    }

    /**
     * The cell's contents in {@link #PALETTE}'s format: its counts as a palette, then its kept entries as they were
     * saved. Built by hand rather than through the codec so each key is encoded once per save ({@code encodedKeys}, by
     * key id) and shared by every cell holding it, instead of once per cell.
     */
    private <T> DataResult<T> encodeContents(DynamicOps<T> ops, StoredCell cell, Int2ObjectOpenHashMap<T> encodedKeys) {
        Int2LongMap held = cell.counts.view();
        KeptKeys kept = cell.kept;
        int size = held.size() + (kept == null ? 0 : kept.size());
        int[] indices = new int[size];
        long[] counts = new long[size];
        if (entryBytes.length < size) {
            entryBytes = new long[Math.max(size, entryBytes.length * 2)];
        }
        long[] bytes = entryBytes;
        boolean anyBytes = false;
        CellInventory priced = cell.priced;
        ListBuilder<T> list = ops.listBuilder();
        int i = 0;
        // The view's entry iterator allocates an entry each; its key iterator does not.
        IntIterator it = held.keySet().iterator();
        while (it.hasNext()) {
            int id = it.nextInt();
            T encoded = encodedKeys.get(id);
            if (encoded == null) {
                StoredKey<?> key = keys.key(id);
                if (key == null) {
                    throw new IllegalStateException("Key id " + id + " held but not interned");
                }
                DataResult<T> result = StoredKey.CODEC.encodeStart(ops, key);
                if (result.isError()) {
                    return result;
                }
                encoded = result.getOrThrow();
                encodedKeys.put(id, encoded);
            }
            list.add(encoded);
            indices[i] = i;
            long count = held.get(id);
            StoredKey<?> key = keys.key(id);
            bytes[i] = priced == null || key == null ? -1 : priced.savedBytes(key, count);
            anyBytes |= bytes[i] >= 0;
            counts[i++] = count;
        }
        if (kept != null) {
            for (int k = 0; k < kept.size(); k++) {
                // As Codec.PASSTHROUGH writes a kept key's Dynamic.
                list.add(new Dynamic<>(NbtOps.INSTANCE, kept.key(k).copy()).convert(ops).getValue());
                indices[i] = i;
                bytes[i] = kept.savedBytes(k);
                anyBytes |= bytes[i] >= 0;
                counts[i++] = kept.count(k);
            }
        }
        RecordBuilder<T> builder = ops.mapBuilder().add(PALETTE_KEYS, list.build(ops.empty()))
                .add(PALETTE_INDICES, ops.createIntList(IntStream.of(indices)))
                .add(PALETTE_COUNTS, ops.createLongList(LongStream.of(counts)));
        if (anyBytes) {
            builder.add(PALETTE_BYTES, ops.createLongList(Arrays.stream(bytes, 0, size)));
        }
        return builder.build(ops.empty());
    }

    /**
     * The saved bytes of each of a palette's {@code entries} entries, or {@code null} for a save without them (before
     * StoredKey part b1) or with a list of another length.
     */
    private static <T> long @Nullable [] savedBytes(DynamicOps<T> ops, T contents, int entries) {
        MapLike<T> map = ops.getMap(contents).result().orElse(null);
        T saved = map == null ? null : map.get(PALETTE_BYTES);
        if (saved == null) {
            return null;
        }
        long[] bytes = ops.getLongStream(saved).result().map(LongStream::toArray).orElse(null);
        return bytes != null && bytes.length == entries ? bytes : null;
    }

    private static <T> DataResult<StoredKey<?>> decodeKey(Dynamic<T> saved) {
        return CellKeys.decode(saved.getOps(), saved.getValue());
    }

    /**
     * Loads a palette key by key: keys that decode go into the cell's counts, the others into its {@link KeptKeys} with
     * the sum of their entries' counts. A key of a kind no loaded mod registers, or of a kind cells cannot hold yet, is
     * kept the same way, as saved.
     */
    private void loadPalette(long id, StoredCell cell, KeyPalette<Dynamic<?>> raw, long @Nullable [] savedBytes) {
        List<Dynamic<?>> rawKeys = raw.keys();
        int[] slot = new int[rawKeys.size()];
        List<StoredKey<?>> known = new ArrayList<>(rawKeys.size());
        List<Tag> keptKeys = new ArrayList<>();
        for (int i = 0; i < rawKeys.size(); i++) {
            Dynamic<?> rawKey = rawKeys.get(i);
            DataResult<StoredKey<?>> key = decodeKey(rawKey);
            if (key.isSuccess() && CellKeys.storable(key.getOrThrow())) {
                slot[i] = known.size();
                // Interned here so the cells' stack key lookups know it; the counts' load below finds the id.
                keys.intern(key.getOrThrow());
                known.add(key.getOrThrow());
            } else {
                LOGGER.warn("Storage cell {} keeps an entry it cannot read until its mod is back: {}", id, key.error()
                        .map(DataResult.Error::message).orElseGet(() -> "kind " + key.getOrThrow().typeId()));
                slot[i] = -1 - keptKeys.size();
                keptKeys.add(rawKey.convert(NbtOps.INSTANCE).getValue());
            }
        }
        if (keptKeys.isEmpty()) {
            cell.counts.load(new KeyPalette<>(known, raw.indices(), raw.counts()));
            return;
        }
        long[] keptCounts = new long[keptKeys.size()];
        long[] keptBytes = new long[keptKeys.size()];
        // Without saved bytes for every entry of a kept key, the key's cost is not known (-1).
        Arrays.fill(keptBytes, savedBytes == null ? -1 : 0);
        int knownEntries = 0;
        for (int index : raw.indices()) {
            if (slot[index] >= 0) {
                knownEntries++;
            }
        }
        int[] indices = new int[knownEntries];
        long[] counts = new long[knownEntries];
        int next = 0;
        for (int i = 0; i < raw.entries(); i++) {
            int target = slot[raw.indices()[i]];
            long count = raw.counts()[i];
            if (target >= 0) {
                indices[next] = target;
                counts[next++] = count;
            } else {
                int k = -1 - target;
                long sum = keptCounts[k] + count;
                keptCounts[k] = sum < 0 ? Long.MAX_VALUE : sum;
                if (savedBytes != null && keptBytes[k] >= 0) {
                    long entryBytes = savedBytes[i];
                    long bytes = keptBytes[k] + entryBytes;
                    keptBytes[k] = entryBytes < 0 ? -1 : bytes < 0 ? Long.MAX_VALUE : bytes;
                }
            }
        }
        cell.counts.load(new KeyPalette<>(known, indices, counts));
        cell.kept = new KeptKeys(keptKeys, keptCounts, keptBytes);
    }
}
