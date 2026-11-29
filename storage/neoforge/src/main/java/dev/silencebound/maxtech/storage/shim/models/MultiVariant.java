package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;

/** 26.1's {@code MultiVariant}: the variants one block state picks from (Storage uses one each). */
public record MultiVariant(List<Variant> variants) {
    public MultiVariant {
        if (variants.isEmpty()) {
            throw new IllegalArgumentException("A multi-variant needs a variant");
        }
        variants = List.copyOf(variants);
    }

    public MultiVariant with(VariantMutator mutator) {
        List<Variant> changed = new ArrayList<>(variants.size());
        for (Variant variant : variants) {
            changed.add(mutator.apply(variant));
        }
        return new MultiVariant(changed);
    }

    JsonElement toJson() {
        if (variants.size() == 1) {
            return variants.getFirst().toJson();
        }
        JsonArray array = new JsonArray();
        for (Variant variant : variants) {
            array.add(variant.toJson());
        }
        return array;
    }
}
