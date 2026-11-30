package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.mail.MailData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;

/**
 * Storage's saved data stays in {@code data/maxtech_storage_mail.dat} (a list codec's result under {@code port_value}):
 * mail saved there reloads with its contents and saves back in place, nothing is renamed to {@code .migrated}, and a
 * damaged file is copied aside before the first save over it, and loads from its backup when there is one. Each test
 * uses a storage of its own in a temporary folder.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class SavedDataLegacyGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LEGACY = "saved_data_legacy_mail";
    private static final String ROUND_TRIP = "saved_data_mail_round_trip";
    private static final String CORRUPT = "saved_data_corrupt_mail";
    private static final String BACKUP = "saved_data_mail_backup";
    private static final String FILE = "maxtech_storage_mail.dat";
    private static final UUID PLAYER = UUID.fromString("7a1e0000-0000-4000-8000-000000000001");

    static {
        StorageTests.function(LEGACY, SavedDataLegacyGameTests::legacyLoads);
        StorageTests.function(ROUND_TRIP, SavedDataLegacyGameTests::roundTrip);
        StorageTests.function(CORRUPT, SavedDataLegacyGameTests::corrupt);
        StorageTests.function(BACKUP, SavedDataLegacyGameTests::backup);
    }

    private SavedDataLegacyGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("saved_data_legacy"),
                StorageTestEnvironment.plain());
        for (String name : new String[]{LEGACY, ROUND_TRIP, CORRUPT, BACKUP}) {
            StorageTests.test(event, environment, name, StorageTests.SMALL, 20);
        }
    }

    /** A file as an earlier 1.21.1 run wrote it loads with its mail and stays where it is. */
    private static void legacyLoads(GameTestHelper helper) {
        withFolder(helper, data -> {
            Path file = data.resolve(FILE);
            CompoundTag wrapped = new CompoundTag();
            wrapped.put("port_value", encode(helper, mail("Alex")));
            writeFile(file, wrapped);
            byte[] before = Files.readAllBytes(file);
            DimensionDataStorage storage = storage(helper, data);
            MailData loaded = LegacySavedData.computeIfAbsent(storage, data, helper.getLevel().registryAccess(),
                    MailData.TYPE);
            helper.assertValueEqual("Alex", String.valueOf(loaded.name(PLAYER)), "name from the file");
            save(storage);
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(file)), "a lookup alone writes nothing");
            expectNothingMigrated(helper, data);
        });
    }

    /** Mail saved through the lookup reloads intact after a restart, in the same file. */
    private static void roundTrip(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            MailData mail = LegacySavedData.computeIfAbsent(first, data, helper.getLevel().registryAccess(),
                    MailData.TYPE);
            helper.assertTrue(mail.name(PLAYER) == null, "no name in new mail");
            mail.remember(PLAYER, "Sam");
            mail.setDirty();
            save(first);
            Path file = data.resolve(FILE);
            helper.assertTrue(Files.isRegularFile(file), "the mail is saved under 1.21.1's name");
            helper.assertTrue(readData(file).contains("port_value"), "the list is kept under port_value");
            MailData again = LegacySavedData.computeIfAbsent(storage(helper, data), data,
                    helper.getLevel().registryAccess(), MailData.TYPE);
            helper.assertValueEqual("Sam", String.valueOf(again.name(PLAYER)), "name after a restart");
            expectNothingMigrated(helper, data);
        });
    }

    /** A damaged file: fresh mail, the file untouched until the first save, which copies it aside first. */
    private static void corrupt(GameTestHelper helper) {
        withFolder(helper, data -> {
            Path file = data.resolve(FILE);
            Files.write(file, new byte[]{9, 8, 7, 6});
            byte[] before = Files.readAllBytes(file);
            DimensionDataStorage storage = storage(helper, data);
            MailData loaded = LegacySavedData.computeIfAbsent(storage, data, helper.getLevel().registryAccess(),
                    MailData.TYPE);
            helper.assertTrue(loaded.name(PLAYER) == null, "no name in fresh mail");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(file)), "the damaged file is untouched");
            loaded.remember(PLAYER, "Alex");
            loaded.setDirty();
            save(storage);
            Path copy = brokenCopy(data);
            helper.assertTrue(Files.isRegularFile(copy), "the damaged file is copied aside");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(copy)), "the copy is the damaged file");
            expectNothingMigrated(helper, data);
        });
    }

    /** Mail saved twice, then damaged on disk: it loads from the backup, the last good save before. */
    private static void backup(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            MailData mail = LegacySavedData.computeIfAbsent(first, data, helper.getLevel().registryAccess(),
                    MailData.TYPE);
            mail.remember(PLAYER, "Sam");
            mail.setDirty();
            save(first);
            mail.remember(PLAYER, "Alex");
            mail.setDirty();
            save(first);
            Path file = data.resolve(FILE);
            byte[] damaged = {9, 8, 7, 6};
            Files.write(file, damaged);
            DimensionDataStorage second = storage(helper, data);
            MailData again = LegacySavedData.computeIfAbsent(second, data, helper.getLevel().registryAccess(),
                    MailData.TYPE);
            helper.assertValueEqual("Sam", String.valueOf(again.name(PLAYER)), "name from the backup");
            save(second);
            helper.assertTrue(Arrays.equals(damaged, Files.readAllBytes(brokenCopy(data))),
                    "the damaged file is kept aside");
            again.remember(PLAYER, "Kim");
            again.setDirty();
            save(second);
            MailData backup = MailData.TYPE.codec()
                    .parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE),
                            readData(data.resolve(FILE + SavedDataFiles.BACKUP)).get("port_value"))
                    .getOrThrow();
            helper.assertValueEqual("Sam", String.valueOf(backup.name(PLAYER)), "the repaired file is the backup");
            MailData third = LegacySavedData.computeIfAbsent(storage(helper, data), data,
                    helper.getLevel().registryAccess(), MailData.TYPE);
            helper.assertValueEqual("Kim", String.valueOf(third.name(PLAYER)), "name after the second save");
        });
    }

    /** The one copy kept of the damaged {@link #FILE}. */
    private static Path brokenCopy(Path data) throws IOException {
        try (Stream<Path> files = Files.list(data)) {
            return files.filter(f -> f.getFileName().toString().startsWith(FILE + SavedDataFiles.BROKEN)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no copy of the damaged file"));
        }
    }

    /** Mail that knows {@link #PLAYER} as {@code name}. */
    private static MailData mail(String name) {
        MailData mail = MailData.TYPE.constructor().get();
        mail.remember(PLAYER, name);
        return mail;
    }

    private static Tag encode(GameTestHelper helper, MailData mail) {
        ServerLevel level = helper.getLevel();
        return MailData.TYPE.codec()
                .encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), mail).getOrThrow();
    }

    private static void expectNothingMigrated(GameTestHelper helper, Path data) throws IOException {
        try (Stream<Path> files = Files.list(data)) {
            helper.assertTrue(
                    files.noneMatch(f -> f.getFileName().toString().contains(LegacySavedData.MIGRATED_SUFFIX)),
                    "no .migrated file");
        }
    }

    interface FolderTest {
        void run(Path data) throws IOException;
    }

    private static void withFolder(GameTestHelper helper, FolderTest test) {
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

    private static DimensionDataStorage storage(GameTestHelper helper, Path data) {
        ServerLevel level = helper.getLevel();
        return new DimensionDataStorage(data.toFile(), level.getServer().getFixerUpper(), level.registryAccess());
    }

    private static void save(DimensionDataStorage storage) {
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
    }

    private static void writeFile(Path file, Tag data) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.put("data", data);
        tag.putInt("DataVersion", 3955);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(tag, file);
    }

    private static CompoundTag readData(Path file) throws IOException {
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
