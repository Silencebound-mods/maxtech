package dev.silencebound.maxtech.farms.stall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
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
 * The generated stall models (FM6 item 3b) stay inside their blocks, keep every face inside its sprite (a box in the
 * item's upper block takes its UVs as if it stood in the first), keep the casing solid and the lamp strips emissive,
 * and agree with the stall's collision shapes (a three pixel floor, a roof from pixel 13).
 */
class StallModelTest {
    /** The lamp strips and the controller's feed band stand out by a quarter pixel. */
    private static final double RELIEF = 0.25;
    private static final String[] LAMPS = {"run", "idle", "full"};

    private static JsonObject model(String name) throws IOException {
        try (InputStream in = StallModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/models/block/" + name + ".json")) {
            assertNotNull(in, "generated model " + name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static double[] vector(JsonArray array) {
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }

    private static void assertInside(String name, double top, double relief) throws IOException {
        JsonArray elements = model(name).getAsJsonArray("elements");
        assertTrue(elements.size() > 0, name + " has elements");
        for (JsonElement element : elements) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            for (int axis = 0; axis < 3; axis++) {
                double max = axis == 1 ? top : 16;
                assertTrue(from[axis] >= -relief && to[axis] <= max + relief,
                        name + " axis " + axis + ": " + from[axis] + ".." + to[axis]);
            }
        }
    }

    @Test
    void partsStayInsideTheirBlocks() throws IOException {
        assertInside("stall_lower", 16, 0);
        assertInside("stall_roof", 16, 0);
        for (String lamp : LAMPS) {
            assertInside("stall_lower_" + lamp, 16, RELIEF);
            assertInside("stall_row_controller_lamp_" + lamp, 16, RELIEF);
        }
        assertInside("stall", 32, RELIEF);
        assertInside("stall_row_controller", 16, RELIEF);
    }

    @Test
    void floorAndRoofMatchTheCollisionShapes() throws IOException {
        double floorTop = 0;
        for (JsonElement element : model("stall_lower").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            if (from[1] == 0) {
                floorTop = to[1];
                assertEquals(16, to[0] - from[0], "the floor spans the block");
            }
        }
        assertEquals(3, floorTop, "the floor is the three pixels of StallBlock's floor shape");
        double slabBottom = 16;
        for (JsonElement element : model("stall_roof").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            if (to[1] - from[1] > 1 && to[0] - from[0] == 16) {
                slabBottom = Math.min(slabBottom, from[1]);
            }
        }
        assertEquals(13, slabBottom, "the roof slab starts at the roof shape's 13");
    }

    @Test
    void everyFaceStaysInsideItsSprite() throws IOException {
        for (String name : new String[]{"stall_lower", "stall_roof", "stall", "stall_row_controller"}) {
            for (JsonElement element : model(name).getAsJsonArray("elements")) {
                JsonObject box = element.getAsJsonObject();
                double[] from = vector(box.getAsJsonArray("from"));
                double[] to = vector(box.getAsJsonArray("to"));
                for (Map.Entry<String, JsonElement> face : box.getAsJsonObject("faces").entrySet()) {
                    JsonArray uv = face.getValue().getAsJsonObject().getAsJsonArray("uv");
                    if (uv == null) {
                        // A uv equal to the one from the position is left out: then the block's own axes decide.
                        int normal = switch (face.getKey()) {
                            case "east", "west" -> 0;
                            case "up", "down" -> 1;
                            default -> 2;
                        };
                        for (int axis = 0; axis < 3; axis++) {
                            assertTrue(axis == normal || (from[axis] >= -RELIEF && to[axis] <= 16 + RELIEF),
                                    name + " " + face.getKey() + " needs its own uv");
                        }
                        continue;
                    }
                    for (JsonElement value : uv) {
                        assertTrue(value.getAsDouble() >= 0 && value.getAsDouble() <= 16,
                                name + " " + face.getKey() + " uv " + uv);
                    }
                }
            }
        }
    }

    @Test
    void itemHoldsBothHalves() throws IOException {
        JsonObject item = model("stall");
        boolean roofSlab = false;
        boolean floor = false;
        for (JsonElement element : item.getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            floor |= from[1] == 0 && to[1] == 3;
            roofSlab |= from[1] == 29 && to[1] == 31 && to[0] - from[0] == 16;
        }
        assertTrue(floor, "the lower half's floor is in the item");
        assertTrue(roofSlab, "the roof half's slab is 16 pixels higher");
        double guiScale = item.getAsJsonObject("display").getAsJsonObject("gui").getAsJsonArray("scale").get(0)
                .getAsDouble();
        assertTrue(guiScale < 0.5, "the gui slot shows both blocks");
    }

    @Test
    void nothingIsTranslucentAndLampsGlow() throws IOException {
        for (String name : new String[]{"stall", "stall_lower", "stall_roof", "stall_row_controller"}) {
            assertFalse(model(name).has("render_type"), name + " stays in the default solid layer");
        }
        for (String lamp : LAMPS) {
            for (String name : new String[]{"stall_row_controller_lamp_" + lamp}) {
                for (JsonElement element : model(name).getAsJsonArray("elements")) {
                    assertGlows(name, element);
                }
            }
            JsonArray elements = model("stall_lower_" + lamp).getAsJsonArray("elements");
            JsonObject last = elements.get(elements.size() - 1).getAsJsonObject();
            assertGlows("stall_lower_" + lamp, last);
            assertTrue(last.getAsJsonArray("from").get(2).getAsDouble() < 0, "the lamp strip is on the open side");
        }
        JsonArray roof = model("stall_roof").getAsJsonArray("elements");
        assertGlows("stall_roof", roof.get(roof.size() - 1));
    }

    private static void assertGlows(String name, JsonElement element) {
        JsonObject glow = element.getAsJsonObject().getAsJsonObject("neoforge_data");
        assertNotNull(glow, name + " is emissive");
        assertTrue(glow.get("block_light").getAsInt() > 0, name);
    }

    @Test
    void textureFilesExist() throws IOException {
        for (String name : new String[]{"stall", "stall_lower_run", "stall_roof", "stall_row_controller",
                "stall_row_controller_lamp_idle"}) {
            for (Map.Entry<String, JsonElement> texture : model(name).getAsJsonObject("textures").entrySet()) {
                String id = texture.getValue().getAsString();
                if (id.startsWith("maxtech_farms:")) {
                    String path = "/assets/maxtech_farms/textures/" + id.substring("maxtech_farms:".length()) + ".png";
                    assertNotNull(StallModelTest.class.getResource(path), name + " texture " + id);
                }
            }
        }
    }
}
