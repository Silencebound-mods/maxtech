package dev.silencebound.maxtech.storage;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.testing.Faces;
import dev.silencebound.maxtech.lib.testing.ModelFaces;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** No two faces of one generated block model lie on each other with different textures (z-fighting). */
class BlockModelOverlapTest {
    private static final String NS = "maxtech_storage:";
    /** Why an overlay may lie on its base: the same quad drawn after it at equal depth, as vanilla's grass overlay. */
    private static final String OVERLAY = "overlay layer on the same quad as its base, drawn after it at equal depth";

    @Test
    void blockModelsDoNotZFight() {
        // Tests run in build/test-work (maxtech.java).
        Path resources = Path.of("").toAbsolutePath().resolve("../../src/generated/resources").normalize();
        assertTrue(ModelFaces.blockModels(resources, "maxtech_storage").size() > 50, resources + " has no models");
        List<Faces.Allow> allowed = new ArrayList<>();
        for (String module : List.of("antenna_mount", "dimension_bridge", "network_anchor", "security_module",
                "wireless_access_mount")) {
            String texture = NS + "block/controller/" + module;
            allowed.add(Faces.allowKeys(NS + "block/controller_" + module, texture, texture + "_glow_1", OVERLAY));
        }
        allowed.add(Faces.allowKeys(NS + "block/lumen_quartz_ore", "minecraft:block/stone",
                NS + "block/lumen_quartz_ore_overlay", OVERLAY));
        allowed.add(Faces.allowKeys(NS + "block/deepslate_lumen_quartz_ore", "minecraft:block/deepslate",
                NS + "block/lumen_quartz_ore_overlay", OVERLAY));
        allowed.add(Faces.allowKeys(NS + "block/deepslate_tantalite_ore", "minecraft:block/deepslate",
                NS + "block/tantalite_ore_overlay", OVERLAY));
        allowed.add(Faces.allowKeys(NS + "block/ember_quartz_ore", "minecraft:block/netherrack",
                NS + "block/ember_quartz_ore_overlay", OVERLAY));
        ModelFaces.assertNoOverlaps(resources, "maxtech_storage", allowed.toArray(Faces.Allow[]::new));
    }
}
