package dev.silencebound.maxtech.lib.testing;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * Reads block model JSON into {@link Faces.Face}s, in blocks (model pixels / 16). Parents and texture variables are
 * resolved within one resources folder (a mod's {@code src/generated/resources} or its merged resources output). A
 * parent in another namespace (vanilla's {@code block/cube_all}, another mod's) that is not in the folder ends the
 * chain, so its elements and textures are not read; a missing parent in the model's own namespace fails. As in the
 * game, the first model in the chain with {@code elements} supplies all of them. A face's key is its resolved texture
 * (an unqualified id gets {@code minecraft:}), plus {@code tint<N>} when it has a tint index of 0 or more. Elements
 * with a non-zero rotation are skipped and listed in {@link Model#skipped()}.
 *
 * <p>
 * Test fixture; not api. Reads files on the calling thread.
 */
public final class ModelFaces {
    private static final int MAX_CHAIN = 32;

    private ModelFaces() {
    }

    /** A read model: its faces and a line for every element that could not be checked. */
    public record Model(String id, List<Faces.Face> faces, List<String> skipped) {
    }

    /**
     * Reads {@code modelId} ({@code "maxtech_lib:block/foo"}) from {@code resources}.
     *
     * @throws IllegalStateException
     *             when the model or a parent in its own namespace is not in {@code resources}
     */
    public static Model read(Path resources, String modelId) {
        Map<String, String> textures = new HashMap<>();
        @Nullable
        JsonArray elements = null;
        String current = qualified(modelId);
        String namespace = current.substring(0, current.indexOf(':'));
        for (int depth = 0; depth < MAX_CHAIN; depth++) {
            Path file = file(resources, current);
            if (!Files.isRegularFile(file)) {
                if (current.startsWith(namespace + ":")) {
                    throw new IllegalStateException(
                            "Model " + current + " (in the chain of " + modelId + ") is not in " + resources);
                }
                break;
            }
            JsonObject json = parse(file);
            if (json.has("textures")) {
                for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("textures").entrySet()) {
                    textures.putIfAbsent(entry.getKey(), entry.getValue().getAsString());
                }
            }
            if (elements == null && json.has("elements")) {
                elements = json.getAsJsonArray("elements");
            }
            if (!json.has("parent")) {
                break;
            }
            current = qualified(json.get("parent").getAsString());
        }
        List<Faces.Face> faces = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        if (elements != null) {
            for (int i = 0; i < elements.size(); i++) {
                readElement(elements.get(i).getAsJsonObject(), "element " + i, textures, faces, skipped);
            }
        }
        return new Model(modelId, List.copyOf(faces), List.copyOf(skipped));
    }

    /** The ids of every model under {@code assets/<modId>/models/block} in {@code resources}, sorted. */
    public static List<String> blockModels(Path resources, String modId) {
        Path root = resources.resolve("assets").resolve(modId).resolve("models");
        Path blocks = root.resolve("block");
        if (!Files.isDirectory(blocks)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(blocks)) {
            List<String> ids = new ArrayList<>();
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String path = root.relativize(file).toString().replace('\\', '/');
                ids.add(modId + ":" + path.substring(0, path.length() - ".json".length()));
            }
            return ids;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Checks every block model of {@code modId} in {@code resources} and fails with all overlaps of all models at once.
     * Each allow is scoped to one model by its id ({@link Faces#allow(String, String, String, String)}); one that
     * matches no overlap fails too. Skipped rotated elements are printed, not failed.
     *
     * @throws AssertionError
     *             when two faces of one model would z-fight or an allow is stale
     */
    public static void assertNoOverlaps(Path resources, String modId, Faces.Allow... allowed) {
        List<String> failures = new ArrayList<>();
        List<Faces.Allow> allows = List.of(allowed);
        Set<Faces.Allow> used = new HashSet<>();
        for (String id : blockModels(resources, modId)) {
            Model model = read(resources, id);
            for (String skip : model.skipped()) {
                System.out.println(id + ": not checked, " + skip);
            }
            failures.addAll(Faces.problems(id, model.faces(), 1.0E-4, allows, used));
        }
        for (Faces.Allow allow : allowed) {
            if (!used.contains(allow)) {
                failures.add(Faces.stale(allow));
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(String.join("\n", failures));
        }
    }

    private static void readElement(JsonObject element, String name, Map<String, String> textures,
            List<Faces.Face> faces, List<String> skipped) {
        if (element.has("rotation")) {
            JsonObject rotation = element.getAsJsonObject("rotation");
            float angle = rotation.has("angle") ? rotation.get("angle").getAsFloat() : 0;
            if (angle != 0) {
                skipped.add(name + " is rotated " + angle + " about " + rotation.get("axis").getAsString());
                return;
            }
        }
        double[] from = vector(element.getAsJsonArray("from"));
        double[] to = vector(element.getAsJsonArray("to"));
        if (!element.has("faces")) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject("faces").entrySet()) {
            Direction facing = Direction.byName(entry.getKey());
            if (facing == null) {
                skipped.add(name + " has an unknown face " + entry.getKey());
                continue;
            }
            JsonObject face = entry.getValue().getAsJsonObject();
            String key = resolve(face.get("texture").getAsString(), textures);
            int tint = face.has("tintindex") ? face.get("tintindex").getAsInt() : -1;
            if (tint >= 0) {
                key += " tint" + tint;
            }
            faces.add(Faces.Face.ofBox(name + " " + facing.getName(), facing, from[0], from[1], from[2], to[0], to[1],
                    to[2], key));
        }
    }

    /**
     * Follows {@code #variable} references through the merged texture map; an unbound one stays as it is, a resolved id
     * is qualified.
     */
    private static String resolve(String texture, Map<String, String> textures) {
        String current = texture;
        for (int depth = 0; depth < MAX_CHAIN && current.startsWith("#"); depth++) {
            String next = textures.get(current.substring(1));
            if (next == null) {
                return current;
            }
            current = next;
        }
        return current.startsWith("#") ? current : qualified(current);
    }

    private static String qualified(String id) {
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    private static double[] vector(JsonArray array) {
        return new double[]{array.get(0).getAsDouble() / 16, array.get(1).getAsDouble() / 16,
                array.get(2).getAsDouble() / 16};
    }

    private static Path file(Path resources, String modelId) {
        int colon = modelId.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : modelId.substring(0, colon);
        String path = colon < 0 ? modelId : modelId.substring(colon + 1);
        return resources.resolve("assets").resolve(namespace).resolve("models").resolve(path + ".json");
    }

    private static JsonObject parse(Path file) {
        try (Reader reader = Files.newBufferedReader(file)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
