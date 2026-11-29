package dev.silencebound.maxtech.storage.neoforge.shim;

import dev.silencebound.maxtech.lib.shim.client.gui.PictureInPictureRenderers;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.client.DisplayPreviewRenderer;
import dev.silencebound.maxtech.storage.display.client.DisplayPreviewState;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Registers the display settings screen's preview with Lib's gui shim drawers, where 26.1's {@code DisplayClient}
 * registers {@link DisplayPreviewRenderer} in {@code RegisterPictureInPictureRenderersEvent} (which 1.21.1 lacks; the
 * port drops that handler). As Lib's {@code FacePreviewClient}. Client only.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
public final class DisplayPreviewClient {
    private DisplayPreviewClient() {
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        DisplayPreviewRenderer renderer = new DisplayPreviewRenderer(
                Minecraft.getInstance().renderBuffers().bufferSource());
        PictureInPictureRenderers.register(DisplayPreviewState.class, renderer::draw);
    }
}
