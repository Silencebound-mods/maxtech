package dev.silencebound.maxtech.farms.breeding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The Gene Bridge's generated model: opaque casing, a glass part in the translucent layer and the helix in the cutout
 * layer, whose rows are those of the block's height (so a taller bridge continues it in phase); and the helix texture
 * is an animated strip of square frames.
 */
class GeneBridgeModelTest {
    private static JsonObject model() throws IOException {
        return model("gene_bridge");
    }

    private static JsonObject model(String name) throws IOException {
        try (InputStream in = GeneBridgeModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/models/block/" + name + ".json")) {
            assertNotNull(in, "generated gene_bridge model");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void layersByPart() throws IOException {
        JsonObject children = model().getAsJsonObject("children");
        assertEquals("minecraft:solid", children.getAsJsonObject("casing").get("render_type").getAsString());
        assertEquals("minecraft:translucent", children.getAsJsonObject("glass").get("render_type").getAsString());
        assertEquals("minecraft:cutout", children.getAsJsonObject("helix").get("render_type").getAsString());
    }

    @Test
    void helixRowsFollowTheBlockHeight() throws IOException {
        JsonObject helix = model().getAsJsonObject("children").getAsJsonObject("helix");
        for (JsonElement element : helix.getAsJsonArray("elements")) {
            JsonObject box = element.getAsJsonObject();
            float from = box.getAsJsonArray("from").get(1).getAsFloat();
            float to = box.getAsJsonArray("to").get(1).getAsFloat();
            for (Map.Entry<String, JsonElement> face : box.getAsJsonObject("faces").entrySet()) {
                // Without an explicit uv the face takes the default one, whose rows are the block's height too.
                JsonArray uv = face.getValue().getAsJsonObject().getAsJsonArray("uv");
                if (uv != null) {
                    assertEquals(16 - to, uv.get(1).getAsFloat(), 0.001, face.getKey());
                    assertEquals(16 - from, uv.get(3).getAsFloat(), 0.001, face.getKey());
                }
                assertTrue(from >= 0 && to <= 16 && from < to, face.getKey());
            }
        }
    }

    /** The helix of a cell's lower half ends at the block's top and the upper half's starts at its bottom. */
    @Test
    void cellHalvesContinueTheHelix() throws IOException {
        for (JsonElement element : model("gene_bridge_lower").getAsJsonObject("children").getAsJsonObject("helix")
                .getAsJsonArray("elements")) {
            assertEquals(16, element.getAsJsonObject().getAsJsonArray("to").get(1).getAsFloat(), 0.001);
        }
        for (JsonElement element : model("gene_bridge_top").getAsJsonObject("children").getAsJsonObject("helix")
                .getAsJsonArray("elements")) {
            assertEquals(0, element.getAsJsonObject().getAsJsonArray("from").get(1).getAsFloat(), 0.001);
        }
    }

    @Test
    void helixTextureIsAnimatedSquareFrames() throws IOException {
        BufferedImage image;
        try (InputStream in = GeneBridgeModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/textures/block/gene_bridge_helix.png")) {
            assertNotNull(in, "helix texture");
            image = ImageIO.read(in);
        }
        assertEquals(16, image.getWidth());
        assertTrue(image.getHeight() > 16 && image.getHeight() % 16 == 0, "a strip of 16 px frames");
        try (InputStream in = GeneBridgeModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/textures/block/gene_bridge_helix.png.mcmeta")) {
            assertNotNull(in, "helix animation");
            JsonObject meta = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            assertTrue(meta.getAsJsonObject("animation").get("frametime").getAsInt() >= 1);
        }
    }
}
