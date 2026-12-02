package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellContents;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.drive.CellTransfer;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveMenu;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Chemical cells (Mekanism compat) and the cell types they joined. The {@code chemical_cell_*} tests run in every
 * suite: the item, fluid and universal types take the same keys at the same byte cost as before, and without Mekanism
 * the chemical type takes nothing while a chemical cell's saved contents stay kept as unknown entries. The
 * {@code mekanism_*} tests run only with Mekanism loaded ({@code -PwithMekanism=true}): Lib's chemical kind, and
 * chemical cells storing, refusing, rolling back and getting back what a world saved without Mekanism kept. No test
 * names a Mekanism class; chemicals come from their saved form.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ChemicalCellGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<FluidKey> LAVA = StorageKeys.of(FluidKey.of(Fluids.LAVA));
    /** Hydrogen in a cell saved without Mekanism: 64,000 mB at 8,000 mB a byte, 8 bytes plus the kind's 8. */
    private static final long KEPT_HYDROGEN = 64_000;
    private static final long KEPT_HYDROGEN_BYTES = 16;
    private static final long CELL_BYTES = 1_024;

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("chemical_cell_item_fluid_types_unchanged", ChemicalCellGameTests::itemFluidTypesUnchanged);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_kind_codecs", ChemicalCellGameTests::kindCodecs);
            test("mekanism_cell_round_trip", ChemicalCellGameTests::roundTrip);
            test("mekanism_cell_refuses_beyond_capacity", ChemicalCellGameTests::refusesBeyondCapacity);
            test("mekanism_cell_rollback", ChemicalCellGameTests::rollback);
            test("mekanism_cell_restores_kept_chemicals", ChemicalCellGameTests::restoresKept);
            test("mekanism_cell_destroyed_keeps_chemicals", ChemicalCellGameTests::destroyedKeepsChemicals);
            test("mekanism_cell_refuses_radioactive", ChemicalCellGameTests::refusesRadioactive);
            test("mekanism_cell_transfer_stops_on_chemicals", ChemicalCellGameTests::transferStopsOnChemicals);
            test("mekanism_universal_cell_all_kinds", ChemicalCellGameTests::universalAllKinds);
        } else {
            test("chemical_cell_without_mekanism", ChemicalCellGameTests::withoutMekanism);
        }
    }

    private ChemicalCellGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("chemical"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** Hydrogen's saved key, as a cell writes it with Mekanism and keeps it without. */
    private static CompoundTag hydrogenTag() {
        CompoundTag key = new CompoundTag();
        key.putString(StoredKey.TYPE_FIELD, ChemicalCellContent.KIND.toString());
        key.putString("id", "mekanism:hydrogen");
        return key;
    }

    /** A saved cell holding {@link #KEPT_HYDROGEN} mB of hydrogen with its bytes, as a save with Mekanism writes it. */
    private static CompoundTag hydrogenContents() {
        ListTag keys = new ListTag();
        keys.add(hydrogenTag());
        CompoundTag contents = new CompoundTag();
        contents.put("keys", keys);
        contents.putIntArray("indices", new int[]{0});
        contents.putLongArray("counts", new long[]{KEPT_HYDROGEN});
        contents.putLongArray("bytes", new long[]{KEPT_HYDROGEN_BYTES});
        return contents;
    }

    private static CompoundTag entry(long id, CompoundTag contents) {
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

    private static CellInventory mount(CellStorage storage, long id, CellType type) {
        CellInventory cell = storage.mount(id, type, CELL_BYTES, () -> {
        });
        if (cell == null) {
            throw new GameTestAssertException("cell " + id + " not mounted");
        }
        return cell;
    }

    private static CellType chemicalType() {
        return ChemicalCellContent.TYPE.get();
    }

    private static StoredKey<?> chemical(GameTestHelper helper, String id) {
        CompoundTag tag = hydrogenTag();
        tag.putString("id", id);
        StoredKey<?> key = StoredKey.CODEC.parse(CellGameTests.ops(helper), tag).getOrThrow();
        helper.assertFalse(key.isUnknown(), id + " loads as a chemical");
        return key;
    }

    /** Keys of every kind a cell type is asked about: items, fluids, energy, an unknown kind, chemicals if loaded. */
    private static List<StoredKey<?>> probes(GameTestHelper helper) {
        List<StoredKey<?>> keys = new ArrayList<>(List.of(COBBLE, StorageKeys.of(CellGameTests.named("probe")), WATER,
                new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE),
                StoredKey.CODEC.parse(CellGameTests.ops(helper), unknownTag()).getOrThrow()));
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            keys.add(chemical(helper, "mekanism:hydrogen"));
        }
        return keys;
    }

    private static CompoundTag unknownTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString(StoredKey.TYPE_FIELD, "maxtech_missing:essence");
        tag.putString("essence", "maxtech_missing:fire");
        return tag;
    }

    private static void assertAccepts(GameTestHelper helper, CellType type, List<StoredKey<?>> probes,
            Predicate<StoredKey<?>> expected, String name) {
        for (StoredKey<?> key : probes) {
            helper.assertValueEqual(type.accepts(key), expected.test(key), name + " accepts " + key);
        }
    }

    /**
     * The item and fluid types take exactly the keys they took before chemical cells, the universal type every stored
     * kind (items, fluids and chemicals), and what they hold costs the same bytes at the default config: a kind 8 bytes
     * (64 with components) plus one byte per started 8 items or 8,000 mB.
     */
    private static void itemFluidTypesUnchanged(GameTestHelper helper) {
        List<StoredKey<?>> probes = probes(helper);
        CellType item = CellContent.ITEM_TYPE.get();
        CellType fluid = CellContent.FLUID_TYPE.get();
        CellType universal = StorageBlockContent.UNIVERSAL.get();
        assertAccepts(helper, item, probes, key -> key.type() == ResourceTypes.ITEM, "item type");
        assertAccepts(helper, fluid, probes, key -> key.type() == ResourceTypes.FLUID, "fluid type");
        // Every stored kind since Mekanism PR 3: chemicals too, never energy or an unknown resource.
        assertAccepts(helper, universal, probes, StorageKeys::storable, "universal type");
        helper.assertValueEqual(item.unitsPerByte(ResourceTypes.ITEM), 8L, "items per byte");
        helper.assertValueEqual(fluid.unitsPerByte(ResourceTypes.FLUID), 8_000L, "fluid mB per byte");

        CellStorage storage = new CellStorage();
        CellInventory items = mount(storage, storage.newId(), item);
        helper.assertValueEqual(CellGameTests.insert(items, COBBLE, 100), 100L, "cobblestone");
        helper.assertValueEqual(CellGameTests.insert(items, StorageKeys.of(CellGameTests.named("cost")), 3), 3L,
                "named diamonds");
        helper.assertValueEqual(CellGameTests.insert(items, WATER, 1_000), 0L, "water into an item cell");
        helper.assertValueEqual(items.usedBytes(), 21L + 65L, "item cell bytes");
        CellInventory fluids = mount(storage, storage.newId(), fluid);
        helper.assertValueEqual(CellGameTests.insert(fluids, WATER, 2_500), 2_500L, "water");
        helper.assertValueEqual(CellGameTests.insert(fluids, LAVA, 16_000), 16_000L, "lava");
        helper.assertValueEqual(CellGameTests.insert(fluids, COBBLE, 1), 0L, "cobblestone into a fluid cell");
        helper.assertValueEqual(fluids.usedBytes(), 9L + 10L, "fluid cell bytes");
        CellInventory both = mount(storage, storage.newId(), universal);
        CellGameTests.insert(both, COBBLE, 100);
        CellGameTests.insert(both, WATER, 2_500);
        helper.assertValueEqual(both.usedBytes(), 21L + 9L, "universal cell bytes");
        helper.assertValueEqual(both.fluidBytes(), 9L, "universal cell fluid bytes");
        helper.succeed();
    }

    /**
     * Without Mekanism the chemical type and its chip still exist (so worlds keep their cells), take nothing, and a
     * chemical cell's saved hydrogen is kept as an unknown entry: in no view, never handed out, reserving exactly its
     * saved bytes, and saved back unchanged.
     */
    private static void withoutMekanism(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CellType type = chemicalType();
        helper.assertTrue(ResourceTypes.byId(ChemicalCellContent.KIND).isEmpty(), "no chemical kind without Mekanism");
        helper.assertValueEqual(type.kind(), UnknownResource.TYPE, "the chemical type's kind");
        assertAccepts(helper, type, probes(helper), key -> false, "chemical type without Mekanism");
        helper.assertValueEqual(ChemicalCellContent.CHEMICAL_CONTROLLER_CHIP.get().type(),
                ChemicalCellContent.TYPE.id(), "the chip's type");

        CellStorage storage = new CellStorage();
        long id = storage.newId();
        storage.loadSavedCellForTests(ops, entry(id, hydrogenContents()));
        helper.assertValueEqual(storage.keptKinds(id), 1, "hydrogen kept");
        CellInventory cell = mount(storage, id, type);
        List<StoredKey<?>> shown = new ArrayList<>();
        cell.forEachStored((key, amount) -> shown.add(key));
        helper.assertValueEqual(shown, List.<StoredKey<?>>of(), "kept hydrogen is in no view");
        helper.assertValueEqual(cell.usedBytes(), KEPT_HYDROGEN_BYTES, "kept hydrogen reserves its saved bytes");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 10), 0L, "cobblestone into the chemical cell");
        helper.assertValueEqual(CellGameTests.insert(cell, WATER, 1_000), 0L, "water into the chemical cell");
        helper.assertValueEqual(cell.summary(), CellContents.EMPTY, "the cell's summary");
        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        helper.assertValueEqual(contentsOf(saved, id), hydrogenContents(), "kept hydrogen saved back unchanged");
        List<StoredKey<?>> handed = new ArrayList<>();
        storage.unmount(cell);
        helper.assertTrue(storage.takeAll(id, (key, amount) -> handed.add(key)), "take all refused");
        helper.assertValueEqual(handed, List.<StoredKey<?>>of(), "kept hydrogen never handed out");
        helper.assertValueEqual(storage.keptKinds(id), 1, "hydrogen still kept after take all");
        helper.succeed();
    }

    /**
     * Lib's chemical kind: registered under its id in mB, saved as the chemical's id and read back as the same key,
     * sent and received the same, the empty and unknown chemicals refused, and Mekanism's chemical tags readable.
     */
    private static void kindCodecs(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        ResourceType<?> kind = ResourceTypes.byId(ChemicalCellContent.KIND).orElseThrow();
        helper.assertValueEqual(kind.unit().perBucket(), 1_000L, "mB to the bucket");
        helper.assertValueEqual(chemicalType().kind(), kind, "the chemical type's kind");
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = chemical(helper, "mekanism:oxygen");
        helper.assertValueEqual(hydrogen.type(), kind, "hydrogen's kind");
        helper.assertValueEqual(chemical(helper, "mekanism:hydrogen"), hydrogen, "hydrogen read twice is one key");
        helper.assertFalse(hydrogen.equals(oxygen), "hydrogen is not oxygen");
        helper.assertValueEqual(StoredKey.CODEC.encodeStart(ops, hydrogen).getOrThrow(), hydrogenTag(), "saved form");

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, hydrogen);
        StoredKey.SERVERBOUND_STREAM_CODEC.encode(buffer, oxygen);
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), hydrogen, "hydrogen sent");
        helper.assertValueEqual(StoredKey.SERVERBOUND_STREAM_CODEC.decode(buffer), oxygen, "oxygen sent");
        helper.assertValueEqual(buffer.readableBytes(), 0, "nothing left over");

        CompoundTag empty = hydrogenTag();
        empty.putString("id", "mekanism:empty");
        helper.assertTrue(StoredKey.CODEC.parse(ops, empty).isError(), "the empty chemical refused");
        CompoundTag missing = hydrogenTag();
        missing.putString("id", "maxtech_missing:phlogiston");
        helper.assertTrue(StoredKey.CODEC.parse(ops, missing).isError(), "an unregistered chemical refused");

        helper.assertTrue(ResourceTags.supports(kind), "chemicals have tags");
        helper.assertTrue(gaseous(kind, hydrogen), "hydrogen is in mekanism:gaseous");
        helper.assertFalse(gaseous(kind, chemical(helper, "mekanism:redstone")), "redstone is not gaseous");
        helper.succeed();
    }

    private static <K> boolean gaseous(ResourceType<K> kind, StoredKey<?> key) {
        Predicate<K> test = ResourceTags.test(kind, ResourceLocation.fromNamespaceAndPath("mekanism", "gaseous"))
                .orElseThrow();
        return test.test(key.as(kind).orElseThrow());
    }

    /**
     * A chemical cell holds chemicals only, each at its chemical cost, and a save and load gives back exactly what it
     * held, in the form a world without Mekanism keeps.
     */
    private static void roundTrip(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = chemical(helper, "mekanism:oxygen");
        assertAccepts(helper, chemicalType(), probes(helper), key -> key.type() == hydrogen.type(), "chemical type");
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        CellInventory cell = mount(storage, id, chemicalType());
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, KEPT_HYDROGEN), KEPT_HYDROGEN, "hydrogen");
        helper.assertValueEqual(CellGameTests.insert(cell, oxygen, 12_345), 12_345L, "oxygen");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 1), 0L, "cobblestone into a chemical cell");
        helper.assertValueEqual(CellGameTests.insert(cell, WATER, 1_000), 0L, "water into a chemical cell");
        helper.assertValueEqual(cell.usedBytes(), KEPT_HYDROGEN_BYTES + 8 + 2, "chemical cell bytes");
        helper.assertValueEqual(cell.fluidBytes(), 0L, "chemicals are no fluid bytes");
        helper.assertValueEqual(cell.summary().kinds(), 2, "the summary counts both chemicals");
        CellInventory items = mount(storage, storage.newId(), CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(CellGameTests.insert(items, hydrogen, 1_000), 0L, "hydrogen into an item cell");

        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        CellStorage loaded = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(loaded.amount(id, hydrogen), KEPT_HYDROGEN, "hydrogen after a load");
        helper.assertValueEqual(loaded.amount(id, oxygen), 12_345L, "oxygen after a load");
        helper.assertValueEqual(loaded.keptKinds(id), 0, "nothing kept");
        helper.assertValueEqual(codec.encodeStart(ops, loaded).getOrThrow(), saved, "save, load, save");

        CellStorage hydrogenOnly = new CellStorage();
        long only = hydrogenOnly.newId();
        CellGameTests.insert(mount(hydrogenOnly, only, chemicalType()), hydrogen, KEPT_HYDROGEN);
        helper.assertValueEqual(contentsOf((CompoundTag) codec.encodeStart(ops, hydrogenOnly).getOrThrow(), only),
                hydrogenContents(), "the saved form a world without Mekanism keeps");
        helper.succeed();
    }

    /** A full chemical cell takes no more, keeps what it had, and gives all of it back. */
    private static void refusesBeyondCapacity(GameTestHelper helper) {
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = chemical(helper, "mekanism:oxygen");
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, storage.newId(), chemicalType());
        // 1,024 bytes less the kind's 8: 1,016 bytes of 8,000 mB.
        long fits = 1_016L * 8_000;
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, Long.MAX_VALUE / 2), fits, "hydrogen that fits");
        helper.assertValueEqual(cell.usedBytes(), CELL_BYTES, "the cell is full");
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, 1), 0L, "a full cell takes no more hydrogen");
        helper.assertValueEqual(CellGameTests.insert(cell, oxygen, 1), 0L, "nor a new chemical");
        helper.assertValueEqual(cell.amount(hydrogen), fits, "hydrogen kept");
        helper.assertValueEqual(cell.amount(oxygen), 0L, "no oxygen");
        helper.assertValueEqual(CellGameTests.extract(cell, hydrogen, Long.MAX_VALUE), fits, "all hydrogen back");
        helper.assertValueEqual(cell.usedBytes(), 0L, "an empty cell");
        helper.succeed();
    }

    /** Inserts and extracts count only what moved, and an aborted transaction leaves amounts and bytes unchanged. */
    private static void rollback(GameTestHelper helper) {
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = chemical(helper, "mekanism:oxygen");
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, storage.newId(), chemicalType());
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, 5_000), 5_000L, "hydrogen");
        long used = cell.usedBytes();
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(cell.insert(oxygen, 3_000, transaction), 3_000L, "oxygen in the aborted one");
            try (Transaction nested = Transaction.open(transaction)) {
                helper.assertValueEqual(cell.extract(hydrogen, 9_000, nested), 5_000L, "only what is held");
                nested.commit();
            }
            helper.assertValueEqual(cell.amount(hydrogen), 0L, "hydrogen inside the transaction");
        }
        helper.assertValueEqual(cell.amount(hydrogen), 5_000L, "hydrogen after the abort");
        helper.assertValueEqual(cell.amount(oxygen), 0L, "oxygen after the abort");
        helper.assertValueEqual(cell.usedBytes(), used, "bytes after the abort");
        helper.assertValueEqual(CellGameTests.extract(cell, oxygen, 1), 0L, "no oxygen to extract");
        helper.succeed();
    }

    /** What a world saved without Mekanism kept comes back as chemicals when Mekanism returns, at the same bytes. */
    private static void restoresKept(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        storage.loadSavedCellForTests(ops, entry(id, hydrogenContents()));
        helper.assertValueEqual(storage.keptKinds(id), 0, "nothing kept with Mekanism back");
        CellInventory cell = mount(storage, id, chemicalType());
        helper.assertValueEqual(cell.amount(hydrogen), KEPT_HYDROGEN, "the kept hydrogen is back");
        helper.assertValueEqual(cell.usedBytes(), KEPT_HYDROGEN_BYTES, "at the bytes it reserved");
        helper.assertValueEqual(CellGameTests.extract(cell, hydrogen, KEPT_HYDROGEN), KEPT_HYDROGEN, "and extracts");
        helper.succeed();
    }

    /**
     * A destroyed cell's items and fluids go to the recovery bin ({@code takeAll}); its chemicals, which the bin cannot
     * take, stay in the cell's save data instead of being deleted with it.
     */
    private static void destroyedKeepsChemicals(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        CellStorage storage = new CellStorage();
        long id = storage.newId();
        CompoundTag contents = hydrogenContents();
        contents.remove("bytes");
        ListTag keys = Nbt.getListOrEmpty(contents, "keys");
        keys.add(StoredKey.CODEC.encodeStart(ops, COBBLE).getOrThrow());
        contents.putIntArray("indices", new int[]{0, 1});
        contents.putLongArray("counts", new long[]{KEPT_HYDROGEN, 40});
        storage.loadSavedCellForTests(ops, entry(id, contents));
        helper.assertValueEqual(storage.amount(id, hydrogen), KEPT_HYDROGEN, "hydrogen before");
        List<StoredKey<?>> handed = new ArrayList<>();
        helper.assertTrue(storage.takeAll(id, (key, amount) -> handed.add(key)), "take all refused");
        helper.assertValueEqual(handed, List.<StoredKey<?>>of(COBBLE), "only cobblestone to the bin");
        helper.assertTrue(storage.contains(id), "the cell is still saved");
        helper.assertValueEqual(storage.amount(id, hydrogen), KEPT_HYDROGEN, "hydrogen kept");
        helper.assertValueEqual(storage.amount(id, COBBLE), 0L, "cobblestone taken");
        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CellStorage loaded = codec.parse(ops, codec.encodeStart(ops, storage).getOrThrow()).getOrThrow();
        helper.assertValueEqual(loaded.amount(id, hydrogen), KEPT_HYDROGEN, "hydrogen after a save");
        helper.succeed();
    }

    /**
     * Emptying a chemical cell into the network ends at once with {@link CellTransfer#UNMOVABLE}, which the drive
     * screen explains, instead of retrying a move the network refuses; the chemicals stay in the cell.
     */
    private static void transferStopsOnChemicals(GameTestHelper helper) {
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        DriveBlockEntity drive = CellGameTests.drive(helper, NetworkGameTests.at(2));
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "chemical_transfer_owner");
        drive.setOwner(OwnerRecord.of(owner));
        drive.insertCell(CellGameTests.cell(ChemicalCellContent.TYPE.id(), 1));
        helper.startSequence().thenWaitUntil(() -> {
            CellGameTests.mounted(helper, drive, 0);
            helper.assertTrue(drive.network() != null, "not in a network");
        }).thenExecute(() -> {
            NetworkGameTests.power(helper, controller, 10_000);
            CellInventory cell = CellGameTests.mounted(helper, drive, 0);
            helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, 4_000), 4_000L, "hydrogen");
            DriveMenu menu = DriveMenu.forDrive(1, owner.getInventory(), drive);
            helper.assertTrue(menu.clickMenuButton(owner, DriveMenu.transferButton(0, CellTransfer.EMPTY)),
                    "the owner's click");
        }).thenWaitUntil(() -> helper.assertValueEqual(drive.transfer().mode(0), CellTransfer.NONE, "still emptying"))
                .thenExecute(() -> {
                    helper.assertValueEqual(drive.transfer().result(0), CellTransfer.UNMOVABLE, "result");
                    CellInventory cell = CellGameTests.mounted(helper, drive, 0);
                    helper.assertValueEqual(cell.amount(hydrogen), 4_000L, "hydrogen stays");
                    helper.assertTrue(!cell.draining(), "the cell still refuses inserts");
                }).thenSucceed();
    }

    /**
     * A chemical cell refuses radioactive chemicals (nuclear waste, polonium), which belong in Mekanism's shielded
     * storage, and still takes ordinary ones; its item's tooltip says so.
     */
    private static void refusesRadioactive(GameTestHelper helper) {
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        CellType type = chemicalType();
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, storage.newId(), type);
        for (String id : List.of("mekanism:nuclear_waste", "mekanism:spent_nuclear_waste", "mekanism:polonium",
                "mekanism:plutonium")) {
            StoredKey<?> radioactive = chemical(helper, id);
            helper.assertFalse(type.accepts(radioactive), id + " accepted");
            helper.assertValueEqual(CellGameTests.insert(cell, radioactive, 1_000), 0L, id + " inserted");
        }
        helper.assertTrue(type.accepts(hydrogen), "hydrogen refused");
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, 1_000), 1_000L, "hydrogen inserted");
        helper.assertTrue(type.noteKey().isPresent(), "no tooltip note");
        helper.succeed();
    }

    /**
     * The universal cell holds items, fluids and chemicals together, each at its own rate (8 items, 8,000 mB of fluid
     * and 8,000 mB of chemical to a byte at the default config, a kind 8 bytes), and refuses radioactive chemicals as
     * chemical cells do.
     */
    private static void universalAllKinds(GameTestHelper helper) {
        StoredKey<?> hydrogen = chemical(helper, "mekanism:hydrogen");
        CellType universal = StorageBlockContent.UNIVERSAL.get();
        helper.assertValueEqual(universal.unitsPerByte(hydrogen.type()), 8_000L, "chemical mB per byte");
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, storage.newId(), universal);
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 100), 100L, "cobblestone");
        helper.assertValueEqual(CellGameTests.insert(cell, WATER, 2_500), 2_500L, "water");
        helper.assertValueEqual(CellGameTests.insert(cell, hydrogen, 16_001), 16_001L, "hydrogen");
        helper.assertValueEqual(cell.usedBytes(), 21L + 9L + 11L, "bytes of all three kinds");
        helper.assertValueEqual(cell.fluidBytes(), 9L, "fluid bytes");
        for (String id : List.of("mekanism:nuclear_waste", "mekanism:polonium", "mekanism:plutonium")) {
            StoredKey<?> radioactive = chemical(helper, id);
            helper.assertFalse(universal.accepts(radioactive), id + " accepted");
            helper.assertValueEqual(CellGameTests.insert(cell, radioactive, 1_000), 0L, id + " inserted");
        }
        helper.succeed();
    }
}
