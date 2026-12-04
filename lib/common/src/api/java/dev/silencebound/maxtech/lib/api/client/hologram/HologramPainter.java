package dev.silencebound.maxtech.lib.api.client.hologram;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.ApiStatus;

/**
 * Draws a panel's content in the panel's own plane. Render thread; called once per drawn panel and frame, so it must
 * not allocate.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface HologramPainter {
    /**
     * Draws the content. {@code pose} is in the panel's plane, in blocks: the origin at its bottom-left corner as the
     * viewer sees it, x to the right, y up, z out of the front; the panel spans {@code width} by {@code height}. Pop
     * what you push.
     *
     * @param time
     *            game time in ticks plus the partial tick
     */
    void paint(PoseStack pose, MultiBufferSource buffers, float width, float height, float time);
}
