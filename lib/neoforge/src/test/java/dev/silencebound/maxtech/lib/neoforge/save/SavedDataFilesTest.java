package dev.silencebound.maxtech.lib.neoforge.save;

import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Saved data keeps a backup of its last good save and loads it when the file is missing or broken. */
class SavedDataFilesTest {
    private static final HolderLookup.Provider REGISTRIES = RegistryAccess
            .fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    static final class Counter extends CodecSavedData {
        static final Codec<Counter> CODEC = Codec.INT.fieldOf("count").codec().xmap(Counter::new, c -> c.count);
        int count;

        Counter(int count) {
            this.count = count;
        }
    }

    private static final SavedDataType<Counter> TYPE = new SavedDataType<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_test", "safe"), () -> new Counter(0), Counter.CODEC);
    private static final String FILE = TYPE.fileName() + ".dat";

    private static DimensionDataStorage storage(Path folder) {
        return new DimensionDataStorage(folder.toFile(), null, REGISTRIES);
    }

    private static Counter load(DimensionDataStorage storage, Path folder) {
        return LegacySavedData.computeIfAbsent(storage, folder, REGISTRIES, TYPE);
    }

    private static void save(DimensionDataStorage storage, Counter counter, int count) {
        counter.count = count;
        counter.setDirty();
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
    }

    /** Saves {@code first} and then {@code second} through a storage, as two autosaves do. */
    private static void saveTwice(Path folder, int first, int second) {
        DimensionDataStorage storage = storage(folder);
        Counter counter = load(storage, folder);
        save(storage, counter, first);
        save(storage, counter, second);
    }

    private static int savedCount(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data").getInt("count");
    }

    private static List<Path> brokenCopies(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().startsWith(FILE + SavedDataFiles.BROKEN)).toList();
        }
    }

    @Test
    void aSaveKeepsThePreviousFileAsBackupAndRoundTrips(@TempDir Path folder) throws IOException {
        saveTwice(folder, 5, 6);
        assertEquals(6, savedCount(folder.resolve(FILE)));
        assertEquals(5, savedCount(folder.resolve(FILE + SavedDataFiles.BACKUP)));
        Counter again = load(storage(folder), folder);
        assertEquals(6, again.count);
        assertFalse(again.isDirty(), "data loaded from its own file is not saved again");
        assertEquals(List.of(), brokenCopies(folder));
    }

    @Test
    void aWriteCutOffAfterTheTempFileLeavesTheFileIntact(@TempDir Path folder) throws IOException {
        saveTwice(folder, 5, 6);
        Path file = folder.resolve(FILE);
        byte[] before = Files.readAllBytes(file);
        // a save that died after the backup and a half-written temp file, before NeoForge's rename
        SavedDataFiles.backUp(file);
        Files.write(folder.resolve(FILE + "123.neoforge-tmp"), new byte[]{0x1f, (byte) 0x8b, 1});
        assertArrayEquals(before, Files.readAllBytes(file));
        Counter loaded = load(storage(folder), folder);
        assertEquals(6, loaded.count);
        assertFalse(loaded.isDirty(), "loaded from the file, not the backup");
    }

    @Test
    void aBrokenFileLoadsTheLastGoodSaveFromTheBackup(@TempDir Path folder) throws IOException {
        saveTwice(folder, 5, 6);
        Path file = folder.resolve(FILE);
        byte[] garbage = {0x1f, (byte) 0x8b, 1, 2, 3};
        Files.write(file, garbage);
        DimensionDataStorage storage = storage(folder);
        Counter loaded = load(storage, folder);
        assertEquals(5, loaded.count);
        assertTrue(loaded.isDirty(), "the file is written again at the next save");
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        List<Path> copies = brokenCopies(folder);
        assertEquals(1, copies.size());
        assertArrayEquals(garbage, Files.readAllBytes(copies.get(0)), "the broken file is kept");
        assertEquals(5, savedCount(file), "the file is repaired");
        assertEquals(5, savedCount(folder.resolve(FILE + SavedDataFiles.BACKUP)), "the broken file is no backup");
    }

    @Test
    void aFileTheCodecCannotReadLoadsTheBackupToo(@TempDir Path folder) throws IOException {
        saveTwice(folder, 5, 6);
        CompoundTag broken = new CompoundTag();
        CompoundTag data = new CompoundTag();
        data.putString("count", "not a number");
        broken.put("data", data);
        NbtIo.writeCompressed(broken, folder.resolve(FILE));
        assertEquals(5, load(storage(folder), folder).count);
    }

    @Test
    void aMissingFileLoadsTheBackup(@TempDir Path folder) throws IOException {
        saveTwice(folder, 5, 6);
        Files.delete(folder.resolve(FILE));
        DimensionDataStorage storage = storage(folder);
        Counter loaded = load(storage, folder);
        assertEquals(5, loaded.count);
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertEquals(5, savedCount(folder.resolve(FILE)));
        assertEquals(List.of(), brokenCopies(folder), "nothing to keep aside");
    }

    @Test
    void aBrokenFileWithABrokenBackupStartsEmptyAndKeepsTheFile(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(FILE);
        byte[] garbage = {0x1f, (byte) 0x8b, 1, 2, 3};
        Files.write(file, garbage);
        Files.write(folder.resolve(FILE + SavedDataFiles.BACKUP), new byte[]{4, 5});
        DimensionDataStorage storage = storage(folder);
        Counter fresh = load(storage, folder);
        assertEquals(0, fresh.count);
        save(storage, fresh, 1);
        assertArrayEquals(garbage, Files.readAllBytes(brokenCopies(folder).get(0)));
        assertArrayEquals(new byte[]{4, 5}, Files.readAllBytes(folder.resolve(FILE + SavedDataFiles.BACKUP)),
                "a broken file never replaces the backup");
        assertEquals(1, savedCount(file));
    }

    @Test
    void laterLookupsReturnTheSameData(@TempDir Path folder) {
        saveTwice(folder, 5, 6);
        DimensionDataStorage storage = storage(folder);
        Counter first = load(storage, folder);
        assertTrue(first == load(storage, folder));
        assertFalse(first.loadedUnchecked());
    }
}
