package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.level.block.state.properties.Property;

/** 26.1's {@code ConditionBuilder}: properties that must all have the given values. */
public final class ConditionBuilder {
    private final Map<String, String> terms = new LinkedHashMap<>();

    public <T extends Comparable<T>> ConditionBuilder term(Property<T> property, T value) {
        terms.put(property.getName(), property.getName(value));
        return this;
    }

    public Condition build() {
        JsonObject json = new JsonObject();
        for (Map.Entry<String, String> term : terms.entrySet()) {
            json.addProperty(term.getKey(), term.getValue());
        }
        return json::deepCopy;
    }
}
