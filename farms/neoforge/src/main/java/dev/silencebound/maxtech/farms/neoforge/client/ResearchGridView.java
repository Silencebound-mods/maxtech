package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.bench.BenchStatus;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.MilestoneOption;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchGrid;
import dev.silencebound.maxtech.farms.research.ResearchRecommendations;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTabRow;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTag;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The bench screen's Research tab, grid A of the FM3 mockups: a tab per area with cells, the team's points, a row per
 * lab tier with its milestone counters, a column per topic, and one icon cell per entry in its state (locked,
 * available, done, bench) with its cost under it and its details in the tooltip. Positions are in panel coordinates.
 * Clicking an available points cell buys it; clicking an available bench cell selects it for the Experiment tab. Client
 * only.
 */
final class ResearchGridView {
    private static final String KEY = "gui.maxtech_farms.research.";
    private static final String[] NUMERALS = {"I", "II", "III", "IV", "V"};
    private static final int PAD = 8;
    private static final int AREA_Y = 4;
    private static final int NOTE_Y = 20;
    private static final int HEAD_Y = 34;
    static final int GRID_Y = 46;
    static final int ROW_HEIGHT = 44;
    static final int GRID_X = 48;
    static final int COLUMN_WIDTH = 46;
    static final int CELL = 26;
    private static final int BAR_WIDTH = 32;
    private static final int HINT_Y = 194;
    /** Shade over a locked cell's icon. */
    private static final int LOCKED_SHADE = 0xAA171A1D;
    /** Drawn above item icons, which vanilla renders at z 150 plus their depth. */
    private static final float OVER_ITEMS = 250;

    private static final int TOGGLE_WIDTH = 70;
    private static final int TOGGLE_HEIGHT = AccentButton.COMPACT_HEIGHT;
    private static final int BUTTON_WIDTH = 60;
    private static final int BUTTON_HEIGHT = AccentButton.HEIGHT;
    /** Whether the simple view shows instead of the grid; kept for the session, not saved. */
    private static boolean simple;

    private final Font font;
    private final ExperimentBenchMenu menu;
    private final int width;
    private ResearchTree tree = FarmsResearch.TREE.index(RegistryAccess.EMPTY);
    private List<ResearchGrid.Tab> tabs = List.of();
    private @Nullable AccentTabRow areas;
    private int area;
    private final Map<ResourceLocation, ItemStack> icons = new HashMap<>();

    ResearchGridView(Font font, ExperimentBenchMenu menu, int width) {
        this.font = font;
        this.menu = menu;
        this.width = width;
    }

    /** Lays the grid out again for {@code loaded}, the client's copy of the synced tree. */
    void layout(ResearchTree loaded) {
        tree = loaded;
        tabs = ResearchGrid.tabs(loaded);
        area = Math.clamp(area, 0, Math.max(0, tabs.size() - 1));
        icons.clear();
        List<AccentTabRow.Tab> labels = new ArrayList<>();
        for (ResearchGrid.Tab tab : tabs) {
            labels.add(AccentTabRow.Tab.text(areaName(tab.name()).getString()));
        }
        AccentTabRow row = new AccentTabRow(font, PAD, AREA_Y, labels).theme(HubMenu.THEME);
        row.setActive(area);
        areas = row;
    }

    private static Component areaName(String tab) {
        String fallback = tab.isEmpty() ? tab : tab.substring(0, 1).toUpperCase(Locale.ROOT) + tab.substring(1);
        return Component.translatableWithFallback(KEY + "tab." + tab, fallback);
    }

    private ResearchGrid.@Nullable Tab tab() {
        return area < tabs.size() ? tabs.get(area) : null;
    }

    private ResearchSetting setting() {
        ResearchView view = menu.view();
        return view != null && view.off() ? ResearchSetting.OFF : menu.setting();
    }

    static int cellX(int column) {
        return GRID_X + column * COLUMN_WIDTH + (COLUMN_WIDTH - CELL) / 2;
    }

    static int cellY(int row) {
        return GRID_Y + row * ROW_HEIGHT;
    }

    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        AccentTheme theme = Accent.theme(HubMenu.THEME);
        int label = Accent.palette().label();
        AccentTabRow row = areas;
        if (row != null && !tabs.isEmpty() && !simple) {
            row.draw(graphics, font, mouseX, mouseY);
        }
        ResearchView view = menu.view();
        if (view != null) {
            Component points = Component.translatable(KEY + "points", String.format(Locale.ROOT, "%,d", view.points()));
            TextScale.text(graphics, font, points, width - PAD - TextScale.width(font, points), AREA_Y + 2,
                    theme.heading(), false);
        }
        Component note = note(view);
        if (note != null) {
            TextScale.text(graphics, font, note, PAD, NOTE_Y, label, false);
        }
        boolean hoverToggle = inToggle(mouseX, mouseY);
        Accent.button(graphics, font, toggleX(), toggleY(), TOGGLE_WIDTH, TOGGLE_HEIGHT,
                Component.translatable(KEY + (simple ? "toggle.grid" : "toggle.simple")), hoverToggle, HubMenu.THEME);
        if (simple) {
            drawSimple(graphics, view, theme, mouseX, mouseY);
            return;
        }
        ResearchGrid.Tab tab = tab();
        if (tab == null) {
            TextScale.text(graphics, font, Component.translatable(KEY + "empty"), PAD, HEAD_Y, label, false);
            return;
        }
        for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
            Component name = Component.translatable(KEY + "column." + tab.columnName(column));
            int x = GRID_X + column * COLUMN_WIDTH + (COLUMN_WIDTH - TextScale.width(font, name)) / 2;
            TextScale.text(graphics, font, name, x, HEAD_Y, label, false);
        }
        ResearchSetting setting = setting();
        for (int r = 0; r < ResearchGrid.ROWS; r++) {
            rowHeader(graphics, tab, r, view, setting, theme);
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                cell(graphics, tab, r, column, view, setting, theme, mouseX, mouseY);
            }
        }
        TextScale.text(graphics, font, Component.translatable(KEY + "hint"), PAD, HINT_Y, label, false);
    }

    private int toggleX() {
        return width - PAD - TOGGLE_WIDTH;
    }

    private static int toggleY() {
        return HINT_Y - 2;
    }

    private boolean inToggle(double x, double y) {
        return x >= toggleX() && x < toggleX() + TOGGLE_WIDTH && y >= toggleY() && y < toggleY() + TOGGLE_HEIGHT;
    }

    private List<ResearchRecommendations.Recommendation> recommendations(@Nullable ResearchView view) {
        return view == null ? List.of() : ResearchRecommendations.recommend(tree, tabs, view, setting());
    }

    private static int simpleY(int i) {
        return GRID_Y + i * ROW_HEIGHT;
    }

    private static int buttonX(int width) {
        return width - PAD - BUTTON_WIDTH;
    }

    /** Whether the recommended cell's button can act now: a bench cell always, a points cell for an able member. */
    private boolean canAct(ResearchRecommendations.Recommendation rec, ResearchView view) {
        return rec.kind() == ResearchRecommendations.Kind.BENCH || (menu.member() && view.points() >= rec.cost());
    }

    private void drawSimple(GuiGraphicsExtractor graphics, @Nullable ResearchView view, AccentTheme theme, int mouseX,
            int mouseY) {
        int label = Accent.palette().label();
        TextScale.text(graphics, font, Component.translatable(KEY + "recommended"), PAD, HEAD_Y, label, false);
        List<ResearchRecommendations.Recommendation> recs = recommendations(view);
        if (view == null || recs.isEmpty()) {
            if (view != null) {
                TextScale.text(graphics, font, Component.translatable(KEY + "nothing"), PAD, GRID_Y + 4, label, false);
            }
            return;
        }
        for (int i = 0; i < recs.size(); i++) {
            ResearchRecommendations.Recommendation rec = recs.get(i);
            ResearchTree.Entry entry = tree.entries().get(rec.index());
            int y = simpleY(i);
            Accent.well(graphics, PAD, y, CELL, CELL);
            graphics.item(icon(entry), PAD + (CELL - 16) / 2, y + (CELL - 16) / 2);
            int textX = PAD + CELL + 6;
            boolean bench = rec.kind() == ResearchRecommendations.Kind.BENCH;
            TextScale.text(graphics, font, Component.translatable(ResearchEntry.nameKey(entry.id())), textX, y + 2,
                    theme.heading(), false);
            Component detail = bench
                    ? Component.translatable(KEY + "bench.experiment")
                    : Component.translatable(KEY + "cost", rec.cost());
            int colour = bench || view.points() >= rec.cost() ? theme.accent() : Accent.palette().amber();
            TextScale.text(graphics, font, detail, textX, y + 14, colour, false);
            int bx = buttonX(width);
            int by = y + (CELL - BUTTON_HEIGHT) / 2;
            Component action = Component.translatable(KEY + (bench ? "action.bench" : "action.buy"));
            if (canAct(rec, view)) {
                Accent.button(graphics, font, bx, by, BUTTON_WIDTH, BUTTON_HEIGHT, action,
                        mouseX >= bx && mouseX < bx + BUTTON_WIDTH && mouseY >= by && mouseY < by + BUTTON_HEIGHT,
                        theme);
            } else {
                Accent.disabledButton(graphics, font, bx, by, BUTTON_WIDTH, BUTTON_HEIGHT, action);
            }
        }
    }

    private @Nullable Component note(@Nullable ResearchView view) {
        if (view == null) {
            return Component.translatable(menu.status() == BenchStatus.NO_OWNER ? KEY + "no_owner" : KEY + "waiting");
        }
        ResearchSetting setting = setting();
        if (setting == ResearchSetting.OFF) {
            return Component.translatable(KEY + "off");
        }
        if (setting.rowsOnly()) {
            return Component.translatable(KEY + "milestones");
        }
        return menu.member() ? null : Component.translatable(KEY + "not_member");
    }

    private void rowHeader(GuiGraphicsExtractor graphics, ResearchGrid.Tab tab, int r, @Nullable ResearchView view,
            ResearchSetting setting, AccentTheme theme) {
        int y = cellY(r);
        boolean open = view != null && ResearchGrid.rowOpen(tab, r, view, setting);
        TextScale.text(graphics, font, Component.translatable(KEY + "tier", numeral(r)), PAD, y + 4,
                open ? theme.accent() : theme.heading(), false);
        Counters counters = counters(tab, r);
        if (open || counters == null) {
            TextScale.text(graphics, font, Component.translatable(open ? KEY + "tier.open" : KEY + "tier.closed"), PAD,
                    y + 14, Accent.palette().label(), false);
            return;
        }
        Accent.horizontalBar(graphics, PAD, y + 15, BAR_WIDTH, 3, fraction(counters.done(), counters.cycles()),
                HubMenu.THEME);
        Accent.horizontalBar(graphics, PAD, y + 22, BAR_WIDTH, 3, fraction(counters.kindsDone(), counters.kinds()),
                HubMenu.THEME);
    }

    private static float fraction(long progress, long target) {
        return target <= 0 ? 1F : (float) Math.min(1.0, (double) progress / target);
    }

    private static String numeral(int r) {
        return r < NUMERALS.length ? NUMERALS[r] : Integer.toString(r + 1);
    }

    /**
     * The team's counts and the targets of the milestone opening row {@code r}, scaled; null without one or outside the
     * Mobs, Minerals, Crops and Animals tabs, the tabs that count.
     */
    private @Nullable Counters counters(ResearchGrid.Tab tab, int r) {
        int index = tab.milestone(r);
        if (index < 0 || index >= tree.entries().size()) {
            return null;
        }
        long done;
        long kinds;
        String key;
        switch (tab.name()) {
            case ResearchEntries.MOBS -> {
                done = menu.cycles();
                kinds = menu.mobs();
                key = "mobs";
            }
            case ResearchEntries.MINERALS -> {
                done = menu.mineralCycles();
                kinds = menu.minerals();
                key = "minerals";
            }
            case ResearchEntries.CROPS -> {
                done = menu.cropCycles();
                kinds = menu.plants();
                key = "plants";
            }
            case ResearchEntries.ANIMALS -> {
                done = menu.animalCycles();
                kinds = menu.animals();
                key = "animals";
            }
            default -> {
                return null;
            }
        }
        MilestoneOption option = ResearchGrid.milestone(tree.entries().get(index));
        if (option == null) {
            return null;
        }
        // The server config is synced, so these are the server's targets.
        double scale = FarmsServerConfig.researchCostMultiplier();
        return new Counters(done, option.cyclesTarget(scale), kinds, option.mobsTarget(scale), KEY + key);
    }

    /** A tab's counts against a row's targets, and the line key naming the kinds. */
    private record Counters(long done, long cycles, long kindsDone, long kinds, String kindsKey) {
    }

    private void cell(GuiGraphicsExtractor graphics, ResearchGrid.Tab tab, int r, int column,
            @Nullable ResearchView view, ResearchSetting setting, AccentTheme theme, int mouseX, int mouseY) {
        int index = tab.cell(r, column);
        if (index < 0 || index >= tree.entries().size()) {
            return;
        }
        ResearchTree.Entry entry = tree.entries().get(index);
        int x = cellX(column);
        int y = cellY(r);
        ResearchGrid.CellState state = view == null
                ? ResearchGrid.CellState.LOCKED
                : ResearchGrid.state(tree, tab, r, column, view, setting);
        Accent.well(graphics, x, y, CELL, CELL);
        boolean hovered = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
        if (state == ResearchGrid.CellState.DONE) {
            graphics.outline(x, y, CELL, CELL, theme.accent());
        } else if (hovered && clickable(state, view, entry)) {
            graphics.outline(x, y, CELL, CELL, theme.text());
        } else if (index == menu.selectedIndex()) {
            graphics.outline(x, y, CELL, CELL, theme.accentDim());
        }
        boolean bench = ResearchGrid.isBench(entry);
        graphics.item(icon(entry), x + (CELL - 16) / 2, y + (CELL - 16) / 2);
        boolean extra = view != null && missingExtra(tab, r, column, view);
        if (state == ResearchGrid.CellState.LOCKED || bench || extra) {
            // Over the icon, which vanilla draws at a higher z than the fills of the shim.
            graphics.graphics().pose().pushPose();
            graphics.graphics().pose().translate(0, 0, OVER_ITEMS);
            if (state == ResearchGrid.CellState.LOCKED) {
                graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, LOCKED_SHADE);
            }
            if (bench) {
                AccentTag.draw(graphics, font, x + CELL - 8, y - 4, "B", theme.accent());
            }
            if (extra) {
                graphics.fill(x + 2, y + CELL - 5, x + 5, y + CELL - 2, Accent.palette().amber());
            }
            graphics.graphics().pose().popPose();
        }
        String text = costLabel(state, view, entry, index, bench);
        if (!text.isEmpty()) {
            int colour = switch (state) {
                case AVAILABLE -> affordable(view, entry, index) ? theme.accent() : Accent.palette().amber();
                case BENCH -> theme.accent();
                default -> Accent.palette().label();
            };
            TextScale.text(graphics, font, text, x + (CELL - TextScale.width(font, text) + 1) / 2, y + CELL + 2, colour,
                    false);
        }
    }

    private String costLabel(ResearchGrid.CellState state, @Nullable ResearchView view, ResearchTree.Entry entry,
            int index, boolean bench) {
        if (state == ResearchGrid.CellState.DONE) {
            return "";
        }
        if (bench) {
            return Component.translatable(KEY + "bench").getString();
        }
        long cost = cost(view, entry, index);
        return cost < 0 ? "" : compact(cost);
    }

    private static String compact(long value) {
        if (value >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1fM", value / 1_000_000.0);
        }
        return value >= 10_000 ? value / 1000 + "k" : Long.toString(value);
    }

    /** The cell's points cost as Lib scales it, from the view; -1 without a points option or a view. */
    private static long cost(@Nullable ResearchView view, ResearchTree.Entry entry, int index) {
        return view == null ? -1 : ResearchRecommendations.cost(view, entry, index);
    }

    private static boolean affordable(@Nullable ResearchView view, ResearchTree.Entry entry, int index) {
        long cost = cost(view, entry, index);
        return view != null && cost >= 0 && view.points() >= cost;
    }

    private boolean clickable(ResearchGrid.CellState state, @Nullable ResearchView view, ResearchTree.Entry entry) {
        return state == ResearchGrid.CellState.BENCH || (state == ResearchGrid.CellState.AVAILABLE && menu.member()
                && affordable(view, entry, entry.index()));
    }

    private boolean missingExtra(ResearchGrid.Tab tab, int r, int column, ResearchView view) {
        for (ResourceLocation id : ResearchGrid.extraRequirements(tree, tab, r, column)) {
            if (!complete(view, id)) {
                return true;
            }
        }
        return false;
    }

    private boolean complete(ResearchView view, ResourceLocation id) {
        ResearchTree.Entry entry = tree.entry(id).orElse(null);
        return entry != null && entry.index() < view.entries().size()
                && view.entries().get(entry.index()).state() == ResearchView.State.COMPLETE;
    }

    /** The cell's icon: its entry's icon as an item (the unlock's item), else a paper placeholder. */
    private ItemStack icon(ResearchTree.Entry entry) {
        return icons.computeIfAbsent(entry.id(), id -> entry.entry().icon().flatMap(BuiltInRegistries.ITEM::getOptional)
                .map(ItemStack::new).filter(stack -> !stack.isEmpty()).orElseGet(() -> new ItemStack(Items.PAPER)));
    }

    /** What a click at ({@code x}, {@code y}) does. */
    sealed interface Click {
        /** Nothing here. */
        record None() implements Click {
        }

        /** Consumed, no action (a locked cell, an area tab). */
        record Handled() implements Click {
        }

        /** Sends {@code action}; {@code toExperiment} switches to the Experiment tab after it. */
        record Send(ResearchAction action, boolean toExperiment) implements Click {
        }
    }

    Click click(double x, double y) {
        if (inToggle(x, y)) {
            simple = !simple;
            return new Click.Handled();
        }
        if (simple) {
            return clickSimple(x, y);
        }
        AccentTabRow row = areas;
        if (row != null) {
            int at = row.tabAt(x, y);
            if (at >= 0) {
                area = at;
                row.setActive(at);
                return new Click.Handled();
            }
        }
        ResearchGrid.Tab tab = tab();
        if (tab == null) {
            return new Click.None();
        }
        int[] place = place(x, y);
        if (place == null) {
            return new Click.None();
        }
        int index = tab.cell(place[0], place[1]);
        ResearchView view = menu.view();
        if (index < 0 || index >= tree.entries().size() || view == null) {
            return new Click.Handled();
        }
        ResearchGrid.CellState state = ResearchGrid.state(tree, tab, place[0], place[1], view, setting());
        ResearchTree.Entry entry = tree.entries().get(index);
        if (state == ResearchGrid.CellState.BENCH) {
            return new Click.Send(new ResearchAction(ResearchAction.Kind.OPTION, index, 0), true);
        }
        if (clickable(state, view, entry)) {
            return new Click.Send(new ResearchAction(ResearchAction.Kind.SPEND_POINTS, index, 0), false);
        }
        return new Click.Handled();
    }

    private Click clickSimple(double x, double y) {
        ResearchView view = menu.view();
        List<ResearchRecommendations.Recommendation> recs = recommendations(view);
        for (int i = 0; view != null && i < recs.size(); i++) {
            ResearchRecommendations.Recommendation rec = recs.get(i);
            int by = simpleY(i) + (CELL - BUTTON_HEIGHT) / 2;
            if (x >= buttonX(width) && x < buttonX(width) + BUTTON_WIDTH && y >= by && y < by + BUTTON_HEIGHT) {
                if (!canAct(rec, view)) {
                    return new Click.Handled();
                }
                boolean bench = rec.kind() == ResearchRecommendations.Kind.BENCH;
                return new Click.Send(new ResearchAction(
                        bench ? ResearchAction.Kind.OPTION : ResearchAction.Kind.SPEND_POINTS, rec.index(), 0), bench);
            }
        }
        return new Click.None();
    }

    /** The row and column of the cell under ({@code x}, {@code y}), or null. */
    private static int @Nullable [] place(double x, double y) {
        for (int r = 0; r < ResearchGrid.ROWS; r++) {
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                int cx = cellX(column);
                int cy = cellY(r);
                if (x >= cx && x < cx + CELL && y >= cy && y < cy + CELL) {
                    return new int[]{r, column};
                }
            }
        }
        return null;
    }

    /** The tooltip at ({@code x}, {@code y}): a cell's details or a closed row's counters; empty for none. */
    List<Component> tooltip(double x, double y) {
        ResearchView view = menu.view();
        if (simple && view != null) {
            List<ResearchRecommendations.Recommendation> recs = recommendations(view);
            for (int i = 0; i < recs.size(); i++) {
                ResearchRecommendations.Recommendation rec = recs.get(i);
                if (x >= PAD && x < PAD + CELL && y >= simpleY(i) && y < simpleY(i) + CELL) {
                    return cellTooltip(tabs.get(rec.tab()), rec.row(), rec.column(), rec.index(), view, setting());
                }
            }
            return List.of();
        }
        ResearchGrid.Tab tab = tab();
        if (tab == null || view == null) {
            return List.of();
        }
        ResearchSetting setting = setting();
        for (int r = 0; r < ResearchGrid.ROWS; r++) {
            int top = cellY(r);
            Counters counters = counters(tab, r);
            if (x >= PAD && x < GRID_X && y >= top && y < top + CELL && counters != null
                    && !ResearchGrid.rowOpen(tab, r, view, setting)) {
                return List.of(Component.translatable(KEY + "tier", numeral(r)),
                        Component.translatable(KEY + "cycles", counters.done(), counters.cycles())
                                .withStyle(ChatFormatting.GRAY),
                        Component.translatable(counters.kindsKey(), counters.kindsDone(), counters.kinds())
                                .withStyle(ChatFormatting.GRAY));
            }
        }
        int[] place = place(x, y);
        if (place == null) {
            return List.of();
        }
        int index = tab.cell(place[0], place[1]);
        if (index < 0 || index >= tree.entries().size()) {
            return List.of();
        }
        return cellTooltip(tab, place[0], place[1], index, view, setting);
    }

    private List<Component> cellTooltip(ResearchGrid.Tab tab, int r, int column, int index, ResearchView view,
            ResearchSetting setting) {
        ResearchTree.Entry entry = tree.entries().get(index);
        ResearchGrid.CellState state = ResearchGrid.state(tree, tab, r, column, view, setting);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(ResearchEntry.nameKey(entry.id())));
        Component description = Component.translatableWithFallback(ResearchEntry.nameKey(entry.id()) + ".desc", "");
        if (!description.getString().isEmpty()) {
            lines.add(description.copy().withStyle(ChatFormatting.GRAY));
        }
        boolean bench = ResearchGrid.isBench(entry);
        long cost = cost(view, entry, index);
        boolean complete = index < view.entries().size()
                && view.entries().get(index).state() == ResearchView.State.COMPLETE;
        switch (state) {
            case DONE -> lines.add(Component.translatable(
                    complete ? KEY + "done" : setting == ResearchSetting.OFF ? KEY + "done.off" : KEY + "done.free")
                    .withStyle(ChatFormatting.GREEN));
            case BENCH -> {
                lines.add(Component.translatable(KEY + "bench.experiment").withStyle(ChatFormatting.DARK_GREEN));
                lines.add(Component.translatable(KEY + "bench.click").withStyle(ChatFormatting.GRAY));
            }
            case AVAILABLE -> {
                if (!menu.member()) {
                    lines.add(Component.translatable(KEY + "cost", cost).withStyle(ChatFormatting.GRAY));
                    lines.add(Component.translatable(KEY + "not_member").withStyle(ChatFormatting.GOLD));
                } else if (view.points() >= cost) {
                    lines.add(Component.translatable(KEY + "cost.click", cost).withStyle(ChatFormatting.DARK_GREEN));
                } else {
                    lines.add(Component.translatable(KEY + "cost.short", cost, view.points())
                            .withStyle(ChatFormatting.GOLD));
                }
            }
            case LOCKED -> {
                if (bench) {
                    lines.add(Component.translatable(KEY + "bench.experiment").withStyle(ChatFormatting.GRAY));
                } else if (cost >= 0 && !setting.rowsOnly()) {
                    lines.add(Component.translatable(KEY + "cost", cost).withStyle(ChatFormatting.GRAY));
                }
                needs(lines, entry, view, setting, tab, r);
            }
        }
        return lines;
    }

    /** A "Needs" line per requirement the team lacks; with milestones only, just the row's milestone. */
    private void needs(List<Component> lines, ResearchTree.Entry entry, ResearchView view, ResearchSetting setting,
            ResearchGrid.Tab tab, int r) {
        if (setting.rowsOnly()) {
            int milestone = tab.milestone(r);
            if (milestone >= 0 && milestone < tree.entries().size()) {
                lines.add(
                        Component
                                .translatable(KEY + "needs",
                                        Component.translatable(
                                                ResearchEntry.nameKey(tree.entries().get(milestone).id())))
                                .withStyle(ChatFormatting.GOLD));
            }
            return;
        }
        for (ResourceLocation required : entry.entry().requires()) {
            if (!complete(view, required)) {
                lines.add(Component.translatable(KEY + "needs", Component.translatable(ResearchEntry.nameKey(required)))
                        .withStyle(ChatFormatting.GOLD));
            }
        }
    }
}
