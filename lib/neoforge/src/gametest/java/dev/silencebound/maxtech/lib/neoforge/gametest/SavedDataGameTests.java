package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SaveFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;

/**
 * Saved data a 1.21.1 world wrote ({@code <namespace>_<path>.dat} in the old data folder) loads on 26.1 through
 * {@link LegacySavedData}: with its contents and through the format's migration steps, moved to the new file with the
 * old one renamed; a new file wins over an old one, which stays untouched; without either the data starts fresh. Each
 * test uses a storage of its own in a temporary folder, so the test world's data is not touched.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class SavedDataGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Identifier STRUCTURE = MaxtechLib.id("empty_1x1x1");
    private static final String[] NAMES = {"saved_data_legacy_loads", "saved_data_new_wins", "saved_data_fresh",
            "saved_data_legacy_folders"};
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, Registries.TEST_FUNCTION);
    /** 1.21.1's data version, as a 1.21.1 file carries it. */
    private static final int DATA_VERSION_1_21_1 = 3955;
    /** Version 1 saved the count as {@code count}; version 2 calls it {@code value}. */
    private static final SaveFormat FORMAT = SaveFormat.builder("maxtech_lib:saved_data_test").step((kind, tag) -> {
        tag.putInt("value", tag.getIntOr("count", 0));
        tag.remove("count");
        return tag;
    }).build();
    private static final Identifier ID = MaxtechLib.id("saved_data_test");
    private static final SavedDataType<Counter> TYPE = new SavedDataType<>(ID, Counter::new,
            FORMAT.codec(ID, Counter.CODEC));

    static {
        FUNCTIONS.register(NAMES[0], () -> SavedDataGameTests::legacyLoads);
        FUNCTIONS.register(NAMES[1], () -> SavedDataGameTests::newWins);
        FUNCTIONS.register(NAMES[2], () -> SavedDataGameTests::fresh);
        FUNCTIONS.register(NAMES[3], () -> SavedDataGameTests::legacyFolders);
    }

    private SavedDataGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("saved_data"));
        for (String name : NAMES) {
            event.registerTest(MaxtechLib.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, MaxtechLib.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** A counter that saves through {@link #FORMAT}. */
    static final class Counter extends SavedData {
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

    /** A version 1 file under 1.21.1's name: loads with its count, migrated; then lives in the new file. */
    private static void legacyLoads(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            CompoundTag old = new CompoundTag();
            old.putInt("count", 5);
            Path oldFile = legacy.resolve("maxtech_lib_saved_data_test.dat");
            writeFile(oldFile, old, DATA_VERSION_1_21_1);
            Counter loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    TYPE);
            helper.assertValueEqual(5, loaded.value, "count from the 1.21.1 file");
            Path newFile = data.resolve("maxtech_lib/saved_data_test.dat");
            helper.assertTrue(Files.isRegularFile(newFile), "the new file is written");
            helper.assertValueEqual(5, readData(newFile).getIntOr("value", -1), "count in the new file");
            helper.assertTrue(Files.notExists(oldFile), "the old file is renamed");
            helper.assertTrue(Files.isRegularFile(legacy.resolve("maxtech_lib_saved_data_test.dat.migrated")),
                    "the old file is kept as .migrated");
            Counter again = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    TYPE);
            helper.assertValueEqual(5, again.value, "count after a restart");
        });
    }

    /** Both files: the new one wins and the old one stays as it is. */
    private static void newWins(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            CompoundTag old = new CompoundTag();
            old.putInt("count", 5);
            Path oldFile = legacy.resolve("maxtech_lib_saved_data_test.dat");
            writeFile(oldFile, old, DATA_VERSION_1_21_1);
            CompoundTag current = new CompoundTag();
            current.putInt("value", 9);
            current.putInt(SaveFormat.VERSION_KEY, FORMAT.currentVersion());
            writeFile(data.resolve("maxtech_lib/saved_data_test.dat"), current,
                    SharedConstants.getCurrentVersion().dataVersion().version());
            byte[] before = Files.readAllBytes(oldFile);
            Counter loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    TYPE);
            helper.assertValueEqual(9, loaded.value, "count from the new file");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(oldFile)), "the old file is untouched");
            helper.assertTrue(Files.notExists(legacy.resolve("maxtech_lib_saved_data_test.dat.migrated")),
                    "nothing is renamed");
        });
    }

    /** Neither file: fresh data, and no file is written until the storage saves. */
    private static void fresh(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            Counter loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    TYPE);
            helper.assertValueEqual(0, loaded.value, "fresh count");
            helper.assertTrue(Files.notExists(data.resolve("maxtech_lib/saved_data_test.dat")), "no file yet");
        });
    }

    /** 1.21.1's data folders: the world's data for the overworld, DIM-1 and DIM1, else the same folder as 26.1. */
    private static void legacyFolders(GameTestHelper helper) {
        Path root = Path.of("world");
        helper.assertValueEqual(root.resolve("data"), LegacySavedData.legacyFolder(Level.OVERWORLD, root), "overworld");
        helper.assertValueEqual(root.resolve("DIM-1/data"), LegacySavedData.legacyFolder(Level.NETHER, root), "nether");
        helper.assertValueEqual(root.resolve("DIM1/data"), LegacySavedData.legacyFolder(Level.END, root), "end");
        ResourceKey<Level> other = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("a", "b"));
        helper.assertValueEqual(root.resolve("dimensions/a/b/data"), LegacySavedData.legacyFolder(other, root),
                "modded dimension");
        helper.assertValueEqual("maxtech_storage_cells",
                LegacySavedData.legacyName(Identifier.fromNamespaceAndPath("maxtech_storage", "cells")), "file name");
        helper.succeed();
    }

    interface FolderTest {
        void run(Path data, Path legacy) throws IOException;
    }

    /** Runs {@code test} with an empty 26.1 data folder and an empty 1.21.1 one, removed afterwards. */
    static void withFolders(GameTestHelper helper, FolderTest test) {
        Path root;
        try {
            root = Files.createTempDirectory("maxtech_saved_data");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        try {
            Path data = Files.createDirectories(root.resolve("dimensions/minecraft/overworld/data"));
            Path legacy = Files.createDirectories(root.resolve("data"));
            test.run(data, legacy);
            helper.succeed();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            delete(root);
        }
    }

    /** A storage over {@code data}, as a server start would make it. */
    static SavedDataStorage storage(GameTestHelper helper, Path data) {
        ServerLevel level = helper.getLevel();
        return new SavedDataStorage(level, data, level.getServer().getFixerUpper(), level.registryAccess());
    }

    /** Writes a saved data file with {@code data} inside, as both versions of the game do. */
    static void writeFile(Path file, Tag data, int dataVersion) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.put("data", data);
        tag.putInt("DataVersion", dataVersion);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(tag, file);
    }

    /** The {@code data} compound of a saved data file. */
    static CompoundTag readData(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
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
