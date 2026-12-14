package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.StyleSettings;
import dev.silencebound.maxtech.storage.display.StyleTexts;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The styled faces of a screen ({@link DisplayMode#styled()}): big number with a trend arrow, progress, status light,
 * gauge, ring and sparkline. They draw from the view's last value, maximum and sampled window only, so a face costs
 * nothing on the server and nothing while nobody looks. Each face's texts are made once per change of value, target or
 * language and kept in the view ({@link DisplayView#cacheText}). Client render thread; quads and text through
 * {@link ScreenPainter}'s helpers.
 */
final class StyleFaces {
    /** The texts of one face. */
    private record Face(FormattedCharSequence main, FormattedCharSequence sub, FormattedCharSequence extra) {
    }

    private static final float PI = (float) Math.PI;

    private StyleFaces() {
    }

    /**
     * Draws {@code settings}' face into the area between the picture's border and the source name on top, whose bottom
     * is {@code top}.
     */
    static void draw(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            DisplayView view, DisplaySettings settings, float margin, float inner, float w, float label, float top,
            int accent, float small, int generation, @Nullable ScreenIcon icon) {
        DisplayMode mode = settings.mode();
        DisplaySourceKind source = settings.source();
        StyleSettings style = settings.style();
        long value = view.value();
        long max = source.hasMax() ? view.max() : 0;
        long target = DisplayStyles.reference(style.target(), max, 0);
        long reference = mode == DisplayMode.GAUGE || mode == DisplayMode.RING
                ? DisplayStyles.reference(style.target(), max, view.peak())
                : target;
        double fraction = DisplayStyles.fraction(value, reference);
        long first = view.samples() > 1 ? view.sampleAt(0) : value;
        float x0 = inner;
        float x1 = w - inner;
        // Above the OFFLINE or NO POWER line the painter draws at the bottom, while there is one.
        float y0 = margin + label * (view.status() == DisplayUpdate.ONLINE ? 0.5F : 1.7F);
        float y1 = top - label * 0.2F;
        if (y1 <= y0 || x1 <= x0) {
            return;
        }
        Face face = face(view, settings, source, mode, value, reference, first, generation);
        switch (mode) {
            case BIG -> big(pose, collector, font, quads, face, DisplayStyles.trend(first, value), x0, y0, x1, y1,
                    label, accent, icon);
            case PROGRESS -> progress(pose, collector, font, quads, face, fraction, reference > 0, x0, y0, x1, y1,
                    label, accent, small, icon);
            case LIGHT -> light(pose, collector, font, quads, face, fraction, style, reference > 0, x0, y0, x1, y1,
                    label, accent, icon);
            case ETA -> eta(pose, collector, font, face, x0, y0, x1, y1, label, accent);
            case GAUGE -> gauge(pose, collector, font, quads, face, fraction, x0, y0, x1, y1, label, accent);
            case RING -> ring(pose, collector, font, quads, face, fraction, x0, y0, x1, y1, label, accent);
            default -> spark(pose, collector, font, quads, view, face, max, x0, y0, x1, y1, accent, small);
        }
    }

    /** The face's texts for the current numbers, from the view's cache when nothing they depend on changed. */
    private static Face face(DisplayView view, DisplaySettings settings, DisplaySourceKind source, DisplayMode mode,
            long value, long reference, long first, int generation) {
        long delta = value - first;
        long key = value * 31 + reference * 17 + delta * 13 + view.samples();
        int tag = source.id() * 16 + mode.id() + ScreenPainter.unitTag(settings);
        if (view.cachedText(key, tag, generation) instanceof Face cached) {
            return cached;
        }
        String compact = AmountFormat.compact(value);
        FormattedCharSequence unit = Component.translatable(ScreenPainter.unitKey(settings), compact)
                .getVisualOrderText();
        FormattedCharSequence empty = FormattedCharSequence.EMPTY;
        String percent = Long.toString(Math.round(DisplayStyles.fraction(value, reference) * 100));
        Face face = switch (mode) {
            case BIG -> {
                int seconds = Math.max(1, (view.samples() - 1) * settings.windowSeconds() / DisplayView.SAMPLES);
                String change = (delta > 0 ? "+" : delta < 0 ? "-" : "") + AmountFormat.compact(Math.abs(delta));
                yield new Face(unit, Component.translatable(StyleTexts.TREND, change, seconds).getVisualOrderText(),
                        empty);
            }
            case PROGRESS -> new Face(
                    reference > 0
                            ? Component.translatable(StyleTexts.PROGRESS, AmountFormat.full(value),
                                    AmountFormat.full(reference)).getVisualOrderText()
                            : unit,
                    reference > 0 ? Component.translatable(StyleTexts.PERCENT, percent).getVisualOrderText() : empty,
                    empty);
            case LIGHT -> {
                int tone = DisplayStyles.tone(DisplayStyles.fraction(value, reference) * 100, settings.style());
                String mark = reference > 0 ? ScreenPainter.toneMark(tone) : "";
                yield new Face(unit,
                        reference > 0
                                ? Component.literal(mark).append(Component.translatable(StyleTexts.PERCENT, percent))
                                        .getVisualOrderText()
                                : empty,
                        empty);
            }
            case ETA -> {
                long span = (long) Math.max(0, view.samples() - 1)
                        * Math.max(1, settings.windowSeconds() * 20 / DisplayView.SAMPLES);
                long eta = DisplayStyles.eta(first, value, span, value, reference);
                Component main;
                if (view.samples() < 2) {
                    main = Component.translatable(StyleTexts.ETA_MEASURING);
                } else if (eta != 0) {
                    int unitOf = DisplayStyles.unit(eta);
                    Component time = Component.translatable(StyleTexts.unit(unitOf), DisplayStyles.amount(eta, unitOf));
                    main = Component.translatable(eta > 0 ? StyleTexts.ETA_FULL : StyleTexts.ETA_EMPTY, time);
                } else if (reference > 0 && value >= reference) {
                    main = Component.translatable(StyleTexts.ETA_AT_FULL);
                } else if (value <= 0) {
                    main = Component.translatable(StyleTexts.ETA_AT_EMPTY);
                } else {
                    main = Component.translatable(StyleTexts.ETA_STEADY);
                }
                yield new Face(main.getVisualOrderText(), unit, empty);
            }
            case GAUGE -> new Face(unit, Component.literal("0").getVisualOrderText(),
                    Component.literal(AmountFormat.compact(reference)).getVisualOrderText());
            case RING -> new Face(Component.translatable(StyleTexts.PERCENT, percent).getVisualOrderText(),
                    Component.literal(compact).getVisualOrderText(), empty);
            default -> new Face(unit, empty, empty);
        };
        view.cacheText(face, key, tag, generation);
        return face;
    }

    /** The height that fits {@code text} in {@code maxWidth} blocks when drawn {@code height} blocks tall. */
    private static float fit(Font font, FormattedCharSequence text, float height, float maxWidth) {
        float width = Math.max(1, font.width(text)) * height / font.lineHeight;
        return width > maxWidth ? height * maxWidth / width : height;
    }

    private static float width(Font font, FormattedCharSequence text, float height) {
        return font.width(text) * height / font.lineHeight;
    }

    private static void big(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Face face, int trend, float x0, float y0, float x1, float y1, float label, int accent,
            @Nullable ScreenIcon icon) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float arrow = Math.min(ah * 0.3F, aw * 0.15F);
        float gap = arrow * 0.3F;
        float nominal = ah * 0.42F;
        float iconSize = icon == null ? 0 : IconLayout.size(nominal, aw, ah);
        float height = fit(font, face.main(), nominal, aw - arrow - gap - IconLayout.reserve(iconSize));
        iconSize = icon == null ? 0 : IconLayout.size(height, aw, ah);
        float reserve = IconLayout.reserve(iconSize);
        float textWidth = width(font, face.main(), height);
        float left = (x0 + x1) / 2 - (reserve + textWidth + gap + arrow) / 2;
        float base = y0 + ah * 0.32F;
        if (icon != null) {
            icon.draw(pose, collector, left, IconLayout.y(base, height, iconSize), iconSize);
        }
        ScreenPainter.text(pose, collector, font, face.main(), left + reserve, base, height, accent, false, 0);
        float ax = left + reserve + textWidth + gap;
        float ay = base + height / 2 - arrow / 2;
        int colour = ScreenPainter.alpha(accent, 0xE0);
        if (trend > 0) {
            quads.tri(ax + arrow / 2, ay + arrow, ax, ay + arrow * 0.45F, ax + arrow, ay + arrow * 0.45F, colour);
            quads.rect(ax + arrow * 0.35F, ay, ax + arrow * 0.65F, ay + arrow * 0.5F, colour);
        } else if (trend < 0) {
            quads.tri(ax + arrow / 2, ay, ax + arrow, ay + arrow * 0.55F, ax, ay + arrow * 0.55F, colour);
            quads.rect(ax + arrow * 0.35F, ay + arrow * 0.5F, ax + arrow * 0.65F, ay + arrow, colour);
        } else {
            quads.rect(ax, ay + arrow * 0.35F, ax + arrow * 0.55F, ay + arrow * 0.65F, colour);
            quads.tri(ax + arrow, ay + arrow / 2, ax + arrow * 0.5F, ay + arrow, ax + arrow * 0.5F, ay, colour);
        }
        float subHeight = Math.min(label * 0.9F, ah * 0.14F);
        ScreenPainter.text(pose, collector, font, face.sub(), (x0 + x1) / 2, y0 + ah * 0.08F,
                fit(font, face.sub(), subHeight, aw), ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void eta(PoseStack pose, SubmitNodeCollector collector, Font font, Face face, float x0, float y0,
            float x1, float y1, float label, int accent) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float height = fit(font, face.main(), ah * 0.4F, aw);
        ScreenPainter.text(pose, collector, font, face.main(), (x0 + x1) / 2, y0 + ah * 0.38F, height, accent, true, 0);
        float subHeight = Math.min(label * 0.9F, ah * 0.16F);
        ScreenPainter.text(pose, collector, font, face.sub(), (x0 + x1) / 2, y0 + ah * 0.1F,
                fit(font, face.sub(), subHeight, aw), ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void progress(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Face face, double fraction, boolean known, float x0, float y0, float x1, float y1, float label, int accent,
            float small, @Nullable ScreenIcon icon) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float nominal = ah * 0.34F;
        float iconSize = icon == null ? 0 : IconLayout.size(nominal, aw, ah);
        float height = fit(font, face.main(), nominal, aw - IconLayout.reserve(iconSize));
        iconSize = icon == null ? 0 : IconLayout.size(height, aw, ah);
        float reserve = IconLayout.reserve(iconSize);
        float left = (x0 + x1) / 2 - (reserve + width(font, face.main(), height)) / 2;
        float base = y0 + ah * 0.46F;
        if (icon != null) {
            icon.draw(pose, collector, left, IconLayout.y(base, height, iconSize), iconSize);
        }
        ScreenPainter.text(pose, collector, font, face.main(), left + reserve, base, height, accent, false, 0);
        float barHeight = Math.max(0.03F, 0.07F * small);
        float barY = y0 + ah * 0.3F;
        quads.rect(x0, barY, x1, barY + barHeight, ScreenPainter.alpha(accent, 0x30));
        if (known) {
            quads.fillRect(x0, barY, x0 + aw * (float) fraction, barY + barHeight, ScreenPainter.alpha(accent, 0xC0));
        }
        float subHeight = Math.min(label * 0.9F, ah * 0.16F);
        ScreenPainter.text(pose, collector, font, face.sub(), (x0 + x1) / 2, y0 + ah * 0.05F, subHeight,
                ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void light(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Face face, double fraction, StyleSettings style, boolean known, float x0, float y0, float x1, float y1,
            float label, int accent, @Nullable ScreenIcon icon) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float radius = Math.min(ah * 0.42F, aw * 0.2F);
        float cx = x0 + radius * 1.1F;
        float cy = (y0 + y1) / 2;
        int tone = known ? DisplayStyles.tone(fraction * 100, style) : ScreenRows.DIM;
        int colour = ScreenPainter.toneColour(tone, accent);
        quads.arc(cx, cy, 0, radius, 0, 2 * PI, ScreenPainter.alpha(colour, 0xE0));
        quads.arc(cx, cy, radius * 1.08F, radius * 1.22F, 0, 2 * PI, ScreenPainter.alpha(colour, 0x70));
        float textLeft = cx + radius * 1.5F;
        float textWidth = x1 - textLeft;
        float nominal = ah * 0.3F;
        float iconSize = icon == null ? 0 : IconLayout.size(nominal, textWidth, ah);
        float height = fit(font, face.main(), nominal, textWidth - IconLayout.reserve(iconSize));
        iconSize = icon == null ? 0 : IconLayout.size(height, textWidth, ah);
        if (icon != null) {
            icon.draw(pose, collector, textLeft, IconLayout.y(cy - height * 0.1F, height, iconSize), iconSize);
        }
        ScreenPainter.text(pose, collector, font, face.main(), textLeft + IconLayout.reserve(iconSize),
                cy - height * 0.1F, height, accent, false, 0);
        float subHeight = Math.min(label * 1.1F, ah * 0.2F);
        ScreenPainter.text(pose, collector, font, face.sub(), textLeft, cy - height * 0.1F - subHeight * 1.3F,
                fit(font, face.sub(), subHeight, textWidth), colour, false, 0);
    }

    private static void gauge(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Face face, double fraction, float x0, float y0, float x1, float y1, float label, int accent) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float radius = Math.min(aw * 0.46F, ah * 0.66F);
        float cx = (x0 + x1) / 2;
        float cy = y0 + ah * 0.3F;
        float inner = radius * 0.78F;
        float start = -PI / 2;
        float angle = start + PI * (float) fraction;
        quads.arc(cx, cy, inner, radius, start, PI / 2, ScreenPainter.alpha(accent, 0x30));
        quads.fillArc(cx, cy, inner, radius, start, angle, ScreenPainter.alpha(accent, 0xB0));
        for (int i = 0; i <= 4; i++) {
            float tick = start + PI * i / 4F;
            float s = (float) Math.sin(tick);
            float c = (float) Math.cos(tick);
            quads.segment(cx + s * radius * 1.04F, cy + c * radius * 1.04F, cx + s * radius * 1.12F,
                    cy + c * radius * 1.12F, Math.max(0.006F, radius * 0.03F), ScreenPainter.alpha(accent, 0x90));
        }
        quads.segment(cx, cy, cx + (float) Math.sin(angle) * inner * 0.95F,
                cy + (float) Math.cos(angle) * inner * 0.95F, Math.max(0.01F, radius * 0.05F),
                ScreenPainter.alpha(accent, 0xFF));
        quads.fillArc(cx, cy, 0, radius * 0.07F, 0, 2 * PI, ScreenPainter.alpha(accent, 0xFF));
        float height = fit(font, face.main(), Math.min(ah * 0.2F, radius * 0.4F), aw * 0.6F);
        ScreenPainter.text(pose, collector, font, face.main(), cx, y0 + label * 0.1F, height, accent, true, 0);
        float small = Math.min(label * 0.8F, radius * 0.25F);
        ScreenPainter.text(pose, collector, font, face.sub(), cx - (inner + radius) / 2, cy - small * 1.3F, small,
                ScreenPainter.alpha(accent, 0xB0), true, 0);
        ScreenPainter.text(pose, collector, font, face.extra(), cx + (inner + radius) / 2, cy - small * 1.3F, small,
                ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void ring(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Face face, double fraction, float x0, float y0, float x1, float y1, float label, int accent) {
        float radius = Math.min((x1 - x0) * 0.46F, (y1 - y0) * 0.48F);
        float cx = (x0 + x1) / 2;
        float cy = (y0 + y1) / 2;
        quads.arc(cx, cy, radius * 0.76F, radius, 0, 2 * PI, ScreenPainter.alpha(accent, 0x30));
        quads.fillArc(cx, cy, radius * 0.76F, radius, 0, 2 * PI * (float) fraction, ScreenPainter.alpha(accent, 0xC0));
        float inside = radius * 1.4F;
        float height = fit(font, face.main(), radius * 0.5F, inside);
        ScreenPainter.text(pose, collector, font, face.main(), cx, cy - height * 0.1F, height, accent, true, 0);
        float small = Math.min(label * 0.9F, radius * 0.25F);
        ScreenPainter.text(pose, collector, font, face.sub(), cx, cy - height * 0.1F - small * 1.4F,
                fit(font, face.sub(), small, inside), ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void spark(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            DisplayView view, Face face, long max, float x0, float y0, float x1, float y1, int accent, float small) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float split = x0 + aw * 0.42F;
        float height = fit(font, face.main(), ah * 0.34F, split - x0);
        ScreenPainter.text(pose, collector, font, face.main(), x0, y0 + ah * 0.5F - height / 2, height, accent, false,
                0);
        ScreenPainter.graph(quads, view, DisplayMode.LINE, split + aw * 0.04F, y0 + ah * 0.12F, x1, y1 - ah * 0.12F,
                accent, small, max);
    }
}
