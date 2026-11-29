package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/** 26.1's {@code CombinedCondition}: all or any of some conditions ({@code {"AND": [...]}}, {@code {"OR": [...]}}). */
public record CombinedCondition(Operation operation, List<Condition> terms) implements Condition {
    public CombinedCondition {
        terms = List.copyOf(terms);
    }

    public enum Operation {
        AND, OR
    }

    @Override
    public JsonObject toJson() {
        JsonArray array = new JsonArray();
        for (Condition term : terms) {
            array.add(term.toJson());
        }
        JsonObject json = new JsonObject();
        json.add(operation.name(), array);
        return json;
    }
}
