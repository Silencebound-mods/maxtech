package dev.silencebound.maxtech.farms.mineral;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.junit.jupiter.api.Test;

/** The mineral culture tables' format: outputs with counts, chances and stand-ins, and bad files left out. */
class MineralCulturesTest {
    private static final String EMBER = "maxtech_farms:ember_fungus";

    @Test
    void readsACulture() {
        MineralCulture culture = parse("{\"specimen\": \"" + EMBER + "\", \"medium\": \"enriched\", \"outputs\": ["
                + "{\"item\": \"maxtech_farms:raw_cinderite\", \"min\": 1, \"max\": 2,"
                + " \"stand_in_for\": \"c:ingots/cinderite\"},"
                + "{\"item\": \"maxtech_farms:nitrate_dust\", \"chance\": 0.1}]}");
        assertEquals(ResourceLocation.parse(EMBER), culture.specimen());
        assertEquals(MediumTier.ENRICHED, culture.medium());
        assertEquals(2, culture.outputs().size());
        MineralOutput main = culture.outputs().get(0);
        assertEquals(ResourceLocation.parse("maxtech_farms:raw_cinderite"), main.item());
        assertEquals(1, main.min());
        assertEquals(2, main.max());
        assertEquals(SuccessCurve.CERTAIN, main.chance());
        assertEquals(Optional.of(TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ingots/cinderite"))),
                main.standInFor());
        MineralOutput rare = culture.outputs().get(1);
        assertEquals(1, rare.min());
        assertEquals(1, rare.max());
        assertEquals(1000, rare.chance());
        assertEquals(Optional.empty(), rare.standInFor());
    }

    @Test
    void writesWhatItReads() {
        String text = "{\"specimen\":\"" + EMBER + "\",\"medium\":\"advanced\",\"outputs\":[{\"item\":"
                + "\"maxtech_farms:void_salt\",\"min\":1,\"max\":3,\"chance\":0.25,\"stand_in_for\":\"c:gems/void_salt\"}]}";
        MineralCulture culture = parse(text);
        MineralCulture again = MineralCultures
                .parse(MineralCulture.CODEC.encodeStart(JsonOps.INSTANCE, culture).getOrThrow()).getOrThrow();
        assertEquals(culture.specimen(), again.specimen());
        assertEquals(culture.medium(), again.medium());
        MineralOutput output = again.outputs().get(0);
        assertEquals(3, output.max());
        assertEquals(2500, output.chance());
    }

    @Test
    void refusesBadFiles() {
        String specimen = "{\"specimen\": \"" + EMBER + "\", ";
        for (String bad : new String[]{specimen + "\"medium\": \"deep\", \"outputs\": [{\"item\": \"a:b\"}]}",
                specimen + "\"medium\": \"basic\", \"outputs\": []}",
                specimen + "\"medium\": \"basic\", \"outputs\": [{\"item\": \"a:b\", \"min\": 3, \"max\": 2}]}",
                specimen + "\"medium\": \"basic\", \"outputs\": [{\"item\": \"a:b\", \"chance\": 1.5}]}",
                specimen + "\"medium\": \"basic\", \"outputs\": [{\"item\": \"a:b\", \"min\": 0}]}",
                "{\"medium\": \"basic\", \"outputs\": [{\"item\": \"a:b\"}]}"}) {
            assertTrue(MineralCultures.parse(JsonParser.parseString(bad)).error().isPresent(), bad);
        }
    }

    @Test
    void skipsBadFilesAndTheGreaterIdWins() {
        JsonElement first = JsonParser.parseString("{\"specimen\": \"" + EMBER
                + "\", \"medium\": \"basic\", \"outputs\": [{\"item\": \"minecraft:stone\"}]}");
        JsonElement second = JsonParser.parseString("{\"specimen\": \"" + EMBER
                + "\", \"medium\": \"enriched\", \"outputs\": [{\"item\": \"minecraft:dirt\"}]}");
        JsonElement broken = JsonParser.parseString("{\"specimen\": \"maxtech_farms:void_bloom\"}");
        Map<ResourceLocation, MineralCulture> parsed = MineralCultures.parseAll(Map.of(ResourceLocation.parse("a:one"),
                first, ResourceLocation.parse("b:two"), second, ResourceLocation.parse("c:broken"), broken));
        assertEquals(1, parsed.size());
        assertEquals(MediumTier.ENRICHED, Objects.requireNonNull(parsed.get(ResourceLocation.parse(EMBER))).medium());
        assertNull(parsed.get(ResourceLocation.parse("maxtech_farms:void_bloom")));
    }

    /** The greater namespace wins whatever the file names are, not the greater path. */
    @Test
    void theGreaterNamespaceWins() {
        JsonElement packA = JsonParser.parseString("{\"specimen\": \"" + EMBER
                + "\", \"medium\": \"basic\", \"outputs\": [{\"item\": \"minecraft:stone\"}]}");
        JsonElement packZ = JsonParser.parseString("{\"specimen\": \"" + EMBER
                + "\", \"medium\": \"enriched\", \"outputs\": [{\"item\": \"minecraft:dirt\"}]}");
        Map<ResourceLocation, MineralCulture> parsed = MineralCultures.parseAll(
                Map.of(ResourceLocation.parse("a_pack:zzz"), packA, ResourceLocation.parse("z_pack:aaa"), packZ));
        assertEquals(MediumTier.ENRICHED, Objects.requireNonNull(parsed.get(ResourceLocation.parse(EMBER))).medium());
    }

    /** Crystal tables go by tier, one per tier, and never count as a specimen's culture. */
    @Test
    void crystalTablesGoByTier() {
        String seed = "{\"specimen\": \"maxtech_farms:crystal_seed\", \"medium\": \"";
        Map<ResourceLocation, JsonElement> files = Map.of(ResourceLocation.parse("a:basic"),
                JsonParser.parseString(seed + "basic\", \"outputs\": [{\"item\": \"maxtech_farms:dull_crystal\"}]}"),
                ResourceLocation.parse("a:enriched"),
                JsonParser
                        .parseString(seed + "enriched\", \"outputs\": [{\"item\": \"maxtech_farms:clear_crystal\"}]}"),
                ResourceLocation.parse("b:enriched"),
                JsonParser.parseString(seed + "enriched\", \"outputs\": [{\"item\": \"minecraft:diamond\"}]}"));
        Map<MediumTier, MineralCulture> crystals = MineralCultures.parseCrystals(files);
        assertEquals(2, crystals.size());
        assertEquals(ResourceLocation.parse("maxtech_farms:dull_crystal"),
                Objects.requireNonNull(crystals.get(MediumTier.BASIC)).outputs().get(0).item());
        assertEquals(ResourceLocation.parse("minecraft:diamond"),
                Objects.requireNonNull(crystals.get(MediumTier.ENRICHED)).outputs().get(0).item());
        assertNull(crystals.get(MediumTier.ADVANCED));
        assertTrue(MineralCultures.parseAll(files).isEmpty());
    }

    private static MineralCulture parse(String text) {
        return MineralCultures.parse(JsonParser.parseString(text)).getOrThrow();
    }
}
