package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import mekanism.api.chemical.Chemical;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * How chemicals look: the chemical's icon on the block atlas (where Mekanism stitches it and draws it from) tinted with
 * its colour, as Mekanism draws chemicals in its tanks and pipes, and its name. Client thread only; load only with
 * Mekanism.
 */
public final class MekanismChemicalLook implements ResourceLook<Chemical> {
    private MekanismChemicalLook() {
    }

    /** Registers the look; Lib's client entrypoint calls it during construction, with Mekanism loaded. */
    public static void register() {
        ResourceLooks.register(MekanismChemicals.kind(), new MekanismChemicalLook());
    }

    @Override
    public TextureAtlasSprite sprite(Chemical chemical) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(chemical.getIcon());
    }

    @Override
    public int tint(Chemical chemical) {
        return 0xFF000000 | chemical.getTint();
    }

    @Override
    public Component name(Chemical chemical) {
        return chemical.getTextComponent();
    }
}
