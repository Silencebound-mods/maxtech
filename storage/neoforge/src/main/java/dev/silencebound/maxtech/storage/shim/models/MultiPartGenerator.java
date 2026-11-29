package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Block;

/** 26.1's {@code MultiPartGenerator}: a {@code multipart} block state file of conditional parts. */
public final class MultiPartGenerator implements BlockStateGenerator {
    private final Block block;
    private final List<Map.Entry<Condition, MultiVariant>> parts = new ArrayList<>();

    private MultiPartGenerator(Block block) {
        this.block = block;
    }

    public static MultiPartGenerator multiPart(Block block) {
        return new MultiPartGenerator(block);
    }

    public MultiPartGenerator with(ConditionBuilder condition, MultiVariant variant) {
        return with(condition.build(), variant);
    }

    public MultiPartGenerator with(Condition condition, MultiVariant variant) {
        parts.add(Map.entry(condition, variant));
        return this;
    }

    @Override
    public Block block() {
        return block;
    }

    @Override
    public JsonObject toJson() {
        JsonArray multipart = new JsonArray();
        for (Map.Entry<Condition, MultiVariant> part : parts) {
            JsonObject json = new JsonObject();
            json.add("when", part.getKey().toJson());
            json.add("apply", part.getValue().toJson());
            multipart.add(json);
        }
        JsonObject json = new JsonObject();
        json.add("multipart", multipart);
        return json;
    }
}
