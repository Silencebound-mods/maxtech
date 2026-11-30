package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.IOUtilities;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The cells are saved in {@link CellStorage#SHARDS} files: a world with the single old file splits it with every cell
 * unchanged and keeps the old file; a damaged file takes only its own cells out of use and is kept, or loads from its
 * backup; a save writes only the files whose cells changed. Each test uses a storage of its own in a temporary folder.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CellShardGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MIGRATE = "cell_shards_split_single_file";
    private static final String BROKEN = "cell_shards_broken_file_keeps_others";
    private static final String BACKUP = "cell_shards_backup_per_file";
    private static final String CHANGED = "cell_shards_save_changed_only";
    private static final String LOST = "cell_shards_lost_single_file";
    private static final String WRITE_FAILS = "cell_shards_split_write_fails";
    private static final String RENAME_FAILS = "cell_shards_split_rename_fails";
    private static final String STRAY = "cell_shards_stray_kept_until_home_saved";
    private static final String ALL_BROKEN = "cell_shards_all_broken_refuses_new";
    /** Cells in file 0 and file 2. */
    private static final long FIRST = 3;
    private static final long OTHER = 20;

    static {
        StorageTests.function(MIGRATE, CellShardGameTests::migrate);
        StorageTests.function(BROKEN, CellShardGameTests::broken);
        StorageTests.function(BACKUP, CellShardGameTests::backup);
        StorageTests.function(CHANGED, CellShardGameTests::changedOnly);
        StorageTests.function(LOST, CellShardGameTests::lost);
        StorageTests.function(WRITE_FAILS, CellShardGameTests::writeFails);
        StorageTests.function(RENAME_FAILS, CellShardGameTests::renameFails);
        StorageTests.function(STRAY, CellShardGameTests::stray);
        StorageTests.function(ALL_BROKEN, CellShardGameTests::allBroken);
    }

    private CellShardGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("cell_shards"), StorageTestEnvironment.plain());
        for (String name : new String[]{MIGRATE, BROKEN, BACKUP, CHANGED, LOST, WRITE_FAILS, RENAME_FAILS, STRAY,
                ALL_BROKEN}) {
            StorageTests.test(event, environment, name, StorageTests.SMALL, 20);
        }
    }

    /** The single old file splits into the shards with every cell as it was, and is kept renamed. */
    private static void migrate(GameTestHelper helper) {
        withFolder(helper, data -> {
            CellStorage original = new CellStorage();
            for (int i = 0; i < 40; i++) {
                long id = original.newId();
                CellInventory cell = mount(original, id);
                insert(cell, i % 3 == 0 ? Items.COBBLESTONE : Items.DIRT, 10 + i);
                if (i % 5 == 0) {
                    original.setHome(id, "minecraft:the_nether", 42L + i);
                }
            }
            Tag saved = CellStorage.TYPE.codec().encodeStart(CellGameTests.ops(helper), original).getOrThrow();
            Path file = data.resolve(CellStorage.TYPE.fileName() + ".dat");
            writeFile(file, saved);
            byte[] before = Files.readAllBytes(file);
            Files.write(SavedDataFiles.backupOf(file), before);

            DimensionDataStorage storage = storage(helper, data);
            CellStorage split = CellStorage.load(storage, data, helper.getLevel().registryAccess());
            expectSame(helper, original, split, "after the split");
            helper.assertTrue(!Files.exists(file), "the old file is renamed");
            Path migrated = data.resolve(file.getFileName() + LegacySavedData.MIGRATED_SUFFIX);
            helper.assertTrue(Arrays.equals(before, Files.readAllBytes(migrated)), "the old file is kept unchanged");
            helper.assertTrue(
                    Files.isRegularFile(
                            data.resolve(file.getFileName() + SavedDataFiles.BACKUP + LegacySavedData.MIGRATED_SUFFIX)),
                    "the old backup is kept");
            for (int i = 0; i < CellStorage.SHARDS; i++) {
                helper.assertTrue(Files.isRegularFile(shardFile(data, i)), "shard " + i + " is written");
            }
            save(storage);
            CellStorage reloaded = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            expectSame(helper, original, reloaded, "after a restart");
            helper.assertValueEqual(reloaded.newId(), original.newId(), "the next id");
        });
    }

    /**
     * The old file and its backup are unreadable: nothing is split as empty. The file is kept, every cell id it could
     * hold stays out of use, new ids start above them, and putting a readable file back brings its cells back.
     */
    private static void lost(GameTestHelper helper) {
        withFolder(helper, data -> {
            CellStorage original = filled(10);
            Path file = data.resolve(CellStorage.TYPE.fileName() + ".dat");
            byte[] garbage = {9, 8, 7, 6};
            Files.write(file, garbage);
            Files.write(SavedDataFiles.backupOf(file), garbage);

            DimensionDataStorage first = storage(helper, data);
            CellStorage cells = CellStorage.load(first, data, helper.getLevel().registryAccess());
            helper.assertTrue(cells.outOfUse(5), "an id of the lost file is out of use");
            helper.assertTrue(tryMount(cells, 5) == null, "a cell of the lost file does not mount");
            Path migrated = data.resolve(file.getFileName() + LegacySavedData.MIGRATED_SUFFIX);
            helper.assertTrue(Arrays.equals(garbage, Files.readAllBytes(migrated)), "the lost file is kept");
            long fresh = cells.newId();
            helper.assertTrue(fresh >= 1L << 32, "a new id is above every id of the lost file: " + fresh);
            insert(mount(cells, fresh), Items.DIRT, 4);
            save(first);
            CellStorage again = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertTrue(again.outOfUse(5), "the ids stay out of use after a restart");
            helper.assertTrue(again.newId() > fresh, "new ids stay above the lost file's after a restart");

            writeFile(file, CellStorage.TYPE.codec().encodeStart(CellGameTests.ops(helper), original).getOrThrow());
            DimensionDataStorage third = storage(helper, data);
            CellStorage restored = CellStorage.load(third, data, helper.getLevel().registryAccess());
            helper.assertTrue(!restored.outOfUse(5), "the put back file's cells are in use again");
            helper.assertValueEqual(restored.amount(5, StorageKeys.of(ItemKey.of(Items.DIRT))),
                    original.amount(5, StorageKeys.of(ItemKey.of(Items.DIRT))), "dirt of a put back cell");
            helper.assertValueEqual(restored.amount(fresh, StorageKeys.of(ItemKey.of(Items.DIRT))), 4L,
                    "the new cell is kept");
            helper.assertTrue(!Files.exists(file), "the put back file is renamed again");
            save(third);
            CellStorage last = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertTrue(tryMount(last, 5) != null, "a put back cell mounts after a restart");
            helper.assertValueEqual(last.amount(fresh, StorageKeys.of(ItemKey.of(Items.DIRT))), 4L,
                    "the new cell after a restart");
        });
    }

    /** The first shard write of a split fails: the old file stays, takes this session's saves, and splits next time. */
    private static void writeFails(GameTestHelper helper) {
        withFolder(helper, data -> {
            Path file = data.resolve(CellStorage.TYPE.fileName() + ".dat");
            writeFile(file, CellStorage.TYPE.codec().encodeStart(CellGameTests.ops(helper), filled(20)).getOrThrow());
            SavedDataFiles.failNextWriteAfterTempForTests();
            splitFailed(helper, data, file);
        });
    }

    /** A split stops after writing every shard, before renaming the old file: the same as a failed write. */
    private static void renameFails(GameTestHelper helper) {
        withFolder(helper, data -> {
            Path file = data.resolve(CellStorage.TYPE.fileName() + ".dat");
            writeFile(file, CellStorage.TYPE.codec().encodeStart(CellGameTests.ops(helper), filled(20)).getOrThrow());
            CellStorage.failNextSplitRenameForTests();
            splitFailed(helper, data, file);
        });
    }

    private static void splitFailed(GameTestHelper helper, Path data, Path file) throws IOException {
        byte[] before = Files.readAllBytes(file);
        DimensionDataStorage first = storage(helper, data);
        CellStorage cells = CellStorage.load(first, data, helper.getLevel().registryAccess());
        helper.assertTrue(Arrays.equals(before, Files.readAllBytes(file)), "the old file is kept unchanged");
        helper.assertValueEqual(cells.amount(5, StorageKeys.of(ItemKey.of(Items.DIRT))), 14L, "dirt in a cell");
        insert(mount(cells, 5), Items.DIRT, 100);
        long fresh = cells.newId();
        insert(mount(cells, fresh), Items.COBBLESTONE, 3);
        save(first);
        helper.assertTrue(Files.isRegularFile(file), "the old file takes the session's saves");
        CellStorage split = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
        helper.assertTrue(!Files.exists(file), "the old file is split on the next load");
        helper.assertValueEqual(split.amount(5, StorageKeys.of(ItemKey.of(Items.DIRT))), 114L,
                "dirt after the next load");
        helper.assertValueEqual(split.amount(fresh, StorageKeys.of(ItemKey.of(Items.COBBLESTONE))), 3L,
                "the session's new cell");
        helper.assertValueEqual(split.amount(12, StorageKeys.of(ItemKey.of(Items.DIRT))), 21L, "dirt in another cell");
    }

    /** A cell found in another shard's file stays there until its own shard was saved, so no stop can lose it. */
    private static void stray(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            CellStorage cells = CellStorage.load(first, data, helper.getLevel().registryAccess());
            insert(mount(cells, FIRST), Items.COBBLESTONE, 5);
            insert(mount(cells, OTHER), Items.DIRT, 7);
            save(first);
            Path home = shardFile(data, CellStorage.shardOf(OTHER));
            Path elsewhere = shardFile(data, CellStorage.shardOf(FIRST));
            CompoundTag homeFile = NbtIo.readCompressed(home, NbtAccounter.unlimitedHeap());
            CompoundTag elsewhereFile = NbtIo.readCompressed(elsewhere, NbtAccounter.unlimitedHeap());
            ListTag homeCells = homeFile.getCompound("data").getList("cells", Tag.TAG_COMPOUND);
            elsewhereFile.getCompound("data").getList("cells", Tag.TAG_COMPOUND).add(homeCells.remove(0));
            NbtIo.writeCompressed(homeFile, home);
            NbtIo.writeCompressed(elsewhereFile, elsewhere);

            CellStorage loaded = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertValueEqual(loaded.amount(OTHER, StorageKeys.of(ItemKey.of(Items.DIRT))), 7L,
                    "dirt of the stray cell");
            var ops = CellGameTests.ops(helper);
            helper.assertTrue(
                    byId((CompoundTag) loaded.encodeShardForTests(CellStorage.shardOf(FIRST), ops)).containsKey(OTHER),
                    "the stray stays in its file before its own file is saved");
            helper.assertTrue(
                    byId((CompoundTag) loaded.encodeShardForTests(CellStorage.shardOf(OTHER), ops)).containsKey(OTHER),
                    "the stray is saved in its own file");
            helper.assertTrue(
                    !byId((CompoundTag) loaded.encodeShardForTests(CellStorage.shardOf(FIRST), ops)).containsKey(OTHER),
                    "the stray leaves its file after its own file is saved");
        });
    }

    /** Every shard is unreadable: no new cell gets an id, and none mounts. */
    private static void allBroken(GameTestHelper helper) {
        withFolder(helper, data -> {
            for (int i = 0; i < CellStorage.SHARDS; i++) {
                Files.write(shardFile(data, i), new byte[]{9, 8, 7, 6});
            }
            CellStorage cells = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            long id = cells.newId();
            helper.assertValueEqual(id, CellData.NO_ID, "the id of a new cell");
            helper.assertTrue(tryMount(cells, id) == null, "a new cell does not mount");
        });
    }

    /** {@code count} cells with ids 1 to {@code count}, cell {@code n} holding {@code 9 + n} dirt. */
    private static CellStorage filled(int count) {
        CellStorage storage = new CellStorage();
        for (int i = 1; i <= count; i++) {
            insert(mount(storage, storage.newId()), Items.DIRT, 9 + i);
        }
        return storage;
    }

    /** A damaged shard without a backup: the other shards' cells work, its cells stay out of use, its file stays. */
    private static void broken(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            CellStorage cells = CellStorage.load(first, data, helper.getLevel().registryAccess());
            insert(mount(cells, FIRST), Items.COBBLESTONE, 5);
            insert(mount(cells, OTHER), Items.DIRT, 7);
            save(first);
            Path damaged = shardFile(data, CellStorage.shardOf(FIRST));
            byte[] garbage = {9, 8, 7, 6};
            Files.write(damaged, garbage);

            DimensionDataStorage second = storage(helper, data);
            CellStorage loaded = CellStorage.load(second, data, helper.getLevel().registryAccess());
            helper.assertValueEqual(loaded.amount(OTHER, StorageKeys.of(ItemKey.of(Items.DIRT))), 7L,
                    "dirt in the other file");
            helper.assertTrue(loaded.outOfUse(FIRST), "the cell of the damaged file is marked");
            helper.assertTrue(tryMount(loaded, FIRST) == null, "the cell of the damaged file does not mount");
            helper.assertValueEqual(loaded.requiredBytes(FIRST, CellContent.ITEM_TYPE.get()), Long.MAX_VALUE,
                    "the cell of the damaged file fits nowhere");
            for (int i = 0; i < 64; i++) {
                helper.assertTrue(!loaded.outOfUse(loaded.newId()), "a new id in the damaged file");
            }
            CellInventory other = mount(loaded, OTHER);
            insert(other, Items.DIRT, 1);
            save(second);
            helper.assertTrue(Arrays.equals(garbage, Files.readAllBytes(damaged)), "the damaged file is untouched");
            CellStorage third = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertValueEqual(third.amount(OTHER, StorageKeys.of(ItemKey.of(Items.DIRT))), 8L,
                    "dirt after the next save");
        });
    }

    /** A damaged shard with a backup loads the backup's cells, which work again. */
    private static void backup(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage first = storage(helper, data);
            CellStorage cells = CellStorage.load(first, data, helper.getLevel().registryAccess());
            CellInventory cell = mount(cells, FIRST);
            insert(cell, Items.COBBLESTONE, 5);
            save(first);
            insert(cell, Items.COBBLESTONE, 3);
            save(first);
            Path damaged = shardFile(data, CellStorage.shardOf(FIRST));
            helper.assertTrue(Files.isRegularFile(SavedDataFiles.backupOf(damaged)), "the shard has a backup");
            Files.write(damaged, new byte[]{9, 8, 7, 6});

            DimensionDataStorage second = storage(helper, data);
            CellStorage loaded = CellStorage.load(second, data, helper.getLevel().registryAccess());
            helper.assertTrue(!loaded.outOfUse(FIRST), "the shard loaded from its backup");
            helper.assertValueEqual(loaded.amount(FIRST, StorageKeys.of(ItemKey.of(Items.COBBLESTONE))), 5L,
                    "cobblestone from the backup");
            insert(mount(loaded, FIRST), Items.COBBLESTONE, 1);
            save(second);
            try (Stream<Path> files = Files.list(data)) {
                String broken = damaged.getFileName() + SavedDataFiles.BROKEN;
                helper.assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith(broken)),
                        "the damaged shard is kept aside");
            }
            CellStorage third = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertValueEqual(third.amount(FIRST, StorageKeys.of(ItemKey.of(Items.COBBLESTONE))), 6L,
                    "cobblestone after saving");
        });
    }

    /** After a change to one cell, a save writes only that cell's shard. */
    private static void changedOnly(GameTestHelper helper) {
        withFolder(helper, data -> {
            DimensionDataStorage storage = storage(helper, data);
            CellStorage cells = CellStorage.load(storage, data, helper.getLevel().registryAccess());
            insert(mount(cells, FIRST), Items.COBBLESTONE, 5);
            CellInventory other = mount(cells, OTHER);
            insert(other, Items.DIRT, 7);
            save(storage);
            for (int i = 0; i < CellStorage.SHARDS; i++) {
                Files.deleteIfExists(shardFile(data, i));
            }
            insert(other, Items.DIRT, 1);
            save(storage);
            for (int i = 0; i < CellStorage.SHARDS; i++) {
                helper.assertValueEqual(Files.exists(shardFile(data, i)), i == CellStorage.shardOf(OTHER),
                        "shard " + i + " written");
            }
        });
    }

    private static CellInventory mount(CellStorage storage, long id) {
        CellInventory cell = tryMount(storage, id);
        if (cell == null) {
            throw new GameTestAssertException("cell " + id + " not mounted");
        }
        return cell;
    }

    private static @Nullable CellInventory tryMount(CellStorage storage, long id) {
        CellData data = CellData.of(CellContent.ITEM_TYPE.id(),
                Collections.nCopies(1, CellContent.MEMORY_MODULE_1.get()));
        return storage.mount(id, CellContent.ITEM_TYPE.get(), CellCasing.SMALL, data, () -> {
        });
    }

    private static void insert(CellInventory cell, Item item, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            cell.insert(StorageKeys.of(ItemKey.of(item)), amount, transaction);
            transaction.commit();
        }
    }

    /** Every cell entry (by id) and the next id of {@code actual} as in {@code expected}, in the single-file format. */
    private static void expectSame(GameTestHelper helper, CellStorage expected, CellStorage actual, String when) {
        CompoundTag want = (CompoundTag) CellStorage.CODEC.encodeStart(CellGameTests.ops(helper), expected)
                .getOrThrow();
        CompoundTag got = (CompoundTag) CellStorage.CODEC.encodeStart(CellGameTests.ops(helper), actual).getOrThrow();
        helper.assertValueEqual(got.getLong("next_id"), want.getLong("next_id"), "next id " + when);
        helper.assertValueEqual(byId(got), byId(want), "cells " + when);
    }

    private static Map<Long, Tag> byId(CompoundTag storage) {
        Map<Long, Tag> cells = new HashMap<>();
        ListTag list = storage.getList("cells", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            cells.put(list.getCompound(i).getLong("id"), list.getCompound(i));
        }
        return cells;
    }

    private static Path shardFile(Path data, int index) {
        return data.resolve(CellStorage.shardFileName(index) + ".dat");
    }

    interface FolderTest {
        void run(Path data) throws IOException;
    }

    private static void withFolder(GameTestHelper helper, FolderTest test) {
        Path root;
        try {
            root = Files.createTempDirectory("maxtech_cell_shards");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        try {
            test.run(Files.createDirectories(root.resolve("data")));
            helper.succeed();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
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
