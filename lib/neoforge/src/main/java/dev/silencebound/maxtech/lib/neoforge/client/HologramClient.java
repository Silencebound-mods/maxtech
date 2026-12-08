package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Starts each frame's hologram count and queue ({@link Holograms#beginFrame}) after the sky, before any block entity
 * draws a panel, and draws the queued panels ({@link Holograms#flush}) after the block entities. Before the panels,
 * everything the entities and block entities left in the level's buffers is drawn, so a sign's text behind a panel
 * cannot land on top of it; translucent terrain comes after, so glass and water in front of a panel still show it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class HologramClient {
    private HologramClient() {
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage.equals(RenderLevelStageEvent.Stage.AFTER_SKY)) {
            Holograms.beginFrame();
        } else if (stage.equals(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            if (Holograms.queued() == 0) {
                // Ends the queueing; with nothing queued the buffers stay as vanilla left them.
                Holograms.flush(buffers);
                return;
            }
            buffers.endBatch();
            Holograms.flush(buffers);
            buffers.endBatch();
        }
    }
}
