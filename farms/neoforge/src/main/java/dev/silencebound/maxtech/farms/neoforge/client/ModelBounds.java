package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * The box around everything an entity's renderer draws, model layers included (a sheep's wool, a spider's eyes): the
 * entity is drawn once into this buffer source, which keeps only the smallest and largest vertex positions. Positions
 * are in blocks relative to the entity's feet, turned as the entity is turned. Used for the gel vat's mob (centred in
 * its box) and by {@link VatSizeTool}. Client render thread only; one instance is reused, so a measurement allocates
 * only what the entity's renderer itself does.
 */
final class ModelBounds implements MultiBufferSource, VertexConsumer {
    private final PoseStack pose = new PoseStack();
    private float minX;
    private float minY;
    private float minZ;
    private float maxX;
    private float maxY;
    private float maxZ;
    private boolean any;
    private boolean bodyOnly;
    @Nullable
    private RenderType bodyType;
    private final VertexConsumer ignored = new Ignored();

    /**
     * Draws {@code entity} with partial tick 0 and its body turned by {@code yaw} as {@code renderer} would, and keeps
     * its bounds; false when nothing was drawn or the renderer failed (a modded renderer that needs more than a still
     * entity), and the bounds are then empty.
     */
    boolean measure(EntityRenderDispatcher entities, Entity entity, float yaw) {
        return measure(entities, entity, yaw, false);
    }

    /**
     * As {@link #measure(EntityRenderDispatcher, Entity, float)}; with {@code bodyOnly} only what the renderer draws
     * with the render type of its first buffer counts (the model's own), not what its layers draw with other types (a
     * mooshroom's mushrooms are blocks in the block atlas).
     */
    boolean measure(EntityRenderDispatcher entities, Entity entity, float yaw, boolean bodyOnly) {
        this.bodyOnly = bodyOnly;
        bodyType = null;
        minX = Float.POSITIVE_INFINITY;
        minY = Float.POSITIVE_INFINITY;
        minZ = Float.POSITIVE_INFINITY;
        maxX = Float.NEGATIVE_INFINITY;
        maxY = Float.NEGATIVE_INFINITY;
        maxZ = Float.NEGATIVE_INFINITY;
        any = false;
        EntityRenderer<? super Entity> renderer = entities.getRenderer(entity);
        pose.pushPose();
        try {
            renderer.render(entity, yaw, 0F, pose, this, LightTexture.FULL_BRIGHT);
        } catch (RuntimeException e) {
            any = false;
        } finally {
            pose.popPose();
        }
        return any;
    }

    /**
     * Draws {@code parts} as they are posed, from the model's origin, and keeps their bounds in blocks of model space
     * (y down); false when nothing was drawn or a part failed. For a mob's head ({@link MobHead}).
     */
    boolean measure(ModelPart[] parts) {
        minX = Float.POSITIVE_INFINITY;
        minY = Float.POSITIVE_INFINITY;
        minZ = Float.POSITIVE_INFINITY;
        maxX = Float.NEGATIVE_INFINITY;
        maxY = Float.NEGATIVE_INFINITY;
        maxZ = Float.NEGATIVE_INFINITY;
        any = false;
        pose.pushPose();
        try {
            for (ModelPart part : parts) {
                part.render(pose, this, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        } catch (RuntimeException e) {
            any = false;
        } finally {
            pose.popPose();
        }
        return any;
    }

    float minX() {
        return any ? minX : 0F;
    }

    float minY() {
        return any ? minY : 0F;
    }

    float minZ() {
        return any ? minZ : 0F;
    }

    float maxX() {
        return any ? maxX : 0F;
    }

    float maxY() {
        return any ? maxY : 0F;
    }

    float maxZ() {
        return any ? maxZ : 0F;
    }

    /** The longer side of the measured footprint, in blocks; 0 when nothing was drawn. */
    float footprint() {
        return Math.max(maxX() - minX(), maxZ() - minZ());
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (bodyOnly) {
            RenderType body = bodyType;
            if (body == null) {
                bodyType = type;
            } else if (!body.equals(type)) {
                return ignored;
            }
        }
        return this;
    }

    /** Takes vertices and keeps none: what a body-only measurement leaves out. */
    private static final class Ignored implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        any = true;
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return this;
    }
}
