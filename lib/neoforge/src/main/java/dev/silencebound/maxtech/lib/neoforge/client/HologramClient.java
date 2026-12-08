package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;
import org.jspecify.annotations.Nullable;

/**
 * Starts each frame's hologram count and queue ({@link Holograms#beginFrame}) after the sky and draws the queued panels
 * ({@link Holograms#flush}) once the whole level is drawn, tested against the depth of the solid level only.
 * <p>
 * After the block entities, everything entities and block entities left in the level's buffers is drawn (a sign's text)
 * and the main target's depth is copied: solid blocks, entities and block entities, but no translucent terrain, which
 * comes next and writes depth. After the level, the main depth is set aside, the copy put in its place, the panels
 * drawn against it without writing depth, and the main depth put back. So glass, water and particles behind a panel
 * never draw over it, solid things in front still hide it, and glass in front does not tint it. The two depth targets
 * are made once and follow the window's size; nothing is copied on frames without panels. Vanilla's Blaze3D targets
 * only; client render thread.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
final class HologramClient {
    /** The main depth after the block entities, which panels are tested against. */
    private static @Nullable RenderTarget solidDepth;
    /** The main depth after the level, kept while the panels draw. */
    private static @Nullable RenderTarget levelDepth;
    /** Whether {@link #solidDepth} holds this frame's depth. */
    private static boolean copied;

    private HologramClient() {
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage.equals(RenderLevelStageEvent.Stage.AFTER_SKY)) {
            Holograms.beginFrame();
            copied = false;
        } else if (stage.equals(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)) {
            if (Holograms.queued() > 0) {
                Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
                RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
                solidDepth = copyDepth(solidDepth, main);
                main.bindWrite(false);
                copied = true;
            }
        } else if (stage.equals(RenderLevelStageEvent.Stage.AFTER_LEVEL)) {
            drawPanels(event);
        }
    }

    private static void drawPanels(RenderLevelStageEvent event) {
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        if (Holograms.queued() == 0) {
            // Ends the queueing; with nothing queued the buffers stay as they are.
            Holograms.flush(buffers);
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RenderTarget solid = solidDepth;
        boolean swap = copied && solid != null;
        if (swap) {
            levelDepth = copyDepth(levelDepth, main);
            main.copyDepthFrom(solid);
            main.bindWrite(false);
        }
        // The level renderer has taken the camera's rotation off the model-view by now; the queued poses lack it.
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        buffers.endBatch();
        Holograms.flush(buffers);
        buffers.endBatch();
        modelView.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderTarget saved = levelDepth;
        if (swap && saved != null) {
            main.copyDepthFrom(saved);
            main.bindWrite(false);
        }
        copied = false;
    }

    /** Copies {@code main}'s depth into {@code target}, made or resized to match first; returns the target. */
    private static RenderTarget copyDepth(@Nullable RenderTarget target, RenderTarget main) {
        RenderTarget into = target;
        if (into == null) {
            into = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        } else if (into.width != main.width || into.height != main.height) {
            into.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        if (main.isStencilEnabled() && !into.isStencilEnabled()) {
            // A depth copy needs the same depth format; a mod may have given the main target a stencil.
            into.enableStencil();
        }
        into.copyDepthFrom(main);
        return into;
    }
}
