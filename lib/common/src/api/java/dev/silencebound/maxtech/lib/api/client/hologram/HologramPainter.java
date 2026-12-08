package dev.silencebound.maxtech.lib.api.client.hologram;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.ApiStatus;

/**
 * Draws a panel's content in the panel's own plane. Render thread; called once per drawn panel and frame, so it must
 * not allocate. During level rendering it runs after the block entities are drawn, not inside the draw call that queued
 * the panel ({@link Holograms}): read state from {@code content}, not from fields set around that call.
 *
 * @param <T>
 *            what the painter draws from, handed to {@link Holograms#draw} with it
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface HologramPainter<T> {
    /**
     * Draws the content. {@code pose} is in the panel's plane, in blocks: the origin at its bottom-left corner as the
     * viewer sees it, x to the right, y up, z out of the front; the panel spans {@code width} by {@code height}. Pop
     * what you push.
     *
     * @param content
     *            the content handed to the draw call that queued this panel
     * @param time
     *            game time in ticks plus the partial tick
     */
    void paint(T content, PoseStack pose, MultiBufferSource buffers, float width, float height, float time);
}
