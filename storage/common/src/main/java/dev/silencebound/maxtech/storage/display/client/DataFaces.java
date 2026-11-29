package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.text.RichText;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.StyleTexts;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import dev.silencebound.maxtech.storage.network.NetworkNotices;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The faces that show more than one number: the item icon grid and table of {@link DisplaySourceKind#TOP_ITEMS}, the
 * stacked bar of {@link DisplaySourceKind#STORAGE_KINDS}, the hourly bars of a history chart and the ticker. They draw
 * from what the view holds (the lists and values the server sent, the chart's points), lay their texts out once per
 * change, size, language and keep them in the view, and allocate nothing per frame but the item models' per-frame
 * resolution that list screens do too. Client render thread; quads and text through {@link ScreenPainter}'s helpers.
 */
final class DataFaces {
    private static final int GAP_PIXELS = 4;
    private static final int FLUID_COLOUR = 0xFF4DA3FF;
    private static final int OTHER_COLOUR = 0xFFF0B44C;
    /** Ticks the ticker takes to move on by one character. */
    private static final int TICKER_TICKS = 4;
    private static final String TICKER_GAP = "    ";
    private static final String TICKER_JOIN = "  |  ";

    /** One item of the top list laid out. */
    private record TopEntry(ItemStack icon, ItemStackRenderState model, FormattedCharSequence name,
            FormattedCharSequence count, FormattedCharSequence rate, int rateWidth, int countWidth, int tone) {
    }

    private record TopLaid(List<TopEntry> entries, FormattedCharSequence empty) {
    }

    /** The stacked bar's texts. */
    private record StackFace(FormattedCharSequence main, FormattedCharSequence items, FormattedCharSequence fluids,
            FormattedCharSequence other, FormattedCharSequence none) {
    }

    /** The hourly bars of one chart, made again when the chart's points, window or language change. */
    private record HourBars(LongList values, long high, FormattedCharSequence max, FormattedCharSequence ago,
            FormattedCharSequence now) {
    }

    /** The ticker's line and the window of it shown at {@code step}. */
    private static final class Ticker {
        final String base;
        int step = Integer.MIN_VALUE;
        int pixels;
        FormattedCharSequence window = FormattedCharSequence.EMPTY;
        int windowWidth;

        Ticker(String base) {
            this.base = base;
        }
    }

    private DataFaces() {
    }

    // The item grid and table

    /** Draws the top items of {@code view} as a grid or, in {@link DisplayMode#TABLE}, a table, in the area given. */
    static void top(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            DisplayView view, DisplayMode mode, float x0, float y0, float x1, float y1, float label, float w, float h,
            int accent, int generation) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        if (aw <= 0 || ah <= 0) {
            return;
        }
        float pixel = label / font.lineHeight;
        boolean table = mode != DisplayMode.GRID;
        int key = (((generation * 31 + view.topVersion()) * 31 + mode.id()) * 31 + Float.floatToIntBits(w)) * 31
                + Float.floatToIntBits(h);
        TopLaid laid;
        if (view.cachedTop(key) instanceof TopLaid cached) {
            laid = cached;
        } else {
            laid = layTop(view.top(), font, table, (int) (aw / pixel));
            view.cacheTop(laid, key);
        }
        if (laid.entries().isEmpty()) {
            ScreenPainter.text(pose, collector, font, laid.empty(), (x0 + x1) / 2, (y0 + y1) / 2 - label / 2, label,
                    ScreenPainter.alpha(accent, 0x80), true, aw);
            return;
        }
        if (table) {
            table(pose, collector, font, quads, laid, x0, y0, x1, y1, label, pixel, accent);
        } else {
            grid(pose, collector, font, laid, x0, y0, x1, y1, label, accent);
        }
    }

    private static TopLaid layTop(TopItems top, Font font, boolean table, int pixels) {
        int count = top.entries().size();
        FormattedCharSequence[] counts = new FormattedCharSequence[count];
        FormattedCharSequence[] rates = new FormattedCharSequence[count];
        int countWidth = 0;
        int rateWidth = 0;
        for (int i = 0; i < count; i++) {
            TopItems.Entry entry = top.entries().get(i);
            counts[i] = Component.literal(AmountFormat.compact(entry.count())).getVisualOrderText();
            long rate = entry.perMinute();
            String signed = rate > 0
                    ? "+" + AmountFormat.compact(rate)
                    : rate < 0 ? "-" + AmountFormat.compact(-rate) : "0";
            rates[i] = Component.translatable(StyleTexts.RATE, signed).getVisualOrderText();
            countWidth = Math.max(countWidth, font.width(counts[i]));
            rateWidth = Math.max(rateWidth, font.width(rates[i]));
        }
        int nameWidth = Math.max(1, pixels - countWidth - rateWidth - GAP_PIXELS * 3 - RichLayout.ICON - 2);
        List<TopEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            TopItems.Entry entry = top.entries().get(i);
            ItemStack icon = new ItemStack(entry.item());
            FormattedCharSequence name = FormattedCharSequence.EMPTY;
            if (table) {
                List<FormattedCharSequence> split = font.split(icon.getHoverName(), nameWidth);
                name = split.isEmpty() ? FormattedCharSequence.EMPTY : split.getFirst();
            }
            int tone = entry.perMinute() > 0
                    ? ScreenRows.GOOD
                    : entry.perMinute() < 0 ? ScreenRows.BAD : ScreenRows.DIM;
            entries.add(new TopEntry(icon, new ItemStackRenderState(), name, counts[i], rates[i], rateWidth, countWidth,
                    tone));
        }
        return new TopLaid(entries, Component.translatable(StyleTexts.TOP_EMPTY).getVisualOrderText());
    }

    private static void icon(PoseStack pose, SubmitNodeCollector collector, TopEntry entry, float x, float y,
            float size) {
        Minecraft minecraft = Minecraft.getInstance();
        // Resolved each frame, like the list screens' icons, so a resource reload never leaves a stale model.
        minecraft.getItemModelResolver().updateForTopItem(entry.model(), entry.icon(), ItemDisplayContext.GUI,
                minecraft.level, null, 0);
        pose.pushPose();
        pose.translate(x + size / 2, y + size / 2, 0.01F);
        pose.scale(size, size, size * 0.05F);
        entry.model().submit(pose, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    private static void table(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            TopLaid laid, float x0, float y0, float x1, float y1, float label, float pixel, int accent) {
        float step = ScreenRows.step(label);
        int fit = Math.max(1, (int) ((y1 - y0) / step));
        int rows = Math.min(fit, laid.entries().size());
        for (int i = 0; i < rows; i++) {
            TopEntry entry = laid.entries().get(i);
            float bottom = y1 - i * step - label * 1.05F;
            float rateRight = x1;
            float countRight = x1 - (entry.rateWidth() + GAP_PIXELS) * pixel;
            if (i % 2 == 0) {
                quads.rect(x0 - label * 0.15F, bottom - label * 0.12F, x1 + label * 0.15F, bottom + label * 1.1F,
                        ScreenPainter.alpha(accent, 0x14));
            }
            float size = RichLayout.ICON * pixel;
            icon(pose, collector, entry, x0, bottom, size);
            float nameX = x0 + (RichLayout.ICON + 2) * pixel;
            ScreenPainter.text(pose, collector, font, entry.name(), nameX, bottom, label, accent, false, 0);
            ScreenPainter.text(pose, collector, font, entry.count(), countRight, bottom, label, accent, false, -1);
            ScreenPainter.text(pose, collector, font, entry.rate(), rateRight, bottom, label,
                    ScreenPainter.alpha(ScreenPainter.toneColour(entry.tone(), accent), 0xC0), false, -1);
        }
    }

    private static void grid(PoseStack pose, SubmitNodeCollector collector, Font font, TopLaid laid, float x0, float y0,
            float x1, float y1, float label, int accent) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float minCell = label * 2.4F;
        int shown = laid.entries().size();
        int cols = 1;
        float cell = 0;
        for (; shown >= 1; shown--) {
            cell = 0;
            for (int c = 1; c <= shown; c++) {
                int perColumn = (shown + c - 1) / c;
                float size = Math.min(aw / c, ah / perColumn);
                if (size > cell) {
                    cell = size;
                    cols = c;
                }
            }
            if (cell >= minCell) {
                break;
            }
        }
        shown = Math.max(1, shown);
        int rows = (shown + cols - 1) / cols;
        float left = x0 + (aw - cols * cell) / 2;
        float top = y1 - (ah - rows * cell) / 2;
        float icon = cell * 0.5F;
        float text = Math.min(label * 0.95F, cell * 0.24F);
        for (int i = 0; i < shown; i++) {
            TopEntry entry = laid.entries().get(i);
            float cx = left + (i % cols) * cell + cell / 2;
            int row = i / cols;
            float cy = top - row * cell;
            icon(pose, collector, entry, cx - icon / 2, cy - cell * 0.12F - icon, icon);
            ScreenPainter.text(pose, collector, font, entry.count(), cx, cy - cell * 0.12F - icon - text * 1.35F, text,
                    accent, true, cell);
        }
    }

    // The stacked bar

    /** Draws the bytes by kind ({@link DisplayView#values()}: items, fluids, other) against the capacity. */
    static void stack(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            DisplayView view, float x0, float y0, float x1, float y1, float label, int accent, int generation) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        long total = view.max();
        LongList values = view.values();
        long items = values.size() > 0 ? values.getLong(0) : view.value();
        long fluids = values.size() > 1 ? values.getLong(1) : 0;
        long other = values.size() > 2 ? values.getLong(2) : 0;
        long key = items * 31 + fluids * 17 + other * 13 + total * 7;
        StackFace face;
        if (view.cachedText(key, DisplaySourceKind.STORAGE_KINDS.id() * 16 + DisplayMode.STACK.id(),
                generation) instanceof StackFace cached) {
            face = cached;
        } else {
            long used = items + fluids + other;
            String percent = Long.toString(Math.round(DisplayStyles.fraction(used, total) * 100));
            face = new StackFace(Component.translatable(StyleTexts.PERCENT, percent).getVisualOrderText(),
                    Component.translatable(StyleTexts.STACK_ITEMS, AmountFormat.compact(items)).getVisualOrderText(),
                    Component.translatable(StyleTexts.STACK_FLUIDS, AmountFormat.compact(fluids)).getVisualOrderText(),
                    Component.translatable(StyleTexts.STACK_OTHER, AmountFormat.compact(other)).getVisualOrderText(),
                    Component.translatable(StyleTexts.NO_CELLS).getVisualOrderText());
            view.cacheText(face, key, DisplaySourceKind.STORAGE_KINDS.id() * 16 + DisplayMode.STACK.id(), generation);
        }
        if (total <= 0) {
            ScreenPainter.text(pose, collector, font, face.none(), (x0 + x1) / 2, (y0 + y1) / 2 - label / 2, label,
                    ScreenPainter.alpha(accent, 0x80), true, aw);
            return;
        }
        float barHeight = ah * 0.22F;
        float barY = y0 + ah * 0.38F;
        quads.rect(x0, barY, x1, barY + barHeight, ScreenPainter.alpha(accent, 0x30));
        float at = x0;
        at = segment(quads, at, x0, aw, items, total, barY, barHeight, accent);
        at = segment(quads, at, x0, aw, fluids, total, barY, barHeight, FLUID_COLOUR);
        segment(quads, at, x0, aw, other, total, barY, barHeight, OTHER_COLOUR);
        float height = Math.min(ah * 0.3F, label * 1.6F);
        ScreenPainter.text(pose, collector, font, face.main(), (x0 + x1) / 2, barY + barHeight + ah * 0.08F, height,
                accent, true, aw);
        float legend = Math.min(label * 0.9F, ah * 0.16F);
        float third = aw / 3;
        legend(pose, collector, font, quads, face.items(), x0, y0 + ah * 0.06F, legend, third, accent);
        legend(pose, collector, font, quads, face.fluids(), x0 + third, y0 + ah * 0.06F, legend, third, FLUID_COLOUR);
        legend(pose, collector, font, quads, face.other(), x0 + 2 * third, y0 + ah * 0.06F, legend, third,
                OTHER_COLOUR);
    }

    private static float segment(ScreenPainter.Quads quads, float at, float x0, float aw, long bytes, long total,
            float y, float height, int colour) {
        if (bytes <= 0) {
            return at;
        }
        float end = Math.min(x0 + aw, at + aw * (float) Math.min(1.0, (double) bytes / total));
        quads.rect(at, y, end, y + height, ScreenPainter.alpha(colour, 0xD0));
        return end;
    }

    private static void legend(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            FormattedCharSequence text, float x, float y, float height, float width, int colour) {
        quads.rect(x, y + height * 0.15F, x + height * 0.7F, y + height * 0.85F, ScreenPainter.alpha(colour, 0xD0));
        ScreenPainter.text(pose, collector, font, text, x + height, y, height, ScreenPainter.alpha(colour, 0xE0), false,
                width - height);
    }

    // The hourly bars

    /**
     * Draws a history chart as one bar per hour of its window: the mean of the recorded points in that hour, the newest
     * on the right, scaled to the highest. Hours without a point stay empty.
     */
    static void hourly(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            DisplayView view, DisplaySettings settings, float margin, float inner, float w, float h, float label,
            int accent, float small, int generation) {
        ScreenPainter.ChartLabels labels = ScreenPainter.chartLabels(view, settings);
        float top = h - margin - label * 1.6F;
        ScreenPainter.text(pose, collector, font, labels.title(), margin + label * 0.6F, top, label,
                ScreenPainter.alpha(accent, 0xC0), false, w * 0.6F);
        ScreenPainter.text(pose, collector, font, labels.current(), w - margin - label * 0.6F, top, label, accent,
                false, -1);
        float x0 = inner;
        float x1 = w - inner;
        float y0 = margin + label * 1.6F;
        float y1 = top - label * 0.5F;
        if (y1 <= y0 || x1 <= x0) {
            return;
        }
        if (labels.hasStatus()) {
            ScreenPainter.text(pose, collector, font, labels.status(), w / 2, (y0 + y1) / 2 - label / 2, label,
                    ScreenPainter.alpha(accent, 0xC0), true, w);
            return;
        }
        int hours = settings.chart().windowHours();
        int key = ((generation * 31 + view.historyVersion()) * 31 + hours) * 31 + view.serverHistoryTicks();
        HourBars bars;
        if (view.cachedTop(key) instanceof HourBars cached && cached.values().size() == hours) {
            bars = cached;
        } else {
            long[] values = new long[hours];
            DisplayStyles.hourly(view.serverHistory(), Math.max(1, view.serverHistoryTicks()), values, new int[hours]);
            long high = 0;
            for (long value : values) {
                high = Math.max(high, value);
            }
            bars = new HourBars(LongArrayList.wrap(values), high,
                    Component.translatable(DisplayContent.CHART_MAX_KEY, AmountFormat.compact(high))
                            .getVisualOrderText(),
                    Component.translatable(StyleTexts.HIST_AGO, hours).getVisualOrderText(),
                    Component.translatable(StyleTexts.HIST_NOW).getVisualOrderText());
            view.cacheTop(bars, key);
        }
        float line = Math.max(0.004F, 0.006F * small);
        quads.rect(x0, y0 - line / 2, x1, y0 + line / 2, ScreenPainter.alpha(accent, 0x50));
        float step = (x1 - x0) / hours;
        double scale = Math.max(1, bars.high());
        for (int i = 0; i < hours; i++) {
            long value = bars.values().getLong(i);
            if (value < 0) {
                continue;
            }
            float bar = (float) (Math.min(1.0, value / scale) * (y1 - y0));
            quads.rect(x0 + step * (i + 0.12F), y0, x0 + step * (i + 0.88F), y0 + Math.max(bar, line * 2),
                    ScreenPainter.alpha(accent, i == hours - 1 ? 0xE0 : 0x90));
        }
        float small2 = label * 0.7F;
        ScreenPainter.text(pose, collector, font, bars.max(), x0 + label * 0.2F, y1 - small2, small2,
                ScreenPainter.alpha(accent, 0xB0), false, w * 0.4F);
        ScreenPainter.text(pose, collector, font, bars.ago(), x0, margin + label * 0.3F, small2,
                ScreenPainter.alpha(accent, 0x90), false, w * 0.4F);
        ScreenPainter.text(pose, collector, font, bars.now(), x1, margin + label * 0.3F, small2,
                ScreenPainter.alpha(accent, 0x90), false, -1);
    }

    // The ticker

    /**
     * Draws one line that moves a character every {@link #TICKER_TICKS} ticks: the screen's text, the newest notices
     * or, for a value source, its name and value. A line that fits stays still in the middle. The line is built once
     * per change and each step's visible part once per step, so nothing is made per frame.
     */
    static void ticker(PoseStack pose, SubmitNodeCollector collector, Font font, DisplayView view,
            DisplaySettings settings, float margin, float w, float h, float label, int accent, long gameTime,
            int generation) {
        DisplaySourceKind source = settings.source();
        long key = view.value() * 31 + view.updates() * 17L + view.valuesVersion() * 13L
                + (source == DisplaySourceKind.LOGIC_NOTICES
                        ? System.identityHashCode(view.notices()) + gameTime / 200
                        : 0);
        int tag = source.id() * 16 + DisplayMode.TICKER.id();
        Ticker ticker;
        if (view.cachedText(key, tag, generation) instanceof Ticker cached) {
            ticker = cached;
        } else {
            ticker = new Ticker(line(view, settings, gameTime));
            view.cacheText(ticker, key, tag, generation);
        }
        float height = Math.clamp(h * 0.28F, label, 0.4F);
        float pixel = height / font.lineHeight;
        float x = margin + label * 0.6F;
        int avail = Math.max(1, (int) ((w - 2 * x) / pixel));
        int step = (int) (gameTime / TICKER_TICKS);
        if (ticker.step != step || ticker.pixels != avail) {
            ticker.step = step;
            ticker.pixels = avail;
            int whole = font.width(ticker.base);
            String shown = ticker.base;
            if (whole > avail) {
                shown = window(font, ticker.base + TICKER_GAP, step, avail);
            }
            ticker.window = Component.literal(shown).getVisualOrderText();
            ticker.windowWidth = font.width(shown);
        }
        float y = (h - height) / 2;
        boolean still = ticker.windowWidth <= avail && font.width(ticker.base) <= avail;
        ScreenPainter.text(pose, collector, font, ticker.window, still ? w / 2 : x, y, height, accent, still, 0);
    }

    /** The part of {@code base} (repeating) that starts at character {@code step} and fills {@code pixels}. */
    private static String window(Font font, String base, int step, int pixels) {
        StringBuilder out = new StringBuilder();
        int at = Math.floorMod(step, base.length());
        int width = 0;
        while (width < pixels && out.length() < 4 * base.length()) {
            char c = base.charAt(at);
            out.append(c);
            width += font.width(String.valueOf(c));
            at = (at + 1) % base.length();
        }
        return out.toString();
    }

    /** What the ticker says now: see {@link #ticker}. */
    private static String line(DisplayView view, DisplaySettings settings, long gameTime) {
        DisplaySourceKind source = settings.source();
        String text;
        if (source == DisplaySourceKind.TEXT) {
            text = plain(view, settings.text());
        } else if (source == DisplaySourceKind.LOGIC_NOTICES) {
            StringBuilder out = new StringBuilder();
            List<NetworkNotices.Notice> notices = view.notices();
            for (int i = notices.size() - 1; i >= 0; i--) {
                NetworkNotices.Notice notice = notices.get(i);
                if (gameTime - notice.gameTime() > DisplayView.NOTICE_TICKS) {
                    break;
                }
                if (!out.isEmpty()) {
                    out.append(TICKER_JOIN);
                }
                out.append(notice.key().isEmpty() ? plain(view, notice.text()) : notice.line().getString());
            }
            text = out.toString();
        } else if (view.status() == DisplayUpdate.NO_DATA) {
            text = "";
        } else {
            text = Component.translatable(source.translationKey()).getString() + ": "
                    + Component.translatable(source.unitKey(), AmountFormat.compact(view.value())).getString();
        }
        return text.isBlank() ? Component.translatable(StyleTexts.TICKER_EMPTY).getString() : text;
    }

    /** The markup {@code markup} as one line: its text, a value's compact number, lines joined, icons left out. */
    private static String plain(DisplayView view, String markup) {
        RichText parsed = RichText.parse(markup);
        StringBuilder out = new StringBuilder();
        LongList values = view.values();
        for (RichText.Line line : parsed.lines()) {
            StringBuilder one = new StringBuilder();
            for (RichText.Run run : line.runs()) {
                if (run instanceof RichText.Text text) {
                    one.append(text.text());
                } else if (run instanceof RichText.Value value) {
                    one.append(
                            value.index() < values.size() ? AmountFormat.compact(values.getLong(value.index())) : "-");
                }
            }
            String stripped = one.toString().strip();
            if (!stripped.isEmpty()) {
                if (!out.isEmpty()) {
                    out.append(TICKER_JOIN);
                }
                out.append(stripped);
            }
        }
        return out.toString();
    }
}
