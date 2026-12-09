package dev.silencebound.maxtech.farms.rack;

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
 * The generated rack models stay inside the blocks' outlines (the boxes in {@link RackBoxes}, which the blocks' shapes
 * are made of), keep the casing in the solid layer (the selection outline is drawn before translucent terrain, as on
 * the mineral vat), and the lamp strips are emissive.
 */
class RackModelTest {
    private static final double[] CELL = {0, 0, 0, 16, 16, 16};

    private static JsonObject model(String name) throws IOException {
        try (InputStream in = RackModelTest.class
                .getResourceAsStream("/assets/maxtech_farms/models/block/" + name + ".json")) {
            assertNotNull(in, "generated model " + name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static double[] box(RackBoxes.Box box) {
        return new double[]{box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1()};
    }

    private static double[] vector(JsonArray array) {
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }

    /** Every element of {@code name} lies inside {@code bounds}, widened by {@code relief} pixels. */
    private static void assertInside(String name, double[] bounds, double relief) throws IOException {
        JsonArray elements = model(name).getAsJsonArray("elements");
        assertTrue(elements.size() > 0, name + " has elements");
        for (JsonElement element : elements) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            for (int axis = 0; axis < 3; axis++) {
                assertTrue(from[axis] >= bounds[axis] - relief && to[axis] <= bounds[axis + 3] + relief,
                        name + " axis " + axis + ": " + from[axis] + ".." + to[axis] + " outside " + bounds[axis] + ".."
                                + bounds[axis + 3]);
            }
        }
    }

    @Test
    void trayPartsStayInsideTheTray() throws IOException {
        double[] tray = box(RackBoxes.TRAY);
        assertInside("soil_tray_base", tray, 0);
        for (String side : new String[]{"north", "east", "south", "west"}) {
            assertInside("soil_tray_wall_" + side, tray, 0);
            assertInside("soil_tray_open_" + side, tray, 0);
        }
        for (String lamp : new String[]{"run", "idle", "full"}) {
            assertInside("soil_tray_lamp_" + lamp, tray, RackBoxes.LAMP_RELIEF);
        }
    }

    @Test
    void itemShowsTheWholeUnitScaledToFit() throws IOException {
        JsonObject item = model("soil_tray");
        assertInside("soil_tray", new double[]{0, 0, 0, 16, 32, 16}, RackBoxes.LAMP_RELIEF);
        boolean shelf = false;
        boolean upperLeg = false;
        for (JsonElement element : item.getAsJsonArray("elements")) {
            double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
            shelf |= from[1] == 16 + RackBoxes.SHELF.y0() && to[1] == 16 + RackBoxes.SHELF.y1();
            upperLeg |= from[1] == 16 + RackBoxes.LEG.y0() && to[1] == 16 + RackBoxes.LEG.y1();
        }
        assertTrue(shelf, "the upper half's shelf is in the item");
        assertTrue(upperLeg, "the upper half's legs are in the item");
        double guiScale = item.getAsJsonObject("display").getAsJsonObject("gui").getAsJsonArray("scale").get(0)
                .getAsDouble();
        assertTrue(guiScale < 0.5, "the gui slot shows both blocks");
    }

    @Test
    void itemFacesStayInsideTheirSprite() throws IOException {
        for (JsonElement element : model("soil_tray").getAsJsonArray("elements")) {
            if (vector(element.getAsJsonObject().getAsJsonArray("to"))[1] <= 16) {
                continue;
            }
            JsonObject faces = element.getAsJsonObject().getAsJsonObject("faces");
            for (String face : faces.keySet()) {
                JsonObject f = faces.getAsJsonObject(face);
                if (face.equals("up") || face.equals("down")) {
                    continue; // automatic UVs come from x and z, which stay inside the block
                }
                assertTrue(f.has("uv"), "upper side " + face + " has fixed UVs");
                for (JsonElement uv : f.getAsJsonArray("uv")) {
                    double value = uv.getAsDouble();
                    assertTrue(value >= 0 && value <= 16, "UV " + value + " of face " + face + " inside the sprite");
                }
            }
        }
    }

    @Test
    void legsStandInTheirCornerFromTheRimToTheShelf() throws IOException {
        double[][] corners = {{0, 0}, {14, 0}, {14, 14}, {0, 14}};
        String[] names = {"north_west", "north_east", "south_east", "south_west"};
        RackBoxes.Box leg = RackBoxes.LEG;
        for (int i = 0; i < 4; i++) {
            double x = corners[i][0];
            double z = corners[i][1];
            assertInside("soil_tray_foot_" + names[i], new double[]{x, RackBoxes.TRAY.y1(), z, x + 2, 16, z + 2}, 0);
            assertInside("soil_tray_leg_" + names[i], new double[]{x, leg.y0(), z, x + 2, leg.y1(), z + 2}, 0);
        }
        assertEquals(RackBoxes.SHELF.y0(), leg.y1(), "the leg carries the shelf");
        assertEquals(16, RackBoxes.SHELF.y1(), "the next unit stands on the shelf");
        assertInside("soil_tray_shelf", box(RackBoxes.SHELF), 0);
    }

    @Test
    void beamsAndLightStayOverTheAisleAndUnderTheShelf() throws IOException {
        RackBoxes.Box b = RackBoxes.BEAM_EAST;
        assertEquals(RackBoxes.SHELF.y0(), b.y0(), "beams at the shelf's height");
        assertInside("soil_tray_beam_east", box(b), 0);
        assertInside("soil_tray_beam_west", new double[]{-16, b.y0(), 0, 0, b.y1(), 16}, 0);
        assertInside("soil_tray_beam_south", new double[]{0, b.y0(), 16, 16, b.y1(), 32}, 0);
        assertInside("soil_tray_beam_north", new double[]{0, b.y0(), -16, 16, b.y1(), 0}, 0);
        assertInside("soil_tray_light", box(RackBoxes.LIGHT), 0);
        assertEquals(RackBoxes.SHELF.y0(), RackBoxes.LIGHT.y1(), "the light is under the shelf");
    }

    @Test
    void framePartsOutsideTheBlockKeepTheirUvsInTheTexture() throws IOException {
        for (String name : new String[]{"soil_tray_leg_north_west", "soil_tray_beam_east", "soil_tray_beam_west",
                "soil_tray_beam_north", "soil_tray_beam_south"}) {
            for (JsonElement element : model(name).getAsJsonArray("elements")) {
                double[] from = vector(element.getAsJsonObject().getAsJsonArray("from"));
                double[] to = vector(element.getAsJsonObject().getAsJsonArray("to"));
                for (Map.Entry<String, JsonElement> face : element.getAsJsonObject().getAsJsonObject("faces")
                        .entrySet()) {
                    JsonArray uv = face.getValue().getAsJsonObject().getAsJsonArray("uv");
                    if (uv == null) {
                        // The generator leaves out a uv equal to the one from the position: then the face's own two
                        // axes must lie inside the block.
                        int normal = switch (face.getKey()) {
                            case "east", "west" -> 0;
                            case "up", "down" -> 1;
                            default -> 2;
                        };
                        for (int axis = 0; axis < 3; axis++) {
                            assertTrue(axis == normal || (from[axis] >= 0 && to[axis] <= 16),
                                    name + " " + face.getKey() + " needs its own uv");
                        }
                        continue;
                    }
                    for (JsonElement value : uv) {
                        assertTrue(value.getAsDouble() >= 0 && value.getAsDouble() <= 16, name + " uv " + uv);
                    }
                }
            }
        }
    }

    @Test
    void catwalkAndLadderStayInsideTheirOutlines() throws IOException {
        assertInside("rack_catwalk_plate", box(RackBoxes.PLATE), 0);
        assertInside("rack_catwalk_rail_north", box(RackBoxes.RAIL), 0);
        assertInside("rack_catwalk_rail_south", new double[]{0, 3, 14, 16, 14, 16}, 0);
        assertInside("rack_catwalk_rail_east", new double[]{14, 3, 0, 16, 14, 16}, 0);
        assertInside("rack_catwalk_rail_west", new double[]{0, 3, 0, 2, 14, 16}, 0);
        assertInside("rack_ladder", box(RackBoxes.LADDER), 0);
        assertInside("rack_ladder", CELL, 0);
    }

    @Test
    void nothingIsTranslucentAndLampsGlow() throws IOException {
        for (String name : new String[]{"soil_tray", "soil_tray_base", "soil_tray_beam_east", "soil_tray_light",
                "soil_tray_shelf", "soil_rack_controller", "rack_catwalk", "rack_ladder"}) {
            assertFalse(model(name).has("render_type"), name + " stays in the default solid layer");
        }
        for (String name : new String[]{"soil_tray_lamp_run", "soil_tray_lamp_idle", "soil_tray_lamp_full",
                "soil_rack_controller_lamp_run", "soil_rack_controller_lamp_idle", "soil_rack_controller_lamp_full"}) {
            for (JsonElement element : model(name).getAsJsonArray("elements")) {
                JsonObject glow = element.getAsJsonObject().getAsJsonObject("neoforge_data");
                assertNotNull(glow, name + " lamp strip is emissive");
                assertTrue(glow.get("block_light").getAsInt() > 0, name);
            }
        }
    }

    @Test
    void textureFilesExist() throws IOException {
        for (String name : new String[]{"soil_tray", "soil_tray_light", "soil_rack_controller", "rack_catwalk",
                "rack_ladder", "soil_tray_lamp_run", "soil_tray_lamp_idle", "soil_tray_lamp_full"}) {
            for (Map.Entry<String, JsonElement> texture : model(name).getAsJsonObject("textures").entrySet()) {
                String id = texture.getValue().getAsString();
                if (id.startsWith("maxtech_farms:")) {
                    String path = "/assets/maxtech_farms/textures/" + id.substring("maxtech_farms:".length()) + ".png";
                    assertNotNull(RackModelTest.class.getResource(path), name + " texture " + id);
                }
            }
        }
    }

    @Test
    void growthFollowsTheCyclePhase() {
        // A 100 tick cycle whose rolls fall on multiples of 100: halfway through at tick 150, rolling at 200.
        assertEquals(0.5F, PlotGrowth.progress(PlotGrowth.GROWING, 100, 0, 150.0), 1e-4);
        assertEquals(1F, PlotGrowth.progress(PlotGrowth.GROWING, 100, 0, 100.0), 1e-4);
        assertEquals(0.01F, PlotGrowth.progress(PlotGrowth.GROWING, 100, 0, 101.0), 1e-4);
        assertEquals(0.99F, PlotGrowth.progress(PlotGrowth.GROWING, 100, 0, 199.0), 1e-4);
        assertEquals(1F, PlotGrowth.progress(PlotGrowth.FULL, 0, -1, 5.0));
        assertEquals(0F, PlotGrowth.progress(PlotGrowth.YOUNG, 100, 0, 150.0));
        assertEquals(0F, PlotGrowth.progress(PlotGrowth.GROWING, 100, -1, 150.0));
    }
}
