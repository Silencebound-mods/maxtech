package dev.silencebound.maxtech.lib.client.tooltip;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.text.TooltipPortrait;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Draws a {@link TooltipPortrait}: a dim box with a hairline edge, and in it the mob, item or block, clipped to the
 * box. A mob is made once per type and client level and kept (never added to the level, so it never ticks or moves); a
 * type that cannot be made, is not a living entity or whose renderer throws once is drawn as the portrait's item from
 * then on. Drawing allocates nothing of its own (vanilla's renderers may). Render thread only.
 */
final class PortraitRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The box's fill and edge, as the specimen card mockup's portrait. */
    static final int BACK = 0x59000000;
    static final int EDGE = ClientRowTooltip.HAIRLINE;
    /** The space kept free inside the edge around the picture. */
    static final int MARGIN = 3;
    /** A mob turned this far from facing the viewer, and seen this much from above, in degrees. */
    static final float YAW = 30.0F;
    static final float ELEVATION = 10.0F;
    /** How much wider than its hitbox a mob looks turned three quarters (a cow's body is longer than it is wide). */
    static final float TURNED_WIDTH = 1.4F;
    /** How tall a block in a 30 degree, 225 degree turn is, in blocks. */
    static final float BLOCK_EXTENT = 1.65F;

    private static final Map<EntityType<?>, LivingEntity> MOBS = new HashMap<>();
    private static final Set<EntityType<?>> BROKEN = new HashSet<>();
    private static @Nullable ClientLevel mobsLevel;
    private static final Quaternionf TURN = new Quaternionf();
    private static final Quaternionf TILT = new Quaternionf();
    private static final Quaternionf CAMERA = new Quaternionf();
    private static final Quaternionf BLOCK_TURN = new Quaternionf();
    private static final DrawMob DRAW = new DrawMob();

    private PortraitRenderer() {
    }

    /**
     * Pixels per block for a mob {@code bbWidth} by {@code bbHeight} blocks in a box {@code width} by {@code height}
     * pixels, frame included.
     */
    static float mobScale(int width, int height, float bbWidth, float bbHeight) {
        float inner = 2 + 2 * MARGIN;
        float byHeight = (height - inner) / Math.max(bbHeight, 0.1F);
        float byWidth = (width - inner) / Math.max(bbWidth * TURNED_WIDTH, 0.1F);
        return Math.max(1.0F, Math.min(byHeight, byWidth));
    }

    /** Pixels per item pixel for an item icon in a box {@code width} by {@code height}, frame included. */
    static float itemScale(int width, int height) {
        return Math.max(1.0F, (Math.min(width, height) - 2 - 2 * MARGIN) / 16.0F);
    }

    static void draw(GuiGraphics graphics, TooltipPortrait portrait, int x, int y) {
        int w = portrait.width();
        int h = portrait.height();
        graphics.fill(x, y, x + w, y + h, BACK);
        graphics.fill(x, y, x + w, y + 1, EDGE);
        graphics.fill(x, y + h - 1, x + w, y + h, EDGE);
        graphics.fill(x, y + 1, x + 1, y + h - 1, EDGE);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, EDGE);
        graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        try {
            float cx = x + w / 2.0F;
            float cy = y + h / 2.0F;
            EntityType<?> type = portrait.entity().orElse(null);
            BlockState block = portrait.block().orElse(null);
            if (type != null) {
                LivingEntity mob = mob(type);
                if (mob == null || !drawMob(graphics, mob, cx, cy, w, h)) {
                    drawItem(graphics, portrait.item(), cx, cy, w, h);
                }
            } else if (block != null) {
                drawBlock(graphics, block, cx, cy, w, h);
            } else {
                drawItem(graphics, portrait.item(), cx, cy, w, h);
            }
        } finally {
            graphics.disableScissor();
        }
    }

    /** The kept mob of {@code type}, made on first use; null when there is none to draw. */
    // Identity on purpose: a new client level is a new object, and its mobs must not outlive the old one.
    @SuppressWarnings("ReferenceEquality")
    private static @Nullable LivingEntity mob(EntityType<?> type) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != mobsLevel) {
            MOBS.clear();
            BROKEN.clear();
            mobsLevel = level;
        }
        if (level == null || BROKEN.contains(type)) {
            return null;
        }
        LivingEntity mob = MOBS.get(type);
        if (mob != null) {
            return mob;
        }
        Entity made;
        try {
            made = type.create(level);
        } catch (RuntimeException e) {
            LOGGER.warn("Can't make a {} for a tooltip portrait; showing its item instead", type, e);
            made = null;
        }
        if (!(made instanceof LivingEntity living)) {
            BROKEN.add(type);
            return null;
        }
        MOBS.put(type, living);
        return living;
    }

    /** Draws {@code mob} centred at ({@code cx}, {@code cy}); false (and the type marked broken) when it threw. */
    private static boolean drawMob(GuiGraphics graphics, LivingEntity mob, float cx, float cy, int w, int h) {
        float scale = mobScale(w, h, mob.getBbWidth(), mob.getBbHeight());
        float yaw = 180.0F - YAW;
        mob.yBodyRot = yaw;
        mob.yBodyRotO = yaw;
        mob.yHeadRot = yaw;
        mob.yHeadRotO = yaw;
        mob.setYRot(yaw);
        mob.yRotO = yaw;
        mob.setXRot(0.0F);
        mob.xRotO = 0.0F;
        // As InventoryScreen.renderEntityInInventory, with our own pose bookkeeping so a renderer that throws
        // leaves the pose stack as it found it.
        PoseStack pose = graphics.pose();
        PoseStack.Pose start = pose.last();
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        pose.pushPose();
        try {
            pose.translate(cx, cy, 50.0F);
            pose.scale(scale, scale, -scale);
            pose.translate(0.0F, mob.getBbHeight() / 2.0F, 0.0F);
            TILT.rotationX((float) Math.toRadians(-ELEVATION));
            TURN.rotationZ((float) Math.PI).mul(TILT);
            pose.mulPose(TURN);
            Lighting.setupForEntityInInventory();
            dispatcher.overrideCameraOrientation(TILT.conjugate(CAMERA).rotateY((float) Math.PI));
            dispatcher.setRenderShadow(false);
            DRAW.set(dispatcher, mob, pose, graphics);
            RenderSystem.runAsFancy(DRAW);
            graphics.flush();
            return true;
        } catch (RuntimeException e) {
            LOGGER.warn("A {} failed to draw in a tooltip portrait; showing its item instead", mob.getType(), e);
            BROKEN.add(mob.getType());
            MOBS.remove(mob.getType());
            return false;
        } finally {
            DRAW.clear();
            dispatcher.setRenderShadow(true);
            while (pose.last() != start) {
                pose.popPose();
            }
            Lighting.setupFor3DItems();
        }
    }

    private static void drawItem(GuiGraphics graphics, ItemStack stack, float cx, float cy, int w, int h) {
        if (stack.isEmpty()) {
            return;
        }
        float scale = itemScale(w, h);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(cx, cy, 0.0F);
            pose.scale(scale, scale, scale);
            graphics.renderFakeItem(stack, -8, -8);
        } finally {
            pose.popPose();
        }
    }

    private static void drawBlock(GuiGraphics graphics, BlockState state, float cx, float cy, int w, int h) {
        float scale = Math.max(1.0F, (Math.min(w, h) - 2 - 2 * MARGIN) / BLOCK_EXTENT);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(cx, cy, 100.0F);
            pose.scale(scale, -scale, scale);
            // A block item's GUI turn (30 degrees down, 225 around).
            BLOCK_TURN.rotationX((float) Math.toRadians(30.0)).rotateY((float) Math.toRadians(225.0));
            pose.mulPose(BLOCK_TURN);
            pose.translate(-0.5F, -0.5F, -0.5F);
            Lighting.setupFor3DItems();
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, graphics.bufferSource(),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            graphics.flush();
        } finally {
            pose.popPose();
        }
    }

    /** The mob draw handed to {@link RenderSystem#runAsFancy}, kept so a frame makes no lambda. */
    private static final class DrawMob implements Runnable {
        private @Nullable EntityRenderDispatcher dispatcher;
        private @Nullable LivingEntity mob;
        private @Nullable PoseStack pose;
        private @Nullable GuiGraphics graphics;

        void set(EntityRenderDispatcher dispatcher, LivingEntity mob, PoseStack pose, GuiGraphics graphics) {
            this.dispatcher = dispatcher;
            this.mob = mob;
            this.pose = pose;
            this.graphics = graphics;
        }

        void clear() {
            dispatcher = null;
            mob = null;
            pose = null;
            graphics = null;
        }

        @Override
        public void run() {
            EntityRenderDispatcher d = dispatcher;
            LivingEntity m = mob;
            PoseStack p = pose;
            GuiGraphics g = graphics;
            if (d != null && m != null && p != null && g != null) {
                d.render(m, 0.0, 0.0, 0.0, 0.0F, 1.0F, p, g.bufferSource(), LightTexture.FULL_BRIGHT);
            }
        }
    }
}
