package dev.silencebound.maxtech.lib.api.resource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * {@link StoredKey}'s save and network codecs over test kinds; the built-in kinds need registries and run in the
 * {@code resource_kinds_*} GameTests.
 */
class StoredKeyTest {
    private static final ResourceLocation TEXT = ResourceLocation.fromNamespaceAndPath("test", "text");
    private static final ResourceLocation NUMBER = ResourceLocation.fromNamespaceAndPath("test", "number");
    private static final ResourceLocation GONE = ResourceLocation.fromNamespaceAndPath("test", "gone");

    /** A map kind, a plain-value kind, and a kind only the sender has. */
    private final ResourceTypeTable sender = new ResourceTypeTable();
    private final ResourceType<String> text = sender.register(TEXT, Codec.STRING.fieldOf("text"),
            ByteBufCodecs.STRING_UTF8.cast(), String::toLowerCase, AmountUnit.ITEMS);
    private final ResourceType<Integer> number = sender.register(NUMBER, Codec.INT, ByteBufCodecs.VAR_INT.cast(),
            key -> key, AmountUnit.MILLIBUCKETS);
    private final ResourceType<Integer> gone = sender.register(GONE, Codec.INT, ByteBufCodecs.VAR_INT.cast(),
            key -> key, AmountUnit.ITEMS);
    private final ResourceTypeTable receiver = new ResourceTypeTable();
    private final ResourceType<String> receiverText = receiver.register(TEXT, text.fields(), text.streamCodec(),
            key -> key, AmountUnit.ITEMS);
    private final ResourceType<Integer> receiverNumber = receiver.register(NUMBER, number.codec(), number.streamCodec(),
            key -> key, AmountUnit.ITEMS);

    private final Codec<StoredKey<?>> senderCodec = StoredKey.codec(sender::byId);
    private final Codec<StoredKey<?>> receiverCodec = StoredKey.codec(receiver::byId);

    @Test
    void mapKindsSaveTheirFieldsNextToKind() {
        Tag saved = senderCodec.encodeStart(NbtOps.INSTANCE, new StoredKey<>(text, "Hello")).getOrThrow();
        CompoundTag expected = new CompoundTag();
        expected.putString("kind", "test:text");
        expected.putString("text", "Hello");
        assertEquals(expected, saved);
        assertEquals(new StoredKey<>(text, "Hello"), senderCodec.parse(NbtOps.INSTANCE, saved).getOrThrow());
    }

    @Test
    void otherKindsSaveTheirValueUnderValue() {
        Tag saved = senderCodec.encodeStart(NbtOps.INSTANCE, new StoredKey<>(number, 42)).getOrThrow();
        CompoundTag expected = new CompoundTag();
        expected.putString("kind", "test:number");
        expected.putInt("value", 42);
        assertEquals(expected, saved);
        assertEquals(new StoredKey<>(number, 42), senderCodec.parse(NbtOps.INSTANCE, saved).getOrThrow());
    }

    @Test
    void unknownKindLoadsAsUnknownAndSavesBackByteIdentical() throws IOException {
        CompoundTag saved = new CompoundTag();
        saved.putString("kind", "othermod:chemical");
        saved.putString("id", "othermod:hydrogen");
        saved.putLong("amount", 123_456_789_000L);
        CompoundTag nested = new CompoundTag();
        ListTag list = new ListTag();
        list.add(StringTag.valueOf("a"));
        list.add(StringTag.valueOf("b"));
        nested.put("list", list);
        nested.put("ints", new IntArrayTag(new int[]{1, 2, 3}));
        saved.put("components", nested);
        byte[] before = bytes(saved);

        StoredKey<?> loaded = receiverCodec.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertTrue(loaded.isUnknown());
        UnknownResource unknown = assertInstanceOf(UnknownResource.class, loaded.key());
        assertEquals(ResourceLocation.fromNamespaceAndPath("othermod", "chemical"), unknown.typeId());
        assertEquals(unknown.typeId(), loaded.typeId());
        assertEquals(Optional.empty(), loaded.as(text));

        Tag again = receiverCodec.encodeStart(NbtOps.INSTANCE, loaded).getOrThrow();
        assertArrayEquals(before, bytes(assertInstanceOf(CompoundTag.class, again)));
        saved.putString("id", "changed");
        assertEquals("othermod:hydrogen", Nbt.getStringOr(unknown.raw(), "id", ""),
                "the unknown resource keeps its own copy of the loaded tag");
    }

    @Test
    void unitKindsSaveOnlyTheirKind() {
        ResourceType<EnergyKey> energy = sender.register(ResourceLocation.fromNamespaceAndPath("test", "energy"),
                EnergyKey.MAP_CODEC, EnergyKey.STREAM_CODEC, key -> key, AmountUnit.MU);
        Tag saved = senderCodec.encodeStart(NbtOps.INSTANCE, new StoredKey<>(energy, EnergyKey.INSTANCE)).getOrThrow();
        CompoundTag expected = new CompoundTag();
        expected.putString("kind", "test:energy");
        assertEquals(expected, saved);
        assertEquals(new StoredKey<>(energy, EnergyKey.INSTANCE),
                senderCodec.parse(NbtOps.INSTANCE, saved).getOrThrow());
    }

    @Test
    void codecKindsSaveUnderValueEvenWhenTheCodecIsAMapCodec() {
        ResourceType<String> wrapped = sender.register(ResourceLocation.fromNamespaceAndPath("test", "wrapped"),
                Codec.STRING.fieldOf("text").codec(), ByteBufCodecs.STRING_UTF8.cast(), key -> key, AmountUnit.ITEMS);
        Tag saved = senderCodec.encodeStart(NbtOps.INSTANCE, new StoredKey<>(wrapped, "Hi")).getOrThrow();
        CompoundTag value = new CompoundTag();
        value.putString("text", "Hi");
        CompoundTag expected = new CompoundTag();
        expected.putString("kind", "test:wrapped");
        expected.put("value", value);
        assertEquals(expected, saved);
        assertEquals(new StoredKey<>(wrapped, "Hi"), senderCodec.parse(NbtOps.INSTANCE, saved).getOrThrow());
    }

    @Test
    void mapKindWithAKindFieldIsRefused() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> sender.register(ResourceLocation.fromNamespaceAndPath("test", "clash"),
                        Codec.STRING.fieldOf("kind"), ByteBufCodecs.STRING_UTF8.cast(), key -> key, AmountUnit.ITEMS));
        assertTrue(String.valueOf(refused.getMessage()).contains("field named kind"), refused.getMessage());
        assertEquals(Optional.empty(), sender.byId(ResourceLocation.fromNamespaceAndPath("test", "clash")));
    }

    @Test
    void unknownResourceNeedsItsKindInTheTag() {
        ResourceLocation chemical = ResourceLocation.fromNamespaceAndPath("othermod", "chemical");
        assertThrows(IllegalArgumentException.class, () -> new UnknownResource(chemical, new CompoundTag()));
        CompoundTag other = new CompoundTag();
        other.putString("kind", "othermod:other");
        assertThrows(IllegalArgumentException.class, () -> new UnknownResource(chemical, other));
    }

    @Test
    void receivedUnknownSavesAndLoadsAgain() {
        RegistryFriendlyByteBuf buffer = buffer();
        StoredKey.streamCodec(sender::byId, false).encode(buffer, new StoredKey<>(gone, 5));
        StoredKey<?> received = StoredKey.streamCodec(receiver::byId, false).decode(buffer);

        Tag saved = receiverCodec.encodeStart(NbtOps.INSTANCE, received).getOrThrow();
        CompoundTag expected = new CompoundTag();
        expected.putString("kind", "test:gone");
        assertEquals(expected, saved);
        StoredKey<?> loaded = receiverCodec.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertTrue(loaded.isUnknown());
        assertEquals(GONE, loaded.typeId());
    }

    @Test
    void serverboundRefusesUnknownResources() {
        StoredKey<UnknownResource> unknown = UnknownResource.received(NUMBER);
        assertThrows(EncoderException.class, () -> StoredKey.streamCodec(sender::byId, true).encode(buffer(), unknown));

        RegistryFriendlyByteBuf buffer = buffer();
        StoredKey.streamCodec(sender::byId, false).encode(buffer, unknown);
        assertThrows(DecoderException.class, () -> StoredKey.streamCodec(receiver::byId, true).decode(buffer));

        RegistryFriendlyByteBuf clientOnly = buffer();
        StoredKey.streamCodec(sender::byId, true).encode(clientOnly, new StoredKey<>(gone, 5));
        StoredKey<?> received = StoredKey.streamCodec(receiver::byId, true).decode(clientOnly);
        assertTrue(received.isUnknown());
        assertEquals(GONE, received.typeId());
    }

    @Test
    void keyWithoutKindFails() {
        CompoundTag saved = new CompoundTag();
        saved.putString("text", "Hello");
        DataResult<StoredKey<?>> result = senderCodec.parse(NbtOps.INSTANCE, saved);
        assertTrue(result.isError());
    }

    @Test
    void receiverSkipsKindsItLacks() {
        RegistryFriendlyByteBuf buffer = buffer();
        StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> out = StoredKey.streamCodec(sender::byId, false);
        out.encode(buffer, new StoredKey<>(text, "before"));
        out.encode(buffer, new StoredKey<>(gone, 300_000));
        out.encode(buffer, UnknownResource.received(ResourceLocation.fromNamespaceAndPath("othermod", "chemical")));
        out.encode(buffer, new StoredKey<>(number, 7));

        StreamCodec<RegistryFriendlyByteBuf, StoredKey<?>> in = StoredKey.streamCodec(receiver::byId, false);
        assertEquals(new StoredKey<>(receiverText, "before"), in.decode(buffer));
        StoredKey<?> skipped = in.decode(buffer);
        assertTrue(skipped.isUnknown());
        assertEquals(GONE, skipped.typeId());
        StoredKey<?> unknown = in.decode(buffer);
        assertTrue(unknown.isUnknown());
        assertEquals(ResourceLocation.fromNamespaceAndPath("othermod", "chemical"), unknown.typeId());
        assertEquals(new StoredKey<>(receiverNumber, 7), in.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void payloadOfTheWrongLengthFailsDecoding() {
        ResourceTypeTable shortReader = new ResourceTypeTable();
        shortReader.register(NUMBER, Codec.INT, StreamCodec.of((buffer, value) -> {
        }, buffer -> 0), key -> key, AmountUnit.ITEMS);
        RegistryFriendlyByteBuf buffer = buffer();
        StoredKey.streamCodec(sender::byId, false).encode(buffer, new StoredKey<>(number, 7));
        assertThrows(DecoderException.class, () -> StoredKey.streamCodec(shortReader::byId, false).decode(buffer));
    }

    @Test
    void drawBaseKeepsTheKeyWhenNothingChanges() {
        StoredKey<String> lower = new StoredKey<>(text, "plain");
        assertSame(lower, lower.drawBase());
        assertEquals(new StoredKey<>(text, "mixed"), new StoredKey<>(text, "MiXed").drawBase());
        assertEquals(Optional.of("plain"), lower.as(text));
        assertEquals(Optional.empty(), lower.as(number));
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    private static byte[] bytes(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(out));
        return out.toByteArray();
    }
}
