package dev.silencebound.maxtech.storage.shim.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 26.1's two-pass {@code BlockEntityRenderer} (extract a render state, then submit it), as Storage's renderers implement
 * it. {@link #of} registers one as a 1.21.1 renderer, which runs both passes in its one {@code render} call with the
 * frame's buffers. Render thread.
 */
public interface BlockEntityRenderer<T extends BlockEntity, S extends BlockEntityRenderState> {
    S createRenderState();

    /** 26.1's default: the block's position and state; the light is the frame's ({@link Adapter}). */
    default void extractRenderState(T entity, S state, float partialTicks, Vec3 cameraPosition,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        state.blockPos = entity.getBlockPos();
        state.blockState = entity.getBlockState();
    }

    void submit(S state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera);

    default boolean shouldRenderOffScreen() {
        return false;
    }

    default int getViewDistance() {
        return 64;
    }

    default boolean shouldRender(T entity, Vec3 cameraPosition) {
        return Vec3.atCenterOf(entity.getBlockPos()).closerThan(cameraPosition, getViewDistance());
    }

    default AABB getRenderBoundingBox(T entity) {
        return new AABB(entity.getBlockPos());
    }

    /** 26.1's renderer factory as a 1.21.1 one. */
    static <T extends BlockEntity, S extends BlockEntityRenderState> BlockEntityRendererProvider<T> of(
            Factory<T, S> factory) {
        return context -> new Adapter<>(factory.create(context));
    }

    /** Makes a 26.1-shaped renderer from the provider's context. */
    @FunctionalInterface
    interface Factory<T extends BlockEntity, S extends BlockEntityRenderState> {
        BlockEntityRenderer<T, S> create(BlockEntityRendererProvider.Context context);
    }

    /** Runs a 26.1-shaped renderer's two passes in 1.21.1's one, with one reused render state. */
    final class Adapter<T extends BlockEntity, S extends BlockEntityRenderState>
            implements
                net.minecraft.client.renderer.blockentity.BlockEntityRenderer<T> {
        private final BlockEntityRenderer<T, S> renderer;
        private final S state;
        private final CameraRenderState camera = new CameraRenderState();

        Adapter(BlockEntityRenderer<T, S> renderer) {
            this.renderer = renderer;
            this.state = renderer.createRenderState();
        }

        @Override
        public void render(T entity, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light,
                int overlay) {
            Minecraft minecraft = Minecraft.getInstance();
            camera.pos = minecraft.gameRenderer.getMainCamera().getPosition();
            state.lightCoords = light;
            renderer.extractRenderState(entity, state, partialTicks, camera.pos, null);
            renderer.submit(state, pose, SubmitNodeCollector.of(buffers, minecraft.font, false), camera);
        }

        @Override
        public boolean shouldRenderOffScreen(T entity) {
            return renderer.shouldRenderOffScreen();
        }

        @Override
        public int getViewDistance() {
            return renderer.getViewDistance();
        }

        @Override
        public boolean shouldRender(T entity, Vec3 cameraPosition) {
            return renderer.shouldRender(entity, cameraPosition);
        }

        @Override
        public AABB getRenderBoundingBox(T entity) {
            return renderer.getRenderBoundingBox(entity);
        }
    }
}
