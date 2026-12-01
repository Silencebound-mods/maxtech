package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.client.gui.accent.SideTabs;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.RenderPipelines;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.KindChoice;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Group;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Row;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Rows;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterContent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The terminal's rail on the left of its panel (owner 2026-12-01): a "View" group with the kinds checklist, the
 * craftable filter and the view filter slots' popup (on the terminal screen only), a "Screens" group with the terminal
 * itself ("Items") and every visible {@link TerminalTab}, the current one lit and a tab's badge beside its name, and a
 * "Searches" group with the saved searches (terminal screen only; when the window has no room for the list, or the rail
 * is collapsed, one row opens it as a popup). Expanded it shows labels; collapsed it shows icons with the labels as
 * tooltips; a button at the bottom switches, and the choice is kept in {@link TerminalPrefs}. A terminal without a
 * network has no craftable filter and no Screens group. Client only.
 */
final class TerminalRail extends ExtractWidget {
    private static final ResourceLocation GRID_ICON = TerminalTab.sprite("tab_grid");
    private static final int ICON = 16;
    private static final int BADGE_ROOM = 8;
    private static final String[] FILTER_GLYPH = {"#########", ".#######.", "..#####..", "...###...", "...###...",
            "...###...", "...###..."};
    private static final String[] SEARCH_GLYPH = {"..####....", ".#....#...", "#......#..", "#......#..", "#......#..",
            "#......#..", ".#....#...", "..####.#..", ".......##.", "........##"};

    /** What the rail's View and Searches rows read and do; the terminal screen's own state. */
    interface View {
        boolean kindsOpen();

        void toggleKinds();

        KindChoice choice();

        boolean craftableOnly();

        void toggleCraftable();

        /** Whether the menu has view filter slots. */
        boolean hasFilters();

        boolean filtersOpen();

        void toggleFilters();

        /** Whether a view filter sits in any of the slots. */
        boolean filtersSet();

        boolean searchesOpen();

        void toggleSearches();

        List<String> searches();

        /** The search showing in the box, stripped. */
        String activeSearch();

        boolean canSaveSearch();

        void selectSearch(int index);

        void removeSearch(int index);

        void saveSearch();
    }

    /** What the rail's Screens rows do. */
    record Actions(Runnable openItems, Consumer<TerminalTab> openTab, Runnable rebuild) {
    }

    private enum ViewRow {
        KINDS, CRAFTABLE, FILTERS
    }

    private final TerminalMenu menu;
    private final TerminalPrefs<KindKey<?>> prefs;
    private final @Nullable ResourceLocation current;
    private final @Nullable View view;
    private final Actions actions;
    private final boolean expanded;
    private final List<TerminalTab> tabs = new ArrayList<>();
    private final List<ViewRow> viewRows = new ArrayList<>(3);
    private final Rows rows;
    /** Whether the saved searches are listed in the rail; false: one row opens them as a popup. */
    private final boolean inlineSearches;

    /**
     * @param availableHeight
     *            the height from the rail's top to the window's bottom, which decides whether the saved searches are
     *            listed inline
     */
    TerminalRail(int x, int y, boolean expanded, int availableHeight, TerminalMenu menu,
            TerminalPrefs<KindKey<?>> prefs, @Nullable ResourceLocation current, @Nullable View view, Actions actions) {
        super(x, y, expanded ? RailLayout.EXPANDED_WIDTH : RailLayout.COLLAPSED_WIDTH, 0,
                Component.translatable(TerminalContent.RAIL_SCREENS_KEY));
        this.menu = menu;
        this.prefs = prefs;
        this.current = current;
        this.view = view;
        this.actions = actions;
        this.expanded = expanded;
        boolean listsScreens = RailModel.listsScreens(menu.status());
        for (TerminalTab tab : TerminalTabs.all()) {
            if (listsScreens || tab.visible().test(menu)) {
                tabs.add(tab);
            }
        }
        if (view != null) {
            viewRows.add(ViewRow.KINDS);
            if (listsScreens) {
                viewRows.add(ViewRow.CRAFTABLE);
            }
            if (view.hasFilters()) {
                viewRows.add(ViewRow.FILTERS);
            }
        }
        int screenRows = listsScreens ? 1 + tabs.size() : 0;
        int searchRows = RailLayout.NO_SEARCHES;
        boolean inline = false;
        if (view != null) {
            int lines = view.searches().size() + (view.canSaveSearch() ? 1 : 0);
            inline = expanded && lines > 0
                    && RailLayout.rows(true, viewRows.size(), screenRows, lines).height() <= availableHeight;
            searchRows = inline ? lines : RailLayout.SEARCHES_POPUP;
        }
        this.inlineSearches = inline;
        this.rows = RailLayout.rows(expanded, viewRows.size(), screenRows, searchRows);
        this.height = rows.height();
    }

    /** The rail's height, for the layout checks and the recipe viewers' keep-clear area. */
    int railHeight() {
        return rows.height();
    }

    /** Whether the saved searches are listed in the rail itself. */
    boolean listsSearches() {
        return inlineSearches;
    }

    /** The screen y of the first row of {@code group}'s row {@code index}, or the rail's top when there is none. */
    int rowY(Group group, int index) {
        for (Row row : rows.rows()) {
            if (row.group() == group && row.index() == index) {
                return getY() + row.y();
            }
        }
        return getY();
    }

    /** The screen y of the row of view row {@code which}, for the popup that opens beside it. */
    int kindsRowY() {
        return rowY(Group.VIEW, viewRows.indexOf(ViewRow.KINDS));
    }

    int filtersRowY() {
        return rowY(Group.VIEW, viewRows.indexOf(ViewRow.FILTERS));
    }

    int searchesRowY() {
        return rowY(Group.SEARCHES, 0);
    }

    /** The row under {@code mouseY}, or null; the collapse button is handled apart. */
    private @Nullable Row rowAt(double mouseY) {
        double dy = mouseY - getY();
        for (Row row : rows.rows()) {
            if (dy >= row.y() && dy < row.y() + row.height()) {
                return row;
            }
        }
        return null;
    }

    private boolean overCollapse(double mouseY) {
        double dy = mouseY - getY();
        return dy >= rows.collapseY() && dy < rows.collapseY() + RailLayout.COLLAPSE_HEIGHT;
    }

    @Override
    protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
        return buttonInfo.button() == 0 || buttonInfo.button() == 1;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        Row row = overCollapse(event.y()) ? null : rowAt(event.y());
        if (row != null && row.group() == Group.SEARCHES && inlineSearches && view != null) {
            List<String> searches = view.searches();
            if (row.index() < searches.size()) {
                if (event.button() == 1) {
                    view.removeSearch(row.index());
                } else {
                    view.selectSearch(row.index());
                }
            } else if (event.button() == 0) {
                view.saveSearch();
            }
            return;
        }
        if (event.button() != 0) {
            return;
        }
        if (overCollapse(event.y())) {
            if (!RailLayout.buttonSaves(expanded, prefs.railExpanded())) {
                // Collapsed only because the window has no room: the player's choice stays as it is.
                return;
            }
            prefs.setRailExpanded(!expanded);
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                TerminalPrefsFile.save(minecraft.player.registryAccess());
            }
            actions.rebuild().run();
            return;
        }
        if (row == null || !enabled(row)) {
            return;
        }
        if (row.group() == Group.VIEW && view != null) {
            switch (viewRows.get(row.index())) {
                case KINDS -> view.toggleKinds();
                case CRAFTABLE -> view.toggleCraftable();
                case FILTERS -> view.toggleFilters();
            }
        } else if (row.group() == Group.SEARCHES && view != null) {
            view.toggleSearches();
        } else if (row.group() == Group.SCREENS && row.index() == 0) {
            if (current != null) {
                actions.openItems().run();
            }
        } else if (row.group() == Group.SCREENS) {
            TerminalTab tab = tabs.get(row.index() - 1);
            if (!tab.id().equals(current)) {
                actions.openTab().accept(tab);
            }
        }
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Font font = Minecraft.getInstance().font;
        AccentFrame.box(graphics, getX(), getY(), width, height);
        boolean overCollapse = isHovered() && overCollapse(mouseY);
        Row hovered = isHovered() && !overCollapse ? rowAt(mouseY) : null;
        if (expanded) {
            heading(graphics, font, rows.headingViewY(), TerminalContent.RAIL_VIEW_KEY);
            heading(graphics, font, rows.headingScreensY(), TerminalContent.RAIL_SCREENS_KEY);
            heading(graphics, font, rows.headingSearchesY(), TerminalContent.RAIL_SEARCHES_KEY);
        } else {
            separators(graphics);
        }
        for (Row row : rows.rows()) {
            drawRow(graphics, font, row, row.equals(hovered));
        }
        Component collapse = expanded
                ? Component.literal("<< ").append(Component.translatable(TerminalContent.RAIL_COLLAPSE_KEY))
                : Component.literal(">>");
        AccentFrame.button(graphics, font, getX() + RailLayout.PAD, getY() + rows.collapseY(),
                width - 2 * RailLayout.PAD, RailLayout.COLLAPSE_HEIGHT, collapse, overCollapse);
        if (overCollapse) {
            ScreenComponents.tooltip(graphics, font,
                    List.of(Component.translatable(
                            expanded ? TerminalContent.RAIL_COLLAPSE_HINT_KEY : TerminalContent.RAIL_EXPAND_HINT_KEY)),
                    mouseX, mouseY);
        } else if (hovered != null) {
            ScreenComponents.tooltip(graphics, font, tooltip(hovered), mouseX, mouseY);
        }
    }

    private void heading(GuiGraphicsExtractor graphics, Font font, int y, String key) {
        if (y >= 0) {
            graphics.text(font, Component.translatable(key), getX() + RailLayout.PAD + 3, getY() + y + 1,
                    AccentFrame.LABEL, false);
        }
    }

    /** A thin line between the groups of a collapsed rail. */
    private void separators(GuiGraphicsExtractor graphics) {
        Group previous = null;
        for (Row row : rows.rows()) {
            if (previous != null && row.group() != previous) {
                int y = getY() + row.y() - RailLayout.GROUP_GAP / 2;
                graphics.fill(getX() + 4, y, getX() + width - 4, y + 1, AccentFrame.SLOT_EDGE);
            }
            previous = row.group();
        }
    }

    private boolean isInlineSearch(Row row) {
        return row.group() == Group.SEARCHES && inlineSearches;
    }

    private void drawRow(GuiGraphicsExtractor graphics, Font font, Row row, boolean hovered) {
        boolean enabled = enabled(row);
        boolean lit = lit(row) && enabled;
        hovered &= enabled;
        int rx = getX() + RailLayout.PAD;
        int rw = width - 2 * RailLayout.PAD;
        int ry = getY() + row.y();
        if (isInlineSearch(row)) {
            drawSearch(graphics, font, row, rx, ry, rw, lit, hovered);
            return;
        }
        if (expanded) {
            if (lit || hovered) {
                graphics.fill(rx, ry, rx + rw, ry + row.height(), AccentFrame.SLOT);
            }
            if (lit) {
                graphics.fill(rx, ry, rx + 2, ry + row.height(), AccentFrame.BAR_TOP);
            }
        } else {
            rx = getX() + (width - RailLayout.ICON_ROW) / 2;
            AccentFrame.button(graphics, font, rx, ry, RailLayout.ICON_ROW, RailLayout.ICON_ROW, Component.empty(),
                    lit || hovered);
        }
        int iconX = expanded ? rx + 3 : rx + (RailLayout.ICON_ROW - ICON) / 2;
        int iconY = expanded ? ry : ry + (RailLayout.ICON_ROW - ICON) / 2;
        drawIcon(graphics, row, iconX, iconY, lit, enabled);
        SideTabs.Badge badge = badge(row);
        if (expanded) {
            int labelX = iconX + ICON + 3;
            int room = rx + rw - labelX - BADGE_ROOM - 2;
            String label = TextFit.fit(label(row).getString(), room, font::width);
            graphics.text(font, label, labelX, ry + (row.height() - 8) / 2,
                    lit ? AccentFrame.BAR_TOP : enabled ? AccentFrame.TEXT : AccentFrame.LABEL, false);
            if (enabled) {
                marker(graphics, row, rx + rw - BADGE_ROOM, ry + row.height() / 2, badge, lit);
            }
        } else if (badge != null) {
            Accent.dot(graphics, rx + RailLayout.ICON_ROW - 1 - SideTabs.BADGE, ry + 1, SideTabs.BADGE,
                    badge.level().colour());
        }
    }

    /** A saved search as a text line (the active one lit), or the line that saves the one in the box. */
    private void drawSearch(GuiGraphicsExtractor graphics, Font font, Row row, int rx, int ry, int rw, boolean lit,
            boolean hovered) {
        if (view == null) {
            return;
        }
        List<String> searches = view.searches();
        if (lit || hovered) {
            graphics.fill(rx, ry, rx + rw, ry + row.height(), AccentFrame.SLOT);
        }
        if (lit) {
            graphics.fill(rx, ry, rx + 2, ry + row.height(), AccentFrame.BAR_TOP);
        }
        boolean save = row.index() >= searches.size();
        String text = save
                ? Component.translatable(TerminalContent.RAIL_SAVE_KEY).getString()
                : searches.get(row.index());
        graphics.text(font, TextFit.fit(text, rw - 8, font::width), rx + 5, ry + (row.height() - 8) / 2,
                lit ? AccentFrame.BAR_TOP : save ? AccentFrame.LABEL : AccentFrame.TEXT, false);
    }

    /** Whether the row works now: the craftable filter and the screens need an online network. */
    private boolean enabled(Row row) {
        if (row.group() == Group.SCREENS && row.index() > 0) {
            return RailModel.screensEnabled(menu.status()) && tabs.get(row.index() - 1).visible().test(menu);
        }
        return row.group() != Group.VIEW || view == null || viewRows.get(row.index()) != ViewRow.CRAFTABLE
                || RailModel.screensEnabled(menu.status());
    }

    private void drawIcon(GuiGraphicsExtractor graphics, Row row, int x, int y, boolean lit, boolean enabled) {
        int colour = lit ? AccentFrame.BAR_TOP : enabled ? AccentFrame.TEXT : AccentFrame.LABEL;
        int tint = enabled ? 0xFFFFFFFF : 0x70FFFFFF;
        if (row.group() == Group.SEARCHES) {
            glyph(graphics, SEARCH_GLYPH, x + 3, y + 3, colour);
        } else if (row.group() == Group.SCREENS && row.index() == 0) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, TerminalScreen.itemsIcon(), x + 3, y + 3, 10, 10, tint);
        } else if (row.group() == Group.SCREENS) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, tabs.get(row.index() - 1).icon(), x, y, ICON, ICON, tint);
        } else if (view != null && viewRows.get(row.index()) == ViewRow.KINDS) {
            KindChoice choice = view.choice();
            int inset = (ICON - 10) / 2;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, TerminalScreen.choiceIcon(choice), x + inset, y + inset,
                    10, 10);
            if (!choice.equals(KindChoice.ALL)) {
                // A mix or nothing: a cyan corner says the icon is not the whole story.
                graphics.fill(x + ICON - 4, y + 1, x + ICON - 1, y + 4, AccentFrame.BAR_TOP);
            }
        } else if (view != null && viewRows.get(row.index()) == ViewRow.FILTERS) {
            glyph(graphics, FILTER_GLYPH, x + 3, y + 4, colour);
            if (view.filtersSet()) {
                graphics.fill(x + ICON - 4, y + 1, x + ICON - 1, y + 4, AccentFrame.BAR_TOP);
            }
        } else {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, GRID_ICON, x, y, ICON, ICON, tint);
        }
    }

    private static void glyph(GuiGraphicsExtractor graphics, String[] pattern, int x, int y, int colour) {
        for (int row = 0; row < pattern.length; row++) {
            for (int column = 0; column < pattern[row].length(); column++) {
                if (pattern[row].charAt(column) == '#') {
                    graphics.fill(x + column, y + row, x + column + 1, y + row + 1, colour);
                }
            }
        }
    }

    /** The right-hand mark of an expanded row: a badge, a checkbox for the filter, dots for a list, else a chevron. */
    private void marker(GuiGraphicsExtractor graphics, Row row, int x, int midY, SideTabs.@Nullable Badge badge,
            boolean lit) {
        if (badge != null) {
            Accent.dot(graphics, x + 1, midY - SideTabs.BADGE / 2, SideTabs.BADGE, badge.level().colour());
        } else if (row.group() == Group.VIEW && view != null && viewRows.get(row.index()) == ViewRow.CRAFTABLE) {
            graphics.fill(x - 1, midY - 4, x + 7, midY + 4, AccentFrame.SLOT_EDGE);
            graphics.fill(x, midY - 3, x + 6, midY + 3, AccentFrame.SLOT);
            if (view.craftableOnly()) {
                graphics.fill(x + 1, midY - 2, x + 5, midY + 2, AccentFrame.BAR_TOP);
            }
        } else if (row.group() != Group.SCREENS) {
            for (int i = 0; i < 3; i++) {
                graphics.fill(x + i * 2, midY, x + i * 2 + 1, midY + 1, AccentFrame.LABEL);
            }
        } else if (!lit) {
            for (int i = 0; i < 3; i++) {
                graphics.fill(x + i, midY - 2 + i, x + i + 1, midY - 1 + i, AccentFrame.LABEL);
                graphics.fill(x + i, midY + 2 - i, x + i + 1, midY + 3 - i, AccentFrame.LABEL);
            }
        }
    }

    private boolean lit(Row row) {
        if (row.group() == Group.SEARCHES) {
            if (view == null) {
                return false;
            }
            if (!inlineSearches) {
                return view.searchesOpen();
            }
            List<String> searches = view.searches();
            return row.index() < searches.size() && searches.get(row.index()).equals(view.activeSearch());
        }
        if (row.group() == Group.VIEW) {
            if (view == null) {
                return false;
            }
            return switch (viewRows.get(row.index())) {
                case KINDS -> view.kindsOpen();
                case CRAFTABLE -> view.craftableOnly();
                case FILTERS -> view.filtersOpen();
            };
        }
        if (row.index() == 0) {
            return current == null;
        }
        return tabs.get(row.index() - 1).id().equals(current);
    }

    private SideTabs.@Nullable Badge badge(Row row) {
        return row.group() == Group.SCREENS && row.index() > 0 ? tabs.get(row.index() - 1).badge().get() : null;
    }

    private Component label(Row row) {
        if (row.group() == Group.SEARCHES) {
            return Component.translatable(TerminalContent.RAIL_SEARCHES_KEY);
        }
        if (row.group() == Group.VIEW) {
            return Component.translatable(switch (viewRows.get(row.index())) {
                case KINDS -> TerminalContent.KINDS_TITLE_KEY;
                case CRAFTABLE -> TerminalContent.RAIL_CRAFTABLE_KEY;
                case FILTERS -> TerminalContent.RAIL_FILTERS_KEY;
            });
        }
        if (row.index() == 0) {
            return Component.translatable(TerminalContent.RAIL_ITEMS_KEY);
        }
        TerminalTab tab = tabs.get(row.index() - 1);
        String key = TerminalContent.RAIL_LABELS.get(tab.id().getPath());
        return key != null && tab.id().getNamespace().equals(dev.silencebound.maxtech.storage.MaxtechStorage.MOD_ID)
                ? Component.translatable(key)
                : tab.title();
    }

    private List<Component> tooltip(Row row) {
        if (row.group() == Group.SEARCHES) {
            if (view != null && inlineSearches) {
                List<String> searches = view.searches();
                return List.of(row.index() < searches.size()
                        ? Component.translatable(TerminalContent.TAB_KEY, searches.get(row.index()))
                        : Component.translatable(TerminalContent.TAB_ADD_KEY));
            }
            return List.of(Component.translatable(TerminalContent.RAIL_SEARCHES_KEY));
        }
        if (row.group() == Group.VIEW && view != null && !enabled(row)) {
            return List.of(Component.translatable(RequestContent.FILTER_ALL_KEY), unavailable());
        }
        if (row.group() == Group.VIEW && view != null) {
            return switch (viewRows.get(row.index())) {
                case KINDS ->
                    List.of(Component.translatable(TerminalContent.VIEW_KEY, TerminalScreen.choiceName(view.choice())),
                            Component.translatable(TerminalContent.VIEW_HINT_KEY));
                case CRAFTABLE -> List.of(Component.translatable(
                        view.craftableOnly() ? RequestContent.FILTER_CRAFTABLE_KEY : RequestContent.FILTER_ALL_KEY));
                case FILTERS -> List.of(Component.translatable(ViewFilterContent.SLOTS_KEY),
                        Component.translatable(ViewFilterContent.SLOTS_HINT_KEY));
            };
        }
        if (row.index() == 0) {
            return List.of(Component.translatable(TerminalContent.RAIL_ITEMS_HINT_KEY));
        }
        TerminalTab tab = tabs.get(row.index() - 1);
        if (!enabled(row)) {
            return List.of(tab.title(), unavailable());
        }
        SideTabs.Badge badge = tab.badge().get();
        return badge == null
                ? List.of(tab.title())
                : List.of(tab.title(), badge.reason().copy().withColor(badge.level().colour()));
    }

    /** Why a greyed row is greyed: the terminal's status line ("No power" and so on). */
    private Component unavailable() {
        return Component.translatable(menu.status().translationKey()).withColor(AccentFrame.LABEL);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
