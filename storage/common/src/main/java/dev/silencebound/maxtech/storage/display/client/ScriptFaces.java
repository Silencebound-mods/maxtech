package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import dev.silencebound.maxtech.storage.display.template.TemplateTexts;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.shim.render.ItemStackRenderState;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Draws a layout script's widgets ({@link LayoutScript}) from the slot values the client has: the face of each widget
 * is made once per value update, language and script ({@link #build}), then only drawn ({@link #draw}). Shapes follow
 * the display styles (big number, progress, light, gauge, ring, sparkline and so on) but read their numbers from the
 * script's operands, not from a source. Client render thread; quads and text through {@link ScreenPainter}.
 */
final class ScriptFaces {
    private static final float PI = (float) Math.PI;
    private static final String TICKER_GAP = "    ";
    private static final int TICKER_TICKS = 4;

    /**
     * One widget with what it draws: its {@code main}, {@code sub} and {@code side} texts, a {@code fraction} (0 to 1,
     * {@link TemplateLayout#NO_FILL} while unknown), a light's {@code tone}, a {@code series} of 0 to 1 heights or
     * shares, and the items of an icon, grid or table with their {@code labels} (and {@code models} the renderer
     * fills).
     */
    static final class Drawn {
        final ScriptLayout.Cell cell;
        final FormattedCharSequence main;
        final FormattedCharSequence sub;
        final FormattedCharSequence side;
        final String plain;
        final float fraction;
        final int tone;
        final float[] series;
        final ItemStack[] stacks;
        final ItemStackRenderState[] models;
        /** For each of {@link #stacks}, the icon of a resource of another kind (a chemical) instead, else null. */
        final @Nullable ResourceSprite[] sprites;
        final FormattedCharSequence[] labels;
        final FormattedCharSequence[] counts;
        /** The tone of each row of a blockers or steps widget. */
        final int[] tones;

        Drawn(ScriptLayout.Cell cell, FormattedCharSequence main, FormattedCharSequence sub, FormattedCharSequence side,
                String plain, float fraction, int tone, float[] series, ItemStack[] stacks,
                ItemStackRenderState[] models, @Nullable ResourceSprite[] sprites, FormattedCharSequence[] labels,
                FormattedCharSequence[] counts, int[] tones) {
            this.cell = cell;
            this.sprites = sprites;
            this.tones = tones;
            this.main = main;
            this.sub = sub;
            this.side = side;
            this.plain = plain;
            this.fraction = fraction;
            this.tone = tone;
            this.series = series;
            this.stacks = stacks;
            this.models = models;
            this.labels = labels;
            this.counts = counts;
        }

        ScriptLayout.Cell cell() {
            return cell;
        }

        FormattedCharSequence main() {
            return main;
        }

        FormattedCharSequence sub() {
            return sub;
        }

        FormattedCharSequence side() {
            return side;
        }

        String plain() {
            return plain;
        }

        float fraction() {
            return fraction;
        }

        int tone() {
            return tone;
        }

        float[] series() {
            return series;
        }

        ItemStack[] stacks() {
            return stacks;
        }

        ItemStackRenderState[] models() {
            return models;
        }

        FormattedCharSequence[] labels() {
            return labels;
        }

        FormattedCharSequence[] counts() {
            return counts;
        }

        int[] tones() {
            return tones;
        }
    }

    /** All widgets and the surface's size in script units. */
    record Scene(List<Drawn> drawn, int height) {
    }

    private ScriptFaces() {
    }

    /** The scene of {@code script} with the values of {@code view}. */
    static Scene build(LayoutScript script, DisplayView view, Font font) {
        ScriptLayout.Result layout = ScriptLayout.place(script);
        List<Drawn> out = new ArrayList<>(layout.cells().size());
        for (ScriptLayout.Cell cell : layout.cells()) {
            out.add(drawn(script, cell, view));
        }
        return new Scene(out, Math.max(1, layout.height()));
    }

    private static final FormattedCharSequence EMPTY = FormattedCharSequence.EMPTY;

    private static Drawn drawn(LayoutScript script, ScriptLayout.Cell cell, DisplayView view) {
        LayoutScript.Element element = cell.element();
        long[] values = view.templateValues();
        List<DisplayTemplate.Operand> args = element.args();
        FormattedCharSequence main = EMPTY;
        FormattedCharSequence sub = EMPTY;
        FormattedCharSequence side = EMPTY;
        String plain = "";
        float fraction = TemplateLayout.NO_FILL;
        int tone = ScreenRows.DIM;
        float[] series = new float[0];
        ItemStack[] stacks = new ItemStack[0];
        @Nullable
        ResourceSprite[] sprites = new ResourceSprite[0];
        FormattedCharSequence[] labels = new FormattedCharSequence[0];
        FormattedCharSequence[] counts = new FormattedCharSequence[0];
        int[] tones = new int[0];
        switch (element.kind()) {
            case BLOCKERS, STEPS -> {
                ScreenRows shown = view.rows();
                int n = Math.min(shown.rows().size(), ScriptLayout.JOB_ROWS);
                main = shown.title().getVisualOrderText();
                side = shown.status().getVisualOrderText();
                stacks = new ItemStack[n];
                labels = new FormattedCharSequence[n];
                counts = new FormattedCharSequence[n];
                tones = new int[n];
                series = new float[n];
                for (int i = 0; i < n; i++) {
                    ScreenRows.Row row = shown.rows().get(i);
                    stacks[i] = row.icon().isPresent() ? new ItemStack(row.icon().get()) : ItemStack.EMPTY;
                    String mark = ScreenPainter.toneMark(row.tone());
                    labels[i] = (mark.isEmpty() ? row.text() : Component.literal(mark).append(row.text()))
                            .getVisualOrderText();
                    counts[i] = row.note().getVisualOrderText();
                    tones[i] = row.tone();
                    series[i] = row.fill() == ScreenRows.NO_FILL ? -1 : row.fill() / 1000F;
                }
            }
            case TEXT -> {
                main = line(element.text().left(), script, view);
                side = line(element.text().right(), script, view);
            }
            case TICKER -> {
                plain = plainText(element.text().left(), script, view);
            }
            case BIG, ETA -> main = shown(args.getFirst(), script, view);
            case SPARKLINE -> {
                main = shown(args.getFirst(), script, view);
                series = sparkline(args.getFirst(), view);
            }
            case PROGRESS, BAR, GAUGE, RING -> {
                long value = TemplateLayout.operand(args.get(0), values);
                long max = TemplateLayout.operand(args.get(1), values);
                boolean known = TemplateLayout.known(value) && TemplateLayout.known(max);
                fraction = known ? DisplayTemplate.fill(value, max) : TemplateLayout.NO_FILL;
                main = shown(args.get(0), script, view);
                String percent = known ? Math.round(fraction * 100) + "%" : "?";
                switch (element.kind()) {
                    case PROGRESS -> {
                        sub = text(percent);
                    }
                    case GAUGE -> {
                        sub = text("0");
                        side = shown(args.get(1), script, view);
                    }
                    case RING -> {
                        main = text(percent);
                        sub = shown(args.get(0), script, view);
                    }
                    default -> {
                    }
                }
            }
            case LIGHT -> {
                long value = TemplateLayout.operand(args.get(0), values);
                long warn = TemplateLayout.operand(args.get(1), values);
                long bad = TemplateLayout.operand(args.get(2), values);
                tone = TemplateLayout.known(value) && TemplateLayout.known(warn) && TemplateLayout.known(bad)
                        ? DisplayTemplate.tone(value, warn, bad)
                        : ScreenRows.DIM;
                main = shown(args.get(0), script, view);
            }
            case HISTOGRAM, STACKED -> series = shares(args, values, element.kind() == LayoutScript.Kind.STACKED);
            case ICON -> {
                @Nullable
                Item item = Templates.item(element.item());
                stacks = new ItemStack[]{item == null ? ItemStack.EMPTY : new ItemStack(item)};
                sprites = new ResourceSprite[]{item == null ? TemplateLayout.sprite(element.item()) : null};
            }
            case GRID, TABLE -> {
                int n = args.size();
                stacks = new ItemStack[n];
                sprites = new ResourceSprite[n];
                labels = new FormattedCharSequence[n];
                counts = new FormattedCharSequence[n];
                @Nullable
                Item[] items = view.templateItems();
                for (int i = 0; i < n; i++) {
                    DisplayTemplate.Operand arg = args.get(i);
                    @Nullable
                    Item item = !arg.constant() && arg.slot() < items.length ? items[arg.slot()] : null;
                    // A count of another kind's resource (a chemical) is named by its slot's id; the server sends
                    // items.
                    @Nullable
                    StoredKey<?> other = item != null || arg.constant() || arg.slot() >= script.slots().size()
                            ? null
                            : otherKey(script.slots().get(arg.slot()).target());
                    stacks[i] = item == null ? ItemStack.EMPTY : new ItemStack(item);
                    sprites[i] = other == null ? null : TemplateLayout.sprite(script.slots().get(arg.slot()).target());
                    labels[i] = item != null
                            ? Component.translatable(item.getDescriptionId()).getVisualOrderText()
                            : other != null ? KeyDisplay.name(other).getVisualOrderText() : text("-");
                    long value = TemplateLayout.operand(arg, values);
                    counts[i] = text(TemplateLayout.known(value) ? AmountFormat.compact(value) : "-");
                }
            }
        }
        ItemStackRenderState[] models = new ItemStackRenderState[stacks.length];
        for (int i = 0; i < models.length; i++) {
            models[i] = new ItemStackRenderState();
        }
        return new Drawn(cell, main, sub, side, plain, fraction, tone, series, stacks, models,
                sprites.length == stacks.length ? sprites : new ResourceSprite[stacks.length], labels, counts, tones);
    }

    /** The resource of another kind than items that {@code target} (a slot's id) names, or null. */
    private static @Nullable StoredKey<?> otherKey(String target) {
        if (target.startsWith("#")) {
            return null;
        }
        StoredKey<?> key = Templates.key(target);
        return key == null || key.type() == ResourceTypes.ITEM ? null : key;
    }

    private static FormattedCharSequence text(String text) {
        return Component.literal(text).getVisualOrderText();
    }

    /** The operand's value as the screen shows it, or its constant as an amount. */
    private static FormattedCharSequence shown(DisplayTemplate.Operand operand, LayoutScript script, DisplayView view) {
        if (operand.constant()) {
            return text(AmountFormat.compact(operand.number()));
        }
        return text(slotText(script, view, operand.slot()));
    }

    private static String slotText(LayoutScript script, DisplayView view, int slot) {
        long[] values = view.templateValues();
        if (slot >= values.length || slot >= script.slots().size()) {
            return Component.translatable(TemplateTexts.UNKNOWN_VALUE).getString();
        }
        return TemplateLayout.format(script.slots().get(slot).kind(), values[slot], view.templateItems()[slot]);
    }

    private static FormattedCharSequence line(List<DisplayTemplate.Run> runs, LayoutScript script, DisplayView view) {
        MutableComponent out = Component.empty();
        for (DisplayTemplate.Run run : runs) {
            String shown = run instanceof DisplayTemplate.Text plain
                    ? plain.text()
                    : run instanceof DisplayTemplate.Value value ? slotText(script, view, value.slot()) : "";
            out.append(Component.literal(shown).withStyle(TemplateLayout.style(run.style())));
        }
        return out.getVisualOrderText();
    }

    private static String plainText(List<DisplayTemplate.Run> runs, LayoutScript script, DisplayView view) {
        StringBuilder out = new StringBuilder();
        for (DisplayTemplate.Run run : runs) {
            out.append(run instanceof DisplayTemplate.Text plain
                    ? plain.text()
                    : run instanceof DisplayTemplate.Value value ? slotText(script, view, value.slot()) : "");
        }
        return out.toString();
    }

    /** The history of the operand's slot scaled to 0 to 1 between its lowest and highest value; empty before two. */
    private static float[] sparkline(DisplayTemplate.Operand operand, DisplayView view) {
        int n = operand.constant() ? 0 : view.templateSamples(operand.slot());
        if (n < 2) {
            return new float[0];
        }
        long low = Long.MAX_VALUE;
        long high = Long.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            long v = view.templateSample(operand.slot(), i);
            low = Math.min(low, v);
            high = Math.max(high, v);
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = high == low
                    ? 0.5F
                    : (float) ((view.templateSample(operand.slot(), i) - low) / (double) (high - low));
        }
        return out;
    }

    /** Histogram heights (against the highest value) or stacked shares (against the sum); unknown values count 0. */
    private static float[] shares(List<DisplayTemplate.Operand> args, long[] values, boolean sum) {
        long[] v = new long[args.size()];
        long total = 0;
        long high = 0;
        for (int i = 0; i < v.length; i++) {
            long value = TemplateLayout.operand(args.get(i), values);
            v[i] = TemplateLayout.known(value) ? Math.max(0, value) : 0;
            total += v[i];
            high = Math.max(high, v[i]);
        }
        long reference = sum ? total : high;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = reference <= 0 ? 0 : (float) ((double) v[i] / reference);
        }
        return out;
    }

    /**
     * Draws {@code scene} with its top left at ({@code left}, {@code top}) blocks, {@code pixel} blocks per script
     * unit, in {@code accent}; {@code time} is the game time for the ticker.
     */
    static void draw(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads, Scene scene,
            float left, float top, float pixel, int accent, long time) {
        for (Drawn d : scene.drawn()) {
            ScriptLayout.Cell cell = d.cell();
            float x0 = left + cell.x() * pixel;
            float x1 = x0 + cell.w() * pixel;
            float yTop = top - cell.y() * pixel;
            float yBottom = yTop - cell.h() * pixel;
            switch (cell.element().kind()) {
                case TEXT -> text(pose, collector, font, d, x0, x1, yTop, pixel, accent);
                case TICKER -> ticker(pose, collector, font, d, x0, x1, yTop, pixel, accent, time);
                case BIG, ETA -> {
                    float height = fit(font, d.main(), cell.h() * pixel * 0.55F, x1 - x0);
                    ScreenPainter.text(pose, collector, font, d.main(), (x0 + x1) / 2,
                            yBottom + (yTop - yBottom) * 0.25F, height, accent, true, 0);
                }
                case BAR -> {
                    float y1 = yTop - ScriptLayout.LINE * pixel * 0.3F;
                    float y0 = y1 - ScriptLayout.LINE * pixel * 0.4F;
                    quads.rect(x0, y0, x1, y1, ScreenPainter.alpha(accent, 0x30));
                    if (d.fraction() > 0) {
                        quads.fillRect(x0, y0, x0 + (x1 - x0) * d.fraction(), y1, ScreenPainter.alpha(accent, 0xB0));
                    }
                }
                case PROGRESS -> progress(pose, collector, font, quads, d, x0, x1, yBottom, yTop, accent);
                case LIGHT -> {
                    float radius = ScriptLayout.LINE * pixel * 0.35F;
                    int colour = ScreenPainter.toneColour(d.tone(), accent);
                    quads.arc(x0 + radius, yTop - ScriptLayout.LINE * pixel / 2, 0, radius, 0, 2 * PI,
                            ScreenPainter.alpha(colour, 0xE0));
                    ScreenPainter.text(pose, collector, font, d.main(), x0 + radius * 2.6F,
                            yTop - ScriptLayout.LINE * pixel * 0.9F, ScriptLayout.LINE * pixel * 0.8F, accent, false,
                            x1 - x0 - radius * 2.6F);
                }
                case GAUGE -> gauge(pose, collector, font, quads, d, x0, x1, yBottom, yTop, accent);
                case RING -> ring(pose, collector, font, quads, d, x0, x1, yBottom, yTop, accent);
                case SPARKLINE -> sparkline(pose, collector, font, quads, d, x0, x1, yBottom, yTop, accent);
                case HISTOGRAM -> {
                    float[] bars = d.series();
                    float w = (x1 - x0) / Math.max(1, bars.length);
                    for (int i = 0; i < bars.length; i++) {
                        float height = Math.max(0.01F * pixel, bars[i] * (yTop - yBottom));
                        quads.rect(x0 + i * w + w * 0.1F, yBottom, x0 + (i + 1) * w - w * 0.1F, yBottom + height,
                                ScreenPainter.alpha(accent, 0xB0));
                    }
                }
                case STACKED -> {
                    float at = x0;
                    float[] shares = d.series();
                    quads.rect(x0, yBottom, x1, yTop, ScreenPainter.alpha(accent, 0x20));
                    for (int i = 0; i < shares.length; i++) {
                        float next = at + shares[i] * (x1 - x0);
                        quads.fillRect(at, yBottom, next, yTop, ScreenPainter.alpha(accent, i % 2 == 0 ? 0xC0 : 0x70));
                        at = next;
                    }
                }
                case ICON ->
                    icon(pose, collector, d, 0, x0, yTop - ScriptLayout.ICON * pixel, ScriptLayout.ICON * pixel * 0.9F);
                case GRID -> grid(pose, collector, font, d, x0, x1, yTop, pixel, accent);
                case TABLE -> table(pose, collector, font, d, x0, x1, yTop, pixel, accent);
                case BLOCKERS, STEPS -> jobRows(pose, collector, font, quads, d, x0, x1, yTop, pixel, accent);
            }
        }
    }

    private static void icon(PoseStack pose, SubmitNodeCollector collector, Drawn d, int index, float x, float y,
            float size) {
        ResourceSprite sprite = index < d.sprites.length ? d.sprites[index] : null;
        if (sprite != null) {
            sprite.submit(pose, collector, x, y, size, 0.01F, LightTexture.FULL_BRIGHT);
        } else if (index < d.stacks().length && !d.stacks()[index].isEmpty()) {
            ScreenPainter.item(pose, collector, d.stacks()[index], d.models()[index], x, y, size);
        }
    }

    /** {@code height} blocks, or less when {@code text} would not fit {@code maxWidth}. */
    private static float fit(Font font, FormattedCharSequence text, float height, float maxWidth) {
        float width = Math.max(1, font.width(text)) * height / font.lineHeight;
        return width > maxWidth * 0.9F ? height * maxWidth * 0.9F / width : height;
    }

    private static void text(PoseStack pose, SubmitNodeCollector collector, Font font, Drawn d, float x0, float x1,
            float yTop, float pixel, int accent) {
        float height = ScriptLayout.LINE * pixel * 0.8F;
        float y = yTop - ScriptLayout.LINE * pixel * 0.9F;
        ScreenPainter.text(pose, collector, font, d.main(), x0, y, height, accent, false, 0);
        if (font.width(d.side()) > 0) {
            ScreenPainter.text(pose, collector, font, d.side(), x1, y, height, accent, false, -1);
        }
    }

    private static void ticker(PoseStack pose, SubmitNodeCollector collector, Font font, Drawn d, float x0, float x1,
            float yTop, float pixel, int accent, long time) {
        float height = ScriptLayout.LINE * pixel * 0.8F;
        float per = height / font.lineHeight;
        int avail = Math.max(1, (int) ((x1 - x0) / per));
        String shown = d.plain();
        boolean still = font.width(shown) <= avail;
        if (!still && !shown.isEmpty()) {
            String base = shown + TICKER_GAP;
            StringBuilder out = new StringBuilder();
            int at = (int) Math.floorMod(time / TICKER_TICKS, (long) base.length());
            int width = 0;
            while (width < avail && out.length() < 4 * base.length()) {
                char c = base.charAt(at);
                out.append(c);
                width += font.width(String.valueOf(c));
                at = (at + 1) % base.length();
            }
            shown = out.toString();
        }
        ScreenPainter.text(pose, collector, font, Component.literal(shown).getVisualOrderText(),
                still ? (x0 + x1) / 2 : x0, yTop - ScriptLayout.LINE * pixel * 0.9F, height, accent, still, 0);
    }

    private static void progress(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Drawn d, float x0, float x1, float yBottom, float yTop, int accent) {
        float h = yTop - yBottom;
        float barHeight = Math.max(0.02F, h * 0.2F);
        float barY = yBottom + h * 0.1F;
        quads.rect(x0, barY, x1, barY + barHeight, ScreenPainter.alpha(accent, 0x30));
        if (d.fraction() > 0) {
            quads.fillRect(x0, barY, x0 + (x1 - x0) * d.fraction(), barY + barHeight,
                    ScreenPainter.alpha(accent, 0xC0));
        }
        float height = h * 0.4F;
        float y = yBottom + h * 0.45F;
        ScreenPainter.text(pose, collector, font, d.main(), x0, y, height, accent, false, 0);
        ScreenPainter.text(pose, collector, font, d.sub(), x1, y, height, ScreenPainter.alpha(accent, 0xB0), false, -1);
    }

    private static void gauge(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Drawn d, float x0, float x1, float y0, float y1, int accent) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float radius = Math.min(aw * 0.46F, ah * 0.66F);
        float cx = (x0 + x1) / 2;
        float cy = y0 + ah * 0.3F;
        float inner = radius * 0.78F;
        float start = -PI / 2;
        float angle = start + PI * Math.max(0, d.fraction());
        quads.arc(cx, cy, inner, radius, start, PI / 2, ScreenPainter.alpha(accent, 0x30));
        quads.fillArc(cx, cy, inner, radius, start, angle, ScreenPainter.alpha(accent, 0xB0));
        quads.segment(cx, cy, cx + (float) Math.sin(angle) * inner * 0.95F,
                cy + (float) Math.cos(angle) * inner * 0.95F, Math.max(0.01F, radius * 0.05F),
                ScreenPainter.alpha(accent, 0xFF));
        quads.fillArc(cx, cy, 0, radius * 0.07F, 0, 2 * PI, ScreenPainter.alpha(accent, 0xFF));
        float height = fit(font, d.main(), Math.min(ah * 0.2F, radius * 0.4F), aw * 0.6F);
        ScreenPainter.text(pose, collector, font, d.main(), cx, y0 + ah * 0.02F, height, accent, true, 0);
        float small = Math.min(ah * 0.12F, radius * 0.25F);
        ScreenPainter.text(pose, collector, font, d.sub(), cx - (inner + radius) / 2, cy - small * 1.3F, small,
                ScreenPainter.alpha(accent, 0xB0), true, 0);
        ScreenPainter.text(pose, collector, font, d.side(), cx + (inner + radius) / 2, cy - small * 1.3F, small,
                ScreenPainter.alpha(accent, 0xB0), true, 0);
    }

    private static void ring(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Drawn d, float x0, float x1, float y0, float y1, int accent) {
        float radius = Math.min((x1 - x0) * 0.46F, (y1 - y0) * 0.48F);
        float cx = (x0 + x1) / 2;
        float cy = (y0 + y1) / 2;
        quads.arc(cx, cy, radius * 0.76F, radius, 0, 2 * PI, ScreenPainter.alpha(accent, 0x30));
        quads.fillArc(cx, cy, radius * 0.76F, radius, 0, 2 * PI * Math.max(0, d.fraction()),
                ScreenPainter.alpha(accent, 0xC0));
        float inside = radius * 1.4F;
        float height = fit(font, d.main(), radius * 0.5F, inside);
        ScreenPainter.text(pose, collector, font, d.main(), cx, cy - height * 0.1F, height, accent, true, 0);
        float small = Math.min(height * 0.6F, radius * 0.25F);
        ScreenPainter.text(pose, collector, font, d.sub(), cx, cy - height * 0.1F - small * 1.4F, small,
                ScreenPainter.alpha(accent, 0xB0), true, inside);
    }

    private static void sparkline(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Drawn d, float x0, float x1, float y0, float y1, int accent) {
        float aw = x1 - x0;
        float ah = y1 - y0;
        float split = x0 + aw * 0.42F;
        float height = fit(font, d.main(), ah * 0.4F, split - x0);
        ScreenPainter.text(pose, collector, font, d.main(), x0, y0 + ah * 0.5F - height / 2, height, accent, false, 0);
        float[] line = d.series();
        float gx0 = split + aw * 0.04F;
        float gy0 = y0 + ah * 0.12F;
        float gh = ah * 0.76F;
        float thickness = Math.max(0.006F, ah * 0.04F);
        for (int i = 1; i < line.length; i++) {
            quads.segment(gx0 + (x1 - gx0) * (i - 1) / (line.length - 1), gy0 + gh * line[i - 1],
                    gx0 + (x1 - gx0) * i / (line.length - 1), gy0 + gh * line[i], thickness,
                    ScreenPainter.alpha(accent, 0xE0));
        }
    }

    private static void grid(PoseStack pose, SubmitNodeCollector collector, Font font, Drawn d, float x0, float x1,
            float yTop, float pixel, int accent) {
        int perRow = ScriptLayout.perRow(d.cell().w());
        float itemWidth = (x1 - x0) / perRow;
        float size = ScriptLayout.GRID_HEIGHT * pixel * 0.8F;
        for (int i = 0; i < d.stacks().length; i++) {
            float x = x0 + i % perRow * itemWidth;
            float y = yTop - (i / perRow + 1) * ScriptLayout.GRID_HEIGHT * pixel;
            icon(pose, collector, d, i, x, y, size);
            ScreenPainter.text(pose, collector, font, d.counts()[i], x + size * 1.15F, y + size * 0.1F, size * 0.7F,
                    accent, false, itemWidth - size * 1.15F);
        }
    }

    /** A blockers or steps widget: the header line, then a row each with its icon, text, note and fill bar. */
    private static void jobRows(PoseStack pose, SubmitNodeCollector collector, Font font, ScreenPainter.Quads quads,
            Drawn d, float x0, float x1, float yTop, float pixel, int accent) {
        float size = ScriptLayout.LINE * pixel * 0.8F;
        ScreenPainter.text(pose, collector, font, d.main(), x0, yTop - ScriptLayout.LINE * pixel * 0.9F, size,
                ScreenPainter.alpha(accent, 0xC0), false, (x1 - x0) * 0.5F);
        ScreenPainter.text(pose, collector, font, d.side(), x1, yTop - ScriptLayout.LINE * pixel * 0.9F, size, accent,
                false, -1);
        for (int i = 0; i < d.stacks().length; i++) {
            float top = yTop - (i + 1) * ScriptLayout.LINE * pixel;
            float y = top - ScriptLayout.LINE * pixel;
            int colour = ScreenPainter.toneColour(d.tones()[i], accent);
            if (d.series()[i] >= 0) {
                quads.rect(x0, y, x1, y + pixel * 0.8F, ScreenPainter.alpha(colour, 0x30));
                quads.rect(x0, y, x0 + (x1 - x0) * d.series()[i], y + pixel * 0.8F, ScreenPainter.alpha(colour, 0xB0));
            }
            icon(pose, collector, d, i, x0, y + pixel, size);
            ScreenPainter.text(pose, collector, font, d.labels()[i], x0 + size * 1.3F, y + size * 0.2F, size * 0.8F,
                    colour, false, (x1 - x0) * 0.45F);
            ScreenPainter.text(pose, collector, font, d.counts()[i], x1, y + size * 0.2F, size * 0.8F, colour, false,
                    -1);
        }
    }

    private static void table(PoseStack pose, SubmitNodeCollector collector, Font font, Drawn d, float x0, float x1,
            float yTop, float pixel, int accent) {
        float size = ScriptLayout.LINE * pixel * 0.8F;
        for (int i = 0; i < d.stacks().length; i++) {
            float y = yTop - (i + 1) * ScriptLayout.LINE * pixel;
            icon(pose, collector, d, i, x0, y, size);
            ScreenPainter.text(pose, collector, font, d.labels()[i], x0 + size * 1.3F, y + size * 0.1F, size * 0.8F,
                    accent, false, (x1 - x0) * 0.6F);
            ScreenPainter.text(pose, collector, font, d.counts()[i], x1, y + size * 0.1F, size * 0.8F, accent, false,
                    -1);
        }
    }
}
