package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import org.jspecify.annotations.Nullable;

/**
 * A mob's head, drawn small on the gel vat controller's screen (owner 2026-12-06): the head parts of the model its
 * renderer draws, in their resting pose, with the mob's texture. The head is found once per mob ({@link #find}): an
 * {@link AgeableListModel}'s head parts (cows, pigs, sheep, chickens, humanoids with their hat), else a
 * {@link HeadedModel}'s head (villagers, witches), else the part named {@code head} anywhere in a
 * {@link HierarchicalModel} (creepers, spiders, blazes, iron golems). A mob without one (a slime, a ghast) or with a
 * renderer that is no {@link LivingEntityRenderer} has none, and the screen shows its spawn egg. The parts are shared
 * with every mob of the type, so drawing sets their resting pose and puts the live one back. Client render thread only.
 */
final class MobHead {
    /** {@code AgeableListModel.headParts()}, protected; null when this game has no such method. */
    private static final @Nullable Method HEAD_PARTS = headPartsMethod();

    private final ModelPart[] parts;
    private final EntityModel<?> model;
    private final ResourceLocation texture;
    /** The live pose of each part while the head is drawn: x, y, z, then the three rotations. */
    private final float[] saved;
    /** The head's bounds in its resting pose, in blocks, model space (y down, front towards -z). */
    private float centreX;
    private float centreY;
    private float backZ;
    private float size;
    private float depth;

    private MobHead(ModelPart[] parts, EntityModel<?> model, ResourceLocation texture) {
        this.parts = parts;
        this.model = model;
        this.texture = texture;
        this.saved = new float[parts.length * 6];
    }

    /** {@code mob}'s head, measured with {@code bounds}; null when its model has no head this can find. */
    static @Nullable MobHead find(EntityRenderDispatcher entities, Entity mob, ModelBounds bounds) {
        if (!(mob instanceof LivingEntity living)) {
            return null;
        }
        EntityRenderer<? super LivingEntity> renderer = entities.getRenderer(living);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) {
            return null;
        }
        EntityModel<?> model = livingRenderer.getModel();
        ModelPart[] parts = headParts(model);
        if (parts.length == 0) {
            return null;
        }
        MobHead head;
        try {
            head = new MobHead(parts, model, renderer.getTextureLocation(living));
        } catch (RuntimeException e) {
            return null;
        }
        return head.measure(bounds) ? head : null;
    }

    private static ModelPart[] headParts(EntityModel<?> model) {
        Method method = HEAD_PARTS;
        if (model instanceof AgeableListModel<?> && method != null) {
            try {
                List<ModelPart> found = new ArrayList<>();
                if (method.invoke(model) instanceof Iterable<?> iterable) {
                    for (Object part : iterable) {
                        if (part instanceof ModelPart modelPart) {
                            found.add(modelPart);
                        }
                    }
                }
                if (!found.isEmpty()) {
                    return found.toArray(new ModelPart[0]);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // Falls through to the other kinds of model.
            }
        }
        if (model instanceof HeadedModel headed) {
            return new ModelPart[]{headed.getHead()};
        }
        if (model instanceof HierarchicalModel<?> hierarchical) {
            return hierarchical.getAnyDescendantWithName("head").map(part -> new ModelPart[]{part})
                    .orElse(new ModelPart[0]);
        }
        return new ModelPart[0];
    }

    private static @Nullable Method headPartsMethod() {
        try {
            return ObfuscationReflectionHelper.findMethod(AgeableListModel.class, "headParts");
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Measures the head in its resting pose; false when it draws nothing. */
    private boolean measure(ModelBounds bounds) {
        rest();
        boolean any;
        try {
            any = bounds.measure(parts);
        } finally {
            restore();
        }
        if (!any) {
            return false;
        }
        centreX = (bounds.minX() + bounds.maxX()) / 2;
        centreY = (bounds.minY() + bounds.maxY()) / 2;
        backZ = bounds.maxZ();
        size = Math.max(bounds.maxX() - bounds.minX(), bounds.maxY() - bounds.minY());
        depth = bounds.maxZ() - bounds.minZ();
        return size > 0F;
    }

    /**
     * Draws the head facing -z with its back at z 0, its larger side {@code size} blocks and at most {@code maxDepth}
     * deep, centred on the pose's origin; allocates nothing of its own.
     */
    void draw(PoseStack pose, MultiBufferSource buffers, float drawnSize, float maxDepth, int light) {
        float scale = drawnSize / size;
        float zScale = depth * scale > maxDepth ? maxDepth / depth : scale;
        pose.pushPose();
        // Model space is y down with the face towards -z: turned half round z it stands upright, still facing -z.
        pose.scale(-scale, -scale, zScale);
        pose.translate(-centreX, -centreY, -backZ);
        VertexConsumer out = buffers.getBuffer(model.renderType(texture));
        rest();
        try {
            for (ModelPart part : parts) {
                part.render(pose, out, light, OverlayTexture.NO_OVERLAY);
            }
        } finally {
            restore();
            pose.popPose();
        }
    }

    /** Keeps each part's live pose and sets its resting one. */
    private void rest() {
        for (int i = 0; i < parts.length; i++) {
            ModelPart part = parts[i];
            int at = i * 6;
            saved[at] = part.x;
            saved[at + 1] = part.y;
            saved[at + 2] = part.z;
            saved[at + 3] = part.xRot;
            saved[at + 4] = part.yRot;
            saved[at + 5] = part.zRot;
            PartPose resting = part.getInitialPose();
            part.loadPose(resting);
        }
    }

    private void restore() {
        for (int i = 0; i < parts.length; i++) {
            ModelPart part = parts[i];
            int at = i * 6;
            part.x = saved[at];
            part.y = saved[at + 1];
            part.z = saved[at + 2];
            part.xRot = saved[at + 3];
            part.yRot = saved[at + 4];
            part.zRot = saved[at + 5];
        }
    }
}
