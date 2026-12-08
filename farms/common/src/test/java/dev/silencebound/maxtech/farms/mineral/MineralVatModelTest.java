package dev.silencebound.maxtech.farms.mineral;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The generated vat model keeps its opaque casing out of the translucent layer: the selection outline is drawn before
 * translucent terrain and writes depth, so a translucent casing showed the background along a targeted vat's edges.
 */
class MineralVatModelTest {
    @Test
    void onlyGlassAndGelAreTranslucent() throws IOException {
        JsonObject model;
        try (InputStream in = MineralVatModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/models/block/mineral_vat.json")) {
            assertNotNull(in, "generated mineral_vat model");
            model = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        assertEquals("neoforge:composite", model.get("loader").getAsString());
        for (Map.Entry<String, JsonElement> child : model.getAsJsonObject("children").entrySet()) {
            JsonObject part = child.getValue().getAsJsonObject();
            boolean clear = part.getAsJsonObject("textures").keySet().stream()
                    .allMatch(key -> key.equals("glass") || key.equals("gel"));
            assertEquals(clear ? "minecraft:translucent" : "minecraft:solid", part.get("render_type").getAsString(),
                    child.getKey());
        }
    }
}
