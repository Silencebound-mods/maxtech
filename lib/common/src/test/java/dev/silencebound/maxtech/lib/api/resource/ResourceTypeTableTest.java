package dev.silencebound.maxtech.lib.api.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Registration, freezing and lookups of {@link ResourceTypeTable}, the registry behind {@link ResourceTypes}. */
class ResourceTypeTableTest {
    private static ResourceType<String> register(ResourceTypeTable table, String path) {
        return table.register(ResourceLocation.fromNamespaceAndPath("test", path), Codec.STRING,
                ByteBufCodecs.STRING_UTF8.cast(), key -> key, AmountUnit.ITEMS);
    }

    @Test
    void indicesFollowRegistrationAndMapBack() {
        ResourceTypeTable table = new ResourceTypeTable();
        ResourceType<String> first = register(table, "first");
        ResourceType<String> second = register(table, "second");
        assertEquals(0, first.index());
        assertEquals(1, second.index());
        assertEquals(2, table.count());
        assertSame(first, table.byIndex(0));
        assertSame(second, table.byIndex(1));
        assertEquals(Optional.of(second), table.byId(ResourceLocation.fromNamespaceAndPath("test", "second")));
        assertEquals(Optional.empty(), table.byId(ResourceLocation.fromNamespaceAndPath("test", "third")));
        assertThrows(IndexOutOfBoundsException.class, () -> table.byIndex(2));
        assertThrows(IndexOutOfBoundsException.class, () -> table.byIndex(-1));
    }

    @Test
    void registerAfterFreezeThrows() {
        ResourceTypeTable table = new ResourceTypeTable();
        ResourceType<String> kind = register(table, "early");
        assertFalse(table.isFrozen());
        table.freeze();
        assertTrue(table.isFrozen());
        assertThrows(IllegalStateException.class, () -> register(table, "late"));
        table.freeze();
        assertSame(kind, table.byIndex(0), "lookups after the freeze");
        assertEquals(1, table.count());
    }

    @Test
    void rejectsDuplicateAndReservedIds() {
        ResourceTypeTable table = new ResourceTypeTable();
        register(table, "twice");
        assertThrows(IllegalArgumentException.class, () -> register(table, "twice"));
        assertThrows(IllegalArgumentException.class, () -> table.register(UnknownResource.TYPE.id(), Codec.STRING,
                ByteBufCodecs.STRING_UTF8.cast(), key -> key, AmountUnit.ITEMS));
        assertEquals(1, table.count());
        assertEquals(-1, UnknownResource.TYPE.index());
    }
}
