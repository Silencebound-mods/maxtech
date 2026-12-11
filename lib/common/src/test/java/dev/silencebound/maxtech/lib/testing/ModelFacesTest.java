package dev.silencebound.maxtech.lib.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModelFacesTest {
    @TempDir
    Path resources;

    private void model(String path, String json) throws IOException {
        Path file = resources.resolve("assets/test/models/" + path + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
    }

    @Test
    void resolvesTexturesThroughTheParentChain() throws IOException {
        model("block/base", """
                {"parent": "minecraft:block/block", "textures": {"side": "#body", "particle": "#side"},
                 "elements": [{"from": [0, 0, 0], "to": [16, 8, 16],
                   "faces": {"north": {"texture": "#side"}, "up": {"texture": "#top", "tintindex": 0}}}]}
                """);
        model("block/middle", """
                {"parent": "test:block/base", "textures": {"body": "test:block/casing"}}
                """);
        model("block/child", """
                {"parent": "test:block/middle", "textures": {"top": "test:block/top"}}
                """);
        ModelFaces.Model model = ModelFaces.read(resources, "test:block/child");
        assertEquals(2, model.faces().size());
        Faces.Face north = model.faces().get(0);
        assertEquals("test:block/casing", north.key());
        assertEquals(Direction.NORTH, north.facing());
        assertEquals(0.0, north.depth());
        assertEquals(0.5, north.maxV());
        Faces.Face up = model.faces().get(1);
        assertEquals("test:block/top tint0", up.key());
        assertEquals(0.5, up.depth());
        assertEquals(List.of("test:block/base", "test:block/child", "test:block/middle"),
                ModelFaces.blockModels(resources, "test"));
    }

    @Test
    void childElementsReplaceTheParentsAndRotatedOnesAreSkipped() throws IOException {
        model("block/parent", """
                {"elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#a"}}}]}
                """);
        model("block/child", """
                {"parent": "test:block/parent", "textures": {"a": "test:a", "b": "test:b"}, "elements": [
                  {"from": [0, 0, 0], "to": [8, 8, 8], "rotation": {"angle": 0, "axis": "y", "origin": [8, 8, 8]},
                   "faces": {"north": {"texture": "#a"}}},
                  {"from": [0, 0, 0], "to": [8, 8, 8], "rotation": {"angle": 22.5, "axis": "y", "origin": [8, 8, 8]},
                   "faces": {"north": {"texture": "#b"}}}]}
                """);
        ModelFaces.Model model = ModelFaces.read(resources, "test:block/child");
        assertEquals(1, model.faces().size());
        assertEquals("element 0 north", model.faces().get(0).where());
        assertEquals(List.of("element 1 is rotated 22.5 about y"), model.skipped());
    }

    @Test
    void overlappingElementsFailTheFolderCheck() throws IOException {
        model("block/fight", """
                {"textures": {"a": "test:a", "b": "test:b"}, "elements": [
                  {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#a"}}},
                  {"from": [4, 4, 0], "to": [12, 12, 2], "faces": {"north": {"texture": "#b"}}}]}
                """);
        AssertionError error = assertThrows(AssertionError.class, () -> ModelFaces.assertNoOverlaps(resources, "test"));
        String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("model test:block/fight"), message);
        assertTrue(message.contains("north plane z=0.0000"), message);
        ModelFaces.assertNoOverlaps(resources, "test",
                Faces.allow("element 0 north", "element 1 north", "a plate drawn on the body"));
    }

    /**
     * Lib's own block models, generated and hand-written. Lib draws its blocks from code today (facade, cable layer),
     * so there are none yet; the check covers any that are added.
     */
    @Test
    void libBlockModelsDoNotZFight() {
        // Tests run in build/test-work (maxtech.java).
        Path project = Path.of("").toAbsolutePath().resolve("../..").normalize();
        for (String folder : List.of("src/generated/resources", "src/main/resources")) {
            Path root = project.resolve(folder);
            assertTrue(Files.isDirectory(root.resolve("assets/maxtech_lib")), root + " has no Lib assets");
            ModelFaces.assertNoOverlaps(root, "maxtech_lib");
        }
    }
}
