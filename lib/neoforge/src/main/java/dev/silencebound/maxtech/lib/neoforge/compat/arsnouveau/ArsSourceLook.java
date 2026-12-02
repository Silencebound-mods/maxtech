package dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau;

import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * How Source looks: Ars Nouveau's Source liquid ({@code ars_nouveau:block/mana16}, on the block atlas with every
 * {@code textures/block} sprite) and its name. Client thread only; load only with Ars Nouveau.
 */
public final class ArsSourceLook implements ResourceLook<ArsSource> {
    /** The type's display name. */
    public static final String NAME_KEY = "maxtech_lib.resource.ars_source";
    private static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath("ars_nouveau", "block/mana16");

    private ArsSourceLook() {
    }

    /** Registers the look; Lib's client entrypoint calls it during construction, with Ars Nouveau loaded. */
    public static void register() {
        ResourceLooks.register(ArsSource.type(), new ArsSourceLook());
    }

    @Override
    public TextureAtlasSprite sprite(ArsSource key) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(SPRITE);
    }

    @Override
    public Component name(ArsSource key) {
        return Component.translatable(NAME_KEY);
    }

    @Override
    public int lightEmission(ArsSource key) {
        return 10;
    }
}
