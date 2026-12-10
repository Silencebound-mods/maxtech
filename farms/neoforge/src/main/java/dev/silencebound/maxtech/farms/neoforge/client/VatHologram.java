package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.farms.vat.VatPanel;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Lays out and paints a gel vat's hologram panel (mockup concept C): the lines of {@link VatPanelLines} in font pixels,
 * {@link #PIXEL} blocks each, text wrapped to the panel's width, bars as flat quads. The layout is made once per new
 * set of values; painting it allocates nothing. Client render thread only.
 */
final class VatHologram {
    /** One font pixel, in blocks. */
    static final float PIXEL = 1F / 80F;
    private static final int WIDTH_PIXELS = 120;
    /** The panel's width, in blocks. */
    static final float WIDTH = WIDTH_PIXELS * PIXEL;
    /** The tallest a panel gets, in blocks: a running vat's lines with a wrapped status line to spare. */
    static final float MAX_HEIGHT = 2F;
    private static final int PAD = 5;
    private static final int ROW = 10;
    private static final int TITLE_ROW = 12;
    /** The gap between the longest bar label and the bars, which then run to the panel's right padding. */
    private static final int BAR_GAP = 5;
    private static final int BAR_HEIGHT = 4;
    private static final int PROGRESS_ROW = 7;
    private static final int ICON_ROW = 11;
    private static final int ICON_SIZE = 9;
    private static final int ICON_STEP = 11;
    /** Icons stand this far off the panel's plane, in blocks, and are squashed to this share of their depth. */
    private static final float ICON_Z = 0.002F;
    private static final float ICON_FLATTEN = 0.02F;
    private static final int TEXT = 0xFFD8F5EA;
    private static final int LABEL = 0xFF9CCFBD;
    private static final int FILLED = 0xE0000000 | VatView.MINT;
    private static final int EMPTY = 0x70000000 | VatView.MINT;

    /** The vertex being written; render thread only. */
    private static final Vector3f CORNER = new Vector3f();

    private final Font font;

    VatHologram(Font font) {
        this.font = font;
    }

    /** A panel's laid-out content: text rows and bars at their places in font pixels from the top-left. */
    static final class Layout {
        static final Layout NONE = new Layout(0, 0, 0.5F);
        final FormattedCharSequence[] rows;
        final float[] rowY;
        final int[] rowColour;
        final float[] barX;
        final float[] barY;
        final float[] barWidth;
        final float[] barFill;
        final boolean[] barProgress;
        final float height;
        /** The top of the row left for icons ({@link VatPanelLines.Kind#ICONS}) in font pixels, or -1 for none. */
        float iconY = -1F;

        Layout(int rowCount, int barCount, float height) {
            rows = new FormattedCharSequence[rowCount];
            rowY = new float[rowCount];
            rowColour = new int[rowCount];
            barX = new float[barCount];
            barY = new float[barCount];
            barWidth = new float[barCount];
            barFill = new float[barCount];
            barProgress = new boolean[barCount];
            this.height = height;
        }

        /** The panel's height in blocks. */
        float height() {
            return height;
        }
    }

    /** Lays out {@code panel}'s lines, with {@code mobName} as its mob's name. */
    Layout layout(VatPanel panel, Component mobName) {
        return layout(VatPanelLines.of(panel, mobName));
    }

    /** Lays out {@code lines}, a gel vat's or a mineral vat's. */
    Layout layout(List<VatPanelLines.Line> lines) {
        return layout(lines, WIDTH_PIXELS);
    }

    /** Lays out {@code lines} in a panel {@code widthPixels} font pixels wide ({@link #PIXEL} blocks each). */
    Layout layout(List<VatPanelLines.Line> lines, int widthPixels) {
        int inner = widthPixels - 2 * PAD;
        int rowCount = 0;
        int barCount = 0;
        int labelWidth = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).kind() == VatPanelLines.Kind.BAR) {
                labelWidth = Math.max(labelWidth, font.width(lines.get(i).text()));
            }
        }
        int barX = PAD + labelWidth + BAR_GAP;
        List<List<FormattedCharSequence>> wrapped = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            VatPanelLines.Line line = lines.get(i);
            switch (line.kind()) {
                case BAR -> {
                    rowCount++;
                    barCount++;
                    wrapped.add(List.of());
                }
                case PROGRESS -> {
                    barCount++;
                    wrapped.add(List.of());
                }
                case ICONS -> wrapped.add(List.of());
                default -> {
                    wrapped.add(font.split(line.text(), inner));
                    rowCount += wrapped.get(i).size();
                }
            }
        }
        int y = PAD;
        for (int i = 0; i < lines.size(); i++) {
            VatPanelLines.Kind kind = lines.get(i).kind();
            y += kind == VatPanelLines.Kind.BAR
                    ? ROW
                    : kind == VatPanelLines.Kind.PROGRESS
                            ? PROGRESS_ROW
                            : kind == VatPanelLines.Kind.ICONS
                                    ? ICON_ROW
                                    : wrapped.get(i).size() * (kind == VatPanelLines.Kind.TITLE ? TITLE_ROW : ROW);
        }
        Layout out = new Layout(rowCount, barCount, Math.min(MAX_HEIGHT, (y + PAD - 2) * PIXEL));
        int row = 0;
        int bar = 0;
        y = PAD;
        for (int i = 0; i < lines.size(); i++) {
            VatPanelLines.Line line = lines.get(i);
            switch (line.kind()) {
                case BAR -> {
                    out.rows[row] = line.text().getVisualOrderText();
                    out.rowY[row] = y;
                    out.rowColour[row++] = LABEL;
                    out.barX[bar] = barX;
                    out.barY[bar] = y + 2;
                    out.barWidth[bar] = widthPixels - PAD - barX;
                    out.barFill[bar++] = line.bar();
                    y += ROW;
                }
                case PROGRESS -> {
                    out.barX[bar] = PAD;
                    out.barY[bar] = y + 2;
                    out.barWidth[bar] = inner;
                    out.barProgress[bar++] = true;
                    y += PROGRESS_ROW;
                }
                case ICONS -> {
                    out.iconY = y;
                    y += ICON_ROW;
                }
                default -> {
                    int colour = switch (line.kind()) {
                        case TITLE -> 0xFF000000 | VatView.MINT;
                        case STATUS -> switch (line.tone()) {
                            case OK -> StatusPalette.good();
                            case WARN -> StatusPalette.warn();
                            case ERROR -> StatusPalette.bad();
                            case OFF -> StatusPalette.dim();
                        };
                        default -> TEXT;
                    };
                    for (FormattedCharSequence part : wrapped.get(i)) {
                        out.rows[row] = part;
                        out.rowY[row] = y;
                        out.rowColour[row++] = colour;
                        y += line.kind() == VatPanelLines.Kind.TITLE ? TITLE_ROW : ROW;
                    }
                }
            }
        }
        return out;
    }

    /** Paints {@code view}'s layout in a panel {@code height} blocks high; {@code time} is game time plus partial. */
    void paint(VatView view, PoseStack pose, MultiBufferSource buffers, float height, float time) {
        VatPanel panel = view.source();
        long tick = (long) Math.floor(time);
        paint(view.layout(), panel == null ? 0F : panel.progress(tick, time - tick), pose, buffers, height);
    }

    /** Paints {@code layout} in a panel {@code height} blocks high, its progress bar filled to {@code progress}. */
    void paint(Layout layout, float progress, PoseStack pose, MultiBufferSource buffers, float height) {
        pose.pushPose();
        // Font pixels from the top-left, y down, as the font draws.
        pose.translate(0F, height, 0F);
        pose.scale(PIXEL, -PIXEL, PIXEL);
        Matrix4f matrix = pose.last().pose();
        // The bars first, all in one buffer, then the text.
        if (layout.barX.length > 0) {
            VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
            for (int i = 0; i < layout.barX.length; i++) {
                float fill = layout.barProgress[i] ? progress : layout.barFill[i];
                float x = layout.barX[i];
                float split = x + layout.barWidth[i] * fill;
                float y = layout.barY[i];
                quad(quads, matrix, x, y, split, y + BAR_HEIGHT, FILLED);
                quad(quads, matrix, split, y, x + layout.barWidth[i], y + BAR_HEIGHT, EMPTY);
            }
        }
        for (int i = 0; i < layout.rows.length; i++) {
            font.drawInBatch(layout.rows[i], PAD, layout.rowY[i], layout.rowColour[i], false, matrix, buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        pose.popPose();
    }

    /**
     * Paints {@code icons} (the first {@code count}) left to right in the row {@code layout} left for them, in a panel
     * {@code height} blocks high; the pose is the panel's plane, as for {@link #paint}. Flat sprites, lit full bright.
     */
    void paintIcons(Layout layout, ItemStack[] icons, int count, PoseStack pose, MultiBufferSource buffers,
            float height) {
        if (layout.iconY < 0F) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        float y = height - (layout.iconY + ICON_ROW / 2F) * PIXEL;
        for (int i = 0; i < count && i < icons.length; i++) {
            pose.pushPose();
            pose.translate((PAD + ICON_SIZE / 2F + i * ICON_STEP) * PIXEL, y, ICON_Z);
            pose.scale(ICON_SIZE * PIXEL, ICON_SIZE * PIXEL, ICON_SIZE * PIXEL * ICON_FLATTEN);
            Minecraft.getInstance().getItemRenderer().renderStatic(icons[i], ItemDisplayContext.GUI,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, level, 0);
            pose.popPose();
        }
    }

    /** How many icons fit in a panel {@code widthPixels} wide. */
    static int iconsFit(int widthPixels) {
        return Math.max(0, (widthPixels - 2 * PAD + ICON_STEP - ICON_SIZE) / ICON_STEP);
    }

    private static void quad(VertexConsumer out, Matrix4f matrix, float x0, float y0, float x1, float y1, int argb) {
        if (x1 <= x0) {
            return;
        }
        vertex(out, matrix, x0, y0, argb);
        vertex(out, matrix, x0, y1, argb);
        vertex(out, matrix, x1, y1, argb);
        vertex(out, matrix, x1, y0, argb);
    }

    /** One vertex, transformed into a reused vector: {@code addVertex(Matrix4f, ...)} makes a new one per vertex. */
    private static void vertex(VertexConsumer out, Matrix4f matrix, float x, float y, int argb) {
        matrix.transformPosition(x, y, 0F, CORNER);
        out.addVertex(CORNER.x(), CORNER.y(), CORNER.z()).setColor(argb);
    }
}
