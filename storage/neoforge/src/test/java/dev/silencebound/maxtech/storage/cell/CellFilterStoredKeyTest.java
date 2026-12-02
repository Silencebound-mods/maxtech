package dev.silencebound.maxtech.storage.cell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/**
 * A cell filter on Lib's stored keys (ADR-0017, StoredKey part b2): entries saved as stack keys load as the same stored
 * keys and save back as stored keys; entries of a kind cells cannot hold stay kept as saved; matching never crosses
 * kinds. Inside FML for the registries.
 */
class CellFilterStoredKeyTest {
    private static final ItemKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    private static final FluidKey WATER = FluidKey.of(Fluids.WATER);
    private static final StoredKey<?> COBBLE_KIND = new StoredKey<>(ResourceTypes.ITEM, COBBLE);
    private static final StoredKey<?> WATER_KIND = new StoredKey<>(ResourceTypes.FLUID, WATER);
    private static final ItemKey PLANKS = ItemKey.of(Items.OAK_PLANKS);
    private static final StoredKey<?> ENERGY = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);

    /**
     * A filter tag as saved before stored keys: each entry's key in the stack key format
     * ({@link StorageKeys#STACK_FORMAT}).
     */
    private static CompoundTag oldFilter(Tag... extra) {
        ListTag entries = new ListTag();
        CompoundTag cobble = new CompoundTag();
        cobble.put("key", StorageKeys.STACK_FORMAT.encodeStart(NbtOps.INSTANCE, COBBLE_KIND).getOrThrow());
        entries.add(cobble);
        CompoundTag water = new CompoundTag();
        water.put("key", StorageKeys.STACK_FORMAT.encodeStart(NbtOps.INSTANCE, WATER_KIND).getOrThrow());
        water.putString("tag", FluidTags.WATER.location().toString());
        entries.add(water);
        CompoundTag planks = new CompoundTag();
        planks.put("key", StorageKeys.STACK_FORMAT
                .encodeStart(NbtOps.INSTANCE, new StoredKey<>(ResourceTypes.ITEM, PLANKS)).getOrThrow());
        planks.putString("tag", ItemTags.PLANKS.location().toString());
        entries.add(planks);
        for (Tag tag : extra) {
            entries.add(tag);
        }
        CompoundTag filter = new CompoundTag();
        filter.put("entries", entries);
        filter.putBoolean("deny", true);
        return filter;
    }

    private static CellFilter decode(Tag tag) {
        return CellFilter.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static CompoundTag unknownEntry() {
        CompoundTag key = new CompoundTag();
        key.putString(StoredKey.TYPE_FIELD, "maxtech_missing:essence");
        key.putInt("purity", 3);
        CompoundTag entry = new CompoundTag();
        entry.put("key", key);
        return entry;
    }

    private static CompoundTag energyEntry() {
        CompoundTag entry = new CompoundTag();
        entry.put("key", StoredKey.CODEC.encodeStart(NbtOps.INSTANCE, ENERGY).getOrThrow());
        return entry;
    }

    @Test
    void entriesSavedInTheStackFormatLoadAsTheirStoredKeys() {
        CellFilter filter = decode(oldFilter());
        assertEquals(
                List.of(CellFilter.Entry.of(COBBLE_KIND),
                        new CellFilter.Entry(WATER_KIND, Optional.of(FluidTags.WATER.location())), new CellFilter.Entry(
                                new StoredKey<>(ResourceTypes.ITEM, PLANKS), Optional.of(ItemTags.PLANKS.location()))),
                filter.entries());
        assertTrue(filter.deny(), "deny mode kept");
        assertTrue(filter.kept().isEmpty(), "nothing kept");
    }

    @Test
    void oldEntriesSaveBackAsStoredKeysAndLoadTheSame() {
        CellFilter filter = decode(oldFilter());
        Tag saved = CellFilter.CODEC.encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        CompoundTag first = ((CompoundTag) saved).getList("entries", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("key");
        assertEquals("maxtech_lib:item", first.getString(StoredKey.TYPE_FIELD));
        assertEquals(filter, decode(saved));
    }

    @Test
    void unknownAndEnergyEntriesAreKeptAsSaved() {
        CompoundTag unknown = unknownEntry();
        CompoundTag energy = energyEntry();
        CellFilter filter = decode(oldFilter(unknown, energy));
        assertEquals(3, filter.entries().size(), "the item and fluid entries load");
        assertEquals(List.of(unknown, energy), filter.kept(), "the others are kept as saved");
        Tag saved = CellFilter.CODEC.encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        ListTag entries = ((CompoundTag) saved).getList("entries", Tag.TAG_COMPOUND);
        assertTrue(entries.contains(unknown), "the unknown entry saves back unchanged");
        assertTrue(entries.contains(energy), "the energy entry saves back unchanged");
    }

    @Test
    void matchingNeverCrossesKinds() {
        CompoundTag raw = new CompoundTag();
        raw.putString(StoredKey.TYPE_FIELD, "maxtech_missing:essence");
        StoredKey<?> unknown = UnknownResource.key(ResourceLocation.parse("maxtech_missing:essence"), raw);
        CellFilter.Matcher exact = new CellFilter(List.of(CellFilter.Entry.of(COBBLE_KIND)), false).matcher();
        assertTrue(exact.matches(COBBLE_KIND), "cobblestone");
        assertFalse(exact.matches(WATER_KIND), "water");
        assertFalse(exact.matches(ENERGY), "energy");
        assertFalse(exact.matches(unknown), "unknown");
        assertFalse(exact.accepts(ENERGY), "an allow list takes energy");
        CellFilter.Matcher fuzzy = new CellFilter(List.of(CellFilter.Entry.of(WATER_KIND)), true).matcher();
        assertTrue(fuzzy.matches(WATER_KIND), "water, fuzzy");
        assertFalse(fuzzy.matches(COBBLE_KIND), "cobblestone, fuzzy");
        CellFilter.Matcher tag = new CellFilter(
                List.of(new CellFilter.Entry(WATER_KIND, Optional.of(FluidTags.WATER.location()))), false).matcher();
        assertFalse(tag.matches(new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.WATER_BUCKET))),
                "a water bucket by a fluid tag");
        assertFalse(tag.voids(unknown), "void overflow destroys an unknown resource");
    }

    @Test
    void denyListsExcludeTheirStoredKeysOnly() {
        CellFilter deny = new CellFilter(List.of(CellFilter.Entry.of(COBBLE_KIND), CellFilter.Entry.of(WATER_KIND)),
                false, true);
        CellFilter.Matcher matcher = deny.matcher();
        assertFalse(matcher.accepts(COBBLE_KIND), "a denied item");
        assertFalse(matcher.accepts(WATER_KIND), "a denied fluid");
        StoredKey<?> stone = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.STONE));
        StoredKey<?> lava = new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.LAVA));
        assertTrue(matcher.accepts(stone), "another item");
        assertTrue(matcher.accepts(lava), "another fluid");
        assertTrue(matcher.voids(stone), "void overflow of another item");
        assertFalse(matcher.voids(COBBLE_KIND), "void overflow of a denied item");
        CellFilter.Matcher fuzzy = deny.withFuzzy(true).matcher();
        StoredKey<?> named = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.COBBLESTONE,
                DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("x")).build()));
        assertFalse(fuzzy.accepts(named), "a named variant of a denied item, fuzzy");
        assertTrue(deny.matcher().accepts(named), "a named variant of a denied item, exact");
    }
}
