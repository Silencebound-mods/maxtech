package dev.silencebound.maxtech.storage.shim.models;

import net.minecraft.resources.ResourceLocation;

/** The vanilla templates of 26.1's {@code ModelTemplates} that Storage uses: a child of a vanilla block model. */
public final class ModelTemplates {
    public static final ModelTemplate CUBE_ALL = child("block/cube_all", TextureSlot.ALL);
    public static final ModelTemplate CUBE_COLUMN = child("block/cube_column", TextureSlot.END, TextureSlot.SIDE);
    public static final ModelTemplate CROSS = child("block/cross", TextureSlot.CROSS);

    private ModelTemplates() {
    }

    private static ModelTemplate child(String parent, TextureSlot... slots) {
        ExtendedModelTemplateBuilder builder = ExtendedModelTemplateBuilder.builder()
                .parent(ResourceLocation.withDefaultNamespace(parent));
        for (TextureSlot slot : slots) {
            builder.requiredTextureSlot(slot);
        }
        return builder.build();
    }
}
