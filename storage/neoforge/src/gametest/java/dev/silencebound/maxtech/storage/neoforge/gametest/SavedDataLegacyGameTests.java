package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.mail.MailData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;

/**
 * Storage's saved data from a 1.21.1 world ({@code data/maxtech_storage_mail.dat}, written by the port with a list
 * codec's result under {@code port_value}) loads on 26.1 with its contents; a 26.1 file wins over it; a damaged file is
 * left alone and the mail starts empty; the nether's {@code DIM-1/data} loads too. Each test uses a storage of its own
 * in a temporary folder.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class SavedDataLegacyGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LEGACY = "saved_data_legacy_mail";
    private static final String NEW_WINS = "saved_data_new_mail_wins";
    private static final String CORRUPT = "saved_data_corrupt_mail";
    private static final String NETHER = "saved_data_nether_mail";
    /** 1.21.1's data version, as a 1.21.1 file carries it. */
    private static final int DATA_VERSION_1_21_1 = 3955;
    private static final UUID PLAYER = UUID.fromString("7a1e0000-0000-4000-8000-000000000001");

    static {
        StorageTests.function(LEGACY, SavedDataLegacyGameTests::legacyLoads);
        StorageTests.function(NEW_WINS, SavedDataLegacyGameTests::newWins);
        StorageTests.function(CORRUPT, SavedDataLegacyGameTests::corrupt);
        StorageTests.function(NETHER, SavedDataLegacyGameTests::nether);
    }

    private SavedDataLegacyGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("saved_data_legacy"),
                StorageTestEnvironment.plain());
        for (String name : new String[]{LEGACY, NEW_WINS, CORRUPT, NETHER}) {
            StorageTests.test(event, environment, name, StorageTests.SMALL, 20);
        }
    }

    private static void legacyLoads(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            Path oldFile = legacy.resolve("maxtech_storage_mail.dat");
            CompoundTag wrapped = new CompoundTag();
            wrapped.put("port_value", encode(helper, mail(helper, "Alex")));
            writeFile(oldFile, wrapped, DATA_VERSION_1_21_1);
            MailData loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertValueEqual("Alex", String.valueOf(loaded.name(PLAYER)), "name from the 1.21.1 file");
            helper.assertTrue(Files.isRegularFile(data.resolve("maxtech_storage/mail.dat")), "the new file is written");
            helper.assertTrue(Files.isRegularFile(legacy.resolve("maxtech_storage_mail.dat.migrated")),
                    "the old file is kept as .migrated");
            MailData again = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertValueEqual("Alex", String.valueOf(again.name(PLAYER)), "name after a restart");
        });
    }

    private static void newWins(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            Path oldFile = legacy.resolve("maxtech_storage_mail.dat");
            CompoundTag wrapped = new CompoundTag();
            wrapped.put("port_value", encode(helper, mail(helper, "Alex")));
            writeFile(oldFile, wrapped, DATA_VERSION_1_21_1);
            writeFile(data.resolve("maxtech_storage/mail.dat"), encode(helper, mail(helper, "Sam")),
                    SharedConstants.getCurrentVersion().dataVersion().version());
            byte[] before = Files.readAllBytes(oldFile);
            MailData loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertValueEqual("Sam", String.valueOf(loaded.name(PLAYER)), "name from the new file");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(oldFile)), "the old file is untouched");
        });
    }

    /** A damaged old file: fresh mail, old file byte-identical, not renamed, no new file. */
    private static void corrupt(GameTestHelper helper) {
        withFolders(helper, (data, legacy) -> {
            Path oldFile = legacy.resolve("maxtech_storage_mail.dat");
            Files.write(oldFile, new byte[]{9, 8, 7, 6});
            byte[] before = Files.readAllBytes(oldFile);
            MailData loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertTrue(loaded.name(PLAYER) == null, "no name in fresh mail");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(oldFile)), "the damaged file is untouched");
            helper.assertTrue(Files.notExists(legacy.resolve("maxtech_storage_mail.dat.migrated")),
                    "nothing is renamed");
            helper.assertTrue(Files.notExists(data.resolve("maxtech_storage/mail.dat")), "no new file");
            // one good inbox and one broken one: a partial parse would keep the good one and lose the other
            ListTag inboxes = (ListTag) encode(helper, mail(helper, "Alex"));
            inboxes.add(new CompoundTag());
            CompoundTag wrapped = new CompoundTag();
            wrapped.put("port_value", inboxes);
            writeFile(oldFile, wrapped, DATA_VERSION_1_21_1);
            before = Files.readAllBytes(oldFile);
            loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertTrue(loaded.name(PLAYER) == null, "no partial mail");
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(oldFile)), "the partial file is untouched");
            helper.assertTrue(Files.notExists(legacy.resolve("maxtech_storage_mail.dat.migrated")),
                    "nothing is renamed after a partial parse");
            helper.assertTrue(Files.notExists(data.resolve("maxtech_storage/mail.dat")),
                    "no new file after a partial parse");
        });
    }

    /** The nether's 1.21.1 layout ({@code DIM-1/data}) maps to its 26.1 folder and loads. */
    private static void nether(GameTestHelper helper) {
        Path root;
        try {
            root = Files.createTempDirectory("maxtech_saved_data");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        try {
            Path legacy = LegacySavedData.legacyFolder(Level.NETHER, root);
            Path data = DimensionType.getStorageFolder(Level.NETHER, root).resolve("data");
            helper.assertValueEqual(root.resolve("DIM-1/data"), legacy, "nether legacy folder");
            CompoundTag wrapped = new CompoundTag();
            wrapped.put("port_value", encode(helper, mail(helper, "Alex")));
            writeFile(legacy.resolve("maxtech_storage_mail.dat"), wrapped, DATA_VERSION_1_21_1);
            MailData loaded = LegacySavedData.computeIfAbsent(storage(helper, data), helper.getLevel(), data, legacy,
                    MailData.TYPE);
            helper.assertValueEqual("Alex", String.valueOf(loaded.name(PLAYER)), "name from DIM-1");
            helper.assertTrue(Files.isRegularFile(data.resolve("maxtech_storage/mail.dat")),
                    "the new file is in the nether's folder");
            helper.assertTrue(Files.isRegularFile(legacy.resolve("maxtech_storage_mail.dat.migrated")),
                    "the old file is kept as .migrated");
            helper.succeed();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            delete(root);
        }
    }

    /** Mail that knows {@link #PLAYER} as {@code name}. */
    private static MailData mail(GameTestHelper helper, String name) {
        MailData mail = MailData.TYPE.factory().create(helper.getLevel());
        mail.remember(PLAYER, name);
        return mail;
    }

    private static Tag encode(GameTestHelper helper, MailData mail) {
        ServerLevel level = helper.getLevel();
        return MailData.TYPE.codecFactory().create(level)
                .encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), mail).getOrThrow();
    }

    interface FolderTest {
        void run(Path data, Path legacy) throws IOException;
    }

    private static void withFolders(GameTestHelper helper, FolderTest test) {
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

    private static SavedDataStorage storage(GameTestHelper helper, Path data) {
        ServerLevel level = helper.getLevel();
        return new SavedDataStorage(level, data, level.getServer().getFixerUpper(), level.registryAccess());
    }

    private static void writeFile(Path file, Tag data, int dataVersion) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.put("data", data);
        tag.putInt("DataVersion", dataVersion);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(tag, file);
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
