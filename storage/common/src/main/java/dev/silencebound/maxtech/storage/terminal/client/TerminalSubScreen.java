package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.encoding.client.EncodingTerminalScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * A screen over a terminal's open menu that is not the terminal grid itself: the crafting screens and the screens of
 * {@link TerminalTab}s. It never closes the menu, so the server keeps the session and payloads can name the menu's
 * container id; Escape and {@link #back()} return to the terminal screen. If the server closes the menu, the screen
 * goes away with it. The terminal's {@link TerminalRail} stays on the left, so one click switches screens; it takes the
 * place of a Back button (see {@link #addBackButton}). Subclasses lay out inside the panel at ({@link #left},
 * {@link #top}). Client only.
 */
public abstract class TerminalSubScreen extends ExtractScreen {
    protected final TerminalMenu menu;
    private final @Nullable TerminalScreen parent;
    private final Component terminalTitle;
    protected final int panelWidth;
    private final int preferredHeight;
    /** The panel's height for the current window; see {@link #panelHeight(int)}. */
    protected int panelHeight;
    protected int left;
    protected int top;
    private boolean railShown;
    /**
     * Whether the rail was placed before another mod's overlay told where it is, so it is placed again once it does.
     */
    private boolean railWaitsForSidebar;
    /** The name of the tab group this screen belongs to, shown on the title tab; null for a screen of its own. */
    private @Nullable Component groupTitle;
    /** What {@link #railTab} answers for a screen that is no tab. */
    private static final ResourceLocation NO_TAB = MaxtechStorage.id("sub_screen");
    /** The width a Back button takes, with the gap to the next button. */
    private static final int BACK_SPACE = 54;

    /**
     * @param parent
     *            the terminal screen to go back to; null builds a new one (when opened from a recipe viewer's screen)
     */
    protected TerminalSubScreen(Component title, TerminalMenu menu, @Nullable TerminalScreen parent,
            Component terminalTitle, int panelWidth, int panelHeight) {
        super(title);
        this.menu = menu;
        this.parent = parent;
        this.terminalTitle = terminalTitle;
        this.panelWidth = panelWidth;
        this.preferredHeight = panelHeight;
        this.panelHeight = panelHeight;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        panelHeight = panelHeight(height);
        top = AccentFrame.top(height, panelHeight);
        RailLayout.Placement placed = showsRail() && minecraft != null && minecraft.player != null
                ? RailLayout.place(width, panelWidth, 0, 0,
                        TerminalPrefsFile.get(minecraft.player.registryAccess()).railExpanded())
                : new RailLayout.Placement((width - panelWidth) / 2, 0, 0, false);
        left = placed.contentLeft();
        railShown = placed.visible();
        railWaitsForSidebar = railShown && RailAvoidance.waiting();
        if (railShown && minecraft != null && minecraft.player != null) {
            TerminalRail subRail = addRenderableWidget(new TerminalRail(placed.railX(), top, placed.expanded(),
                    height - top, menu, TerminalPrefsFile.get(minecraft.player.registryAccess()), railTab(), null,
                    new TerminalRail.Actions(this::back, this::openTab, this::rebuildWidgets)));
            subRail.setY(RailAvoidance.railY(placed.railX(), top, subRail.getWidth(), subRail.railHeight(), height));
        }
        groupTitle = null;
        TerminalTab self = showsRail() ? tabById(railTab()) : null;
        ResourceLocation groupId = self == null ? null : self.group();
        if (self != null && groupId != null && minecraft != null && minecraft.player != null) {
            TerminalPrefsFile.get(minecraft.player.registryAccess()).setGroupTab(groupId.toString(),
                    self.id().toString());
            List<TerminalTab> members = new ArrayList<>();
            for (TerminalTab tab : RailModel.listed(TerminalTabs.all(), true, tab -> true)) {
                if (groupId.equals(tab.group())) {
                    members.add(tab);
                }
            }
            members.sort(Comparator.comparingInt(TerminalTab::order));
            if (members.size() > 1) {
                for (TerminalTabGroup group : TerminalTabs.groups()) {
                    if (group.id().equals(groupId)) {
                        groupTitle = group.title();
                    }
                }
                int tabsX = left + 6 + Math.min(font.width(displayTitle()), Math.max(0, panelWidth - 24)) + 12 + 4;
                addRenderableWidget(new GroupTabs(tabsX, top - AccentFrame.TAB_HEIGHT + 1, members, self));
            }
        }
    }

    private static @Nullable TerminalTab tabById(ResourceLocation id) {
        for (TerminalTab tab : TerminalTabs.all()) {
            if (tab.id().equals(id)) {
                return tab;
            }
        }
        return null;
    }

    /** The title on the panel's title tab: the group's name on a screen of a tab group, else the screen's own. */
    private Component displayTitle() {
        Component group = groupTitle;
        return group != null ? group : title;
    }

    private boolean tabEnabled(TerminalTab tab) {
        return RailModel.screensEnabled(menu.status()) && tab.visible().test(menu);
    }

    /**
     * The tabs of a tab group along the top of its screens, right of the title tab: the tab this screen is lit, the
     * others open their screens over the same menu (house style, the rail's entry opens the last used one).
     */
    private final class GroupTabs extends ExtractWidget {
        private final List<TerminalTab> members;
        private final TerminalTab self;
        private final int[] starts;

        GroupTabs(int x, int y, List<TerminalTab> members, TerminalTab self) {
            super(x, y, 0, AccentFrame.TAB_HEIGHT - 1, Component.translatable(TerminalContent.RAIL_SCREENS_KEY));
            this.members = members;
            this.self = self;
            this.starts = new int[members.size() + 1];
            int at = 0;
            for (int i = 0; i < members.size(); i++) {
                starts[i] = at;
                at += font.width(label(members.get(i))) + 10 + 2;
            }
            starts[members.size()] = at;
            this.width = at;
        }

        private Component label(TerminalTab tab) {
            String key = TerminalContent.RAIL_LABELS.get(tab.id().getPath());
            return key != null ? Component.translatable(key) : tab.title();
        }

        private int tabAt(double mouseX) {
            for (int i = 0; i < members.size(); i++) {
                if (mouseX >= getX() + starts[i] && mouseX < getX() + starts[i + 1] - 2) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            int at = tabAt(event.x());
            if (at >= 0 && !members.get(at).id().equals(self.id()) && tabEnabled(members.get(at))) {
                openTab(members.get(at));
            }
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            int hovered = isHovered() ? tabAt(mouseX) : -1;
            for (int i = 0; i < members.size(); i++) {
                TerminalTab tab = members.get(i);
                int x = getX() + starts[i];
                int w = starts[i + 1] - starts[i] - 2;
                if (tabEnabled(tab)) {
                    AccentFrame.button(graphics, font, x, getY(), w, height, label(tab),
                            tab.id().equals(self.id()) || i == hovered);
                } else {
                    AccentFrame.disabledButton(graphics, font, x, getY(), w, height, label(tab));
                }
                SideTabs.Badge badge = tab.badge().get();
                if (badge != null) {
                    Accent.dot(graphics, x + w - 1 - SideTabs.BADGE, getY() + 1, SideTabs.BADGE,
                            badge.level().colour());
                }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    /**
     * Whether this screen has the rail; a screen that is the only one over its menu (no terminal behind it) has not,
     * and neither has one over an encoding terminal, which has no rail (its Recipe Book button opens the book).
     */
    protected boolean showsRail() {
        return menu.encodingPanel() == null;
    }

    /** The id of the {@link TerminalTab} this screen is, lit on the rail; a screen that is no tab keeps the default. */
    protected ResourceLocation railTab() {
        return NO_TAB;
    }

    /**
     * Adds a Back button at {@code x}, {@code y}, but only while the rail is not there to do its job (a window too
     * narrow for it, or a screen without it).
     */
    protected void addBackButton(int x, int y) {
        if (!railShown) {
            addRenderableWidget(new AccentButton(x, y, 50, 16, Component.translatable(RequestContent.BACK_KEY),
                    () -> true, this::back));
        }
    }

    /** The room a Back button takes at the left margin, with its gap: 0 while the rail replaces it. */
    protected int backSpace() {
        return railShown ? 0 : BACK_SPACE;
    }

    private void openTab(TerminalTab tab) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        TerminalScreen terminal = parent != null
                ? parent
                : new TerminalScreen(menu, minecraft.player.getInventory(), terminalTitle);
        TerminalPrefsFile.get(minecraft.player.registryAccess())
                .setGroupTab((tab.group() != null ? tab.group() : tab.id()).toString(), tab.id().toString());
        Screen next = tab.opener().open(terminal, menu);
        if (next != null) {
            minecraft.setScreen(next);
        }
    }

    /**
     * The panel's height on a screen {@code screenHeight} tall: the height the screen was made with, unless a subclass
     * gives up room (fewer rows of a grid) on a short window.
     */
    protected int panelHeight(int screenHeight) {
        return preferredHeight;
    }

    @Override
    public void tick() {
        super.tick();
        if (railWaitsForSidebar && !RailAvoidance.waiting()) {
            railWaitsForSidebar = false;
            rebuildWidgets();
            return;
        }
        if (minecraft != null && (minecraft.player == null || minecraft.player.containerMenu != menu)) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, left, top, panelWidth, panelHeight, displayTitle(), mouseX, mouseY);
    }

    /** The terminal screen this one goes back to, null when it builds a new one. */
    protected @Nullable TerminalScreen parentTerminal() {
        return parent;
    }

    /** The terminal screen this one goes back to, or null when it builds a new one. */
    protected @Nullable TerminalScreen parent() {
        return parent;
    }

    /** The terminal's title, for a terminal screen built on the way back. */
    protected Component terminalTitle() {
        return terminalTitle;
    }

    /** Escape goes back to the terminal instead of closing the menu. */
    @Override
    public void onClose() {
        back();
    }

    /**
     * Shows the terminal screen again, or the encoding terminal's for its menu; the menu stayed open the whole time.
     */
    protected void back() {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        if (menu.encodingPanel() != null) {
            minecraft.setScreen(new EncodingTerminalScreen(menu, minecraft.player.getInventory(), terminalTitle));
            return;
        }
        TerminalScreen terminal = parent;
        minecraft.setScreen(
                terminal != null ? terminal : new TerminalScreen(menu, minecraft.player.getInventory(), terminalTitle));
    }
}
