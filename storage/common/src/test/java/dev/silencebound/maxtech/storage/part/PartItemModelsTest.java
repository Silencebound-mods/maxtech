package dev.silencebound.maxtech.storage.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every cable part's item model is centred in the block (a part sits at one block face, so it would be drawn off-centre
 * otherwise) and has the shared display transforms. Reads the committed {@code runData} output.
 */
class PartItemModelsTest {
    private static final String MODELS = "/assets/maxtech_storage/models/item/";

    @Test
    void itemModelsAreCentredWithSharedDisplay() throws IOException, URISyntaxException {
        Path dir = Path.of(Objects.requireNonNull(PartItemModelsTest.class.getResource(MODELS)).toURI());
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.map(file -> file.getFileName().toString()).filter(PartItemModelsTest::isPart).sorted()
                    .forEach(names::add);
        }
        assertTrue(names.size() >= 20, "found " + names);
        for (String path : names) {
            JsonObject model = read(MODELS + path);
            JsonObject display = model.getAsJsonObject("display");
            assertNotNull(display, path + " has display transforms");
            assertTrue(display.has("gui") && display.has("fixed") && display.has("ground"), path);
            double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
            double[] max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (var element : model.getAsJsonArray("elements")) {
                JsonArray from = element.getAsJsonObject().getAsJsonArray("from");
                JsonArray to = element.getAsJsonObject().getAsJsonArray("to");
                for (int i = 0; i < 3; i++) {
                    min[i] = Math.min(min[i], from.get(i).getAsDouble());
                    max[i] = Math.max(max[i], to.get(i).getAsDouble());
                }
            }
            for (int i = 0; i < 3; i++) {
                assertEquals(8.0, (min[i] + max[i]) / 2, 1e-4, path + " axis " + i);
            }
        }
    }

    private static boolean isPart(String file) {
        return file.endsWith("_part.json") || file.endsWith("toggle_bus.json");
    }

    private static JsonObject read(String resource) throws IOException {
        try (InputStream in = PartItemModelsTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
