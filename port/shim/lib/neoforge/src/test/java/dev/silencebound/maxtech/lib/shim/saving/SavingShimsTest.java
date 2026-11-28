package dev.silencebound.maxtech.lib.shim.saving;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;

/** The saving shims Storage's 1.21.1 port adds: codec saved data, container items, block entity data, array getters. */
class SavingShimsTest {
    private static final HolderLookup.Provider REGISTRIES = RegistryAccess
            .fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    static final class Counter extends CodecSavedData {
        static final Codec<Counter> CODEC = Codec.INT.fieldOf("count").codec().xmap(Counter::new, c -> c.count);
        final int count;

        Counter(int count) {
            this.count = count;
        }
    }

    static final class Bare extends CodecSavedData {
        static final Codec<Bare> CODEC = Codec.INT.xmap(n -> new Bare(), b -> 7);
    }

    private static final SavedDataType<Counter> COUNTER = new SavedDataType<>(
            ResourceLocation.fromNamespaceAndPath("maxtech_test", "counters/main"), () -> new Counter(0),
            Counter.CODEC);

    @Test
    void savedDataRoundTripsThroughItsCodec() {
        Counter saved = COUNTER.bind(new Counter(42));
        CompoundTag tag = saved.save(new CompoundTag(), REGISTRIES);
        assertEquals(42, tag.getInt("count"));
        Counter loaded = COUNTER.factory().deserializer().apply(tag, REGISTRIES);
        assertEquals(42, loaded.count);
        // the loaded data is bound too, so it saves again
        assertEquals(tag, loaded.save(new CompoundTag(), REGISTRIES));
        assertEquals(0, COUNTER.factory().constructor().get().save(new CompoundTag(), REGISTRIES).getInt("count"));
        assertEquals("maxtech_test_counters_main", COUNTER.fileName());
    }

    @Test
    void aCodecResultThatIsNoCompoundIsKeptInsideOne() {
        SavedDataType<Bare> type = new SavedDataType<>(ResourceLocation.fromNamespaceAndPath("maxtech_test", "bare"),
                Bare::new, Bare.CODEC);
        CompoundTag tag = type.bind(new Bare()).save(new CompoundTag(), REGISTRIES);
        assertEquals(IntTag.valueOf(7), tag.get(SavedDataType.VALUE));
        assertTrue(type.factory().deserializer().apply(tag, REGISTRIES) instanceof Bare);
    }

    @Test
    void unreadableDataLoadsAsNoneAndUnboundDataRefusesToSave() {
        CompoundTag broken = new CompoundTag();
        broken.putString("count", "not a number");
        assertNull(COUNTER.factory().deserializer().apply(broken, REGISTRIES));
        assertThrows(IllegalStateException.class, () -> new Counter(1).save(new CompoundTag(), REGISTRIES));
    }

    @Test
    void containerItemsUseTheTagFormatOf121() {
        NonNullList<ItemStack> items = NonNullList.withSize(30, ItemStack.EMPTY);
        items.set(0, new ItemStack(Items.STONE, 12));
        items.set(29, new ItemStack(Items.DIAMOND, 3));
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, REGISTRIES);
        PortSaving.saveAllItems(output, items);
        CompoundTag vanilla = ContainerHelper.saveAllItems(new CompoundTag(), items, REGISTRIES);
        assertEquals(vanilla, output.buildResult());

        NonNullList<ItemStack> loaded = NonNullList.withSize(30, ItemStack.EMPTY);
        PortSaving.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING, REGISTRIES, vanilla), loaded);
        for (int i = 0; i < items.size(); i++) {
            assertTrue(ItemStack.matches(items.get(i), loaded.get(i)), "slot " + i);
        }
        // a slot past a smaller container stays out instead of failing
        NonNullList<ItemStack> small = NonNullList.withSize(10, ItemStack.EMPTY);
        PortSaving.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING, REGISTRIES, vanilla), small);
        assertEquals(12, small.get(0).getCount());
    }

    @Test
    void blockEntityDataCarriesItsTypeAsId() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("energy", 5);
        tag.putString("id", "minecraft:chest");
        CustomData data = TypedEntityData.of(BlockEntityType.FURNACE, tag);
        assertEquals("minecraft:furnace", data.copyTag().getString("id"));
        assertSame(BlockEntityType.FURNACE, TypedEntityData.type(data));
        CompoundTag without = TypedEntityData.copyTagWithoutId(data);
        assertEquals(5, without.getInt("energy"));
        assertTrue(!without.contains("id"));
        assertEquals("minecraft:chest", tag.getString("id"), "of copies the tag");
    }

    @Test
    void arrayGettersAreEmptyForOtherTypes() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("kinds", new int[] {1, 2});
        tag.putLongArray("members", new long[] {3L});
        tag.putInt("plain", 4);
        assertArrayEquals(new int[] {1, 2}, Nbt.getIntArray(tag, "kinds").orElseThrow());
        assertArrayEquals(new long[] {3L}, Nbt.getLongArray(tag, "members").orElseThrow());
        assertEquals(Optional.empty(), Nbt.getIntArray(tag, "plain"));
        assertEquals(Optional.empty(), Nbt.getLongArray(tag, "kinds"));
    }
}
