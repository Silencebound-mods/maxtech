package dev.silencebound.maxtech.farms.specimen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;

/** The specimen component's codecs round-trip, a fresh sample saves lean, and values stay within their bounds. */
class SpecimenTest {
    private static final ResourceLocation ZOMBIE = ResourceLocation.withDefaultNamespace("zombie");
    private static final Specimen BRED = new Specimen(SpecimenKind.MOB, ZOMBIE, 7, 10, 3, 1,
            EnumSet.of(SpecimenTrait.HARDY, SpecimenTrait.LUCKY));
    /** A sample whose hitbox the sampler recorded (sizes exact in binary, so the JSON compares equal). */
    private static final Specimen SIZED = Specimen.fresh(SpecimenKind.MOB, ZOMBIE).withSize(0.5F, 0.75F);

    @Test
    void codecRoundTrips() {
        for (Specimen specimen : List.of(Specimen.fresh(SpecimenKind.MOB, ZOMBIE), BRED, SIZED)) {
            JsonElement json = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, specimen).getOrThrow();
            assertEquals(specimen, Specimen.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        }
    }

    @Test
    void streamCodecRoundTrips() {
        for (Specimen specimen : List.of(Specimen.fresh(SpecimenKind.MOB, ZOMBIE), BRED, SIZED)) {
            ByteBuf buf = Unpooled.buffer();
            Specimen.STREAM_CODEC.encode(buf, specimen);
            assertEquals(specimen, Specimen.STREAM_CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        }
    }

    @Test
    void freshSampleIsStabilityOneWithoutTraits() {
        Specimen fresh = Specimen.fresh(SpecimenKind.MOB, ZOMBIE);
        assertEquals(new Specimen(SpecimenKind.MOB, ZOMBIE, 1, 1, 1, 1, Set.of()), fresh);
        JsonElement json = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, fresh).getOrThrow();
        assertEquals(JsonParser.parseString("{\"kind\":\"mob\",\"target\":\"minecraft:zombie\"}"), json);
    }

    @Test
    void traitOrderDoesNotMatter() {
        Specimen other = new Specimen(SpecimenKind.MOB, ZOMBIE, 7, 10, 3, 1,
                Set.of(SpecimenTrait.LUCKY, SpecimenTrait.HARDY));
        assertEquals(BRED, other);
        assertEquals(BRED.hashCode(), other.hashCode());
    }

    @Test
    void constructorRejectsValuesOutOfBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 0, 1, 1, 1, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 11, 1, 1, 1, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 1, 11, 1, 1, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 1, 1, 0, 1, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 1, 1, 1, 11, Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new Specimen(SpecimenKind.MOB, ZOMBIE, 1, 1, 1, 1, EnumSet.allOf(SpecimenTrait.class)));
        new Specimen(SpecimenKind.MOB, ZOMBIE, 10, 10, 10, 10, EnumSet.of(SpecimenTrait.FRUGAL, SpecimenTrait.HARDY));
    }

    @Test
    void codecReportsValuesOutOfBoundsAsErrors() {
        for (String bad : List.of("{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"growth\":11}",
                "{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"stability\":0}",
                "{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"traits\":[\"lucky\",\"frugal\",\"hardy\"]}",
                "{\"kind\":\"plant\",\"target\":\"minecraft:zombie\"}")) {
            assertTrue(Specimen.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(bad)).isError(), bad);
        }
        assertFalse(Specimen.CODEC
                .parse(JsonOps.INSTANCE,
                        JsonParser.parseString(
                                "{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"traits\":[\"lucky\"]}"))
                .isError());
    }

    @Test
    void sizeSavesAndDefaultsToNone() {
        JsonElement json = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, SIZED).getOrThrow();
        assertEquals(JsonParser
                .parseString("{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"width\":0.5,\"height\":0.75}"), json);
        Specimen old = Specimen.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString("{\"kind\":\"mob\",\"target\":\"minecraft:zombie\"}"))
                .getOrThrow();
        assertEquals(0F, old.width());
        assertEquals(0F, old.height());
        assertFalse(old.hasSize());
        assertTrue(SIZED.hasSize());
        assertFalse(Specimen.fresh(SpecimenKind.MOB, ZOMBIE).withSize(0.3F, 0F).hasSize());
    }

    @Test
    void sizeRejectsNegativeNanAndInfinite() {
        Specimen fresh = Specimen.fresh(SpecimenKind.MOB, ZOMBIE);
        for (float bad : new float[]{-0.5F, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> fresh.withSize(bad, 1F), "width " + bad);
            assertThrows(IllegalArgumentException.class, () -> fresh.withSize(1F, bad), "height " + bad);
        }
        assertTrue(
                Specimen.CODEC
                        .parse(JsonOps.INSTANCE,
                                JsonParser
                                        .parseString("{\"kind\":\"mob\",\"target\":\"minecraft:zombie\",\"width\":-1}"))
                        .isError());
    }

    /**
     * A sheep specimen's wool colour survives the save and network codecs; one without a colour stays without, and a
     * save from before colours (no {@code colour} field) reads as none.
     */
    @Test
    void colourRoundTrips() {
        Specimen plain = Specimen.fresh(SpecimenKind.ANIMAL, ResourceLocation.withDefaultNamespace("sheep"));
        for (Specimen specimen : List.of(plain, plain.withColour(DyeColor.RED), plain.withColour(DyeColor.WHITE))) {
            JsonElement json = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, specimen).getOrThrow();
            assertEquals(specimen, Specimen.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            ByteBuf buf = Unpooled.buffer();
            Specimen.STREAM_CODEC.encode(buf, specimen);
            assertEquals(specimen, Specimen.STREAM_CODEC.decode(buf));
        }
        JsonElement red = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, plain.withColour(DyeColor.RED)).getOrThrow();
        assertEquals("red", red.getAsJsonObject().get("colour").getAsString());
        JsonElement none = Specimen.CODEC.encodeStart(JsonOps.INSTANCE, plain).getOrThrow();
        assertFalse(none.getAsJsonObject().has("colour"), "no field without a colour");
        String before = "{\"kind\":\"animal\",\"target\":\"minecraft:sheep\"}";
        Specimen old = Specimen.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(before)).getOrThrow();
        assertEquals(null, old.colour(), "an old save has no colour");
        assertEquals(DyeColor.BLUE, plain.withColour(DyeColor.BLUE).withSize(0.9F, 1.3F).colour(), "kept by withSize");
    }
}
