package dev.silencebound.maxtech.farms.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ore a mineral vat shows, as {@link MineralVatRenderer} places it ({@link MineralVatRenderer#placeOre}), against
 * the vat's model (its composite children's elements together): each bed's real ore model, read from the generated
 * resources. The specimen on it is a cross model (no face lies on an axis plane) and the crystal an item model; neither
 * can be read here.
 */
class MineralVatRendererTest {
    private static final List<String> ORES = List.of("phosphorite_ore", "cinderite_ore", "void_salt_ore");

    @Test
    void oreDoesNotFightTheVat(@TempDir Path flattened) throws IOException {
        Path resources = TestAtlas.generated();
        List<Faces.Face> vat = vatFaces(resources, flattened);
        assertFalse(vat.isEmpty(), "the vat has no faces");
        for (String ore : ORES) {
            ModelFaces.Model read = ModelFaces.read(resources, "maxtech_farms:block/" + ore);
            assertFalse(read.faces().isEmpty(), ore + " has no faces");
            PoseStack pose = new PoseStack();
            MineralVatRenderer.placeOre(pose);
            TestAtlas.assertNoOverlapsBetween("mineral vat with " + ore,
                    TestAtlas.posed(read.faces(), pose.last(), ore), vat);
        }
    }

    /** The vat's composite model as one plain model in {@code flattened}, its children's textures filled in. */
    private static List<Faces.Face> vatFaces(Path resources, Path flattened) throws IOException {
        Path file = resources.resolve("assets/maxtech_farms/models/block/mineral_vat.json");
        JsonObject vat = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        JsonArray elements = new JsonArray();
        for (Map.Entry<String, JsonElement> child : vat.getAsJsonObject("children").entrySet()) {
            JsonObject part = child.getValue().getAsJsonObject();
            JsonObject textures = part.getAsJsonObject("textures");
            for (JsonElement element : part.getAsJsonArray("elements")) {
                JsonObject copy = element.getAsJsonObject().deepCopy();
                for (Map.Entry<String, JsonElement> face : copy.getAsJsonObject("faces").entrySet()) {
                    JsonObject faceJson = face.getValue().getAsJsonObject();
                    String texture = faceJson.get("texture").getAsString();
                    if (texture.startsWith("#") && textures.has(texture.substring(1))) {
                        faceJson.addProperty("texture", textures.get(texture.substring(1)).getAsString());
                    }
                }
                elements.add(copy);
            }
        }
        JsonObject plain = new JsonObject();
        plain.add("elements", elements);
        Path out = flattened.resolve("assets/maxtech_farms/models/block");
        Files.createDirectories(out);
        Files.writeString(out.resolve("mineral_vat.json"), plain.toString());
        return ModelFaces.read(flattened, "maxtech_farms:block/mineral_vat").faces();
    }
}
