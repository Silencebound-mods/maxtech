package dev.silencebound.maxtech.storage.shim.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The part of 26.1's {@code ItemStackRenderState} that Storage keeps per drawn item: the stack and how to draw it, set
 * by {@link #updateForTopItem} (26.1's {@code ItemModelResolver.updateForTopItem}) and drawn by {@link #submit} through
 * 1.21.1's item renderer into the collector's buffers. Render thread.
 */
public final class ItemStackRenderState {
    private ItemStack stack = ItemStack.EMPTY;
    private ItemDisplayContext context = ItemDisplayContext.NONE;
    private @Nullable Level level;
    private @Nullable LivingEntity entity;
    private int seed;

    /** 26.1's {@code ItemModelResolver.updateForTopItem}. */
    public static void updateForTopItem(ItemStackRenderState state, ItemStack stack, ItemDisplayContext context,
            @Nullable Level level, @Nullable LivingEntity entity, int seed) {
        state.stack = stack;
        state.context = context;
        state.level = level;
        state.entity = entity;
        state.seed = seed;
    }

    public boolean isEmpty() {
        return stack.isEmpty();
    }

    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, int overlay, int outline) {
        if (stack.isEmpty()) {
            return;
        }
        Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack, context, false, pose, collector.buffers(),
                level, light, overlay, seed);
    }
}
