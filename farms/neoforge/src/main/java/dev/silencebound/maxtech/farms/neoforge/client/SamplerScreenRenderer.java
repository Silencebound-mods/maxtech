package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerScan;
import dev.silencebound.maxtech.farms.sampler.SamplerScreen;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Draws the sampler's screen on the glass of the held tablet, in the first-person item model only (a special model next
 * to the tablet, so it follows every hand animation): coloured quads and vanilla text in a 320 by 200 canvas laid over
 * the screen face, full bright, at the screen's resolution rather than in the texture. Nothing is drawn while the glass
 * is clear. Layout follows the "Simple tablet" mockup. Client main thread only.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
public final class SamplerScreenRenderer implements SpecialModelRenderer<SamplerScreenState> {
    private static final SamplerScreenRenderer INSTANCE = new SamplerScreenRenderer();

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

    private SamplerScreenRenderer() {
    }

    @SubscribeEvent
    static void register(RegisterSpecialModelRendererEvent event) {
        event.register(MaxtechFarms.id("sampler_screen"), Unbaked.MAP_CODEC);
    }

    /** The special model for the sampler's item model (datagen). */
    public static SpecialModelRenderer.Unbaked<?> model() {
        return Unbaked.INSTANCE;
    }

    /** The colour of a trait's marker, as in the mockup. */
    static int traitColor(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> AMBER;
            case FRUGAL -> CYAN;
            case HARDY -> GREEN;
        };
    }

    @Override
    public @Nullable SamplerScreenState extractArgument(ItemStack stack) {
        SamplerScreenState state = SamplerScreenState.INSTANCE;
        return state.frame() ? state : null;
    }

    @Override
    public void submit(@Nullable SamplerScreenState state, PoseStack pose, SubmitNodeCollector collector,
            int lightCoords, int overlayCoords, boolean hasFoil, int outlineColor) {
        if (state == null) {
            return;
        }
        pose.pushPose();
        pose.translate(LEFT, TOP, FRONT);
        pose.scale(UNIT, -UNIT, UNIT);
        collector.submitCustomGeometry(pose, RenderTypes.textBackground(), fills);
        Text text = this.text.start(pose, collector, state.alpha);
        switch (state.state) {
            case TARGETING -> targetingText(state, text);
            case SCANNING -> scanningText(state, text);
            case DONE -> doneText(state, text);
            case ERROR -> errorText(state, text);
            case EMPTY -> {
            }
        }
        pose.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        // Only drawn in first person; the tablet model gives the extents.
    }

    private static void targetingText(SamplerScreenState s, Text t) {
        t.left(s.name, 14, 10, 2, WHITE);
        t.left(s.species, 14, 30, 1, CYAN);
        t.left(s.hp, 14, 45, 1, DIM);
        t.left(s.healthText, 138, 45, 1, WHITE);
        t.right(s.distance, 306, 10, 1.5F, CYAN);
        t.right(s.inRange, 306, 26, 1, GREEN);
        t.right(s.stock, 306, 160, 1, DIM);
        t.centre(s.hint, 160, 182, 1, GREEN, pulse(s.seconds()));
    }

    private static void scanningText(SamplerScreenState s, Text t) {
        t.centre(s.percent, 60, 87, 2, WHITE, 1);
        t.centre(s.scanning, 60, 140, 1, GREEN, 1);
        t.left(s.name, 120, 10, 1.5F, WHITE);
        t.left(s.species, 120, 26, 1, CYAN);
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
        private @Nullable SubmitNodeCollector collector;
        private float alpha;

        Text start(PoseStack canvas, SubmitNodeCollector target, float opacity) {
            pose = canvas;
            collector = target;
            alpha = opacity;
            return this;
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
            SubmitNodeCollector collector = this.collector;
            if (a < 0.02F || line.width == 0 || pose == null || collector == null) {
                return;
            }
            pose.pushPose();
            pose.translate(x, y, TEXT_LIFT);
            pose.scale(scale, scale, scale);
            collector.submitText(pose, 0, 0, line.sequence, true, Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT,
                    argb(rgb, a), 0, 0);
            pose.popPose();
        }
    }

    /**
     * The screen's quads (brackets, bars, pips, the ring, the helix), drawn into the text background buffer in the
     * feature pass. Reads {@link SamplerScreenState#INSTANCE}; reuses its vectors, so nothing is allocated per frame.
     */
    private static final class Fills implements SubmitNodeCollector.CustomGeometryRenderer {
        private final Vector3f vertex = new Vector3f();
        private @Nullable Matrix4f matrix;
        private @Nullable VertexConsumer buffer;
        private float alpha;

        @Override
        public void render(PoseStack.Pose pose, VertexConsumer target) {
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
            float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
            float progress = player == null || !player.isUsingItem()
                    ? 1
                    : Mth.clamp(
                            player.getTicksUsingItem(partial) / Math.max(1, player.getUseItem().getUseDuration(player)),
                            0, 1);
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
            target.addVertex(vertex.x(), vertex.y(), vertex.z()).setColor(color).setLight(LightCoordsUtil.FULL_BRIGHT);
        }
    }

    /** The {@code maxtech_farms:sampler_screen} special model; it has no settings. */
    record Unbaked() implements SpecialModelRenderer.Unbaked<SamplerScreenState> {
        static final Unbaked INSTANCE = new Unbaked();
        static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(INSTANCE);

        @Override
        public SpecialModelRenderer<SamplerScreenState> bake(SpecialModelRenderer.BakingContext context) {
            return SamplerScreenRenderer.INSTANCE;
        }

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }
    }
}
