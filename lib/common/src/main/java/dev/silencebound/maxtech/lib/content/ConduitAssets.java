package dev.silencebound.maxtech.lib.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.conduit.ConduitLook;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceLocation;

/**
 * The client resources Lib writes for addons' conduits that set a look ({@code Conduits.Builder#look}): the block state
 * file naming the block model {@code <modid>:block/<name>}, and that model, Lib's conduit loader with the look, as
 * datagen writes it for Storage's cables. Lib's loader side serves them from a built-in pack. Conduits are added during
 * parallel mod construction; the files are read when the client builds its packs.
 */
public final class ConduitAssets {
    /** Lib's conduit model loader, as block model files name it. */
    static final String LOADER = "maxtech_lib:conduit";

    private static final List<Entry> ENTRIES = new CopyOnWriteArrayList<>();

    private ConduitAssets() {
    }

    /** Has Lib write the resources of conduit {@code id} drawn in {@code look}. Call during mod construction. */
    public static void add(ResourceLocation id, ConduitLook look) {
        ENTRIES.add(new Entry(id, look));
    }

    /** Every file so far, by resource location under {@code assets/} (e.g. {@code farms:blockstates/tube.json}). */
    public static Map<ResourceLocation, byte[]> files() {
        Map<ResourceLocation, byte[]> files = new LinkedHashMap<>();
        for (Entry entry : ENTRIES) {
            ResourceLocation id = entry.id();
            files.put(id.withPath("blockstates/" + id.getPath() + ".json"), bytes(blockState(id)));
            files.put(id.withPath("models/block/" + id.getPath() + ".json"), bytes(blockModel(entry.look())));
        }
        return files;
    }

    /** A block state file with one variant for every state, drawing the model {@code <namespace>:block/<path>}. */
    static JsonObject blockState(ResourceLocation id) {
        JsonObject model = new JsonObject();
        model.addProperty("model", id.withPath("block/" + id.getPath()).toString());
        JsonObject variants = new JsonObject();
        variants.add("", model);
        JsonObject state = new JsonObject();
        state.add("variants", variants);
        return state;
    }

    /** A block model drawn by Lib's conduit loader in {@code look}. */
    static JsonObject blockModel(ConduitLook look) {
        JsonObject model = new JsonObject();
        model.addProperty("loader", LOADER);
        JsonElement fields = ConduitLook.CODEC.codec().encodeStart(JsonOps.INSTANCE, look).getOrThrow();
        for (Map.Entry<String, JsonElement> field : fields.getAsJsonObject().entrySet()) {
            model.add(field.getKey(), field.getValue());
        }
        return model;
    }

    private static byte[] bytes(JsonObject json) {
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    private record Entry(ResourceLocation id, ConduitLook look) {
    }
}
