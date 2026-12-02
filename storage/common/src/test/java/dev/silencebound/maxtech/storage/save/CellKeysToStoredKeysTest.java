package dev.silencebound.maxtech.storage.save;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Saved data version 1 to 2: the cell storage's keys become Lib stored keys (ADR-0017). */
class CellKeysToStoredKeysTest {
    private static CompoundTag key(String kind, String id) {
        CompoundTag key = new CompoundTag();
        key.putString("kind", kind);
        key.putString("id", id);
        return key;
    }

    private static CompoundTag cells(CompoundTag... keys) {
        ListTag list = new ListTag();
        for (CompoundTag key : keys) {
            list.add(key);
        }
        CompoundTag contents = new CompoundTag();
        contents.put("keys", list);
        contents.putIntArray("indices", new int[]{0, 1, 0});
        contents.putLongArray("counts", new long[]{5, 7, 9});
        CompoundTag cell = new CompoundTag();
        cell.putLong("id", 3);
        cell.put("contents", contents);
        cell.putString("home_dimension", "minecraft:overworld");
        ListTag cellList = new ListTag();
        cellList.add(cell);
        CompoundTag tag = new CompoundTag();
        tag.putLong("next_id", 4);
        tag.put("cells", cellList);
        return tag;
    }

    private static CompoundTag firstCell(CompoundTag saved) {
        return Nbt.getCompoundOrEmpty(Nbt.getListOrEmpty(saved, "cells"), 0);
    }

    private static ListTag keysOf(CompoundTag saved) {
        return Nbt.getListOrEmpty(Nbt.getCompoundOrEmpty(firstCell(saved), "contents"), "keys");
    }

    @Test
    void savedDataIsAtVersionTwo() {
        assertEquals(2, StorageSaveFormats.SAVED_DATA.currentVersion());
    }

    @Test
    void cellKeysNameTheirKindsId() {
        CompoundTag withComponents = key("item", "minecraft:diamond");
        CompoundTag components = new CompoundTag();
        components.putString("minecraft:custom_name", "\"kept\"");
        withComponents.put("components", components);
        CompoundTag old = cells(key("item", "minecraft:cobblestone"), key("fluid", "minecraft:water"), withComponents,
                key("item", "maxtech_missing:gizmo"));

        SaveFormat.Migration migration = StorageSaveFormats.SAVED_DATA.migrate(StorageSaveFormats.CELLS, old);

        assertEquals(SaveFormat.Outcome.MIGRATED, migration.outcome());
        ListTag keys = keysOf(migration.tag());
        assertEquals(key("maxtech_lib:item", "minecraft:cobblestone"), keys.get(0));
        assertEquals(key("maxtech_lib:fluid", "minecraft:water"), keys.get(1));
        CompoundTag expected = key("maxtech_lib:item", "minecraft:diamond");
        expected.put("components", components);
        assertEquals(expected, keys.get(2), "components stay");
        assertEquals(key("maxtech_lib:item", "maxtech_missing:gizmo"), keys.get(3), "a removed mod's item too");
        CompoundTag cell = firstCell(migration.tag());
        CompoundTag contents = Nbt.getCompoundOrEmpty(cell, "contents");
        assertArrayEquals(new int[]{0, 1, 0}, Nbt.getIntArray(contents, "indices").orElseThrow(), "indices stay");
        assertArrayEquals(new long[]{5, 7, 9}, Nbt.getLongArray(contents, "counts").orElseThrow(), "counts stay");
        assertEquals(3L, Nbt.getLongOr(cell, "id", 0), "the cell id stays");
        assertEquals("minecraft:overworld", Nbt.getStringOr(cell, "home_dimension", ""), "the home stays");
        assertEquals(4L, Nbt.getLongOr(migration.tag(), "next_id", 0), "the next id stays");
    }

    @Test
    void storedKeysAndUnknownKindsStay() {
        CompoundTag chemical = key("maxtech_lib:mekanism_chemical", "mekanism:hydrogen");
        CompoundTag current = key("maxtech_lib:item", "minecraft:stone");
        CompoundTag old = cells(current.copy(), chemical.copy());

        CompoundTag migrated = StorageSaveFormats.CELL_KEYS_TO_KIND_KEYS.apply(StorageSaveFormats.CELLS, old);

        assertEquals(current, keysOf(migrated).get(0));
        assertEquals(chemical, keysOf(migrated).get(1));
    }

    @Test
    void otherSavedDataPassesThrough() {
        CompoundTag other = cells(key("item", "minecraft:cobblestone"));
        CompoundTag copy = other.copy();
        ResourceLocation snapshots = ResourceLocation.fromNamespaceAndPath("maxtech_storage", "network_snapshots");

        CompoundTag migrated = StorageSaveFormats.CELL_KEYS_TO_KIND_KEYS.apply(snapshots, other);

        assertEquals(copy, migrated);
    }

    /** A cell save from a newer build is loaded as it is, never migrated or replaced (a downgrade). */
    @Test
    void aNewerSaveIsLeftAlone() {
        CompoundTag newer = cells(key("maxtech_lib:item", "minecraft:cobblestone"));
        newer.putInt(SaveFormat.VERSION_KEY, 3);
        CompoundTag copy = newer.copy();

        SaveFormat.Migration migration = StorageSaveFormats.SAVED_DATA.migrate(StorageSaveFormats.CELLS, newer);

        assertEquals(SaveFormat.Outcome.FUTURE, migration.outcome());
        assertEquals(copy, migration.tag());
    }
}
