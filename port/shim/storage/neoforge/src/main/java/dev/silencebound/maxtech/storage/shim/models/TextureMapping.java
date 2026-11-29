package dev.silencebound.maxtech.storage.shim.models;

import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** 26.1's {@code TextureMapping}: textures by slot; a missing slot falls back to its parent's texture. */
public final class TextureMapping {
    private final Map<TextureSlot, Material> slots = new LinkedHashMap<>();

    public TextureMapping put(TextureSlot slot, Material material) {
        slots.put(slot, material);
        return this;
    }

    public TextureMapping copyAndUpdate(TextureSlot slot, Material material) {
        TextureMapping copy = new TextureMapping();
        copy.slots.putAll(slots);
        return copy.put(slot, material);
    }

    /** The texture of {@code slot} or of its nearest parent with one; null if none has one. */
    public @Nullable Material get(TextureSlot slot) {
        for (TextureSlot at = slot; at != null; at = at.getParent()) {
            Material material = slots.get(at);
            if (material != null) {
                return material;
            }
        }
        return null;
    }

    public static TextureMapping cube(Material all) {
        return new TextureMapping().put(TextureSlot.ALL, all);
    }

    public static TextureMapping column(Material side, Material end) {
        return new TextureMapping().put(TextureSlot.SIDE, side).put(TextureSlot.END, end);
    }

    public static TextureMapping cross(Material cross) {
        return new TextureMapping().put(TextureSlot.CROSS, cross);
    }
}
