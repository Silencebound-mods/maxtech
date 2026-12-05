package dev.silencebound.maxtech.farms.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The experiment option's JSON with and without the medium and specimen fields, and what a specimen need takes. */
class ExperimentOptionTest {
    private static ExperimentOption parse(String json) {
        return ExperimentOption.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static ExperimentOption roundTrip(ExperimentOption option) {
        JsonElement json = ExperimentOption.CODEC.codec().encodeStart(JsonOps.INSTANCE, option).getOrThrow();
        return ExperimentOption.CODEC.codec().parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    @Test
    void oldJsonStaysValid() {
        ExperimentOption option = parse(
                "{\"inputs\": [{\"item\": \"#c:ingots/iron\", \"count\": 16}], \"ticks\": 1200, \"mu\": 20000}");
        assertEquals(1200, option.ticks());
        assertEquals(20_000L, option.mu());
        assertEquals(0L, option.medium(), "no medium when left out");
        assertEquals(Optional.empty(), option.specimen(), "no specimen when left out");
        assertEquals(option, roundTrip(option));
        assertFalse(ExperimentOption.CODEC.codec().encodeStart(JsonOps.INSTANCE, option).getOrThrow().getAsJsonObject()
                .has("specimen"), "an option without a specimen writes none");
    }

    @Test
    void specimenAndMediumAreRead() {
        ExperimentOption option = parse("{\"inputs\": [{\"item\": \"minecraft:iron_ingot\"}], \"ticks\": 40,"
                + " \"medium\": 2000, \"specimen\": {\"class\": 2, \"generation\": 3}}");
        assertEquals(2000L, option.medium());
        assertEquals(Optional.of(new ExperimentOption.SpecimenNeed(2, 3)), option.specimen());
        assertEquals(option, roundTrip(option));
        assertEquals(new ExperimentOption.SpecimenNeed(0, 1),
                parse("{\"inputs\": [{\"item\": \"minecraft:iron_ingot\"}], \"ticks\": 40, \"specimen\": {}}")
                        .specimen().orElseThrow(),
                "any class, any generation");
    }

    @Test
    void badValuesAreRefused() {
        String inputs = "{\"inputs\": [{\"item\": \"minecraft:iron_ingot\"}], \"ticks\": 40, ";
        for (String bad : List.of("\"medium\": -1}", "\"specimen\": {\"class\": 6}}",
                "\"specimen\": {\"generation\": 0}}")) {
            assertTrue(ExperimentOption.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(inputs + bad))
                    .error().isPresent(), bad);
        }
    }

    @Test
    void specimenNeedChecksClassExactlyAndGenerationAtLeast() {
        ExperimentOption.SpecimenNeed need = new ExperimentOption.SpecimenNeed(2, 3);
        Specimen third = new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace("zombie"), 3, 1, 1, 1,
                Set.of());
        assertTrue(need.fits(third, DangerClass.II));
        assertFalse(need.fits(third, DangerClass.III), "class III is not class II");
        assertFalse(need.fits(third, null), "no class");
        Specimen second = new Specimen(SpecimenKind.MOB, ResourceLocation.withDefaultNamespace("zombie"), 2, 1, 1, 1,
                Set.of());
        assertFalse(need.fits(second, DangerClass.II), "generation 2 is below 3");
        assertTrue(new ExperimentOption.SpecimenNeed(0, 1).fits(second, null), "any specimen");
    }
}
