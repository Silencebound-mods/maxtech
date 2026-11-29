package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

/** 26.1's block state {@code Variant}: a model and its whole-block turns, as a block state file names them. */
public record Variant(ResourceLocation model, int x, int y, boolean uvLock) {
    public Variant(ResourceLocation model) {
        this(model, 0, 0, false);
    }

    public Variant withXRot(int degrees) {
        return new Variant(model, degrees, y, uvLock);
    }

    public Variant withYRot(int degrees) {
        return new Variant(model, x, degrees, uvLock);
    }

    public Variant withUvLock(boolean lock) {
        return new Variant(model, x, y, lock);
    }

    JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("model", model.toString());
        if (x != 0) {
            json.addProperty("x", x);
        }
        if (y != 0) {
            json.addProperty("y", y);
        }
        if (uvLock) {
            json.addProperty("uvlock", true);
        }
        return json;
    }
}
