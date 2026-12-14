package dev.silencebound.maxtech.farms.booster;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.Test;

class ClimateNoteTest {
    private static TagKey<Biome> tag(String id) {
        return TagKey.create(Registries.BIOME, ResourceLocation.parse(id));
    }

    @Test
    void noCardShowsNothing() {
        assertEquals(ClimateNote.NONE, ClimateNote.of(null));
        assertEquals("", ClimateNote.NONE.translationKey());
    }

    @Test
    void everyBandTagHasItsOwnLine() {
        for (String id : ClimateCardItem.BANDS.keySet()) {
            ClimateNote note = ClimateNote.of(tag(id));
            assertEquals(id, note.tag(), id + " has a line");
        }
    }

    @Test
    void aModsTagShowsTheGenericLine() {
        assertEquals(ClimateNote.OTHER, ClimateNote.of(tag("othermod:is_strange")));
        assertEquals(ClimateNote.DESERT, ClimateNote.of(tag("c:is_desert")));
    }
}
