package dev.silencebound.maxtech.storage.shim.models;

import org.jspecify.annotations.Nullable;

/** 26.1's {@code TextureSlot}: a model's texture variable, falling back to its parent slot in a mapping. */
public final class TextureSlot {
    public static final TextureSlot ALL = new TextureSlot("all", null);
    public static final TextureSlot TEXTURE = new TextureSlot("texture", ALL);
    public static final TextureSlot PARTICLE = new TextureSlot("particle", TEXTURE);
    public static final TextureSlot END = new TextureSlot("end", ALL);
    public static final TextureSlot SIDE = new TextureSlot("side", ALL);
    public static final TextureSlot TOP = new TextureSlot("top", END);
    public static final TextureSlot BOTTOM = new TextureSlot("bottom", END);
    public static final TextureSlot FRONT = new TextureSlot("front", ALL);
    public static final TextureSlot BACK = new TextureSlot("back", ALL);
    public static final TextureSlot CROSS = new TextureSlot("cross", null);

    private final String id;
    private final @Nullable TextureSlot parent;

    private TextureSlot(String id, @Nullable TextureSlot parent) {
        this.id = id;
        this.parent = parent;
    }

    public static TextureSlot create(String id) {
        return new TextureSlot(id, null);
    }

    public String getId() {
        return id;
    }

    public @Nullable TextureSlot getParent() {
        return parent;
    }

    @Override
    public String toString() {
        return "#" + id;
    }
}
