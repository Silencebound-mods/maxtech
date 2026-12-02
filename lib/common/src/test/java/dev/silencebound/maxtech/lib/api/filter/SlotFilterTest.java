package dev.silencebound.maxtech.lib.api.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.resource.ResourceTags;
import dev.silencebound.maxtech.lib.api.resource.TestResourceTypes;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter.Mode;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Slot filters over the test word kind, whose base is the lower-case word (as an item with components is a variant of
 * the plain item); item filters need registries and are left to the {@code menu_filter_*} GameTests.
 */
class SlotFilterTest {
    private static final ResourceLocation LONG = ResourceLocation.fromNamespaceAndPath("test", "long");

    static {
        // Word tag test:long holds the words of more than five letters.
        ResourceTags.register(TestResourceTypes.WORD, id -> id.equals(LONG) ? key -> key.length() > 5 : key -> false);
    }

    private static SlotFilter<String> words() {
        return SlotFilter.empty(TestResourceTypes.WORD, 3, 2);
    }

    @Test
    void emptyDenyPassesEverythingAndEmptyAllowNothing() {
        SlotFilter<String> filter = words();
        assertEquals(Mode.DENY, filter.mode());
        assertFalse(filter.matchComponents());
        assertTrue(filter.isBlank());
        assertTrue(filter.test("apple"));
        assertFalse(filter.withMode(Mode.ALLOW).test("apple"));
    }

    @Test
    void allowPassesListedKeysAndTagMembers() {
        SlotFilter<String> filter = words().withMode(Mode.ALLOW).withKey(1, "apple").withTag(0, LONG);
        assertTrue(filter.test("apple"));
        assertTrue(filter.test("banana"));
        assertFalse(filter.test("pear"));
        assertFalse(filter.withMode(Mode.DENY).test("apple"));
        assertTrue(filter.withMode(Mode.DENY).test("pear"));
    }

    @Test
    void componentsOffMatchEveryVariantAndOnOnlyTheKey() {
        SlotFilter<String> filter = words().withMode(Mode.ALLOW).withKey(0, "Pear");
        assertTrue(filter.test("pear"));
        assertTrue(filter.test("PEAR"));
        SlotFilter<String> exact = filter.withMatchComponents(true);
        assertTrue(exact.test("Pear"));
        assertFalse(exact.test("pear"));
    }

    @Test
    void tagsOfAKindWithoutTagsAndEmptySlotsMatchNothing() {
        SlotFilter<Integer> numbers = SlotFilter.empty(TestResourceTypes.NUMBER, 1, 1).withMode(Mode.ALLOW).withTag(0,
                LONG);
        assertFalse(numbers.test(1234567));
        assertFalse(words().withMode(Mode.ALLOW).withTag(1, ResourceLocation.fromNamespaceAndPath("test", "none"))
                .test("banana"));
    }

    @Test
    void editsKeepTheInstanceWhenNothingChanges() {
        SlotFilter<String> filter = words().withKey(0, "apple").withTag(1, LONG);
        assertSame(filter, filter.withKey(0, "apple"));
        assertSame(filter, filter.withTag(1, LONG));
        assertSame(filter, filter.withoutKey(2));
        assertSame(filter, filter.withoutTag(0));
        assertSame(filter, filter.withMode(Mode.DENY));
        assertSame(filter, filter.withMatchComponents(false));
        assertEquals(words(), filter.withoutKey(0).withoutTag(1));
        assertEquals(Optional.of("apple"), filter.key(0));
        assertEquals(Optional.empty(), filter.key(1));
        assertThrows(IndexOutOfBoundsException.class, () -> filter.withKey(3, "x"));
        assertThrows(IndexOutOfBoundsException.class, () -> filter.withTag(2, LONG));
    }

    @Test
    void shapesAreBounded() {
        assertThrows(IllegalArgumentException.class,
                () -> SlotFilter.empty(TestResourceTypes.WORD, SlotFilter.MAX_SLOTS + 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> SlotFilter.empty(TestResourceTypes.WORD, 0, SlotFilter.MAX_TAGS + 1));
        assertThrows(IllegalArgumentException.class, () -> SlotFilter.codec(TestResourceTypes.WORD, -1, 0));
    }

    @Test
    void savesAndLoadsEverySetting() {
        SlotFilter<String> filter = words().withMode(Mode.ALLOW).withMatchComponents(true).withKey(2, "Pear").withTag(1,
                LONG);
        Tag saved = SlotFilter.codec(TestResourceTypes.WORD, 3, 2).encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        assertEquals(filter, SlotFilter.codec(TestResourceTypes.WORD, 3, 2).parse(NbtOps.INSTANCE, saved).getOrThrow());
        assertEquals(words(),
                SlotFilter.codec(TestResourceTypes.WORD, 3, 2).parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
    }

    @Test
    void loadingKeepsTheShapeAndUnknownKeys() {
        CompoundTag saved = new CompoundTag();
        ListTag keys = new ListTag();
        keys.add(entry(0, "key", StringTag.valueOf("apple")));
        // A key that does not load stays as saved.
        keys.add(entry(1, "key", IntTag.valueOf(7)));
        // Outside the shape, and a second entry for slot 0: dropped.
        keys.add(entry(5, "key", StringTag.valueOf("far")));
        keys.add(entry(0, "key", StringTag.valueOf("again")));
        saved.put("keys", keys);
        ListTag tags = new ListTag();
        tags.add(entry(0, "tag", StringTag.valueOf("test:long")));
        tags.add(entry(1, "tag", StringTag.valueOf("Not An Id")));
        saved.put("tags", tags);

        SlotFilter<String> filter = SlotFilter.codec(TestResourceTypes.WORD, 3, 2).parse(NbtOps.INSTANCE, saved)
                .getOrThrow();
        assertEquals(3, filter.slots());
        assertEquals(2, filter.tagSlots());
        assertEquals(Optional.of("apple"), filter.key(0));
        assertEquals(Optional.empty(), filter.key(1));
        assertTrue(filter.isUnknown(1));
        assertFalse(filter.isUnknown(2));
        assertEquals(Optional.of(LONG), filter.tag(0));
        assertEquals(Optional.empty(), filter.tag(1));

        CompoundTag back = (CompoundTag) SlotFilter.codec(TestResourceTypes.WORD, 3, 2)
                .encodeStart(NbtOps.INSTANCE, filter).getOrThrow();
        ListTag savedKeys = Nbt.getListOrEmpty(back, "keys");
        assertEquals(2, savedKeys.size());
        assertEquals(entry(1, "key", IntTag.valueOf(7)), savedKeys.get(1));
        assertFalse(filter.withKey(1, "pear").isUnknown(1));
        assertFalse(filter.withoutKey(1).isUnknown(1));
    }

    @Test
    void streamsToTheClientWithUnknownKeysMarked() {
        CompoundTag saved = new CompoundTag();
        ListTag keys = new ListTag();
        keys.add(entry(2, "key", IntTag.valueOf(7)));
        saved.put("keys", keys);
        SlotFilter<String> filter = SlotFilter.codec(TestResourceTypes.WORD, 3, 2).parse(NbtOps.INSTANCE, saved)
                .getOrThrow().withMode(Mode.ALLOW).withKey(0, "apple").withTag(1, LONG);
        StreamCodec<RegistryFriendlyByteBuf, SlotFilter<String>> codec = SlotFilter.streamCodec(TestResourceTypes.WORD,
                3, 2);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, filter);
        SlotFilter<String> seen = codec.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(Mode.ALLOW, seen.mode());
        assertEquals(Optional.of("apple"), seen.key(0));
        assertTrue(seen.isUnknown(2));
        assertEquals(Optional.of(LONG), seen.tag(1));
        assertThrows(IllegalArgumentException.class, () -> SlotFilter.streamCodec(TestResourceTypes.WORD, 2, 2)
                .encode(new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY), filter));
    }

    private static CompoundTag entry(int slot, String field, Tag value) {
        CompoundTag entry = new CompoundTag();
        entry.putInt("slot", slot);
        entry.put(field, value);
        return entry;
    }
}
