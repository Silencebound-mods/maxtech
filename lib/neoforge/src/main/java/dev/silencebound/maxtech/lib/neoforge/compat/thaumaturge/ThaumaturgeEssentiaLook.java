package dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * How essentia looks: the glow Thaumaturge fills its jars with ({@code thaumaturge:block/animatedglow}, on the block
 * atlas) tinted with the aspect's colour, as its jar renderer draws it, and the aspect's name
 * ({@code aspect.<namespace>.<path>}). Client thread only; load only with Thaumaturge.
 */
public final class ThaumaturgeEssentiaLook implements ResourceLook<Holder<IAspect>> {
    private static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath("thaumaturge",
            "block/animatedglow");

    private ThaumaturgeEssentiaLook() {
    }

    /** Registers the look; Lib's client entrypoint calls it during construction, with Thaumaturge loaded. */
    public static void register() {
        ResourceLooks.register(ThaumaturgeEssentia.type(), new ThaumaturgeEssentiaLook());
    }

    @Override
    public TextureAtlasSprite sprite(Holder<IAspect> aspect) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(SPRITE);
    }

    @Override
    public int tint(Holder<IAspect> aspect) {
        return 0xFF000000 | aspect.value().color();
    }

    @Override
    public Component name(Holder<IAspect> aspect) {
        return aspect.unwrapKey()
                .map(key -> (Component) Component.translatableWithFallback(
                        Util.makeDescriptionId("aspect", key.location()), aspect.value().tag()))
                .orElseGet(() -> Component.literal(aspect.value().tag()));
    }
}
