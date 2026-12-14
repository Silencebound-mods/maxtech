package dev.silencebound.maxtech.farms.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every metal item (an ingot, a nugget or a raw ore) is drawn as its form's vanilla texture with its own tint, and none
 * keeps a texture of its own, so a metal added without a {@link MetalLooks} entry fails here.
 */
class MetalModelsTest {
    // Tests run in build/test-work (maxtech.java).
    private static final Path ROOT = Path.of("").toAbsolutePath().resolve("../../src").normalize();
    private static final Path MODELS = ROOT.resolve("generated/resources/assets/maxtech_farms/models/item");
    private static final Path TEXTURES = ROOT.resolve("main/resources/assets/maxtech_farms/textures/item");

    @Test
    void everyMetalIsATintedVanillaTexture() throws IOException {
        Map<String, MetalLooks.Look> looks = new HashMap<>();
        for (MetalLooks.Look look : MetalLooks.ALL) {
            looks.put(look.item(), look);
        }
        List<String> metals;
        try (Stream<Path> files = Files.list(MODELS)) {
            metals = files.map(file -> file.getFileName().toString().replace(".json", ""))
                    .filter(name -> name.endsWith("_ingot") || name.endsWith("_nugget") || name.startsWith("raw_"))
                    .toList();
        }
        assertEquals(looks.size(), metals.size(), "metal item models " + metals + " vs looks " + looks.keySet());
        for (String metal : metals) {
            MetalLooks.Look look = looks.get(metal);
            assertTrue(look != null, metal + " has no MetalLooks entry");
            JsonObject model = JsonParser.parseString(Files.readString(MODELS.resolve(metal + ".json")))
                    .getAsJsonObject();
            assertEquals(look.form().texture().toString(),
                    model.getAsJsonObject("textures").get("layer0").getAsString(), metal + " layer0");
            String colour = model.getAsJsonObject("neoforge_data").getAsJsonObject("layers").getAsJsonObject("0")
                    .get("color").getAsString();
            assertEquals(String.format(Locale.ROOT, "ff%06x", look.rgb()), colour, metal + " tint");
            assertFalse(Files.exists(TEXTURES.resolve(metal + ".png")), metal + " still has a texture of its own");
        }
    }
}
