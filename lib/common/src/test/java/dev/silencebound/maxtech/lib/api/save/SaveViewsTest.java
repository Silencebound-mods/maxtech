package dev.silencebound.maxtech.lib.api.save;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class SaveViewsTest {
    private static final HolderLookup.Provider LOOKUP = HolderLookup.Provider.create(Stream.empty());

    private static SaveInput roundTrip(TagValueOutput written) {
        CompoundTag tag = written.buildResult();
        return SaveViews.input(TagValueInput.create(ProblemReporter.DISCARDING, LOOKUP, tag));
    }

    @Test
    void everyValueKindRoundTrips() {
        TagValueOutput tag = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, LOOKUP);
        SaveOutput out = SaveViews.output(tag);
        assertTrue(out.isEmpty());
        out.putBoolean("bool", true);
        out.putByte("byte", (byte) 3);
        out.putShort("short", (short) 300);
        out.putInt("int", 70_000);
        out.putLong("long", 5_000_000_000L);
        out.putFloat("float", 1.5F);
        out.putDouble("double", 2.25);
        out.putString("string", "text");
        out.putIntArray("ints", new int[]{1, 2, 3});
        out.store("codec", Codec.STRING, "coded");
        out.storeNullable("none", Codec.STRING, null);
        out.putInt("gone", 1);
        out.discard("gone");
        assertFalse(out.isEmpty());

        SaveInput in = roundTrip(tag);
        assertTrue(in.getBooleanOr("bool", false));
        assertEquals(3, in.getByteOr("byte", (byte) 0));
        assertEquals(300, in.getShortOr("short", (short) 0));
        assertEquals(Optional.of(70_000), in.getInt("int"));
        assertEquals(70_000, in.getIntOr("int", 0));
        assertEquals(Optional.of(5_000_000_000L), in.getLong("long"));
        assertEquals(5_000_000_000L, in.getLongOr("long", 0));
        assertEquals(1.5F, in.getFloatOr("float", 0));
        assertEquals(2.25, in.getDoubleOr("double", 0));
        assertEquals(Optional.of("text"), in.getString("string"));
        assertArrayEquals(new int[]{1, 2, 3}, in.getIntArray("ints").orElseThrow());
        assertEquals(Optional.of("coded"), in.read("codec", Codec.STRING));
        assertEquals(Set.of("bool", "byte", "short", "int", "long", "float", "double", "string", "ints", "codec"),
                in.keySet());
    }

    @Test
    void missingValuesReadAsDefaults() {
        SaveInput in = roundTrip(TagValueOutput.createWithContext(ProblemReporter.DISCARDING, LOOKUP));
        assertEquals(7, in.getIntOr("missing", 7));
        assertEquals("x", in.getStringOr("missing", "x"));
        assertTrue(in.getInt("missing").isEmpty());
        assertTrue(in.child("missing").isEmpty());
        assertTrue(in.childOrEmpty("missing").keySet().isEmpty());
        assertTrue(in.childrenListOrEmpty("missing").isEmpty());
        assertTrue(in.listOrEmpty("missing", Codec.INT).isEmpty());
    }

    @Test
    void childrenAndListsRoundTrip() {
        TagValueOutput tag = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, LOOKUP);
        SaveOutput out = SaveViews.output(tag);
        out.child("child").putInt("a", 1);
        SaveOutput.ChildList children = out.childrenList("children");
        children.addChild().putString("name", "first");
        children.addChild().putString("name", "second");
        children.addChild().putString("name", "dropped");
        children.discardLast();
        SaveOutput.TypedList<Integer> numbers = out.list("numbers", Codec.INT);
        numbers.add(4);
        numbers.add(5);

        SaveInput in = roundTrip(tag);
        assertEquals(1, in.child("child").orElseThrow().getIntOr("a", 0));
        List<String> names = in.childrenList("children").orElseThrow().stream().map(c -> c.getStringOr("name", "?"))
                .toList();
        assertEquals(List.of("first", "second"), names);
        int count = 0;
        for (SaveInput child : in.childrenListOrEmpty("children")) {
            assertFalse(child.getStringOr("name", "").isEmpty());
            count++;
        }
        assertEquals(2, count);
        assertEquals(List.of(4, 5), in.list("numbers", Codec.INT).orElseThrow().stream().toList());
    }

    @Test
    void unwrapGivesTheGameViewBack() {
        ValueInput raw = TagValueInput.create(ProblemReporter.DISCARDING, LOOKUP, new CompoundTag());
        assertSame(raw, SaveViews.unwrap(SaveViews.input(raw)));
        TagValueOutput output = TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
        assertSame(output, SaveViews.unwrap(SaveViews.output(output)));
        assertThrows(IllegalArgumentException.class, () -> SaveViews.unwrap(foreignInput()));
    }

    /** A SaveInput Lib did not make. */
    private static SaveInput foreignInput() {
        return (SaveInput) Proxy.newProxyInstance(SaveInput.class.getClassLoader(), new Class<?>[]{SaveInput.class},
                (proxy, method, args) -> null);
    }
}
