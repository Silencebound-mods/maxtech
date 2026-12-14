package dev.silencebound.maxtech.farms;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** No two faces of one generated block model lie on each other with different textures (z-fighting). */
class BlockModelOverlapTest {
    private static final String NS = "maxtech_farms:";
    /** Why an overlay may lie on its base: the same quad drawn after it at equal depth, as vanilla's grass overlay. */
    private static final String OVERLAY = "overlay layer on the same quad as its base, drawn after it at equal depth";

    private static void ore(List<Faces.Allow> allowed, String ore, String... bases) {
        String model = NS + "block/" + ore;
        String overlay = model + "_overlay";
        for (String base : bases) {
            allowed.add(Faces.allowKeys(model, "minecraft:block/" + base, overlay, OVERLAY));
        }
    }

    @Test
    void blockModelsDoNotZFight() {
        // Tests run in build/test-work (maxtech.java).
        Path resources = Path.of("").toAbsolutePath().resolve("../../src/generated/resources").normalize();
        assertTrue(ModelFaces.blockModels(resources, "maxtech_farms").size() > 50, resources + " has no models");
        List<Faces.Allow> allowed = new ArrayList<>();
        allowed.add(Faces.allowKeys(NS + "block/bio_forge_on", NS + "block/bio_forge_front",
                NS + "block/bio_forge_front_fire", OVERLAY));
        ore(allowed, "zinc_ore", "stone");
        ore(allowed, "phosphorite_ore", "stone");
        ore(allowed, "cinderite_ore", "netherrack");
        ore(allowed, "void_salt_ore", "end_stone");
        ore(allowed, "deepslate_zinc_ore", "deepslate", "deepslate_top");
        ore(allowed, "deepslate_phosphorite_ore", "deepslate", "deepslate_top");
        ore(allowed, "deepslate_vitrium_ore", "deepslate", "deepslate_top");
        // The vitrium ore's glow is a second overlay on the same quads.
        String vitrium = NS + "block/deepslate_vitrium_ore";
        allowed.add(Faces.allowKeys(vitrium, "minecraft:block/deepslate", vitrium + "_glow", OVERLAY));
        allowed.add(Faces.allowKeys(vitrium, "minecraft:block/deepslate_top", vitrium + "_glow", OVERLAY));
        allowed.add(Faces.allowKeys(vitrium, vitrium + "_overlay", vitrium + "_glow", OVERLAY));
        ModelFaces.assertNoOverlaps(resources, "maxtech_farms", allowed.toArray(Faces.Allow[]::new));
    }

    /**
     * NeoForge's composite models draw all their children together, which {@link ModelFaces} does not read: each one is
     * written out as a plain model with every child's elements and the child's textures filled in, and checked.
     */
    @Test
    void compositeModelsDoNotZFight(@TempDir Path flattened) throws IOException {
        Path resources = Path.of("").toAbsolutePath().resolve("../../src/generated/resources").normalize();
        Path blocks = resources.resolve("assets/maxtech_farms/models/block");
        Path out = flattened.resolve("assets/maxtech_farms/models/block");
        Files.createDirectories(out);
        int composites = 0;
        for (String id : ModelFaces.blockModels(resources, "maxtech_farms")) {
            String name = id.substring((NS + "block/").length());
            JsonObject model = parse(blocks.resolve(name + ".json"));
            if (!model.has("children")) {
                continue;
            }
            composites++;
            JsonArray elements = new JsonArray();
            for (Map.Entry<String, JsonElement> child : model.getAsJsonObject("children").entrySet()) {
                JsonObject part = child.getValue().getAsJsonObject();
                JsonObject textures = part.has("textures") ? part.getAsJsonObject("textures") : new JsonObject();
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
            Files.writeString(out.resolve(name + ".json"), plain.toString());
            assertFalse(ModelFaces.read(flattened, id).faces().isEmpty(), id + " has no faces");
        }
        assertTrue(composites > 0, "no composite models found");
        ModelFaces.assertNoOverlaps(flattened, "maxtech_farms");
    }

    private static JsonObject parse(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
