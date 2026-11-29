package dev.silencebound.maxtech.storage.shim.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Port stand-in (compile gate, port/storage-errors.md): the part of 26.1's {@code ItemStackRenderState} that Storage's
 * display text keeps per icon. Creating one is free; resolving and drawing it belong to the rendering step and throw
 * until then. Only {@link SubmitNodeCollector} paths draw it, and nothing reaches those on 1.21.1 yet. Client thread.
 */
public final class ItemStackRenderState {
    private static final String NOT_PORTED = "Storage's display rendering is not ported to 1.21.1 yet";

    /** 26.1's {@code ItemModelResolver.updateForTopItem}. */
    public static void updateForTopItem(ItemStackRenderState state, ItemStack stack, ItemDisplayContext context,
            @Nullable Level level, @Nullable LivingEntity entity, int seed) {
        throw new UnsupportedOperationException(NOT_PORTED);
    }

    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, int overlay, int outline) {
        throw new UnsupportedOperationException(NOT_PORTED);
    }
}
