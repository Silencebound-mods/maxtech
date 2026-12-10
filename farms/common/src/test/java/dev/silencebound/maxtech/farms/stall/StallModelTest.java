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
 * and agree with the stall's collision shapes ({@link StallLook}: a one pixel floor, a half gate, a beam from pixel
 * 13).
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
        assertInside(name, top, 0, 16, relief);
    }

    /** Every element within x 0 to 16, y 0 to {@code top} and z {@code zMin} to {@code zMax}, plus {@code relief}. */
    private static void assertInside(String name, double top, double zMin, double zMax, double relief)
            throws IOException {
        JsonArray elements = model(name).getAsJsonArray("elements");
        assertTrue(elements.size() > 0, name + " has elements");
        for (JsonElement element : elements) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            for (int axis = 0; axis < 3; axis++) {
                double max = axis == 1 ? top : axis == 2 ? zMax : 16;
                double min = axis == 2 ? zMin : 0;
                assertTrue(from[axis] >= min - relief && to[axis] <= max + relief,
                        name + " axis " + axis + ": " + from[axis] + ".." + to[axis]);
            }
        }
    }

    @Test
    void partsStayInsideTheirBlocks() throws IOException {
        assertInside("stall_lower", 16, 0);
        assertInside("stall_roof", 16, 0);
        assertInside("stall_back_lower", 16, 0);
        assertInside("stall_back_roof", 16, 0);
        for (String lamp : LAMPS) {
            assertInside("stall_lower_" + lamp, 16, RELIEF);
            assertInside("stall_row_controller_lamp_" + lamp, 16, RELIEF);
        }
        assertInside("stall", 32, -8, 24, RELIEF);
        for (String bigCell : new String[]{"front_mid_side0", "front_mid_side1", "mid_lower_side0", "mid_lower_side1",
                "mid_roof_side0", "mid_roof_side1", "back_mid_side0", "back_mid_side1"}) {
            assertInside("stall_" + bigCell, 16, 0);
        }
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
        assertEquals(StallLook.FLOOR, floorTop, "the floor is StallBlock's floor shape");
        double slabBottom = 16;
        for (JsonElement element : model("stall_roof").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            if (to[1] - from[1] > 1 && to[0] - from[0] == 16 && to[2] - from[2] == 16) {
                slabBottom = Math.min(slabBottom, from[1]);
                assertEquals(16, to[1], "the panel reaches the block's top");
            }
        }
        assertEquals(StallLook.ROOF_BOTTOM, slabBottom, "the panel starts at the upper shape's bottom");
    }

    @Test
    void feetStandOnTheBedding() throws IOException {
        boolean bedding = false;
        for (JsonElement element : model("stall_lower").getAsJsonArray("elements")) {
            JsonObject box = element.getAsJsonObject();
            double[] to = vector(box.getAsJsonArray("to"));
            if (to[1] == StallLook.FEET) {
                bedding = true;
                assertEquals("#hay", box.getAsJsonObject("faces").getAsJsonObject("up").get("texture").getAsString());
            }
        }
        assertTrue(bedding, "a hay box tops out at the animal's feet");
    }

    @Test
    void gateIsHalfHeightOnTheOpenSide() throws IOException {
        double gateTop = 0;
        for (JsonElement element : model("stall_lower").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            if (from[2] == 0 && to[1] > StallLook.WALL_TOP && to[0] - from[0] > StallLook.WALL) {
                gateTop = Math.max(gateTop, to[1]);
                assertTrue(to[2] <= StallLook.GATE_RAIL_DEPTH, "the gate is thin");
                assertEquals(16 - 2 * StallLook.WALL, to[0] - from[0], "the gate fills the gap between the posts");
            }
        }
        assertEquals(StallLook.GATE_TOP, gateTop, "the gate's rail tops out at the collision shape's top");
        assertTrue(gateTop <= 10, "half height: the animal's head shows over it");
    }

    @Test
    void postsAreSlimAndEndUnderTheRoofPanel() throws IOException {
        for (String name : new String[]{"stall_lower", "stall_roof", "stall_back_lower", "stall_back_roof"}) {
            for (JsonElement element : model(name).getAsJsonArray("elements")) {
                double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
                double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
                if (to[1] - from[1] > 8) {
                    assertEquals(StallLook.WALL, to[0] - from[0], name + " post width");
                    if (name.equals("stall_roof")) {
                        assertTrue(to[1] <= StallLook.ROOF_BOTTOM, "the post ends under the roof panel");
                    }
                }
            }
        }
    }

    @Test
    void roofPanelIsCasingWithAFrameRimOnTheAisleSide() throws IOException {
        boolean rim = false;
        for (JsonElement element : model("stall_roof").getAsJsonArray("elements")) {
            JsonObject box = element.getAsJsonObject();
            double[] from = vector(box.getAsJsonArray("from"));
            double[] to = vector(box.getAsJsonArray("to"));
            if (box.getAsJsonObject("faces").has("up") && to[0] - from[0] == 16 && to[2] - from[2] == 16) {
                for (Map.Entry<String, JsonElement> face : box.getAsJsonObject("faces").entrySet()) {
                    assertEquals("#casing", face.getValue().getAsJsonObject().get("texture").getAsString(),
                            "the panel's " + face.getKey());
                }
            } else if (from[2] == 0 && to[0] - from[0] == 16 && to[1] == StallLook.ROOF_BOTTOM) {
                rim = true;
                assertEquals(StallLook.RIM_DROP, to[1] - from[1]);
                assertEquals(StallLook.RIM_DEPTH, to[2]);
            }
        }
        assertTrue(rim, "a frame rim hangs on the aisle (north) side");
    }

    @Test
    void everyFaceStaysInsideItsSprite() throws IOException {
        for (String name : new String[]{"stall_lower", "stall_roof", "stall_back_lower", "stall_back_roof", "stall",
                "stall_row_controller"}) {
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
    void backBlockHasTheBackWallAndNoGate() throws IOException {
        boolean backWall = false;
        for (JsonElement element : model("stall_back_lower").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            backWall |= from[2] == 16 - StallLook.WALL && to[2] == 16 && to[0] - from[0] == 14
                    && to[1] == StallLook.WALL_TOP;
            assertTrue(from[2] > 0 || to[2] > StallLook.GATE_RAIL_DEPTH || to[1] <= StallLook.FLOOR + 1,
                    "no gate in the back block");
            assertTrue(to[1] <= 16, "inside the block");
        }
        assertTrue(backWall, "a half wall closes the back");
        double top = 0;
        for (JsonElement element : model("stall_back_lower").getAsJsonArray("elements")) {
            if (element.getAsJsonObject().getAsJsonObject("faces").has("up")
                    && vector(element.getAsJsonObject().getAsJsonArray("to"))[1] == StallLook.FEET) {
                top = StallLook.FEET;
            }
        }
        assertEquals(StallLook.FEET, top, "the bedding goes on under the back block too");
    }

    @Test
    void backRoofIsAPanelWithPostsAtTheBackOnly() throws IOException {
        boolean panel = false;
        for (JsonElement element : model("stall_back_roof").getAsJsonArray("elements")) {
            JsonObject box = element.getAsJsonObject();
            double[] from = vector(box.getAsJsonArray("from"));
            double[] to = vector(box.getAsJsonArray("to"));
            if (to[0] - from[0] == 16 && to[2] - from[2] == 16 && from[1] == StallLook.ROOF_BOTTOM) {
                panel = true;
            } else if (to[1] - from[1] > 8) {
                assertEquals(16, to[2], "a post stands at the back wall");
                assertTrue(to[1] <= StallLook.ROOF_BOTTOM, "and ends under the panel");
            }
        }
        assertTrue(panel, "the back block's roof panel");
    }

    @Test
    void itemHoldsTheWholeStallTwoLong() throws IOException {
        double minZ = 99;
        double maxZ = -99;
        boolean backWall = false;
        for (JsonElement element : model("stall").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            if (to[2] - from[2] > 0.5) {
                minZ = Math.min(minZ, from[2]);
                maxZ = Math.max(maxZ, to[2]);
            }
            backWall |= to[2] == 24 && from[2] == 23 && to[1] == StallLook.WALL_TOP;
        }
        assertEquals(StallSize.NORMAL.length() * 16, maxZ - minZ, "two blocks long, centred on the model's middle");
        assertTrue(backWall, "the item has the back wall");
    }

    @Test
    void theBigItemHoldsTheWholeStallTwoWideThreeLongAndThreeTall() throws IOException {
        double[] min = {99, 99, 99};
        double[] max = {-99, -99, -99};
        for (JsonElement element : model("big_stall").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            for (int axis = 0; axis < 3; axis++) {
                assertTrue(from[axis] >= -16 && to[axis] <= 32, "inside the model range");
                if (to[axis] - from[axis] > 0.5) {
                    min[axis] = Math.min(min[axis], from[axis]);
                    max[axis] = Math.max(max[axis], to[axis]);
                }
            }
        }
        assertEquals(StallSize.BIG.width() * 16, max[0] - min[0], "two blocks wide");
        assertEquals(StallSize.BIG.height() * 16, max[1] - min[1], "three blocks tall");
        assertEquals(StallSize.BIG.length() * 16, max[2] - min[2], "three blocks long");
    }

    @Test
    void aWideStallsColumnsHaveWallsAndPostsOnTheirOuterEdgesOnly() throws IOException {
        // Side 0 (the stall's own block, x 0 to 16 of the unturned stall) has its outer edge at x 16, side 1's is at 0.
        for (String name : new String[]{"stall_lower_side0", "stall_lower_side1"}) {
            boolean side0 = name.endsWith("side0");
            for (JsonElement element : model(name).getAsJsonArray("elements")) {
                double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
                double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
                if (to[1] > StallLook.WALL_TOP - 0.01 && to[1] <= StallLook.WALL_TOP + 0.01 && to[2] - from[2] > 2) {
                    // A half wall: at the outer edge only.
                    assertTrue(side0 ? from[0] >= 15 - 1e-6 : to[0] <= 1 + 1e-6, name + " wall at " + from[0]);
                }
            }
        }
        // The gate runs on across the seam: its inner end is the block's edge.
        boolean reachesSeam = false;
        for (JsonElement element : model("stall_lower_side0").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            reachesSeam |= from[0] == 0 && to[1] == StallLook.GATE_TOP && from[2] == 0;
        }
        assertTrue(reachesSeam, "the rail of side 0 reaches the seam");
    }

    @Test
    void theBigStallsMiddleBlockAtMidHeightIsOpenAir() throws IOException {
        // The block between the floor and the roof, between the front and the back, has no part: the animal's room.
        assertFalse(model("stall_mid_mid").has("elements"), "nothing in the open middle");
        // The block between the front and the back at the floor has the half walls and no posts.
        for (JsonElement element : model("stall_mid_lower_side0").getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            assertFalse(to[1] > 8.01 && to[2] - from[2] < 15.99, "no post in the middle: " + from[2] + ".." + to[2]);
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
            floor |= from[1] == 0 && to[1] == StallLook.FLOOR;
            roofSlab |= from[1] == 16 + StallLook.ROOF_BOTTOM && to[1] == 32 && to[0] - from[0] == 16;
        }
        assertTrue(floor, "the lower half's floor is in the item");
        assertTrue(roofSlab, "the roof half's panel is 16 pixels higher");
        double guiScale = item.getAsJsonObject("display").getAsJsonObject("gui").getAsJsonArray("scale").get(0)
                .getAsDouble();
        assertTrue(guiScale < 0.5, "the gui slot shows both blocks");
    }

    @Test
    void nothingIsTranslucentAndLampsGlow() throws IOException {
        for (String name : new String[]{"stall", "stall_lower", "stall_roof", "stall_back_lower", "stall_back_roof",
                "stall_row_controller"}) {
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
