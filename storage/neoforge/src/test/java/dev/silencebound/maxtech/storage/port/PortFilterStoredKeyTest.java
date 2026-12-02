package dev.silencebound.maxtech.storage.port;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.storage.subnet.SubnetFilterAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/**
 * Port and subnet filters on stored keys (ADR-0017, StoredKey part b2): an item entry matches items, a bucket entry its
 * fluid, and energy or an unknown resource never passes, not even a blank filter. Inside FML for the registries.
 */
class PortFilterStoredKeyTest {
    private static final StoredKey<?> DIRT = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.DIRT));
    private static final StoredKey<?> STONE = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.STONE));
    private static final StoredKey<?> BUCKET = new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(Items.WATER_BUCKET));
    private static final StoredKey<?> WATER = new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(Fluids.WATER));
    private static final StoredKey<?> ENERGY = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);

    private static StoredKey<?> unknown() {
        CompoundTag raw = new CompoundTag();
        raw.putString(StoredKey.TYPE_FIELD, "maxtech_missing:essence");
        return UnknownResource.key(ResourceLocation.parse("maxtech_missing:essence"), raw);
    }

    private static PortFilter filter(ItemStack... stacks) {
        PortFilter filter = new PortFilter(() -> {
        });
        for (int i = 0; i < stacks.length; i++) {
            filter.setItem(i, stacks[i]);
        }
        filter.rebuild();
        return filter;
    }

    @Test
    void aBlankFilterPassesItemsAndFluidsOnly() {
        PortFilter blank = filter();
        assertTrue(blank.acceptsKey(DIRT), "dirt");
        assertTrue(blank.acceptsKey(WATER), "water");
        assertFalse(blank.acceptsKey(ENERGY), "energy");
        assertFalse(blank.acceptsKey(unknown()), "unknown");
    }

    @Test
    void entriesMatchTheirOwnKindOnly() {
        PortFilter filter = filter(new ItemStack(Items.DIRT), new ItemStack(Items.WATER_BUCKET));
        assertTrue(filter.acceptsKey(DIRT), "dirt");
        assertFalse(filter.acceptsKey(STONE), "stone");
        assertTrue(filter.acceptsKey(WATER), "water by its bucket");
        assertFalse(filter.acceptsKey(BUCKET), "the bucket item itself");
        assertFalse(filter.acceptsKey(ENERGY), "energy");
        filter.setMatch(1, MatchMode.FUZZY, null);
        assertTrue(filter.acceptsKey(WATER), "water, fuzzy");
        assertFalse(filter.acceptsKey(BUCKET), "the bucket item, fuzzy");
    }

    @Test
    void subnetFiltersPassItemsAndFluidsOnly() {
        assertTrue(SubnetFilterAccess.allows(DIRT), "dirt through a blank filter");
        assertFalse(SubnetFilterAccess.allows(ENERGY), "energy through a blank filter");
        assertFalse(SubnetFilterAccess.allows(unknown()), "unknown through a blank filter");
        assertTrue(SubnetFilterAccess.allows(WATER, new ItemStack(Items.WATER_BUCKET)), "water by its bucket");
        assertFalse(SubnetFilterAccess.allows(DIRT, new ItemStack(Items.WATER_BUCKET)), "dirt past a water entry");
    }
}
