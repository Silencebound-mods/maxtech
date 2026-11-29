package dev.silencebound.maxtech.lib.content;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.conduit.ConduitLook;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ConduitAssetsTest {
    /**
     * The block model names Lib's conduit loader with the look's fields beside it, as datagen writes it for Storage's
     * cables; the loader reads the look back unchanged.
     */
    @Test
    void blockModelNamesTheConduitLoaderWithTheLook() {
        ConduitLook look = ConduitLook.solid(ResourceLocation.fromNamespaceAndPath("test", "end"), null, 0x353529,
                ConduitLook.TYPE_COLOUR);
        JsonObject model = ConduitAssets.blockModel(look);
        assertEquals(ConduitAssets.LOADER, model.get("loader").getAsString());
        model.remove("loader");
        assertEquals(look, ConduitLook.CODEC.codec().parse(JsonOps.INSTANCE, model).getOrThrow());
    }

    /**
     * The block state variant names a model by string, as 1.21.1 requires; the 26.1 inline model (a {@code type} beside
     * the look) left every addon conduit with the missing model.
     */
    @Test
    void blockStateNamesTheBlockModel() {
        assertEquals(JsonParser.parseString("""
                {"variants": {"": {"model": "farms:block/lab_tube"}}}
                """), ConduitAssets.blockState(ResourceLocation.fromNamespaceAndPath("farms", "lab_tube")));
    }

    /** Pins the whole block model as {@code docs/api/conduit-addon.md} shows it. */
    @Test
    void blockModelMatchesTheDocumentedFile() {
        ConduitLook look = ConduitLook.solid(ResourceLocation.fromNamespaceAndPath("farms", "block/lab_tube_end"),
                ResourceLocation.fromNamespaceAndPath("farms", "block/lab_tube_core"), 0xD0D8DC, 0xFF6400);
        assertEquals(JsonParser.parseString("""
                {"loader": "maxtech_lib:conduit", "look": "solid", "end": "farms:block/lab_tube_end",
                 "overlay": "farms:block/lab_tube_core", "colour": "#d0d8dc", "overlay_colour": "#ff6400"}
                """), ConduitAssets.blockModel(look));
    }

    /** Pins a shell conduit's block model as {@code docs/api/conduit-addon.md} shows it. */
    @Test
    void shellBlockModelMatchesTheDocumentedFile() {
        ConduitLook look = ConduitLook.shell(ResourceLocation.fromNamespaceAndPath("farms", "block/lab_tube_glass"))
                .withBorderColour(0x2E4A52);
        assertEquals(JsonParser.parseString("""
                {"loader": "maxtech_lib:conduit", "look": "shell",
                 "shell": "farms:block/lab_tube_glass", "border_colour": "#2e4a52"}
                """), ConduitAssets.blockModel(look));
        JsonObject model = ConduitAssets.blockModel(look);
        model.remove("loader");
        assertEquals(look, ConduitLook.CODEC.codec().parse(JsonOps.INSTANCE, model).getOrThrow());
    }

    @Test
    void filesHoldTheBlockStateAndBlockModel() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("conduit_assets_test", "tube");
        ConduitAssets.add(id, ConduitLook.shell(ResourceLocation.fromNamespaceAndPath("conduit_assets_test", "glass")));
        Set<String> paths = ConduitAssets.files().keySet().stream()
                .filter(file -> file.getNamespace().equals(id.getNamespace())).map(ResourceLocation::getPath)
                .collect(Collectors.toSet());
        assertEquals(Set.of("blockstates/tube.json", "models/block/tube.json"), paths);
    }
}
