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
    void untintedFacesAndUnqualifiedIdsKeyLikeTheGame() throws IOException {
        model("block/plain",
                """
                        {"elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
                          "north": {"texture": "block/stone", "tintindex": -1}, "south": {"texture": "minecraft:block/stone"}}}]}
                        """);
        ModelFaces.Model model = ModelFaces.read(resources, "test:block/plain");
        assertEquals("minecraft:block/stone", model.faces().get(0).key());
        assertEquals("minecraft:block/stone", model.faces().get(1).key());
    }

    @Test
    void aMissingParentInTheModelsOwnNamespaceFails() throws IOException {
        model("block/orphan", """
                {"parent": "test:block/gone", "elements": []}
                """);
        model("block/vanilla_child", """
                {"parent": "block/cube_all", "textures": {"all": "test:block/a"}}
                """);
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> ModelFaces.read(resources, "test:block/orphan"));
        assertTrue(String.valueOf(error.getMessage()).contains("test:block/gone"), error.getMessage());
        assertTrue(ModelFaces.read(resources, "test:block/vanilla_child").faces().isEmpty());
    }

    @Test
    void overlappingElementsFailTheFolderCheck() throws IOException {
        model("block/fight", """
                {"textures": {"a": "test:a", "b": "test:b"}, "elements": [
                  {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#a"}}},
                  {"from": [4, 4, 0], "to": [12, 12, 2], "faces": {"north": {"texture": "#b"}}}]}
                """);
        model("block/quiet", """
                {"textures": {"a": "test:a", "b": "test:b"}, "elements": [
                  {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"north": {"texture": "#a"}}}]}
                """);
        AssertionError error = assertThrows(AssertionError.class, () -> ModelFaces.assertNoOverlaps(resources, "test"));
        String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("test:block/fight: 1 overlapping"), message);
        assertTrue(message.contains("plane z=0.0000"), message);
        ModelFaces.assertNoOverlaps(resources, "test",
                Faces.allow("test:block/fight", "element 0 north", "element 1 north", "a plate drawn on the body"));
        // The same allow scoped to another model neither covers this one nor matches anything there.
        AssertionError misplaced = assertThrows(AssertionError.class, () -> ModelFaces.assertNoOverlaps(resources,
                "test", Faces.allow("test:block/quiet", "element 0 north", "element 1 north", "plate")));
        String misplacedMessage = String.valueOf(misplaced.getMessage());
        assertTrue(misplacedMessage.contains("test:block/fight: 1 overlapping"), misplacedMessage);
        assertTrue(misplacedMessage.contains("Stale allow(test:block/quiet"), misplacedMessage);
    }

    /**
     * Lib's own block models: common's generated and hand-written ones (none yet; Lib draws its facade and cable layer
     * from code) and the GameTest models in lib/neoforge, which have no elements of their own. A planted model with an
     * overlap must fail the same check, so the check is not empty.
     */
    @Test
    void libBlockModelsDoNotZFight() {
        // Tests run in build/test-work (maxtech.java).
        Path project = Path.of("").toAbsolutePath().resolve("../..").normalize();
        Path gametests = project.resolve("../neoforge/src/gametest/resources").normalize();
        assertEquals(4, ModelFaces.blockModels(gametests, "maxtech_lib").size());
        for (Path root : List.of(project.resolve("src/generated/resources"), project.resolve("src/main/resources"),
                gametests)) {
            assertTrue(Files.isDirectory(root.resolve("assets/maxtech_lib")), root + " has no Lib assets");
            ModelFaces.assertNoOverlaps(root, "maxtech_lib");
        }
        Path planted = project.resolve("src/test/models");
        AssertionError error = assertThrows(AssertionError.class,
                () -> ModelFaces.assertNoOverlaps(planted, "maxtech_lib"));
        assertTrue(String.valueOf(error.getMessage()).contains("maxtech_lib:block/planted_overlap: 1 overlapping"),
                error.getMessage());
    }
}
