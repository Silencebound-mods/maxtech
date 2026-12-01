package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;

/**
 * {@link LegacySavedData} is the storage's own lookup: saved data lives in {@code <namespace>_<path>.dat} in the
 * dimension's data folder, reloads intact (through the format's steps for an older file), and nothing is moved or
 * renamed to {@code .migrated}, so the file is still there for a 26.1 build to take over. Each test uses a storage of
 * its own in a temporary folder, so the test world's data is not touched.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class SavedDataGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_1x1x1");
    private static final String[] NAMES = {"saved_data_round_trip", "saved_data_legacy_loads",
            "saved_data_legacy_folders"};
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    /** Version 1 saved the count as {@code count}; version 2 calls it {@code value}. */
    private static final SaveFormat FORMAT = SaveFormat.builder("maxtech_lib:saved_data_test").step((kind, tag) -> {
        tag.putInt("value", tag.getInt("count"));
        tag.remove("count");
        return tag;
    }).build();
    private static final ResourceLocation ID = MaxtechLib.id("saved_data_test");
    private static final String FILE = "maxtech_lib_saved_data_test.dat";
    private static final SavedDataType<Counter> TYPE = new SavedDataType<>(ID, Counter::new,
            FORMAT.codec(ID, Counter.CODEC));

    static {
        FUNCTIONS.register(NAMES[0], () -> SavedDataGameTests::roundTrip);
        FUNCTIONS.register(NAMES[1], () -> SavedDataGameTests::legacyLoads);
        FUNCTIONS.register(NAMES[2], () -> SavedDataGameTests::legacyFolders);
    }

    private SavedDataGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("saved_data"));
        for (String name : NAMES) {
            event.registerTest(MaxtechLib.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** A counter that saves through {@link #FORMAT}. */
    static final class Counter extends CodecSavedData {
        static final Codec<Counter> CODEC = RecordCodecBuilder
                .create(i -> i.group(Codec.INT.fieldOf("value").forGetter(c -> c.value)).apply(i, Counter::new));
        final int value;

        Counter() {
            this(0);
        }

        Counter(int value) {
            this.value = value;
        }
    }

    /** New data saves under 1.21.1's name, reloads with its value after a restart, and is saved again in place. */
    private static void roundTrip(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            helper.assertValueEqual(0,
                    LegacySavedData.computeIfAbsent(first, data, helper.getLevel().registryAccess(), TYPE).value,
                    "count of new data");
            SavedDataType.set(first, TYPE, new Counter(7));
            save(first);
            Path file = data.resolve(FILE);
            helper.assertTrue(Files.isRegularFile(file), "the data is saved under 1.21.1's name");
            helper.assertValueEqual(7, readData(file).getInt("value"), "count in the file");
            helper.assertTrue(Files.notExists(data.resolve("maxtech_lib")), "no 26.1 folder is made");
            DimensionDataStorage second = storage(helper, data);
            Counter again = LegacySavedData.computeIfAbsent(second, data, helper.getLevel().registryAccess(), TYPE);
            helper.assertValueEqual(7, again.value, "count after a restart");
            again.setDirty();
            save(second);
            helper.assertValueEqual(7, readData(file).getInt("value"), "count after saving again");
            expectNothingMigrated(helper, data);
        });
    }

    /** A version 1 file under 1.21.1's name loads through the format's steps and stays where it is. */
    private static void legacyLoads(GameTestHelper helper) {
        withFolder(helper, data -> {
            CompoundTag old = new CompoundTag();
            old.putInt("count", 5);
            Path file = data.resolve(FILE);
            writeFile(file, old);
            DimensionDataStorage storage = storage(helper, data);
            Counter loaded = LegacySavedData.computeIfAbsent(storage, data, helper.getLevel().registryAccess(), TYPE);
            helper.assertValueEqual(5, loaded.value, "count from the version 1 file");
            helper.assertTrue(Files.isRegularFile(file), "the file stays in place");
            loaded.setDirty();
            save(storage);
            helper.assertValueEqual(5, readData(file).getInt("value"), "count in the file after saving");
            helper.assertValueEqual(5, LegacySavedData.computeIfAbsent(storage(helper, data), data,
                    helper.getLevel().registryAccess(), TYPE).value, "count after a restart");
            expectNothingMigrated(helper, data);
        });
    }

    /** 1.21.1's data folders: the world's data for the overworld, DIM-1 and DIM1, else under dimensions. */
    private static void legacyFolders(GameTestHelper helper) {
        Path root = Path.of("world");
        helper.assertValueEqual(root.resolve("data"), LegacySavedData.legacyFolder(Level.OVERWORLD, root), "overworld");
        helper.assertValueEqual(root.resolve("DIM-1/data"), LegacySavedData.legacyFolder(Level.NETHER, root), "nether");
        helper.assertValueEqual(root.resolve("DIM1/data"), LegacySavedData.legacyFolder(Level.END, root), "end");
        ResourceKey<Level> other = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("a", "b"));
        helper.assertValueEqual(root.resolve("dimensions/a/b/data"), LegacySavedData.legacyFolder(other, root),
                "modded dimension");
        helper.assertValueEqual("maxtech_storage_cells",
                LegacySavedData.legacyName(ResourceLocation.fromNamespaceAndPath("maxtech_storage", "cells")),
                "file name");
        helper.succeed();
    }

    /** No file in {@code data} carries {@link LegacySavedData#MIGRATED_SUFFIX}. */
    static void expectNothingMigrated(GameTestHelper helper, Path data) throws IOException {
        try (Stream<Path> files = Files.list(data)) {
            helper.assertTrue(
                    files.noneMatch(f -> f.getFileName().toString().contains(LegacySavedData.MIGRATED_SUFFIX)),
                    "no .migrated file");
        }
    }

    interface FolderTest {
        void run(Path data) throws IOException;
    }

    /** Runs {@code test} with an empty data folder, removed afterwards. */
    static void withFolder(GameTestHelper helper, FolderTest test) {
        Path root;
        try {
            root = Files.createTempDirectory("maxtech_saved_data");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        try {
            test.run(Files.createDirectories(root.resolve("data")));
            helper.succeed();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            // a lookup queues NeoForge's temp file cleanup on the IO worker; it must not race the delete
            IOUtilities.waitUntilIOWorkerComplete();
            delete(root);
        }
    }

    /** A storage over {@code data}, as a server start would make it. */
    static DimensionDataStorage storage(GameTestHelper helper, Path data) {
        ServerLevel level = helper.getLevel();
        return new DimensionDataStorage(data.toFile(), level.getServer().getFixerUpper(), level.registryAccess());
    }

    /** Saves {@code storage}'s dirty data and waits for the writes. */
    static void save(DimensionDataStorage storage) {
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
    }

    /** Writes a saved data file with {@code data} inside, as 1.21.1 does. */
    static void writeFile(Path file, CompoundTag data) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.put("data", data);
        tag.putInt("DataVersion", 3955);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(tag, file);
    }

    /** The {@code data} compound of a saved data file. */
    static CompoundTag readData(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data");
    }

    private static void delete(Path root) {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not remove the test folder {}", root, e);
        }
    }
}
