package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTag;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.lib.showcase.ShowcaseRequest;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The showcase menu of mockups (a) and (e). The list page groups the available stations by mod and area (groups
 * collapse), with search, mod filter chips, a "NEW" tag per station until the player visits its version, the last smoke
 * test's dot, and Build or Go to; below it Run smoke test, the screenshot-mode toggle and the results page, plus the
 * dev-only "Reset all steps", shown only in dev builds. The results page lists every station's last result, opening
 * failures with their step and reason and Report a problem, Rerun and Show me. Running a smoke test with others in the
 * hall asks first. Client only.
 */
final class ShowcaseMenuScreen extends ExtractScreen {
    private static final int WIDTH = 300;
    private static final int ROW = 12;
    private static final int BUTTON = 14;
    private static final int ACTION = 40;
    /** Where the station count starts, from the panel's left. */
    private static final int COUNT_X = 142;
    /** Ticks between refreshes while a smoke test runs and the results page is open. */
    private static final int REFRESH = 20;
    private static String query = "";
    private static @Nullable String modFilter;
    private static final Set<ResourceLocation> COLLAPSED = new HashSet<>();

    private boolean results;
    private @Nullable Confirm confirm;
    private final Hits hits = new Hits();
    private @Nullable EditBox search;
    private int scroll;
    private int left;
    private int top;
    private int panelHeight;
    private int ticks;

    private record Confirm(Optional<ResourceLocation> station, int others) {
    }

    /** A list line: an area header, a station, or the dev row. */
    private record Line(@Nullable ShowcaseArea area, @Nullable ShowcaseStation station, int height) {
    }

    ShowcaseMenuScreen(boolean results) {
        super(Component.translatable(ShowcaseTexts.MENU_TITLE));
        this.results = results;
    }

    void showResults() {
        results = true;
        scroll = 0;
        updateSearch();
    }

    void askConfirm(Optional<ResourceLocation> station, int others) {
        confirm = new Confirm(station, others);
    }

    @Override
    protected void init() {
        panelHeight = Math.min(height - 24, 250);
        left = (width - WIDTH) / 2;
        top = Accent.top(height, panelHeight);
        EditBox box = new EditBox(font, left + 6, top + 6, 130, 12, Component.translatable(ShowcaseTexts.MENU_SEARCH));
        box.setHint(Component.translatable(ShowcaseTexts.MENU_SEARCH));
        box.setValue(query);
        box.setResponder(value -> {
            query = value;
            scroll = 0;
        });
        search = addRenderableWidget(box);
        updateSearch();
    }

    private void updateSearch() {
        EditBox box = search;
        if (box != null) {
            box.visible = !results;
        }
    }

    @Override
    public void tick() {
        super.tick();
        boolean running = ShowcaseClient.state().map(state -> state.testDone() >= 0).orElse(false);
        if (results && running && ++ticks % REFRESH == 0) {
            ShowcaseClient.send(ShowcaseRequest.of(ShowcaseRequest.REFRESH));
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        hits.clear();
        Component title = results ? Component.translatable(ShowcaseTexts.RESULTS_TITLE) : this.title;
        Accent.panel(graphics, font, left, top, WIDTH, panelHeight, title, mouseX, mouseY);
        if (results) {
            drawResults(graphics, mouseX, mouseY);
        } else {
            drawList(graphics, mouseX, mouseY);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        Confirm asking = confirm;
        if (asking != null) {
            drawConfirm(graphics, asking, mouseX, mouseY);
        }
    }

    // The list page

    private void drawList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<ShowcaseStation> available = Showcases.available();
        boolean inHall = ShowcaseClient.inHall();
        Component count = Component.translatable(inHall ? ShowcaseTexts.MENU_COUNT_HALL : ShowcaseTexts.MENU_COUNT,
                available.size());
        Component back = Component.translatable(ShowcaseTexts.MENU_BACK);
        int backWidth = font.width(back) + 10;
        int countRight = inHall ? left + WIDTH - 6 - backWidth - 4 : left + WIDTH - 6;
        Accent.text(graphics, font, count, left + COUNT_X, top + 8, countRight - (left + COUNT_X),
                Accent.palette().label(), mouseX, mouseY);
        if (inHall) {
            hits.button(graphics, font, left + WIDTH - 6 - backWidth, top + 5, backWidth, BUTTON, back, true, mouseX,
                    mouseY, () -> {
                        ShowcaseClient.send(ShowcaseRequest.of(ShowcaseRequest.LEAVE));
                        onClose();
                    });
        }
        int chipsBottom = drawChips(graphics, mouseX, mouseY, top + 24);
        int listTop = chipsBottom + 4;
        int listBottom = top + panelHeight - 46;
        List<Line> lines = lines(available);
        drawLines(graphics, lines, listTop, listBottom, mouseX, mouseY);
        drawLegend(graphics, listBottom + 3);
        int y = top + panelHeight - 6 - BUTTON;
        int x = left + 6;
        Component test = Component.translatable(ShowcaseTexts.MENU_TEST);
        int testWidth = font.width(test) + 10;
        hits.button(graphics, font, x, y, testWidth, BUTTON, test, true, mouseX, mouseY,
                () -> ShowcaseClient.send(new ShowcaseRequest(ShowcaseRequest.TEST, Optional.empty(), 0)));
        x += testWidth + 4;
        Component shot = Component.translatable(ShowcaseTexts.MENU_SCREENSHOT,
                Component.translatable(ScreenshotMode.on() ? ShowcaseTexts.MENU_ON : ShowcaseTexts.MENU_OFF));
        int shotWidth = font.width(shot) + 10;
        if (ScreenshotMode.on()) {
            Accent.litButton(graphics, font, x, y, shotWidth, BUTTON, shot);
            hits.add(x, y, shotWidth, BUTTON, () -> ScreenshotMode.set(false));
        } else {
            hits.button(graphics, font, x, y, shotWidth, BUTTON, shot, true, mouseX, mouseY, () -> {
                ScreenshotMode.set(true);
                onClose();
            });
        }
        x += shotWidth + 4;
        Component resultsLabel = Component.translatable(ShowcaseTexts.MENU_RESULTS);
        int resultsWidth = font.width(resultsLabel) + 10;
        hits.button(graphics, font, x, y, resultsWidth, BUTTON, resultsLabel, true, mouseX, mouseY, this::showResults);
        x += resultsWidth + 6;
        long ago = ShowcaseClient.state().map(ShowcaseState::lastRunAgo).orElse(-1L);
        Component last = ago < 0
                ? Component.translatable(ShowcaseTexts.MENU_NEVER)
                : Component.translatable(ShowcaseTexts.MENU_LAST_RUN, ago / 1200);
        Accent.text(graphics, font, last, x, y + 3, left + WIDTH - 6 - x, Accent.palette().label(), mouseX, mouseY);
    }

    /** The mod chips: All, every mod with stations, and every optional mod a station needs. */
    private int drawChips(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int y) {
        Set<String> mods = new LinkedHashSet<>();
        for (ShowcaseStation station : Showcases.stations()) {
            mods.add(station.mod());
        }
        for (ShowcaseStation station : Showcases.stations()) {
            mods.addAll(station.requiredMods());
        }
        int x = left + 6;
        x = chip(graphics, x, y, Component.translatable(ShowcaseTexts.MENU_ALL), modFilter == null, true, null, mouseX,
                mouseY);
        for (String mod : mods) {
            boolean loaded = ShowcaseEnvironment.loaded(mod);
            Component label = loaded
                    ? Component.literal(ShowcaseEnvironment.name(mod))
                    : Component.translatable(ShowcaseTexts.MENU_NOT_LOADED, mod);
            int chipWidth = font.width(label) + 8;
            if (x + chipWidth > left + WIDTH - 6) {
                x = left + 6;
                y += 13;
            }
            x = chip(graphics, x, y, label, mod.equals(modFilter), loaded, mod, mouseX, mouseY);
        }
        return y + 12;
    }

    private int chip(GuiGraphicsExtractor graphics, int x, int y, Component label, boolean lit, boolean enabled,
            @Nullable String mod, int mouseX, int mouseY) {
        int chipWidth = font.width(label) + 8;
        if (lit) {
            Accent.litButton(graphics, font, x, y, chipWidth, 11, label);
        } else {
            hits.button(graphics, font, x, y, chipWidth, 11, label, enabled, mouseX, mouseY, () -> {
                modFilter = mod;
                scroll = 0;
            });
        }
        return x + chipWidth + 3;
    }

    private List<Line> lines(List<ShowcaseStation> available) {
        String needle = query.trim().toLowerCase(Locale.ROOT);
        List<Line> lines = new ArrayList<>();
        for (ShowcaseArea area : Showcases.areas()) {
            List<ShowcaseStation> matching = new ArrayList<>();
            for (ShowcaseStation station : available) {
                if (station.area().equals(area.id()) && matches(station, area, needle)) {
                    matching.add(station);
                }
            }
            if (matching.isEmpty()) {
                continue;
            }
            lines.add(new Line(area, null, ROW + 2));
            if (!COLLAPSED.contains(area.id()) || !needle.isEmpty()) {
                for (ShowcaseStation station : matching) {
                    lines.add(new Line(null, station, ROW));
                }
            }
        }
        boolean dev = ShowcaseClient.state().map(ShowcaseState::dev).orElse(false);
        if (dev && needle.isEmpty() && modFilter == null) {
            lines.add(new Line(null, null, ROW + 2));
        }
        return lines;
    }

    private static boolean matches(ShowcaseStation station, ShowcaseArea area, String needle) {
        String filter = modFilter;
        if (filter != null && !station.mod().equals(filter) && !station.requiredMods().contains(filter)) {
            return false;
        }
        if (needle.isEmpty()) {
            return true;
        }
        return station.title().getString().toLowerCase(Locale.ROOT).contains(needle)
                || area.title().getString().toLowerCase(Locale.ROOT).contains(needle)
                || ShowcaseEnvironment.name(station.mod()).toLowerCase(Locale.ROOT).contains(needle);
    }

    private void drawLines(GuiGraphicsExtractor graphics, List<Line> lines, int listTop, int listBottom, int mouseX,
            int mouseY) {
        int total = 0;
        for (Line line : lines) {
            total += line.height();
        }
        int room = listBottom - listTop;
        scroll = Math.clamp(scroll, 0, Math.max(0, total - room));
        if (lines.isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(ShowcaseTexts.MENU_EMPTY), left + 8, listTop + 2,
                    Accent.palette().label(), false);
            return;
        }
        graphics.enableScissor(left + 3, listTop, left + WIDTH - 3, listBottom);
        int y = listTop - scroll;
        for (Line line : lines) {
            if (y + line.height() > listTop && y < listBottom) {
                ShowcaseArea area = line.area();
                ShowcaseStation station = line.station();
                if (area != null) {
                    drawHeader(graphics, area, y);
                } else if (station != null) {
                    drawStation(graphics, station, y, listTop, listBottom, mouseX, mouseY);
                } else {
                    drawDevRow(graphics, y, listTop, listBottom, mouseX, mouseY);
                }
            }
            y += line.height();
        }
        graphics.disableScissor();
    }

    private void drawHeader(GuiGraphicsExtractor graphics, ShowcaseArea area, int y) {
        boolean collapsed = COLLAPSED.contains(area.id());
        Component label = Component.translatable(ShowcaseTexts.MENU_GROUP, ShowcaseEnvironment.name(area.mod()),
                area.title());
        TextScale.text(graphics, font, Component.literal(collapsed ? "+ " : "- ").append(label), left + 8, y + 4,
                Accent.theme().heading(), false);
        hits.add(left + 6, y, WIDTH - 12, ROW, () -> {
            if (!COLLAPSED.remove(area.id())) {
                COLLAPSED.add(area.id());
            }
        });
    }

    private void drawStation(GuiGraphicsExtractor graphics, ShowcaseStation station, int y, int listTop, int listBottom,
            int mouseX, int mouseY) {
        Optional<ShowcaseState.Entry> entry = ShowcaseClient.state().flatMap(state -> state.entry(station.id()));
        int status = entry.map(ShowcaseState.Entry::status).orElse(0);
        Accent.dot(graphics, left + 12, y + 3, AccentStatus.SIZE, statusColour(status));
        int x = left + 22;
        int titleRoom = WIDTH - 22 - ACTION - 50;
        Accent.text(graphics, font, station.title(), x, y + 2, titleRoom, Accent.theme().text(), mouseX, mouseY);
        int after = x + Math.min(font.width(station.title()), titleRoom) + 4;
        if (entry.map(ShowcaseState.Entry::isNew).orElse(true)) {
            AccentTag.draw(graphics, font, after, y + 1, Component.translatable(ShowcaseTexts.MENU_NEW).getString(),
                    Accent.palette().gold());
        }
        boolean built = entry.map(e -> e.built() > 0).orElse(false);
        Component action = Component.translatable(built ? ShowcaseTexts.MENU_GOTO : ShowcaseTexts.MENU_BUILD);
        int bx = left + WIDTH - 8 - ACTION;
        boolean visible = y >= listTop && y + ROW - 1 <= listBottom;
        hits.button(graphics, font, bx, y, ACTION, ROW - 1, action, visible, mouseX, mouseY, () -> {
            ShowcaseClient.request(built ? ShowcaseRequest.GOTO : ShowcaseRequest.BUILD, station.id(), 0);
            onClose();
        });
    }

    private void drawDevRow(GuiGraphicsExtractor graphics, int y, int listTop, int listBottom, int mouseX, int mouseY) {
        int row = y + 2;
        Component label = Component.translatable(ShowcaseTexts.MENU_RESET_STEPS);
        TextScale.text(graphics, font, label, left + 22, row + 2, Accent.theme().text(), false);
        AccentTag.draw(graphics, font, left + 26 + font.width(label), row + 1,
                Component.translatable(ShowcaseTexts.MENU_DEV).getString(), Accent.palette().amber());
        boolean visible = row >= listTop && row + ROW - 1 <= listBottom;
        hits.button(graphics, font, left + WIDTH - 8 - ACTION, row, ACTION, ROW - 1,
                Component.translatable(ShowcaseTexts.MENU_RUN), visible, mouseX, mouseY,
                () -> ShowcaseClient.send(ShowcaseRequest.of(ShowcaseRequest.RESET_STEPS)));
    }

    private void drawLegend(GuiGraphicsExtractor graphics, int y) {
        int x = left + 8;
        int[] colours = {Accent.palette().green(), Accent.palette().red(), Accent.palette().dim()};
        String[] keys = {ShowcaseTexts.MENU_PASS, ShowcaseTexts.MENU_FAIL, ShowcaseTexts.MENU_NOT_RUN};
        for (int i = 0; i < colours.length; i++) {
            Accent.dot(graphics, x, y + 2, AccentStatus.SIZE, colours[i]);
            Component label = Component.translatable(keys[i]);
            TextScale.text(graphics, font, label, x + 8, y, Accent.palette().label(), false);
            x += 14 + font.width(label);
        }
        int tag = AccentTag.draw(graphics, font, x, y - 1, Component.translatable(ShowcaseTexts.MENU_NEW).getString(),
                Accent.palette().gold());
        TextScale.text(graphics, font, Component.translatable(ShowcaseTexts.MENU_LEGEND_NEW), x + tag + 4, y,
                Accent.palette().label(), false);
    }

    private static int statusColour(int status) {
        return switch (status) {
            case 1 -> Accent.palette().green();
            case 2 -> Accent.palette().red();
            case 3 -> Accent.palette().amber();
            default -> Accent.palette().dim();
        };
    }

    // The results page

    private void drawResults(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Optional<ShowcaseState> state = ShowcaseClient.state();
        int pass = 0;
        int fail = 0;
        int notRun = 0;
        for (ShowcaseStation station : Showcases.stations()) {
            int status = state.flatMap(s -> s.entry(station.id())).map(ShowcaseState.Entry::status).orElse(0);
            if (status == 1) {
                pass++;
            } else if (status == 2) {
                fail++;
            } else {
                notRun++;
            }
        }
        int done = state.map(ShowcaseState::testDone).orElse(-1);
        Component summary = done >= 0
                ? Component.translatable(ShowcaseTexts.RESULTS_RUNNING, done, state.get().testTotal())
                : Component.translatable(ShowcaseTexts.RESULTS_SUMMARY, pass, fail, notRun);
        TextScale.text(graphics, font, summary, left + 8, top + 8,
                done >= 0 ? Accent.palette().amber() : Accent.theme().text(), false);
        int listTop = top + 22;
        int listBottom = top + panelHeight - 10 - BUTTON;
        List<ShowcaseStation> stations = Showcases.stations();
        int total = 0;
        for (ShowcaseStation station : stations) {
            total += resultHeight(state, station);
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, total - (listBottom - listTop)));
        graphics.enableScissor(left + 3, listTop, left + WIDTH - 3, listBottom);
        int y = listTop - scroll;
        for (ShowcaseStation station : stations) {
            int height = resultHeight(state, station);
            if (y + height > listTop && y < listBottom) {
                drawResult(graphics, state, station, y, listTop, listBottom, mouseX, mouseY);
            }
            y += height;
        }
        graphics.disableScissor();
        int by = top + panelHeight - 6 - BUTTON;
        int x = left + 6;
        Component run = Component.translatable(ShowcaseTexts.MENU_TEST);
        int runWidth = font.width(run) + 10;
        hits.button(graphics, font, x, by, runWidth, BUTTON, run, done < 0, mouseX, mouseY,
                () -> ShowcaseClient.send(new ShowcaseRequest(ShowcaseRequest.TEST, Optional.empty(), 0)));
        x += runWidth + 4;
        Component failed = Component.translatable(ShowcaseTexts.RESULTS_FAILED_ONLY);
        int failedWidth = font.width(failed) + 10;
        hits.button(graphics, font, x, by, failedWidth, BUTTON, failed, done < 0 && fail > 0, mouseX, mouseY,
                () -> ShowcaseClient.send(
                        new ShowcaseRequest(ShowcaseRequest.TEST, Optional.empty(), ShowcaseRequest.FAILED_ONLY)));
        Component back = Component.translatable(ShowcaseTexts.RESULTS_BACK);
        int backWidth = font.width(back) + 10;
        hits.button(graphics, font, left + WIDTH - 6 - backWidth, by, backWidth, BUTTON, back, true, mouseX, mouseY,
                () -> {
                    results = false;
                    scroll = 0;
                    updateSearch();
                });
    }

    private static int resultHeight(Optional<ShowcaseState> state, ShowcaseStation station) {
        int status = state.flatMap(s -> s.entry(station.id())).map(ShowcaseState.Entry::status).orElse(0);
        return status == 2 ? ROW * 3 + BUTTON + 4 : ROW;
    }

    private void drawResult(GuiGraphicsExtractor graphics, Optional<ShowcaseState> state, ShowcaseStation station,
            int y, int listTop, int listBottom, int mouseX, int mouseY) {
        Optional<ShowcaseState.Entry> entry = state.flatMap(s -> s.entry(station.id()));
        int status = entry.map(ShowcaseState.Entry::status).orElse(0);
        Accent.dot(graphics, left + 12, y + 3, AccentStatus.SIZE, statusColour(status));
        Accent.text(graphics, font, station.title(), left + 22, y + 2, 150, Accent.theme().text(), mouseX, mouseY);
        int checked = 0;
        for (ChecklistStep step : station.steps()) {
            if (step.check().isPresent()) {
                checked++;
            }
        }
        int failStep = entry.map(ShowcaseState.Entry::failStep).orElse(0);
        Component right = switch (status) {
            case 1 -> Component.translatable(ShowcaseTexts.RESULTS_STEPS, checked);
            case 2 -> Component.translatable(ShowcaseTexts.RESULTS_PARTIAL, passedBefore(station, failStep), checked);
            case 3 -> Component.translatable(ShowcaseTexts.RESULTS_NOT_LOADED,
                    entry.map(ShowcaseState.Entry::message).orElse(Component.empty()));
            default -> Component.translatable(ShowcaseTexts.MENU_NOT_RUN);
        };
        TextScale.text(graphics, font, right, left + WIDTH - 8 - font.width(right), y + 2, Accent.palette().label(),
                false);
        if (status != 2) {
            return;
        }
        int x = left + 22;
        int line = y + ROW;
        if (failStep >= 1 && failStep <= station.steps().size()) {
            Component step = Component.translatable(ShowcaseTexts.RESULTS_STEP, failStep,
                    station.steps().get(failStep - 1).tryText());
            Accent.text(graphics, font, step, x, line + 1, WIDTH - 30, Accent.theme().text(), mouseX, mouseY);
        }
        line += ROW;
        Component message = entry.map(ShowcaseState.Entry::message).orElse(Component.empty());
        List<FormattedCharSequence> wrapped = font.split(message, WIDTH - 30);
        if (!wrapped.isEmpty()) {
            TextScale.text(graphics, font, wrapped.getFirst(), x, line + 1, Accent.palette().red(), false);
        }
        line += ROW + 2;
        boolean visible = line >= listTop && line + BUTTON <= listBottom;
        int bx = x;
        Component report = Component.translatable(ShowcaseTexts.CHECKLIST_REPORT);
        int width1 = font.width(report) + 10;
        hits.button(graphics, font, bx, line, width1, BUTTON, report, visible, mouseX, mouseY,
                () -> ShowcaseClient.copyReport(station, failStep));
        bx += width1 + 4;
        Component rerun = Component.translatable(ShowcaseTexts.RESULTS_RERUN);
        int width2 = font.width(rerun) + 10;
        hits.button(graphics, font, bx, line, width2, BUTTON, rerun, visible, mouseX, mouseY,
                () -> ShowcaseClient.request(ShowcaseRequest.TEST, station.id(), 0));
        bx += width2 + 4;
        Component show = Component.translatable(ShowcaseTexts.RESULTS_SHOW);
        int width3 = font.width(show) + 10;
        hits.button(graphics, font, bx, line, width3, BUTTON, show, visible, mouseX, mouseY, () -> {
            ShowcaseClient.request(ShowcaseRequest.GOTO, station.id(), 0);
            onClose();
        });
    }

    /** Checked steps before the failing one, which passed. */
    private static int passedBefore(ShowcaseStation station, int failStep) {
        int passed = 0;
        for (int i = 0; i < failStep - 1 && i < station.steps().size(); i++) {
            if (station.steps().get(i).check().isPresent()) {
                passed++;
            }
        }
        return passed;
    }

    // The confirmation

    private void drawConfirm(GuiGraphicsExtractor graphics, Confirm asking, int mouseX, int mouseY) {
        int boxWidth = 220;
        Component text = Component.translatable(ShowcaseTexts.CONFIRM_TEXT, asking.others());
        List<FormattedCharSequence> lines = font.split(text, boxWidth - 16);
        int boxHeight = 16 + lines.size() * 10 + BUTTON + 8;
        int x = (width - boxWidth) / 2;
        int y = (height - boxHeight) / 2;
        hits.clear();
        Accent.box(graphics, x, y, boxWidth, boxHeight);
        int ty = y + 8;
        for (FormattedCharSequence line : lines) {
            TextScale.text(graphics, font, line, x + 8, ty, Accent.theme().text(), false);
            ty += 10;
        }
        int by = y + boxHeight - 8 - BUTTON;
        hits.button(graphics, font, x + 8, by, 60, BUTTON, Component.translatable(ShowcaseTexts.CONFIRM_YES), true,
                mouseX, mouseY, () -> {
                    confirm = null;
                    ShowcaseClient.send(
                            new ShowcaseRequest(ShowcaseRequest.TEST, asking.station(), ShowcaseRequest.CONFIRMED));
                });
        hits.button(graphics, font, x + boxWidth - 68, by, 60, BUTTON, Component.translatable(ShowcaseTexts.CONFIRM_NO),
                true, mouseX, mouseY, () -> confirm = null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (hits.click(event.x(), event.y())) {
            return true;
        }
        return confirm == null && super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll -= (int) Math.signum(scrollY) * ROW * 2;
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
