package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.client.gui.accent.SideTabs;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.RenderPipelines;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.ResourceTypeChoice;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Group;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Row;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Rows;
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
    private static final int ICON = 16;
    private static final int BADGE_ROOM = 8;
    /**
     * The rail's own icons, drawn by {@code storage/neoforge/src/textures/mtx_gui_icons.py}; the screens' groups use
     * theirs in TerminalTabs.
     */
    static final ResourceLocation FILTER_ICON = TerminalTab.sprite("rail_filter");
    static final ResourceLocation ITEMS_ICON = TerminalTab.sprite("rail_items");
    static final ResourceLocation SEARCHES_ICON = TerminalTab.sprite("rail_searches");
    static final ResourceLocation SAVE_SEARCH_ICON = TerminalTab.sprite("rail_save_search");
    static final ResourceLocation COLLAPSE_ICON = TerminalTab.sprite("rail_collapse");
    static final ResourceLocation EXPAND_ICON = TerminalTab.sprite("rail_expand");

    /** What the rail's View and Searches rows read and do; the terminal screen's own state. */
    interface View {
        /** Whether the filter popup (kinds, craftable, view filter slots) is open. */
        boolean filterOpen();

        void toggleFilter();

        /** Whether any part of the filter is not at its default: a kind choice, the craftable filter or a slot. */
        boolean filterActive();

        ResourceTypeChoice choice();

        boolean craftableOnly();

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

    private final TerminalMenu menu;
    private final TerminalPrefs<StoredKey<?>> prefs;
    private final @Nullable ResourceLocation current;
    private final @Nullable View view;
    private final Actions actions;
    private final boolean expanded;
    private final List<RailModel.Entry> entries;
    private final Rows rows;
    /** Whether the saved searches are listed in the rail; false: one row opens them as a popup. */
    private final boolean inlineSearches;

    /**
     * @param availableHeight
     *            the height from the rail's top to the window's bottom, which decides whether the saved searches are
     *            listed inline
     */
    TerminalRail(int x, int y, boolean expanded, int availableHeight, TerminalMenu menu,
            TerminalPrefs<StoredKey<?>> prefs, @Nullable ResourceLocation current, @Nullable View view,
            Actions actions) {
        super(x, y, expanded ? RailLayout.EXPANDED_WIDTH : RailLayout.COLLAPSED_WIDTH, 0,
                Component.translatable(TerminalContent.RAIL_SCREENS_KEY));
        this.menu = menu;
        this.prefs = prefs;
        this.current = current;
        this.view = view;
        this.actions = actions;
        this.expanded = expanded;
        boolean listsScreens = RailModel.listsScreens(menu.status());
        this.entries = RailModel.entries(RailModel.listed(TerminalTabs.all(), listsScreens,
                tab -> tab.visible().test(menu), TerminalTabs::ownOnly), TerminalTabs.groups());
        int viewRows = view == null ? 0 : 1;
        int screenRows = listsScreens ? 1 + entries.size() : 0;
        int searchRows = RailLayout.NO_SEARCHES;
        boolean inline = false;
        if (view != null) {
            int lines = view.searches().size() + (view.canSaveSearch() ? 1 : 0);
            inline = expanded && lines > 0
                    && RailLayout.rows(true, viewRows, screenRows, lines).height() <= availableHeight;
            searchRows = inline ? lines : RailLayout.SEARCHES_POPUP;
        }
        this.inlineSearches = inline;
        this.rows = RailLayout.rows(expanded, viewRows, screenRows, searchRows);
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

    int filterRowY() {
        return rowY(Group.VIEW, 0);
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
            view.toggleFilter();
        } else if (row.group() == Group.SEARCHES && view != null) {
            view.toggleSearches();
        } else if (row.group() == Group.SCREENS && row.index() == 0) {
            if (current != null) {
                actions.openItems().run();
            }
        } else if (row.group() == Group.SCREENS) {
            RailModel.Entry entry = entries.get(row.index() - 1);
            TerminalTab target = RailModel.target(entry, prefs.groupTab(entry.id().toString()), this::tabEnabled);
            if (target != null && !target.id().equals(current)) {
                actions.openTab().accept(target);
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
        int cx = getX() + RailLayout.PAD;
        int cy = getY() + rows.collapseY();
        int cw = width - 2 * RailLayout.PAD;
        AccentFrame.button(graphics, font, cx, cy, cw, RailLayout.COLLAPSE_HEIGHT, Component.empty(), overCollapse);
        if (expanded) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, COLLAPSE_ICON, cx + 3, cy - 2, ICON, ICON,
                    iconTint(true));
            graphics.text(font, Component.translatable(TerminalContent.RAIL_COLLAPSE_KEY), cx + 3 + ICON + 1,
                    cy + (RailLayout.COLLAPSE_HEIGHT - 8) / 2 + 1, AccentFrame.text(), false);
        } else {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EXPAND_ICON, cx + (cw - ICON) / 2, cy - 2, ICON, ICON,
                    iconTint(true));
        }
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
                    AccentFrame.label(), false);
        }
    }

    /** A thin line between the groups of a collapsed rail. */
    private void separators(GuiGraphicsExtractor graphics) {
        Group previous = null;
        for (Row row : rows.rows()) {
            if (previous != null && row.group() != previous) {
                int y = getY() + row.y() - RailLayout.GROUP_GAP / 2;
                graphics.fill(getX() + 4, y, getX() + width - 4, y + 1, AccentFrame.slotEdge());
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
                graphics.fill(rx, ry, rx + rw, ry + row.height(), AccentFrame.slot());
            }
            if (lit) {
                graphics.fill(rx, ry, rx + 2, ry + row.height(), AccentFrame.barTop());
            }
        } else {
            rx = getX() + (width - RailLayout.ICON_ROW) / 2;
            AccentFrame.button(graphics, font, rx, ry, RailLayout.ICON_ROW, RailLayout.ICON_ROW, Component.empty(),
                    lit || hovered);
        }
        int iconX = expanded ? rx + 3 : rx + (RailLayout.ICON_ROW - ICON) / 2;
        int iconY = expanded ? ry : ry + (RailLayout.ICON_ROW - ICON) / 2;
        drawIcon(graphics, row, iconX, iconY, enabled);
        SideTabs.Badge badge = badge(row);
        if (expanded) {
            int labelX = iconX + ICON + 3;
            int room = rx + rw - labelX - BADGE_ROOM - 2;
            String label = TextFit.fit(label(row).getString(), room, font::width);
            graphics.text(font, label, labelX, ry + (row.height() - 8) / 2,
                    lit ? AccentFrame.barTop() : enabled ? AccentFrame.text() : AccentFrame.label(), false);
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
            graphics.fill(rx, ry, rx + rw, ry + row.height(), AccentFrame.slot());
        }
        if (lit) {
            graphics.fill(rx, ry, rx + 2, ry + row.height(), AccentFrame.barTop());
        }
        boolean save = row.index() >= searches.size();
        String text = save ? saveLabel() : searches.get(row.index());
        int textX = rx + 5;
        if (save) {
            // The icon has an empty row above and below its drawing, so it nearly fits the row.
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SAVE_SEARCH_ICON, rx + 1, ry - 2, ICON, ICON,
                    iconTint(true));
            textX = rx + 1 + ICON;
        }
        graphics.text(font, TextFit.fit(text, rx + rw - textX - 2, font::width), textX, ry + (row.height() - 8) / 2,
                lit ? AccentFrame.barTop() : save ? AccentFrame.label() : AccentFrame.text(), false);
    }

    /** The save row's text without its leading "+ ": the row has its own icon. */
    private static String saveLabel() {
        String text = Component.translatable(TerminalContent.RAIL_SAVE_KEY).getString();
        return text.startsWith("+ ") ? text.substring(2) : text;
    }

    /** Whether a tab's screen can be opened now: an online network and the tab's own say. */
    private boolean tabEnabled(TerminalTab tab) {
        return RailModel.screensEnabled(menu.status()) && tab.visible().test(menu);
    }

    private boolean entryEnabled(RailModel.Entry entry) {
        for (TerminalTab tab : entry.tabs()) {
            if (tabEnabled(tab)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the row works now: the screens need an online network. */
    private boolean enabled(Row row) {
        return row.group() != Group.SCREENS || row.index() == 0 || entryEnabled(entries.get(row.index() - 1));
    }

    private void drawIcon(GuiGraphicsExtractor graphics, Row row, int x, int y, boolean enabled) {
        int tint = iconTint(enabled);
        ResourceLocation icon;
        if (row.group() == Group.SEARCHES) {
            icon = SEARCHES_ICON;
        } else if (row.group() == Group.SCREENS && row.index() == 0) {
            icon = ITEMS_ICON;
        } else if (row.group() == Group.SCREENS) {
            RailModel.Entry entry = entries.get(row.index() - 1);
            TerminalTabGroup group = entry.group();
            icon = group != null ? group.icon() : entry.tabs().getFirst().icon();
        } else {
            icon = FILTER_ICON;
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, icon, x, y, ICON, ICON, tint);
        if (row.group() == Group.VIEW && view != null && view.filterActive()) {
            // Something is not at its default: a cyan corner says so.
            graphics.fill(x + ICON - 4, y + 1, x + ICON - 1, y + 4, AccentFrame.barTop());
        }
    }

    /** The rail icons are white line drawings tinted with the GUI theme: its heading colour, dim while unusable. */
    private static int iconTint(boolean enabled) {
        return enabled ? Accent.theme().heading() : Accent.palette().dim();
    }

    /** The right-hand mark of an expanded row: a badge, a checkbox for the filter, dots for a list, else a chevron. */
    private void marker(GuiGraphicsExtractor graphics, Row row, int x, int midY, SideTabs.@Nullable Badge badge,
            boolean lit) {
        if (badge != null) {
            Accent.dot(graphics, x + 1, midY - SideTabs.BADGE / 2, SideTabs.BADGE, badge.level().colour());
        } else if (row.group() != Group.SCREENS) {
            for (int i = 0; i < 3; i++) {
                graphics.fill(x + i * 2, midY, x + i * 2 + 1, midY + 1, AccentFrame.label());
            }
        } else if (!lit) {
            for (int i = 0; i < 3; i++) {
                graphics.fill(x + i, midY - 2 + i, x + i + 1, midY - 1 + i, AccentFrame.label());
                graphics.fill(x + i, midY + 2 - i, x + i + 1, midY + 3 - i, AccentFrame.label());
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
            return view != null && view.filterOpen();
        }
        if (row.index() == 0) {
            return current == null;
        }
        return entries.get(row.index() - 1).contains(current);
    }

    private SideTabs.@Nullable Badge badge(Row row) {
        if (row.group() != Group.SCREENS || row.index() == 0) {
            return null;
        }
        for (TerminalTab tab : entries.get(row.index() - 1).tabs()) {
            SideTabs.Badge badge = tab.badge().get();
            if (badge != null) {
                return badge;
            }
        }
        return null;
    }

    private Component label(Row row) {
        if (row.group() == Group.SEARCHES) {
            return Component.translatable(TerminalContent.RAIL_SEARCHES_KEY);
        }
        if (row.group() == Group.VIEW) {
            return Component.translatable(TerminalContent.RAIL_FILTERS_KEY);
        }
        if (row.index() == 0) {
            return Component.translatable(TerminalContent.RAIL_ITEMS_KEY);
        }
        RailModel.Entry entry = entries.get(row.index() - 1);
        TerminalTabGroup group = entry.group();
        if (group != null) {
            return group.label();
        }
        TerminalTab tab = entry.tabs().getFirst();
        String key = TerminalContent.RAIL_LABELS.get(tab.id().getPath());
        return key != null ? Component.translatable(key) : tab.title();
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
        if (row.group() == Group.VIEW && view != null) {
            return List.of(Component.translatable(TerminalContent.RAIL_FILTERS_KEY),
                    Component.translatable(TerminalContent.RAIL_FILTER_HINT_KEY));
        }
        if (row.index() == 0) {
            return List.of(Component.translatable(TerminalContent.RAIL_ITEMS_HINT_KEY));
        }
        RailModel.Entry entry = entries.get(row.index() - 1);
        TerminalTabGroup group = entry.group();
        Component title = group != null ? group.title() : entry.tabs().getFirst().title();
        if (!enabled(row)) {
            return List.of(title, unavailable());
        }
        SideTabs.Badge badge = badge(row);
        return badge == null ? List.of(title) : List.of(title, badge.reason().copy().withColor(badge.level().colour()));
    }

    /** Why a greyed row is greyed: the terminal's status line ("No power" and so on). */
    private Component unavailable() {
        return Component.translatable(menu.status().translationKey()).withColor(AccentFrame.label());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
