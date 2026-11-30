package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerScan;
import dev.silencebound.maxtech.farms.sampler.SamplerScreen;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws the sampler's screen on the glass of the held tablet, in first person only: coloured quads and vanilla text in
 * a 320 by 200 canvas laid over the screen face, full bright, at the screen's resolution rather than in the texture.
 * Nothing is drawn while the glass is clear. Layout follows the "Simple tablet" mockup. Client main thread only.
 * <p>
 * The sampler's baked item model is wrapped ({@link ModelEvent.ModifyBakingResult}) so that in the two first-person
 * contexts it reports a custom renderer, and this class, the item's {@link BlockEntityWithoutLevelRenderer}, draws the
 * tablet's own first-person model and then the screen in the same pose, so the screen follows every hand animation.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
public final class SamplerScreenRenderer extends BlockEntityWithoutLevelRenderer {
    private static final ModelResourceLocation SAMPLER = ModelResourceLocation.inventory(MaxtechFarms.id("sampler"));
    private static @Nullable SamplerScreenRenderer instance;
    /** The tablet's first-person model {@link HeldModel} handed out last; drawn by {@link #renderByItem}. */
    private static @Nullable BakedModel tablet;

    // The tablet's screen face in model pixels (SamplerModels): x 3.3 to 12.7, y 5.05 to 10.95, front at z 8.55.
    private static final float LEFT = 3.3F / 16;
    private static final float TOP = 10.95F / 16;
    private static final float FRONT = 8.58F / 16;
    private static final float UNIT = 9.4F / 16 / SamplerScreen.WIDTH;
    /** Text sits this many canvas units in front of the quads. */
    private static final float TEXT_LIFT = 0.4F;

    static final int GREEN = 0x5fe08a;
    static final int CYAN = 0x8ad8e2;
    static final int AMBER = 0xffa94a;
    static final int RED = 0xff6058;
    static final int WHITE = 0xeefcf6;
    static final int DIM = 0x8fb5ab;
    private static final int TRACK = 0x8ad8e2;
    private static final float TRACK_ALPHA = 0.28F;
    private static final int RING_SEGMENTS = 48;

    private final Fills fills = new Fills();
    private final Text text = new Text();

    private SamplerScreenRenderer(Minecraft minecraft) {
        super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
    }

    @SubscribeEvent
    static void registerItem(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                SamplerScreenRenderer renderer = instance;
                if (renderer == null) {
                    renderer = new SamplerScreenRenderer(Minecraft.getInstance());
                    instance = renderer;
                }
                return renderer;
            }
        }, FarmsContent.SAMPLER.get());
    }

    @SubscribeEvent
    static void wrapModel(ModelEvent.ModifyBakingResult event) {
        BakedModel model = event.getModels().get(SAMPLER);
        if (model != null) {
            event.getModels().put(SAMPLER, new HeldModel(model));
        }
    }

    /** The colour of a trait's marker, as in the mockup. */
    static int traitColor(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> AMBER;
            case FRUGAL -> CYAN;
            case HARDY -> GREEN;
        };
    }

    /**
     * Called by {@link ItemRenderer} in the first-person contexts only ({@link HeldModel}), with the context's
     * transform applied and the pose at the model's corner: the tablet first, then the screen over its glass.
     */
    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        BakedModel model = tablet;
        if (model != null) {
            ItemRenderer items = Minecraft.getInstance().getItemRenderer();
            for (BakedModel pass : model.getRenderPasses(stack, true)) {
                for (RenderType type : pass.getRenderTypes(stack, true)) {
                    items.renderModelLists(pass, stack, light, overlay, pose,
                            ItemRenderer.getFoilBufferDirect(buffers, type, true, stack.hasFoil()));
                }
            }
        }
        SamplerScreenState state = SamplerScreenState.INSTANCE;
        if (!state.frame()) {
            return;
        }
        pose.pushPose();
        pose.translate(LEFT, TOP, FRONT);
        pose.scale(UNIT, -UNIT, UNIT);
        fills.render(pose.last(), buffers.getBuffer(RenderType.textBackground()));
        Text text = this.text.start(pose, buffers, state.alpha);
        switch (state.state) {
            case TARGETING -> targetingText(state, text);
            case SCANNING -> scanningText(state, text);
            case DONE -> doneText(state, text);
            case ERROR -> errorText(state, text);
            case EMPTY -> {
            }
        }
        text.end();
        pose.popPose();
    }

    private static void targetingText(SamplerScreenState s, Text t) {
        t.left(s.name, 14, 10, 2, WHITE);
        t.left(s.species, 14, 30, 1, CYAN);
        t.left(s.hp, 14, 45, 1, DIM);
        t.left(s.healthText, 138, 45, 1, WHITE);
        t.right(s.distance, 306, 10, 1.5F, CYAN);
        t.right(s.inRange, 306, 26, 1, GREEN);
        t.left(s.danger, 14, 62, 1, CYAN);
        for (int i = 0; i < 3; i++) {
            int y = 80 + i * 16;
            t.left(s.valueLabels[i], 14, y, 1, DIM);
            t.left(s.values[i], 150, y, 1, WHITE);
        }
        if (s.classWarning) {
            t.left(s.classWarningText, 14, 134, 1, RED);
        }
        t.right(s.stock, 306, 160, 1, DIM);
        t.centre(s.hint, 160, 182, 1, GREEN, pulse(s.seconds()));
    }

    private static void scanningText(SamplerScreenState s, Text t) {
        t.centre(s.percent, 60, 87, 2, WHITE, 1);
        t.centre(s.scanning, 60, 140, 1, GREEN, 1);
        t.left(s.name, 120, 10, 1.5F, WHITE);
        t.left(s.species, 120, 26, 1, CYAN);
        t.right(s.danger, 306, 26, 1, CYAN);
        t.left(s.generationLabel, 120, 46, 1, DIM);
        t.right(s.generation, 306, 46, 1, WHITE);
        SamplerScan scan = s.scan;
        for (int i = 0; i < 3; i++) {
            int y = 64 + i * 16;
            t.left(s.valueLabels[i], 120, y, 1, DIM);
            if (value(scan, i) == SamplerScan.UNKNOWN) {
                t.left(s.pending, 180, y, 1, DIM);
            } else {
                t.left(s.values[i], 256, y, 1, WHITE);
            }
        }
        t.left(s.traitsLabel, 120, 116, 1, DIM);
        t.left(s.analysing, 180, 116, 1, DIM);
        t.right(s.stock, 306, 160, 1, DIM);
        t.centre(s.keepHolding, 160, 189, 1, DIM, 1);
    }

    private static void doneText(SamplerScreenState s, Text t) {
        t.left(s.sampleTaken, 14, 8, 1.5F, GREEN);
        t.left(s.name, 14, 28, 1.5F, WHITE);
        t.left(s.doneSummary, 14, 44, 1, CYAN);
        t.right(s.danger, 306, 62, 1, CYAN);
        if (s.classWarning) {
            t.right(s.classWarningText, 306, 78, 1, RED);
        }
        for (int i = 0; i < 3; i++) {
            int y = 62 + i * 17;
            t.left(s.valueLabels[i], 14, y, 1, DIM);
            t.left(s.values[i], 150, y, 1, WHITE);
        }
        t.left(s.traitsLabel, 14, 118, 1, DIM);
        if (s.traitCount == 0) {
            t.left(s.none, 74, 118, 1, DIM);
        }
        for (int i = 0; i < s.traitCount; i++) {
            t.left(s.traits[i], 34, 132 + i * 14, 1, s.traitColors[i]);
        }
        t.left(s.stored, 14, 182, 1, GREEN);
        t.right(s.stock, 306, 182, 1, DIM);
    }

    private static void errorText(SamplerScreenState s, Text t) {
        t.left(s.name, 14, 10, 1.5F, WHITE);
        t.centre(s.errorTitle, 160, 82, 2, RED, 1);
        t.centre(s.errorDetail, 160, 104, 1, WHITE, 1);
        t.right(s.stock, 306, 166, 1, DIM);
        t.centre(s.nothingSampled, 160, 182, 1, DIM, 1);
    }

    private static int value(@Nullable SamplerScan scan, int index) {
        if (scan == null) {
            return SamplerScan.UNKNOWN;
        }
        return switch (index) {
            case 0 -> scan.growth();
            case 1 -> scan.gain();
            default -> scan.strength();
        };
    }

    /** The hint's breathing opacity, 0.55 to 1. */
    private static float pulse(float seconds) {
        return 0.55F + 0.45F * Math.abs(Mth.sin(seconds * 3));
    }

    /** {@code rgb} at {@code alpha} (0 to 1) as ARGB. */
    static int argb(int rgb, float alpha) {
        return (Mth.clamp(Math.round(alpha * 255), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** Text placement in canvas units; the pose is the canvas (y down). Reused for every submit. */
    private static final class Text {
        private @Nullable PoseStack pose;
        private @Nullable MultiBufferSource buffers;
        private float alpha;

        Text start(PoseStack canvas, MultiBufferSource target, float opacity) {
            pose = canvas;
            buffers = target;
            alpha = opacity;
            return this;
        }

        void end() {
            pose = null;
            buffers = null;
        }

        void left(SamplerScreenState.Line line, float x, float y, float scale, int rgb) {
            draw(line, x, y, scale, rgb, 1);
        }

        void right(SamplerScreenState.Line line, float x, float y, float scale, int rgb) {
            draw(line, x - line.width * scale, y, scale, rgb, 1);
        }

        void centre(SamplerScreenState.Line line, float x, float y, float scale, int rgb, float fade) {
            draw(line, x - line.width * scale / 2, y, scale, rgb, fade);
        }

        private void draw(SamplerScreenState.Line line, float x, float y, float scale, int rgb, float fade) {
            float a = alpha * fade;
            PoseStack pose = this.pose;
            MultiBufferSource buffers = this.buffers;
            if (a < 0.02F || line.width == 0 || pose == null || buffers == null) {
                return;
            }
            pose.pushPose();
            pose.translate(x, y, TEXT_LIFT);
            pose.scale(scale, scale, scale);
            Minecraft.getInstance().font.drawInBatch(line.sequence, 0, 0, argb(rgb, a), true, pose.last().pose(),
                    buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }

    /**
     * The screen's quads (brackets, bars, pips, the ring, the helix), drawn into the text background buffer. Reads
     * {@link SamplerScreenState#INSTANCE}; reuses its vectors, so nothing is allocated per frame.
     */
    private static final class Fills {
        private final Vector3f vertex = new Vector3f();
        private @Nullable Matrix4f matrix;
        private @Nullable VertexConsumer buffer;
        private float alpha;

        void render(PoseStack.Pose pose, VertexConsumer target) {
            SamplerScreenState s = SamplerScreenState.INSTANCE;
            matrix = pose.pose();
            buffer = target;
            alpha = s.alpha;
            float t = s.seconds();
            switch (s.state) {
                case TARGETING -> {
                    brackets(t, GREEN, 1);
                    bar(31, 45, 101, 7, s.health / s.maxHealth, GREEN);
                }
                case SCANNING -> scanning(s, t);
                case DONE -> done(s);
                case ERROR -> brackets(t, RED, ((int) (t * 3)) % 2 == 0 ? 1 : 0.45F);
                case EMPTY -> {
                }
            }
            buffer = null;
            matrix = null;
        }

        private void scanning(SamplerScreenState s, float t) {
            LocalPlayer player = Minecraft.getInstance().player;
            float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            float progress = player == null || !player.isUsingItem()
                    ? 1
                    : Mth.clamp((player.getTicksUsingItem() + partial)
                            / Math.max(1, player.getUseItem().getUseDuration(player)), 0, 1);
            ring(60, 95, 31, 37, progress);
            SamplerScan scan = s.scan;
            pips(180, 46, scan == null ? Specimen.MIN_VALUE : scan.generation(), Specimen.MAX_GENERATION, CYAN);
            for (int i = 0; i < 3; i++) {
                int v = value(scan, i);
                if (v != SamplerScan.UNKNOWN) {
                    pips(180, 64 + i * 16, v, Specimen.MAX_VALUE, GREEN);
                }
            }
            helix(166, t);
        }

        private void done(SamplerScreenState s) {
            line(266, 17, 277, 27, 3, GREEN, 1);
            line(277, 27, 297, 7, 3, GREEN, 1);
            SamplerScan scan = s.scan;
            for (int i = 0; i < 3; i++) {
                pips(74, 62 + i * 17, value(scan, i), Specimen.MAX_VALUE, GREEN);
            }
            for (int i = 0; i < s.traitCount; i++) {
                float cx = 22;
                float cy = 136 + i * 14;
                quad(cx, cy - 4, cx - 4, cy, cx, cy + 4, cx + 4, cy, s.traitColors[i], 1);
            }
        }

        /** Corner brackets around the target, breathing in and out. */
        private void brackets(float t, int rgb, float fade) {
            float k = Mth.sin(t * 5) * 2;
            float x0 = 107 - k;
            float y0 = 35 - k;
            float x1 = 213 + k;
            float y1 = 165 + k;
            float l = 18;
            float w = 2;
            rect(x0, y0, x0 + l, y0 + w, rgb, fade);
            rect(x0, y0, x0 + w, y0 + l, rgb, fade);
            rect(x1 - l, y0, x1, y0 + w, rgb, fade);
            rect(x1 - w, y0, x1, y0 + l, rgb, fade);
            rect(x0, y1 - w, x0 + l, y1, rgb, fade);
            rect(x0, y1 - l, x0 + w, y1, rgb, fade);
            rect(x1 - l, y1 - w, x1, y1, rgb, fade);
            rect(x1 - w, y1 - l, x1, y1, rgb, fade);
        }

        private void bar(float x, float y, float width, float height, float fraction, int rgb) {
            rect(x, y, x + width, y + height, TRACK, TRACK_ALPHA);
            rect(x, y, x + width * Mth.clamp(fraction, 0, 1), y + height, rgb, 1);
        }

        private void pips(float x, float y, int lit, int of, int rgb) {
            for (int i = 0; i < of; i++) {
                float px = x + i * 7;
                if (i < lit) {
                    rect(px, y, px + 5, y + 6, rgb, 1);
                } else {
                    rect(px, y, px + 5, y + 6, TRACK, TRACK_ALPHA);
                }
            }
        }

        /** The progress ring, lit clockwise from the top. */
        private void ring(float cx, float cy, float inner, float outer, float progress) {
            int lit = SamplerScreen.litSegments(progress, RING_SEGMENTS);
            float step = Mth.TWO_PI / RING_SEGMENTS;
            for (int i = 0; i < RING_SEGMENTS; i++) {
                float a0 = -Mth.HALF_PI + i * step;
                float a1 = a0 + step;
                float c0 = Mth.cos(a0);
                float s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1);
                float s1 = Mth.sin(a1);
                boolean on = i < lit;
                quad(cx + c0 * outer, cy + s0 * outer, cx + c0 * inner, cy + s0 * inner, cx + c1 * inner,
                        cy + s1 * inner, cx + c1 * outer, cy + s1 * outer, on ? GREEN : TRACK, on ? 1 : TRACK_ALPHA);
            }
        }

        /** Two strands and their rungs, drifting with time. */
        private void helix(float y, float t) {
            float phase = t * 48;
            for (float x = 13; x < 307; x += 3) {
                float a = Mth.sin((x + phase) * 0.085F) * 7;
                float b = Mth.sin((x + 3 + phase) * 0.085F) * 7;
                line(x, y + a, x + 3, y + b, 1.5F, GREEN, 1);
                line(x, y - a, x + 3, y - b, 1.5F, CYAN, 1);
            }
            for (float x = 13; x <= 307; x += 12) {
                float a = Mth.sin((x + phase) * 0.085F) * 7;
                line(x, y - a, x, y + a, 1, CYAN, 0.45F);
            }
        }

        private void rect(float x0, float y0, float x1, float y1, int rgb, float fade) {
            quad(x0, y0, x0, y1, x1, y1, x1, y0, rgb, fade);
        }

        private void line(float xa, float ya, float xb, float yb, float width, int rgb, float fade) {
            float dx = xb - xa;
            float dy = yb - ya;
            float length = Mth.sqrt(dx * dx + dy * dy);
            if (length < 1.0e-4F) {
                return;
            }
            float nx = dy / length * width / 2;
            float ny = -dx / length * width / 2;
            quad(xa + nx, ya + ny, xa - nx, ya - ny, xb - nx, yb - ny, xb + nx, yb + ny, rgb, fade);
        }

        /** One quad, wound the way vanilla's text quads are (canvas y down), whichever order the corners come in. */
        private void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int rgb,
                float fade) {
            int color = argb(rgb, alpha * fade);
            float cross = (x1 - x0) * (y2 - y1) - (y1 - y0) * (x2 - x1);
            if (cross <= 0) {
                vertex(x0, y0, color);
                vertex(x1, y1, color);
                vertex(x2, y2, color);
                vertex(x3, y3, color);
            } else {
                vertex(x0, y0, color);
                vertex(x3, y3, color);
                vertex(x2, y2, color);
                vertex(x1, y1, color);
            }
        }

        private void vertex(float x, float y, int color) {
            Matrix4f pose = matrix;
            VertexConsumer target = buffer;
            if (pose == null || target == null) {
                return;
            }
            pose.transformPosition(x, y, 0, vertex);
            target.addVertex(vertex.x(), vertex.y(), vertex.z()).setColor(color).setLight(LightTexture.FULL_BRIGHT);
        }
    }

    /**
     * The sampler's item model. In first person it gives {@link ItemRenderer} a custom-renderer stand-in for the
     * transformed tablet model, so {@link #renderByItem} draws the tablet and the screen.
     */
    private static final class HeldModel extends BakedModelWrapper<BakedModel> {
        /** The stand-in for the last first-person model; a new one only when that model changes (a reload). */
        private @Nullable FirstPerson firstPerson;

        HeldModel(BakedModel model) {
            super(model);
        }

        @Override
        @SuppressWarnings("ReferenceEquality") // the same baked model, not an equal one
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            BakedModel model = originalModel.applyTransform(context, pose, leftHand);
            if (!context.firstPerson()) {
                return model;
            }
            FirstPerson standIn = firstPerson;
            if (standIn == null || standIn.tablet() != model) {
                standIn = new FirstPerson(model);
                firstPerson = standIn;
            }
            tablet = model;
            return standIn;
        }
    }

    /** The tablet's first-person model as a custom renderer, so {@link ItemRenderer} calls {@link #renderByItem}. */
    private static final class FirstPerson extends BakedModelWrapper<BakedModel> {
        FirstPerson(BakedModel tablet) {
            super(tablet);
        }

        BakedModel tablet() {
            return originalModel;
        }

        @Override
        public boolean isCustomRenderer() {
            return true;
        }
    }
}
