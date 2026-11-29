package dev.silencebound.maxtech.storage.shim.render;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

/**
 * 26.1's {@code net.minecraft.client.resources.model.sprite.Material}: a block atlas texture by id, as model datagen
 * names it, and {@link Baked}, the sprite resolved when models bake, as Storage's code-built models hold it. 1.21.1's
 * own {@code Material} also names the atlas, which is always the block atlas here.
 */
public record Material(ResourceLocation texture) {
    /**
     * A resolved sprite; {@code forceTranslucent} puts its quads in the translucent layer whatever its pixels say.
     * Immutable, any thread.
     */
    public record Baked(TextureAtlasSprite sprite, boolean forceTranslucent) {
    }
}
