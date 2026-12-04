package dev.silencebound.maxtech.lib.shim.saving;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.jupiter.api.io.TempDir;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The saving shims Storage's 1.21.1 port adds: codec saved data, container items, block entity data, array getters. */
class SavingShimsTest {
    /**
     * A load queues NeoForge's temp file cleanup on its IO worker chain; it must finish before the temp folder goes, or
     * it fails and with it every later task on the chain.
     */
    @AfterEach
    void waitForTheIoWorker() {
        IOUtilities.waitUntilIOWorkerComplete();
    }

    private static final HolderLookup.Provider REGISTRIES = RegistryAccess
            .fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    static {
        // saves go through Lib's writer, as in the game
        SavedDataFiles.install();
    }

    static final class Counter extends CodecSavedData {
        static final Codec<Counter> CODEC = Codec.INT.fieldOf("count").codec().xmap(Counter::new, c -> c.count);
        final int count;

        Counter(int count) {
            this.count = count;
        }
    }

    static final class Bare extends CodecSavedData {
        static final Codec<Bare> CODEC = Codec.INT.xmap(n -> new Bare(), b -> 7);
    }

    private static final SavedDataType<Counter> COUNTER = new SavedDataType<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_test", "counters/main"), () -> new Counter(0),
            Counter.CODEC);

    @Test
    void savedDataRoundTripsThroughItsCodec() {
        Counter saved = COUNTER.bind(new Counter(42));
        CompoundTag tag = saved.save(new CompoundTag(), REGISTRIES);
        assertEquals(42, tag.getInt("count"));
        Counter loaded = COUNTER.factory().deserializer().apply(tag, REGISTRIES);
        assertEquals(42, loaded.count);
        // the loaded data is bound too, so it saves again
        assertEquals(tag, loaded.save(new CompoundTag(), REGISTRIES));
        assertEquals(0, COUNTER.factory().constructor().get().save(new CompoundTag(), REGISTRIES).getInt("count"));
        assertEquals("maxtech_test_counters_main", COUNTER.fileName());
    }

    @Test
    void aCodecResultThatIsNoCompoundIsKeptInsideOne() {
        SavedDataType<Bare> type = new SavedDataType<>(ResourceLocation.fromNamespaceAndPath("maxtech_test", "bare"),
                Bare::new, Bare.CODEC);
        CompoundTag tag = type.bind(new Bare()).save(new CompoundTag(), REGISTRIES);
        assertEquals(IntTag.valueOf(7), tag.get(SavedDataType.VALUE));
        assertTrue(type.factory().deserializer().apply(tag, REGISTRIES) instanceof Bare);
    }

    @Test
    void unreadableDataLoadsAsNoneAndUnboundDataRefusesToSave() {
        CompoundTag broken = new CompoundTag();
        broken.putString("count", "not a number");
        assertNull(COUNTER.factory().deserializer().apply(broken, REGISTRIES));
        assertThrows(IllegalStateException.class, () -> new Counter(1).save(new CompoundTag(), REGISTRIES));
    }

    /** A file as 1.21.1's storage writes it: the codec's result under {@code data}. */
    private static Path writeFile(Path folder, CompoundTag data) throws IOException {
        CompoundTag file = new CompoundTag();
        file.put("data", data);
        Path path = folder.resolve(COUNTER.fileName() + ".dat");
        NbtIo.writeCompressed(file, path);
        return path;
    }

    private static int savedCount(Path path) throws IOException {
        return NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data")
                .getInt("count");
    }

    /**
     * Loads and lets NeoForge's temp file cleanup, queued by the read, finish: it lists the folder on another thread
     * and fails when a file there goes meanwhile (the save below writes and renames temp files), and a failure stops
     * the whole IO worker chain.
     */
    private static Counter loadCounter(DimensionDataStorage storage) {
        Counter loaded = SavedDataType.computeIfAbsent(storage, COUNTER);
        IOUtilities.waitUntilIOWorkerComplete();
        return loaded;
    }

    private static Counter startAndSave(Path folder) {
        // no data fixer: the shim's factory has no fix type, so the storage never uses one
        var storage = new DimensionDataStorage(folder.toFile(), null, REGISTRIES);
        Counter loaded = loadCounter(storage);
        loaded.setDirty();
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        return loaded;
    }

    /** The copies kept of {@code file} as {@code <file>.broken-<time>}. */
    static List<Path> brokenCopies(Path folder, Path file) throws IOException {
        String prefix = file.getFileName() + SavedDataFiles.BROKEN;
        try (var files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().startsWith(prefix)).toList();
        }
    }

    @Test
    void readableDataSavesOverItsFileWithoutACopy(@TempDir Path folder) throws IOException {
        CompoundTag data = new CompoundTag();
        data.putInt("count", 5);
        Path file = writeFile(folder, data);
        var storage = new DimensionDataStorage(folder.toFile(), null, REGISTRIES);
        Counter loaded = loadCounter(storage);
        assertEquals(5, loaded.count);
        assertTrue(!loaded.keepsUnreadableFile());
        loaded.setDirty();
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertEquals(0, brokenCopies(folder, file).size());
    }

    @Test
    void dataTheCodecCannotReadIsCopiedAsideBeforeTheFirstSave(@TempDir Path folder) throws IOException {
        CompoundTag broken = new CompoundTag();
        broken.putString("count", "not a number");
        Path file = writeFile(folder, broken);
        var storage = new DimensionDataStorage(folder.toFile(), null, REGISTRIES);
        Counter fresh = loadCounter(storage);
        assertEquals(0, fresh.count);
        assertTrue(fresh.keepsUnreadableFile());
        fresh.setDirty();
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        Path copy = brokenCopies(folder, file).get(0);
        CompoundTag kept = NbtIo.readCompressed(copy, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        assertEquals("not a number", kept.getCompound("data").getString("count"));
        assertEquals(0, savedCount(file), "the new data is saved");
        assertTrue(!fresh.keepsUnreadableFile(), "one copy only");
    }

    @Test
    void aFileTheStorageCannotReadIsCopiedAsideToo(@TempDir Path folder) throws IOException {
        Path file = folder.resolve(COUNTER.fileName() + ".dat");
        byte[] garbage = {0x1f, (byte) 0x8b, 1, 2, 3};
        Files.write(file, garbage);
        startAndSave(folder);
        List<Path> copies = brokenCopies(folder, file);
        assertEquals(1, copies.size());
        assertArrayEquals(garbage, Files.readAllBytes(copies.get(0)));
        assertEquals(0, savedCount(file));
    }

    @Test
    void aMissingFileStartsEmptyWithoutACopy(@TempDir Path folder) throws IOException {
        Counter fresh = startAndSave(folder);
        assertEquals(0, fresh.count);
        assertTrue(!fresh.keepsUnreadableFile());
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void containerItemsUseTheTagFormatOf121() {
        NonNullList<ItemStack> items = NonNullList.withSize(30, ItemStack.EMPTY);
        items.set(0, new ItemStack(Items.STONE, 12));
        items.set(29, new ItemStack(Items.DIAMOND, 3));
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, REGISTRIES);
        PortSaving.saveAllItems(output, items);
        CompoundTag vanilla = ContainerHelper.saveAllItems(new CompoundTag(), items, REGISTRIES);
        assertEquals(vanilla, output.buildResult());

        NonNullList<ItemStack> loaded = NonNullList.withSize(30, ItemStack.EMPTY);
        PortSaving.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING, REGISTRIES, vanilla), loaded);
        for (int i = 0; i < items.size(); i++) {
            assertTrue(ItemStack.matches(items.get(i), loaded.get(i)), "slot " + i);
        }
        // a slot past a smaller container stays out instead of failing
        NonNullList<ItemStack> small = NonNullList.withSize(10, ItemStack.EMPTY);
        PortSaving.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING, REGISTRIES, vanilla), small);
        assertEquals(12, small.get(0).getCount());
    }

    @Test
    void blockEntityDataCarriesItsTypeAsId() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("energy", 5);
        tag.putString("id", "minecraft:chest");
        CustomData data = TypedEntityData.of(BlockEntityType.FURNACE, tag);
        assertEquals("minecraft:furnace", data.copyTag().getString("id"));
        assertSame(BlockEntityType.FURNACE, TypedEntityData.type(data));
        CompoundTag without = TypedEntityData.copyTagWithoutId(data);
        assertEquals(5, without.getInt("energy"));
        assertTrue(!without.contains("id"));
        assertEquals("minecraft:chest", tag.getString("id"), "of copies the tag");
    }

    @Test
    void arrayGettersAreEmptyForOtherTypes() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("kinds", new int[]{1, 2});
        tag.putLongArray("members", new long[]{3L});
        tag.putInt("plain", 4);
        assertArrayEquals(new int[]{1, 2}, Nbt.getIntArray(tag, "kinds").orElseThrow());
        assertArrayEquals(new long[]{3L}, Nbt.getLongArray(tag, "members").orElseThrow());
        assertEquals(Optional.empty(), Nbt.getIntArray(tag, "plain"));
        assertEquals(Optional.empty(), Nbt.getLongArray(tag, "kinds"));
    }
}
