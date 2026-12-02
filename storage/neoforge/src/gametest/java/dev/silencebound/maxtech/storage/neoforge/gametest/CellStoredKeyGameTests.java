package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.resource.KeyPalette;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellBytes;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.CellFilter;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * Cells on Lib's stored keys (ADR-0017): a cell storage saved with stack keys loads with the same contents, the stored
 * key format round-trips, a key of a kind no mod registers is kept as saved and never moved, and moves count as before.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CellStoredKeyGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    /** A kind no mod registers, as a removed mod's resource type would be saved. */
    private static final String MISSING_KIND = "maxtech_missing:essence";
    private static final long UNKNOWN_COUNT = 300;

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("kindkey_cell_old_format_loads", CellStoredKeyGameTests::oldFormatLoads);
        test("kindkey_cell_round_trip", CellStoredKeyGameTests::roundTrip);
        test("kindkey_cell_unknown_kind_kept", CellStoredKeyGameTests::unknownKindKept);
        test("kindkey_cell_counts_unchanged", CellStoredKeyGameTests::countsUnchanged);
        test("kindkey_cell_unknown_kind_reserves_bytes", CellStoredKeyGameTests::unknownKindReservesBytes);
        test("kindkey_cell_mixed_key_forms", CellStoredKeyGameTests::mixedKeyForms);
        test("kindkey_cell_saves_entry_bytes", CellStoredKeyGameTests::savesEntryBytes);
        test("kindkey_cell_unknown_reserves_saved_bytes", h -> unknownReservesSavedBytes(h, true));
        test("kindkey_cell_unknown_plain_reserves_saved_bytes", h -> unknownReservesSavedBytes(h, false));
        test("kindkey_cell_save_without_bytes_loads", CellStoredKeyGameTests::saveWithoutBytesLoads);
        test("kindkey_cell_bytes_of_wrong_length_ignored", CellStoredKeyGameTests::bytesOfWrongLengthIgnored);
        test("kindkey_cell_kept_bytes_mixed_entries", CellStoredKeyGameTests::keptBytesMixedEntries);
        test("kindkey_cell_mod_returns_within_capacity", CellStoredKeyGameTests::modReturnsWithinCapacity);
        test("kindkey_cell_filter_old_format_loads", CellStoredKeyGameTests::filterOldFormatLoads);
    }

    private CellStoredKeyGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("kindkey"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    private static CellData data(CellType type, long id) {
        ResourceLocation typeId = type.kind() == ResourceTypes.FLUID
                ? CellContent.FLUID_TYPE.id()
                : CellContent.ITEM_TYPE.id();
        return CellData.of(typeId, Collections.nCopies(4, CellContent.MEMORY_MODULE_1.get())).withId(id);
    }

    private static CellInventory mount(CellStorage storage, long id, CellType type) {
        CellInventory cell = storage.mount(id, type, CellCasing.SMALL, data(type, id), () -> {
        });
        if (cell == null) {
            throw new GameTestAssertException("cell " + id + " not mounted");
        }
        return cell;
    }

    /** One saved cell entry as the cell storage writes it: its id and a key palette of {@code keys}. */
    private static CompoundTag entry(long id, ListTag keys, int[] indices, long[] counts) {
        CompoundTag contents = new CompoundTag();
        contents.put("keys", keys);
        contents.putIntArray("indices", indices);
        contents.putLongArray("counts", counts);
        CompoundTag entry = new CompoundTag();
        entry.putLong("id", id);
        entry.put("contents", contents);
        return entry;
    }

    private static CompoundTag contentsOf(CompoundTag saved, long id) {
        for (Tag cell : Nbt.getListOrEmpty(saved, "cells")) {
            if (cell instanceof CompoundTag tag && Nbt.getLongOr(tag, "id", 0) == id) {
                return Nbt.getCompoundOrEmpty(tag, "contents");
            }
        }
        throw new GameTestAssertException("no saved cell " + id);
    }

    /**
     * A cell item whose filter was saved with stack keys (before StoredKey part b2) loads, through the item component's
     * codec, with the same entries as stored keys, and saves them back as stored keys.
     */
    private static void filterOldFormatLoads(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellFilter filter = new CellFilter(List.of(CellFilter.Entry.of(COBBLE),
                new CellFilter.Entry(WATER, Optional.of(FluidTags.WATER.location()))), true, true);
        CellData data = data(CellContent.ITEM_TYPE.get(), 41).withFilter(filter);
        Codec<CellData> codec = ModDataComponents.CELL.get().codecOrThrow();
        Tag saved = codec.encodeStart(ops, data).getOrThrow();
        int rewritten = toStackFormat(saved);
        helper.assertValueEqual(rewritten, 2, "entries rewritten to the old format");
        CellData loaded = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(loaded.filter(), filter, "filter after loading the old format");
        helper.assertTrue(loaded.filter().kept().isEmpty(), "nothing kept");
        Tag again = codec.encodeStart(ops, loaded).getOrThrow();
        helper.assertValueEqual(toStackFormat(again), 2, "saved back as stored keys");
        helper.succeed();
    }

    /**
     * Rewrites every stored key in {@code tag} to {@code StorageKeys.STACK_FORMAT}'s format, in place; how many it
     * rewrote.
     */
    private static int toStackFormat(Tag tag) {
        int count = 0;
        if (tag instanceof CompoundTag compound) {
            String kind = Nbt.getStringOr(compound, StoredKey.TYPE_FIELD, "");
            if (kind.equals("maxtech_lib:item") || kind.equals("maxtech_lib:fluid")) {
                compound.putString(StoredKey.TYPE_FIELD, kind.substring("maxtech_lib:".length()));
                count++;
            }
            for (String name : compound.getAllKeys()) {
                Tag child = compound.get(name);
                if (child != null) {
                    count += toStackFormat(child);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag child : list) {
                count += toStackFormat(child);
            }
        }
        return count;
    }

    /**
     * A cell storage as Storage saved it before stored keys (saved data version 1, keys in
     * {@code StorageKeys.STACK_FORMAT}'s format, here written by that codec) loads with identical contents, kept
     * entries and bytes, and saves its keys as stored keys at version 2; loading that save gives the same contents
     * again.
     */
    private static void oldFormatLoads(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> named = StorageKeys.of(CellGameTests.named("old"));
        Codec<KeyPalette<StoredKey<?>>> oldPalette = KeyPalette.codec(StorageKeys.STACK_FORMAT);
        CompoundTag items = (CompoundTag) oldPalette.encodeStart(ops,
                new KeyPalette<>(List.of(COBBLE, named, STONE), new int[]{0, 1, 2, 0}, new long[]{100, 3, 40, 28}))
                .getOrThrow();
        ListTag itemKeys = Nbt.getListOrEmpty(items, "keys");
        itemKeys.add(KeptEntriesGameTests.unknownKey());
        items.putIntArray("indices", new int[]{0, 1, 2, 0, 3});
        items.putLongArray("counts", new long[]{100, 3, 40, 28, KeptEntriesGameTests.KEPT_COUNT});
        CompoundTag fluids = (CompoundTag) oldPalette
                .encodeStart(ops, new KeyPalette<>(List.of(WATER), new int[]{0}, new long[]{2_500})).getOrThrow();
        helper.assertValueEqual(Nbt.getStringOr(Nbt.getCompoundOrEmpty(itemKeys, 0), "kind", ""), "item",
                "the old format names the kind item");
        // Read as it is, an old key would be of the kind minecraft:item, which nobody registers.
        helper.assertTrue(StoredKey.CODEC.parse(ops, itemKeys.get(0)).getOrThrow().isUnknown(),
                "an old key read without the migration");
        ListTag cells = new ListTag();
        CompoundTag itemEntry = new CompoundTag();
        itemEntry.putLong("id", 5);
        itemEntry.put("contents", items);
        itemEntry.putString("home_dimension", "minecraft:overworld");
        itemEntry.putLong("home_pos", 77);
        cells.add(itemEntry);
        CompoundTag fluidEntry = new CompoundTag();
        fluidEntry.putLong("id", 6);
        fluidEntry.put("contents", fluids);
        cells.add(fluidEntry);
        CompoundTag old = new CompoundTag();
        old.putInt(SaveFormat.VERSION_KEY, 1);
        old.putLong("next_id", 9);
        old.put("cells", cells);

        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CellStorage loaded = codec.parse(ops, old).getOrThrow();
        helper.assertValueEqual(loaded.amount(5, COBBLE), 128L, "cobblestone after loading the old format");
        helper.assertValueEqual(loaded.amount(5, named), 3L, "named diamonds after loading the old format");
        helper.assertValueEqual(loaded.amount(5, STONE), 40L, "stone after loading the old format");
        helper.assertValueEqual(loaded.amount(6, WATER), 2_500L, "water after loading the old format");
        helper.assertValueEqual(loaded.amount(5, new StoredKey<>(ResourceTypes.ITEM, (ItemKey) COBBLE.key())), 128L,
                "cobblestone by stored key");
        helper.assertValueEqual(loaded.keptKinds(5), 1, "the removed mod's item stays kept");
        helper.assertValueEqual(loaded.kinds(5), 4, "kinds, kept included");
        helper.assertValueEqual(loaded.homeDimension(5), "minecraft:overworld", "home after loading");
        helper.assertValueEqual(loaded.homePos(5), 77L, "home position after loading");
        CellStorage reference = new CellStorage();
        long referenceId = reference.newId();
        CellInventory fresh = mount(reference, referenceId, CellContent.ITEM_TYPE.get());
        CellGameTests.insert(fresh, COBBLE, 128);
        CellGameTests.insert(fresh, named, 3);
        CellGameTests.insert(fresh, STONE, 40);
        CellInventory cell = mount(loaded, 5, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(cell.usedBytes(), fresh.usedBytes() + cell.keptBytes(), "bytes as a fresh cell's");

        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, loaded).getOrThrow();
        helper.assertValueEqual(Nbt.getIntOr(saved, SaveFormat.VERSION_KEY, 0), 2, "saved at version 2");
        ListTag savedKeys = Nbt.getListOrEmpty(contentsOf(saved, 5), "keys");
        CompoundTag kept = KeptEntriesGameTests.unknownKey();
        kept.putString("kind", "maxtech_lib:item");
        helper.assertTrue(savedKeys.contains(kept), "the kept key in the stored key format: " + savedKeys);
        for (Tag key : savedKeys) {
            String kind = Nbt.getStringOr((CompoundTag) key, "kind", "");
            helper.assertTrue(kind.equals("maxtech_lib:item"), "a saved item key of kind " + kind);
        }
        helper.assertValueEqual(Nbt
                .getStringOr(Nbt.getCompoundOrEmpty(Nbt.getListOrEmpty(contentsOf(saved, 6), "keys"), 0), "kind", ""),
                "maxtech_lib:fluid", "the saved water key's kind");
        CellStorage again = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(again.amount(5, COBBLE), 128L, "cobblestone after a second load");
        helper.assertValueEqual(again.amount(5, named), 3L, "named diamonds after a second load");
        helper.assertValueEqual(again.amount(6, WATER), 2_500L, "water after a second load");
        helper.assertValueEqual(again.keptKinds(5), 1, "kept kinds after a second load");
        helper.succeed();
    }

    /** The stored key format saves, loads and saves again to identical data, through the versioned codec. */
    private static void roundTrip(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long items = storage.newId();
        long fluids = storage.newId();
        StoredKey<?> named = StorageKeys.of(CellGameTests.named("round"));
        CellInventory itemCell = mount(storage, items, CellContent.ITEM_TYPE.get());
        CellGameTests.insert(itemCell, COBBLE, 64);
        CellGameTests.insert(itemCell, named, 2);
        CellInventory fluidCell = mount(storage, fluids, CellContent.FLUID_TYPE.get());
        CellGameTests.insert(fluidCell, WATER, 4_000);
        Codec<CellStorage> codec = CellStorage.TYPE.codec();

        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        List<StoredKey<?>> savedKeys = new ArrayList<>();
        for (Tag key : Nbt.getListOrEmpty(contentsOf(saved, items), "keys")) {
            savedKeys.add(StoredKey.CODEC.parse(ops, key).getOrThrow());
        }
        helper.assertTrue(
                savedKeys.contains(new StoredKey<>(ResourceTypes.ITEM, (ItemKey) COBBLE.key()))
                        && savedKeys.contains(new StoredKey<>(ResourceTypes.ITEM, (ItemKey) named.key())),
                "the saved keys are item stored keys: " + savedKeys);
        CellStorage loaded = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(loaded.amount(items, COBBLE), 64L, "cobblestone after a round trip");
        helper.assertValueEqual(loaded.amount(items, named), 2L, "named diamonds after a round trip");
        helper.assertValueEqual(loaded.amount(fluids, WATER), 4_000L, "water after a round trip");
        helper.assertValueEqual(loaded.keptKinds(items), 0, "nothing kept");
        helper.assertValueEqual(codec.encodeStart(ops, loaded).getOrThrow(), saved, "save, load, save");
        CellInventory remounted = mount(loaded, items, CellContent.ITEM_TYPE.get());
        CellGameTests.insert(remounted, COBBLE, 1);
        CellGameTests.extract(remounted, COBBLE, 1);
        helper.assertValueEqual(codec.encodeStart(ops, loaded).getOrThrow(), saved, "re-encoded from the counts");
        helper.assertTrue(loaded.lastEncodedCells() > 0, "the cell was not encoded again");
        helper.succeed();
    }

    /** A saved key of {@link #MISSING_KIND}. */
    private static CompoundTag unknownStoredKey() {
        CompoundTag key = new CompoundTag();
        key.putString("kind", MISSING_KIND);
        key.putString("essence", "maxtech_missing:fire");
        CompoundTag components = new CompoundTag();
        components.putInt("maxtech_missing:purity", 3);
        key.put("components", components);
        return key;
    }

    /**
     * A key of a kind no loaded mod registers loads as an unknown resource and stays in the cell as saved: in no view,
     * never extracted or handed out, reserving its bytes, and written back byte for byte with its count, also after the
     * rest of the cell changed.
     */
    private static void unknownKindKept(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        helper.assertTrue(StoredKey.CODEC.parse(ops, unknownStoredKey()).getOrThrow().isUnknown(),
                "the key loads as an unknown resource");
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        CompoundTag cobbleKey = (CompoundTag) StoredKey.CODEC
                .encodeStart(ops, new StoredKey<>(ResourceTypes.ITEM, (ItemKey) COBBLE.key())).getOrThrow();
        ListTag keys = new ListTag();
        keys.add(cobbleKey);
        keys.add(unknownStoredKey());
        CompoundTag entry = entry(id, keys, new int[]{0, 1}, new long[]{50, UNKNOWN_COUNT});
        storage.loadSavedCellForTests(ops, entry);
        helper.assertValueEqual(storage.amount(id, COBBLE), 50L, "cobblestone next to the unknown kind");
        helper.assertValueEqual(storage.keptKinds(id), 1, "the unknown kind is kept");
        helper.assertValueEqual(storage.kinds(id), 2, "kinds, kept included");
        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        helper.assertValueEqual(contentsOf(saved, id), Nbt.getCompoundOrEmpty(entry, "contents"),
                "contents saved back byte for byte");

        List<StoredKey<?>> handed = new ArrayList<>();
        helper.assertTrue(storage.takeAll(id, (key, amount) -> handed.add(key)), "take all refused");
        helper.assertValueEqual(handed, List.of(COBBLE), "only cobblestone handed out");
        helper.assertValueEqual(storage.keptKinds(id), 1, "the unknown kind stays after take all");
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        List<StoredKey<?>> shown = new ArrayList<>();
        cell.forEachStored((key, amount) -> shown.add(key));
        helper.assertValueEqual(shown, List.<StoredKey<?>>of(), "the unknown kind is in no view");
        helper.assertValueEqual(cell.keptKinds(), 1, "mounted kept kinds");
        helper.assertValueEqual(cell.usedBytes(), reservedBytes(), "the unknown kind reserves its bytes");
        helper.assertValueEqual(CellGameTests.extract(cell, COBBLE, 1), 0L, "nothing else to extract");
        helper.assertValueEqual(CellGameTests.insert(cell, STONE, 3), 3L, "stone next to the unknown kind");
        helper.assertValueEqual(CellGameTests.extract(cell, STONE, 3), 3L, "the stone back out");

        CompoundTag after = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        CompoundTag contents = contentsOf(after, id);
        ListTag savedKeys = Nbt.getListOrEmpty(contents, "keys");
        helper.assertValueEqual(savedKeys.size(), 1, "only the unknown kind is left");
        helper.assertValueEqual(savedKeys.get(0), unknownStoredKey(), "the unknown kind's key byte for byte");
        helper.assertValueEqual(Nbt.getLongArray(contents, "counts").orElseThrow()[0], UNKNOWN_COUNT,
                "the unknown kind's count");
        CellStorage loaded = codec.parse(ops, after).getOrThrow();
        helper.assertValueEqual(loaded.keptKinds(id), 1, "kept after a reload");
        helper.assertValueEqual(contentsOf((CompoundTag) codec.encodeStart(ops, loaded).getOrThrow(), id), contents,
                "save, load, save");
        helper.succeed();
    }

    /**
     * Inserts and extracts count exactly as before: only what fits moves, an aborted transaction changes nothing, and a
     * key released by a save and its id reused by another key leaves neither reading the other's count.
     */
    private static void countsUnchanged(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        long total = cell.totalBytes();
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 100), 100L, "cobblestone inserted");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(cell.insert(STONE, 30, transaction), 30L, "stone in the aborted transaction");
            helper.assertValueEqual(cell.extract(COBBLE, 60, transaction), 60L, "cobblestone in the aborted one");
            try (Transaction nested = Transaction.open(transaction)) {
                helper.assertValueEqual(cell.extract(COBBLE, 1_000, nested), 40L, "only what is held");
                nested.commit();
            }
            helper.assertValueEqual(cell.amount(COBBLE), 0L, "cobblestone inside the transaction");
        }
        helper.assertValueEqual(cell.amount(COBBLE), 100L, "cobblestone after the abort");
        helper.assertValueEqual(cell.amount(STONE), 0L, "stone after the abort");
        long used = cell.usedBytes();
        long fits = CellGameTests.insert(cell, STONE, Long.MAX_VALUE / 2);
        helper.assertTrue(fits > 0 && cell.usedBytes() <= total, "stone fills the cell: " + fits);
        helper.assertValueEqual(CellGameTests.insert(cell, STONE, 1_000_000), 0L, "a full cell takes no more");
        helper.assertValueEqual(CellGameTests.extract(cell, STONE, fits), fits, "all the stone back out");
        helper.assertValueEqual(cell.usedBytes(), used, "bytes after the stone left");

        helper.assertValueEqual(CellGameTests.extract(cell, COBBLE, 100), 100L, "cobblestone out");
        // The save releases cobblestone's id; dirt may get it next.
        CellStorage.CODEC.encodeStart(ops, storage).getOrThrow();
        StoredKey<ItemKey> dirt = StorageKeys.of(ItemKey.of(Items.DIRT));
        helper.assertValueEqual(CellGameTests.insert(cell, dirt, 7), 7L, "dirt inserted");
        helper.assertValueEqual(cell.amount(COBBLE), 0L, "cobblestone does not read dirt's count");
        helper.assertValueEqual(cell.amount(STONE), 0L, "stone does not read dirt's count");
        helper.assertValueEqual(cell.amount(dirt), 7L, "dirt");
        helper.assertValueEqual(CellGameTests.extract(cell, COBBLE, 7), 0L, "cobblestone does not take dirt");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 5), 5L, "cobblestone again");
        helper.assertValueEqual(cell.amount(dirt), 7L, "dirt next to cobblestone");
        helper.assertValueEqual(cell.amount(COBBLE), 5L, "cobblestone next to dirt");
        CellStorage loaded = CellStorage.CODEC.parse(ops, CellStorage.CODEC.encodeStart(ops, storage).getOrThrow())
                .getOrThrow();
        helper.assertValueEqual(loaded.amount(id, COBBLE), 5L, "cobblestone inserted again, after a reload");
        helper.assertValueEqual(loaded.amount(id, dirt), 7L, "dirt after a reload");
        helper.assertValueEqual(loaded.amount(id, STONE), 0L, "stone after a reload");
        helper.succeed();
    }

    /** What the unknown kind's entry reserves: one byte per unit plus a kind with components. */
    private static long reservedBytes() {
        return CellBytes.bytes(UNKNOWN_COUNT, StorageServerConfig.CELL_COMPONENT_KIND_BYTES.getAsLong(), 1);
    }

    /**
     * A cell holding an unknown kind still takes items up to its capacity less the unknown entry's bytes, as much as a
     * cell of that smaller capacity would, and counts the entry as one of its kinds; the entry is saved back byte for
     * byte afterwards.
     */
    private static void unknownKindReservesBytes(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        ListTag keys = new ListTag();
        keys.add(unknownStoredKey());
        CompoundTag entry = entry(id, keys, new int[]{0}, new long[]{UNKNOWN_COUNT});
        storage.loadSavedCellForTests(ops, entry);
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        long total = cell.totalBytes();
        helper.assertValueEqual(cell.usedBytes(), reservedBytes(), "bytes the unknown kind reserves");
        helper.assertValueEqual(cell.kinds(), 1, "the unknown kind takes a kind");

        CellStorage scratch = new CellStorage();
        CellInventory smaller = scratch.mount(scratch.newId(), CellContent.ITEM_TYPE.get(), total - reservedBytes(),
                () -> {
                });
        if (smaller == null) {
            throw new GameTestAssertException("the smaller cell did not mount");
        }
        long expected = CellGameTests.insert(smaller, STONE, Long.MAX_VALUE / 2);
        long fits = CellGameTests.insert(cell, STONE, Long.MAX_VALUE / 2);
        helper.assertTrue(fits > 0, "no stone fits next to the unknown kind");
        helper.assertValueEqual(fits, expected, "stone that fits next to the unknown kind");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 1_000_000), 0L, "the full cell takes no more");
        helper.assertValueEqual(cell.kinds(), 2, "kinds with the stone");
        helper.assertValueEqual(cell.usedBytes(), smaller.usedBytes() + reservedBytes(), "bytes when full");

        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag contents = contentsOf((CompoundTag) codec.encodeStart(ops, storage).getOrThrow(), id);
        ListTag savedKeys = Nbt.getListOrEmpty(contents, "keys");
        helper.assertTrue(savedKeys.contains(unknownStoredKey()), "the unknown kind's key byte for byte: " + savedKeys);
        helper.assertValueEqual(CellGameTests.extract(cell, STONE, fits), fits, "all the stone back out");
        CompoundTag after = contentsOf((CompoundTag) codec.encodeStart(ops, storage).getOrThrow(), id);
        helper.assertValueEqual(after, Nbt.getCompoundOrEmpty(entry, "contents"), "the unknown kind alone, as loaded");
        helper.succeed();
    }

    /** {@code entry} with per entry the saved {@code bytes}, as cells save since StoredKey part b1. */
    private static CompoundTag withBytes(CompoundTag entry, long[] bytes) {
        Nbt.getCompoundOrEmpty(entry, "contents").putLongArray("bytes", bytes);
        return entry;
    }

    /**
     * A cell saves each entry's bytes with it, as the cell counts them: the saved bytes add up to the bytes it uses.
     */
    private static void savesEntryBytes(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        StoredKey<?> named = StorageKeys.of(CellGameTests.named("bytes"));
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 100), 100L, "cobblestone inserted");
        helper.assertValueEqual(CellGameTests.insert(cell, named, 3), 3L, "a named item inserted");
        CompoundTag contents = contentsOf((CompoundTag) CellStorage.CODEC.encodeStart(ops, storage).getOrThrow(), id);
        long[] bytes = Nbt.getLongArray(contents, "bytes").orElseThrow();
        helper.assertValueEqual(bytes.length, 2, "bytes per entry");
        helper.assertValueEqual(bytes[0] + bytes[1], cell.usedBytes(), "the saved bytes add up to the used bytes");
        helper.assertTrue(bytes[0] != bytes[1], "each entry its own bytes: " + bytes[0] + ", " + bytes[1]);
        helper.succeed();
    }

    /**
     * An unknown kind's entry with saved bytes reserves exactly those, with components or without (saved without, it
     * used to be reserved with the plain kind overhead and could overfill the cell when it came back with them); its
     * bytes are saved back unchanged once the rest of the cell changed.
     */
    private static void unknownReservesSavedBytes(GameTestHelper helper, boolean components) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag key = unknownStoredKey();
        if (!components) {
            key.remove("components");
        }
        long saved = reservedBytes() + 40;
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        ListTag keys = new ListTag();
        keys.add(key);
        storage.loadSavedCellForTests(ops,
                withBytes(entry(id, keys, new int[]{0}, new long[]{UNKNOWN_COUNT}), new long[]{saved}));
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(cell.usedBytes(), saved, "the unknown kind reserves its saved bytes");
        helper.assertValueEqual(cell.keptBytes(), saved, "kept bytes");
        long fits = CellGameTests.insert(cell, STONE, Long.MAX_VALUE / 2);
        helper.assertTrue(fits > 0, "stone fits next to the unknown kind");
        helper.assertTrue(cell.usedBytes() <= cell.totalBytes(), "the cell is not overfilled");
        CompoundTag contents = contentsOf((CompoundTag) CellStorage.CODEC.encodeStart(ops, storage).getOrThrow(), id);
        ListTag savedKeys = Nbt.getListOrEmpty(contents, "keys");
        long[] bytes = Nbt.getLongArray(contents, "bytes").orElseThrow();
        int at = savedKeys.indexOf(key);
        helper.assertTrue(at >= 0, "the unknown kind's key saved back: " + savedKeys);
        helper.assertValueEqual(bytes[at], saved, "the unknown kind's bytes saved back");
        CellStorage loaded = CellStorage.CODEC.parse(ops, CellStorage.CODEC.encodeStart(ops, storage).getOrThrow())
                .getOrThrow();
        CellInventory again = mount(loaded, id, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(again.keptBytes(), saved, "reserved the same after a reload");
        helper.succeed();
    }

    /**
     * A save of version 2 from before cells saved bytes (StoredKey part a) loads: its items as they were, its unknown
     * kind reserved at the most it can need; the next save adds the items' bytes and marks the unknown kind's as not
     * known, and loading that reserves the same again.
     */
    private static void saveWithoutBytesLoads(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        ListTag keys = new ListTag();
        keys.add(StoredKey.CODEC.encodeStart(ops, COBBLE).getOrThrow());
        keys.add(unknownStoredKey());
        storage.loadSavedCellForTests(ops, entry(id, keys, new int[]{0, 1}, new long[]{64, UNKNOWN_COUNT}));
        helper.assertValueEqual(storage.amount(id, COBBLE), 64L, "cobblestone of a save without bytes");
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(cell.keptBytes(), reservedBytes(), "the unknown kind's estimate");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 1), 1L, "one more cobblestone");
        CompoundTag contents = contentsOf((CompoundTag) CellStorage.CODEC.encodeStart(ops, storage).getOrThrow(), id);
        long[] bytes = Nbt.getLongArray(contents, "bytes").orElseThrow();
        ListTag savedKeys = Nbt.getListOrEmpty(contents, "keys");
        int unknownAt = savedKeys.indexOf(unknownStoredKey());
        helper.assertValueEqual(bytes[unknownAt], -1L, "the unknown kind's bytes are not known");
        helper.assertValueEqual(bytes[1 - unknownAt], cell.usedBytes() - reservedBytes(), "cobblestone's bytes");
        CellStorage loaded = CellStorage.CODEC.parse(ops, CellStorage.CODEC.encodeStart(ops, storage).getOrThrow())
                .getOrThrow();
        CellInventory again = mount(loaded, id, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(again.keptBytes(), reservedBytes(), "the estimate after a reload");
        helper.assertValueEqual(again.amount(COBBLE), 65L, "cobblestone after a reload");
        helper.succeed();
    }

    /**
     * A cell entry of one key {@code key} over palette entries {@code indices} and {@code counts}, saved with
     * {@code bytes} if not null.
     */
    private static CompoundTag unknownEntry(long id, CompoundTag key, int[] indices, long[] counts,
            long @Nullable [] bytes) {
        ListTag keys = new ListTag();
        keys.add(key);
        CompoundTag entry = entry(id, keys, indices, counts);
        return bytes == null ? entry : withBytes(entry, bytes);
    }

    /** A saved {@code bytes} list of another length than the palette's entries is ignored: the estimate applies. */
    private static void bytesOfWrongLengthIgnored(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        storage.loadSavedCellForTests(ops,
                unknownEntry(id, unknownStoredKey(), new int[]{0}, new long[]{UNKNOWN_COUNT}, new long[]{5, 6}));
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(cell.keptBytes(), reservedBytes(), "the estimate, not a misread list");
        helper.succeed();
    }

    /**
     * A kept key over several palette entries reserves the sum of their saved bytes; when one of them has none (-1),
     * the key's bytes are not known and the estimate applies to the key.
     */
    private static void keptBytesMixedEntries(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellStorage storage = new CellStorage();
        long known = storage.newId();
        storage.loadSavedCellForTests(ops, unknownEntry(known, unknownStoredKey(), new int[]{0, 0},
                new long[]{UNKNOWN_COUNT - 100, 100}, new long[]{50, 30}));
        long mixed = storage.newId();
        storage.loadSavedCellForTests(ops, unknownEntry(mixed, unknownStoredKey(), new int[]{0, 0},
                new long[]{UNKNOWN_COUNT - 100, 100}, new long[]{50, -1}));
        helper.assertValueEqual(mount(storage, known, CellContent.ITEM_TYPE.get()).keptBytes(), 80L,
                "the sum of the entries' bytes");
        helper.assertValueEqual(mount(storage, mixed, CellContent.ITEM_TYPE.get()).keptBytes(), reservedBytes(),
                "the estimate when one entry has none");
        helper.succeed();
    }

    /**
     * An unknown kind saved without components but with its bytes (a kind with components costs more) reserves those;
     * the cell fills up next to it, and when its mod returns and the key loads with its components, the cell is still
     * within its capacity.
     */
    private static void modReturnsWithinCapacity(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellType type = CellContent.ITEM_TYPE.get();
        StoredKey<?> returned = StorageKeys.of(CellGameTests.named("returned"));
        long count = 1;
        // What the key costs once its mod is back: a kind with components.
        long cost = CellBytes.bytes(count, StorageServerConfig.CELL_COMPONENT_KIND_BYTES.getAsLong(),
                type.unitsPerByte(ResourceTypes.ITEM));
        CompoundTag missing = unknownStoredKey();
        missing.remove("components");
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        storage.loadSavedCellForTests(ops,
                unknownEntry(id, missing, new int[]{0}, new long[]{count}, new long[]{cost}));
        CellInventory cell = mount(storage, id, type);
        helper.assertTrue(CellGameTests.insert(cell, STONE, Long.MAX_VALUE / 2) > 0, "stone fills the cell");
        CompoundTag saved = (CompoundTag) CellStorage.CODEC.encodeStart(ops, storage).getOrThrow();
        // The mod is back: the unknown key's tag is what its kind now reads as the named item.
        ListTag keys = Nbt.getListOrEmpty(contentsOf(saved, id), "keys");
        int at = keys.indexOf(missing);
        helper.assertTrue(at >= 0, "the unknown key saved: " + keys);
        keys.set(at, StoredKey.CODEC.encodeStart(ops, returned).getOrThrow());
        CellStorage back = CellStorage.CODEC.parse(ops, saved).getOrThrow();
        CellInventory again = mount(back, id, type);
        helper.assertValueEqual(again.keptKinds(), 0, "the key loads again");
        helper.assertValueEqual(again.amount(returned), count, "its count");
        helper.assertTrue(again.usedBytes() <= again.totalBytes(),
                "within capacity: " + again.usedBytes() + " of " + again.totalBytes());
        helper.succeed();
    }

    /**
     * One saved palette with keys in both forms, a stack key of version 1 next to stored keys, loads every key with its
     * count (a cell saved by a test hook or a partial copy), and saves them all as stored keys.
     */
    private static void mixedKeyForms(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        ListTag keys = new ListTag();
        keys.add(StorageKeys.STACK_FORMAT.encodeStart(ops, COBBLE).getOrThrow());
        keys.add(StoredKey.CODEC.encodeStart(ops, new StoredKey<>(ResourceTypes.ITEM, (ItemKey) STONE.key()))
                .getOrThrow());
        keys.add(StorageKeys.STACK_FORMAT.encodeStart(ops, StorageKeys.of(ItemKey.of(Items.DIRT))).getOrThrow());
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        storage.loadSavedCellForTests(ops, entry(id, keys, new int[]{0, 1, 2, 1}, new long[]{11, 12, 13, 1}));
        helper.assertValueEqual(storage.amount(id, COBBLE), 11L, "cobblestone of version 1");
        helper.assertValueEqual(storage.amount(id, STONE), 13L, "stone as a stored key");
        helper.assertValueEqual(storage.amount(id, StorageKeys.of(ItemKey.of(Items.DIRT))), 13L, "dirt of version 1");
        helper.assertValueEqual(storage.keptKinds(id), 0, "nothing kept");
        CellInventory cell = mount(storage, id, CellContent.ITEM_TYPE.get());
        CellGameTests.insert(cell, COBBLE, 1);
        CellGameTests.extract(cell, COBBLE, 1);
        CompoundTag contents = contentsOf((CompoundTag) CellStorage.CODEC.encodeStart(ops, storage).getOrThrow(), id);
        for (Tag key : Nbt.getListOrEmpty(contents, "keys")) {
            helper.assertValueEqual(Nbt.getStringOr((CompoundTag) key, "kind", ""), "maxtech_lib:item",
                    "a saved key's kind");
        }
        helper.succeed();
    }
}
