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
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.KindChoice;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Group;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Row;
import dev.silencebound.maxtech.storage.terminal.client.RailLayout.Rows;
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
 * The terminal's rail on the left of its panel (owner 2026-12-01): a "View" group with the kinds checklist and the
 * craftable filter (on the terminal screen only), and a "Screens" group with the terminal itself ("Items") and every
 * visible {@link TerminalTab}, the current one lit and a tab's badge beside its name. Expanded it shows labels;
 * collapsed it shows icons with the labels as tooltips; a button at the bottom switches, and the choice is kept in
 * {@link TerminalPrefs}. A terminal without a network has the kinds row only. Client only.
 */
final class TerminalRail extends ExtractWidget {
    private static final ResourceLocation GRID_ICON = TerminalTab.sprite("tab_grid");
    private static final int ICON = 16;
    private static final int BADGE_ROOM = 8;

    /** What the rail's View rows read and do; the terminal screen's own state. */
    interface View {
        boolean kindsOpen();

        void toggleKinds();

        KindChoice choice();

        boolean craftableOnly();

        void toggleCraftable();
    }

    /** What the rail's Screens rows do. */
    record Actions(Runnable openItems, Consumer<TerminalTab> openTab, Runnable rebuild) {
    }

    private final TerminalMenu menu;
    private final TerminalPrefs<KindKey<?>> prefs;
    private final @Nullable ResourceLocation current;
    private final @Nullable View view;
    private final Actions actions;
    private final boolean expanded;
    private final List<TerminalTab> tabs = new ArrayList<>();
    private final Rows rows;
    private final int viewRows;

    TerminalRail(int x, int y, boolean expanded, TerminalMenu menu, TerminalPrefs<KindKey<?>> prefs,
            @Nullable ResourceLocation current, @Nullable View view, Actions actions) {
        super(x, y, expanded ? RailLayout.EXPANDED_WIDTH : RailLayout.COLLAPSED_WIDTH, 0,
                Component.translatable(TerminalContent.RAIL_SCREENS_KEY));
        this.menu = menu;
        this.prefs = prefs;
        this.current = current;
        this.view = view;
        this.actions = actions;
        this.expanded = expanded;
        if (menu.networked()) {
            for (TerminalTab tab : TerminalTabs.all()) {
                if (tab.visible().test(menu)) {
                    tabs.add(tab);
                }
            }
        }
        this.viewRows = view == null ? 0 : menu.networked() ? 2 : 1;
        this.rows = RailLayout.rows(expanded, viewRows, menu.networked() ? 1 + tabs.size() : 0);
        this.height = rows.height();
    }

    /** The rail's height, for the layout checks and the recipe viewers' keep-clear area. */
    int railHeight() {
        return rows.height();
    }

    /** The y of the kinds row, for the panel that opens beside it. */
    int kindsRowY() {
        return getY() + rows.rows().getFirst().y();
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
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) {
            return;
        }
        if (overCollapse(event.y())) {
            prefs.setRailExpanded(!expanded);
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                TerminalPrefsFile.save(minecraft.player.registryAccess());
            }
            actions.rebuild().run();
            return;
        }
        Row row = rowAt(event.y());
        if (row == null) {
            return;
        }
        if (row.group() == Group.VIEW) {
            if (view != null && row.index() == 0) {
                view.toggleKinds();
            } else if (view != null) {
                view.toggleCraftable();
            }
        } else if (row.index() == 0) {
            if (current != null) {
                actions.openItems().run();
            }
        } else {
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
            if (rows.headingViewY() >= 0) {
                graphics.text(font, Component.translatable(TerminalContent.RAIL_VIEW_KEY), getX() + RailLayout.PAD + 3,
                        getY() + rows.headingViewY() + 1, AccentFrame.LABEL, false);
            }
            if (rows.headingScreensY() >= 0) {
                graphics.text(font, Component.translatable(TerminalContent.RAIL_SCREENS_KEY),
                        getX() + RailLayout.PAD + 3, getY() + rows.headingScreensY() + 1, AccentFrame.LABEL, false);
            }
        } else if (viewRows > 0 && menu.networked()) {
            Row last = rows.rows().get(viewRows - 1);
            int sepY = getY() + last.y() + last.height() + 1;
            graphics.fill(getX() + 4, sepY, getX() + width - 4, sepY + 1, AccentFrame.SLOT_EDGE);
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

    private void drawRow(GuiGraphicsExtractor graphics, Font font, Row row, boolean hovered) {
        boolean lit = lit(row);
        int rx = getX() + RailLayout.PAD;
        int rw = width - 2 * RailLayout.PAD;
        int ry = getY() + row.y();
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
        int iconX = expanded ? rx + 3 : rx + 1;
        int iconY = expanded ? ry : ry + 1;
        drawIcon(graphics, row, iconX, iconY);
        SideTabs.Badge badge = badge(row);
        if (expanded) {
            int labelX = iconX + ICON + 3;
            int room = rx + rw - labelX - BADGE_ROOM - 2;
            String label = TextFit.fit(label(row).getString(), room, font::width);
            graphics.text(font, label, labelX, ry + (row.height() - 8) / 2,
                    lit ? AccentFrame.BAR_TOP : AccentFrame.TEXT, false);
            marker(graphics, row, rx + rw - BADGE_ROOM, ry + row.height() / 2, badge, lit);
        } else if (badge != null) {
            Accent.dot(graphics, rx + RailLayout.ICON_ROW - 1 - SideTabs.BADGE, ry + 1, SideTabs.BADGE,
                    badge.level().colour());
        }
    }

    private void drawIcon(GuiGraphicsExtractor graphics, Row row, int x, int y) {
        if (row.group() == Group.VIEW && row.index() == 0 && view != null) {
            KindChoice choice = view.choice();
            int inset = (ICON - 10) / 2;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, TerminalScreen.choiceIcon(choice), x + inset, y + inset,
                    10, 10);
            if (!choice.equals(KindChoice.ALL)) {
                // A mix or nothing: a cyan corner says the icon is not the whole story.
                graphics.fill(x + ICON - 4, y + 1, x + ICON - 1, y + 4, AccentFrame.BAR_TOP);
            }
        } else if (row.group() == Group.VIEW) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, GRID_ICON, x, y, ICON, ICON);
        } else if (row.index() == 0) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, TerminalScreen.itemsIcon(), x + 3, y + 3, 10, 10);
        } else {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, tabs.get(row.index() - 1).icon(), x, y, ICON, ICON);
        }
    }

    /** The right-hand mark of an expanded row: a badge, a checkbox for the filter, dots for a list, else a chevron. */
    private void marker(GuiGraphicsExtractor graphics, Row row, int x, int midY, SideTabs.@Nullable Badge badge,
            boolean lit) {
        if (badge != null) {
            Accent.dot(graphics, x + 1, midY - SideTabs.BADGE / 2, SideTabs.BADGE, badge.level().colour());
        } else if (row.group() == Group.VIEW && row.index() == 1) {
            graphics.fill(x - 1, midY - 4, x + 7, midY + 4, AccentFrame.SLOT_EDGE);
            graphics.fill(x, midY - 3, x + 6, midY + 3, AccentFrame.SLOT);
            if (view != null && view.craftableOnly()) {
                graphics.fill(x + 1, midY - 2, x + 5, midY + 2, AccentFrame.BAR_TOP);
            }
        } else if (row.group() == Group.VIEW) {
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
        if (row.group() == Group.VIEW) {
            return view != null && (row.index() == 0 ? view.kindsOpen() : view.craftableOnly());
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
        if (row.group() == Group.VIEW) {
            return Component.translatable(
                    row.index() == 0 ? TerminalContent.KINDS_TITLE_KEY : TerminalContent.RAIL_CRAFTABLE_KEY);
        }
        return row.index() == 0
                ? Component.translatable(TerminalContent.RAIL_ITEMS_KEY)
                : tabs.get(row.index() - 1).title();
    }

    private List<Component> tooltip(Row row) {
        if (row.group() == Group.VIEW && row.index() == 0 && view != null) {
            return List.of(Component.translatable(TerminalContent.VIEW_KEY, TerminalScreen.choiceName(view.choice())),
                    Component.translatable(TerminalContent.VIEW_HINT_KEY));
        }
        if (row.group() == Group.VIEW) {
            return List.of(Component.translatable(view != null && view.craftableOnly()
                    ? RequestContent.FILTER_CRAFTABLE_KEY
                    : RequestContent.FILTER_ALL_KEY));
        }
        if (row.index() == 0) {
            return List.of(Component.translatable(TerminalContent.RAIL_ITEMS_HINT_KEY));
        }
        TerminalTab tab = tabs.get(row.index() - 1);
        SideTabs.Badge badge = tab.badge().get();
        return badge == null
                ? List.of(tab.title())
                : List.of(tab.title(), badge.reason().copy().withColor(badge.level().colour()));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
