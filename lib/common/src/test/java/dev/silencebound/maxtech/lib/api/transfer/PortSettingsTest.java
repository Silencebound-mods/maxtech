package dev.silencebound.maxtech.lib.api.transfer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.TestResourceTypes;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PortSettingsTest {
    private static final Codec<PortSettings> CODEC = PortSettings.codec(TestResourceTypes::byId);

    private static PortSettings sample() {
        return PortSettings.EMPTY.withMode(TestResourceTypes.TEXT, Direction.UP, PortFaceMode.PUSH)
                .withFilter(TestResourceTypes.TEXT,
                        Optional.of(PortFilter.of(TestResourceTypes.TEXT, PortFilter.Mode.DENY, List.of("apple"),
                                List.of())))
                .withMode(TestResourceTypes.NUMBER, Direction.WEST, PortFaceMode.PULL)
                .withRate(TestResourceTypes.NUMBER, 250);
    }

    @Test
    void settingsArePerKind() {
        PortSettings settings = sample();
        assertEquals(PortFaceMode.PUSH, settings.mode(TestResourceTypes.TEXT, Direction.UP));
        assertEquals(PortFaceMode.OFF, settings.mode(TestResourceTypes.NUMBER, Direction.UP));
        assertEquals(PortFaceMode.PULL, settings.mode(TestResourceTypes.NUMBER, Direction.WEST));
        assertEquals(0, settings.rate(TestResourceTypes.TEXT));
        assertEquals(250, settings.rate(TestResourceTypes.NUMBER));
        assertFalse(settings.allows(TestResourceTypes.TEXT, "apple"));
        assertTrue(settings.allows(TestResourceTypes.TEXT, "pear"));
        assertTrue(settings.allows(TestResourceTypes.NUMBER, 1));
        assertEquals(List.<ResourceType<?>>of(TestResourceTypes.TEXT, TestResourceTypes.NUMBER), settings.kinds());
    }

    @Test
    void kindsBackAtTheirDefaultsAreDropped() {
        PortSettings settings = sample().withFaces(TestResourceTypes.NUMBER, PortFaces.NONE)
                .withRate(TestResourceTypes.NUMBER, 0);
        assertEquals(List.<ResourceType<?>>of(TestResourceTypes.TEXT), settings.kinds());
        assertEquals(PortSettings.EMPTY, settings.withFaces(TestResourceTypes.TEXT, PortFaces.NONE)
                .withFilter(TestResourceTypes.TEXT, Optional.empty()));
    }

    @Test
    void codecRoundTrips() {
        PortSettings settings = sample();
        Tag saved = CODEC.encodeStart(NbtOps.INSTANCE, settings).getOrThrow();
        assertEquals(settings, CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
        assertSame(PortSettings.EMPTY, CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
    }

    @Test
    void unknownKindsAreKeptAndSavedBack() {
        CompoundTag gone = new CompoundTag();
        gone.putString("kind", "test:gone");
        gone.putInt("faces", 5);
        gone.putString("anything", "kept as is");
        CompoundTag saved = (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, sample()).getOrThrow();
        Nbt.getListOrEmpty(saved, "kinds").add(gone);

        PortSettings loaded = CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(List.<Tag>of(gone), loaded.unknownTypes());
        assertEquals(saved, CODEC.encodeStart(NbtOps.INSTANCE, loaded).getOrThrow());
    }

    @Test
    void entriesThatDoNotLoadAreKeptUntilTheirKindIsSetAgain() {
        CompoundTag broken = new CompoundTag();
        broken.putString("kind", "test:number");
        broken.putString("faces", "not a number");
        CompoundTag badBits = new CompoundTag();
        badBits.putString("kind", "test:text");
        badBits.putInt("faces", 3 | (1 << 2) | (1 << 30)); // DOWN holds no mode, UP pushes
        ListTag kinds = new ListTag();
        kinds.add(broken);
        kinds.add(badBits);
        CompoundTag saved = new CompoundTag();
        saved.put("kinds", kinds);

        PortSettings loaded = CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(List.<Tag>of(broken), loaded.unknownTypes());
        assertEquals(1 << 2, loaded.faces(TestResourceTypes.TEXT));
        assertEquals(List.of(), loaded.withRate(TestResourceTypes.NUMBER, 10).unknownTypes());
    }

    @Test
    void aValidEntryDoesNotDropABrokenOneOfItsKind() {
        CompoundTag broken = new CompoundTag();
        broken.putString("kind", "test:text");
        broken.putString("faces", "not a number");
        CompoundTag valid = new CompoundTag();
        valid.putString("kind", "test:text");
        valid.putInt("faces", 1 << 2);
        ListTag kinds = new ListTag();
        kinds.add(broken);
        kinds.add(valid);
        CompoundTag saved = new CompoundTag();
        saved.put("kinds", kinds);

        PortSettings loaded = CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(1 << 2, loaded.faces(TestResourceTypes.TEXT));
        assertEquals(List.<Tag>of(broken), loaded.unknownTypes());
    }
}
