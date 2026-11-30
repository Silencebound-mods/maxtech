package dev.silencebound.maxtech.storage.cell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/**
 * A cell filter on Lib's kind keys (ADR-0017, KindKey part b2): entries saved as stack keys load as the same kind keys
 * and save back as kind keys; entries of a kind cells cannot hold stay kept as saved; matching never crosses kinds.
 * Inside FML for the registries.
 */
class CellFilterKindKeyTest {
    private static final ItemKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    private static final FluidKey WATER = FluidKey.of(Fluids.WATER);
    private static final KindKey<?> COBBLE_KIND = new KindKey<>(ResourceKinds.ITEM, COBBLE);
    private static final KindKey<?> WATER_KIND = new KindKey<>(ResourceKinds.FLUID, WATER);
    private static final KindKey<?> ENERGY = new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE);

    /** A filter tag as saved before kind keys: each entry's key in {@link StackKey#CODEC}'s format. */
    private static CompoundTag oldFilter(Tag... extra) {
        ListTag entries = new ListTag();
        CompoundTag cobble = new CompoundTag();
        cobble.put("key", StackKey.CODEC.encodeStart(NbtOps.INSTANCE, COBBLE).getOrThrow());
        entries.add(cobble);
        CompoundTag water = new CompoundTag();
        water.put("key", StackKey.CODEC.encodeStart(NbtOps.INSTANCE, WATER).getOrThrow());
        water.putString("tag", FluidTags.WATER.location().toString());
        entries.add(water);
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
        key.putString(KindKey.KIND_FIELD, "maxtech_missing:essence");
        key.putInt("purity", 3);
        CompoundTag entry = new CompoundTag();
        entry.put("key", key);
        return entry;
    }

    private static CompoundTag energyEntry() {
        CompoundTag entry = new CompoundTag();
        entry.put("key", KindKey.CODEC.encodeStart(NbtOps.INSTANCE, ENERGY).getOrThrow());
        return entry;
    }

    @Test
    void entriesSavedAsStackKeysLoadAsTheirKindKeys() {
        CellFilter filter = decode(oldFilter());
        assertEquals(List.of(CellFilter.Entry.of(COBBLE_KIND),
                new CellFilter.Entry(WATER_KIND, Optional.of(FluidTags.WATER.location()))), filter.entries());
        assertTrue(filter.deny(), "deny mode kept");
        assertTrue(filter.kept().isEmpty(), "nothing kept");
    }

    @Test
    void oldEntriesSaveBackAsKindKeysAndLoadTheSame() {
        CellFilter filter = decode(oldFilter());
        Tag saved = CellFilter.CODEC.encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        CompoundTag first = ((CompoundTag) saved).getList("entries", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("key");
        assertEquals("maxtech_lib:item", first.getString(KindKey.KIND_FIELD));
        assertEquals(filter, decode(saved));
    }

    @Test
    void unknownAndEnergyEntriesAreKeptAsSaved() {
        CompoundTag unknown = unknownEntry();
        CompoundTag energy = energyEntry();
        CellFilter filter = decode(oldFilter(unknown, energy));
        assertEquals(2, filter.entries().size(), "the item and fluid entries load");
        assertEquals(List.of(unknown, energy), filter.kept(), "the others are kept as saved");
        Tag saved = CellFilter.CODEC.encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        ListTag entries = ((CompoundTag) saved).getList("entries", Tag.TAG_COMPOUND);
        assertTrue(entries.contains(unknown), "the unknown entry saves back unchanged");
        assertTrue(entries.contains(energy), "the energy entry saves back unchanged");
    }

    @Test
    void matchingNeverCrossesKinds() {
        CompoundTag raw = new CompoundTag();
        raw.putString(KindKey.KIND_FIELD, "maxtech_missing:essence");
        KindKey<?> unknown = UnknownResource.key(ResourceLocation.parse("maxtech_missing:essence"), raw);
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
        assertFalse(tag.matches(new KindKey<>(ResourceKinds.ITEM, ItemKey.of(Items.WATER_BUCKET))),
                "a water bucket by a fluid tag");
        assertFalse(tag.voids(unknown), "void overflow destroys an unknown resource");
    }
}
