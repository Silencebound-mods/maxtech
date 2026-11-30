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
    /** Cells in file 0 and file 2. */
    private static final long FIRST = 3;
    private static final long OTHER = 20;

    static {
        StorageTests.function(MIGRATE, CellShardGameTests::migrate);
        StorageTests.function(BROKEN, CellShardGameTests::broken);
        StorageTests.function(BACKUP, CellShardGameTests::backup);
        StorageTests.function(CHANGED, CellShardGameTests::changedOnly);
    }

    private CellShardGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(MaxtechStorage.id("cell_shards"), StorageTestEnvironment.plain());
        for (String name : new String[]{MIGRATE, BROKEN, BACKUP, CHANGED}) {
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
            helper.assertValueEqual(loaded.amount(OTHER, ItemKey.of(Items.DIRT)), 7L, "dirt in the other file");
            helper.assertTrue(loaded.inBrokenFile(FIRST), "the cell of the damaged file is marked");
            helper.assertTrue(tryMount(loaded, FIRST) == null, "the cell of the damaged file does not mount");
            helper.assertValueEqual(loaded.requiredBytes(FIRST, CellContent.ITEM_TYPE.get()), Long.MAX_VALUE,
                    "the cell of the damaged file fits nowhere");
            for (int i = 0; i < 64; i++) {
                helper.assertTrue(!loaded.inBrokenFile(loaded.newId()), "a new id in the damaged file");
            }
            CellInventory other = mount(loaded, OTHER);
            insert(other, Items.DIRT, 1);
            save(second);
            helper.assertTrue(Arrays.equals(garbage, Files.readAllBytes(damaged)), "the damaged file is untouched");
            CellStorage third = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertValueEqual(third.amount(OTHER, ItemKey.of(Items.DIRT)), 8L, "dirt after the next save");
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
            helper.assertTrue(!loaded.inBrokenFile(FIRST), "the shard loaded from its backup");
            helper.assertValueEqual(loaded.amount(FIRST, ItemKey.of(Items.COBBLESTONE)), 5L,
                    "cobblestone from the backup");
            insert(mount(loaded, FIRST), Items.COBBLESTONE, 1);
            save(second);
            try (Stream<Path> files = Files.list(data)) {
                String broken = damaged.getFileName() + SavedDataFiles.BROKEN;
                helper.assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith(broken)),
                        "the damaged shard is kept aside");
            }
            CellStorage third = CellStorage.load(storage(helper, data), data, helper.getLevel().registryAccess());
            helper.assertValueEqual(third.amount(FIRST, ItemKey.of(Items.COBBLESTONE)), 6L, "cobblestone after saving");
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
            cell.insert(ItemKey.of(item), amount, transaction);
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
