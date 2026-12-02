package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.client.gui.OverItems;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentToast;
import dev.silencebound.maxtech.lib.api.client.gui.IconButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.client.gui.VirtualGrid;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractButton;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.InputWithModifiers;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import dev.silencebound.maxtech.lib.sync.ListSort;
import dev.silencebound.maxtech.lib.sync.SyncedListIndex;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.cell.CellFilter;
import dev.silencebound.maxtech.storage.config.StorageClientConfig;
import dev.silencebound.maxtech.storage.crafting.client.CraftRequestScreen;
import dev.silencebound.maxtech.storage.crafting.client.JobToastPanel;
import dev.silencebound.maxtech.storage.crafting.cpu.client.JobToasts;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.crafting.terminal.client.PatternPanelView;
import dev.silencebound.maxtech.storage.label.client.LabelTab;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalKind;
import dev.silencebound.maxtech.storage.terminal.LocatePayloads;
import dev.silencebound.maxtech.storage.terminal.TerminalLayout;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalOrder;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.TerminalSize;
import dev.silencebound.maxtech.storage.terminal.TerminalStatus;
import dev.silencebound.maxtech.storage.terminal.TerminalView;
import dev.silencebound.maxtech.storage.terminal.ResourceTypeChoice;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.client.menu.FaceTexts;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingPanel;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterContent;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterItem;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilters;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletContent;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The terminal GUI in the Accent Frame style: a search box, the view button (all, items or fluids, kept in
 * {@link TerminalPrefs}) and sort buttons, a grid of the synced contents (items and fluids inline, a fluid drawn as its
 * bucket), a status line and the player's inventory. Search, view and sort run on the client's own index; {@code $}
 * words search tooltips, which {@link TerminalTooltips} builds lazily and caches. Clicks on the grid: with an empty
 * cursor, left takes a stack, right half a stack, middle (or control) one (on a craftable entry they request crafting
 * instead), shift-left a stack into the inventory; with a stack on the cursor, left stores it, right stores one or
 * empties a fluid container, and a click on a fluid fills the carried container. Releasing a stack picked up from an
 * inventory slot over the grid stores it too. Shift-right-click pins an entry; pinned entries come first, then the ones
 * taken lately. Saved searches sit as tabs left of the panel, and the deposit and restock keys ({@link TerminalKeys})
 * act while the screen is open. Craftable entries (M7c) carry a small cyan "C" at the top right; middle-, control- or
 * alt-click one, or click a craftable entry the network does not hold (greyed, listed after the stored ones, or alone
 * with the craftable filter), to request crafting. The rail left of the panel holds the kinds and craftable filters and
 * the registered {@link TerminalTab}s. A crafting terminal's menu shows its crafting panel in place of the grid's last
 * three rows ({@link TerminalLayout}): the 3 x 3 grid with a clear button left of it, the result, and the request
 * button under the result. A pattern terminal's menu shows its {@link PatternPanelView} there instead; with a draft
 * slot selected, a left click on an entry sets that slot to it, and an entry dragged from the grid onto a draft slot
 * does the same (both only name the key; no item moves). The size button right of the sort buttons picks small, tall or
 * fill ({@link TerminalSize}, kept per {@link TerminalKind}); the screen is made again with the menu's slots moved
 * whenever the size or the window's height changes the layout. A terminal block or part has four view filter slots in a
 * strip left of the panel, under the saved search tabs ({@link ViewFilters}): the grid lists only what their filters
 * show. Client only.
 */
public final class TerminalScreen extends ExtractContainerScreen<TerminalMenu> implements JobToasts.Host {
    public static final int WIDTH = 186;
    /** The hotbar ends 8 above the bottom edge, like vanilla's, so the base layout fits a 240 high window. */
    public static final int HEIGHT = 240;
    private static final int GRID_X = 8;
    private static final int GRID_Y = 24;
    private static final int COLUMNS = 9;
    private static final int CELL = 18;
    private static final int SEARCH_WIDTH = 98;
    private static final int SMALL_BUTTON = 14;
    private static final int SORT_WIDTH = 36;
    private static final ListSort[] SORTS = ListSort.values();
    /**
     * Kept between openings while the game runs, like the creative search; the sort starts from the client config's
     * defaults on the first opening.
     */
    private static String lastSearch = "";
    /** Set while the arrow keys put a remembered search into the box, so the box's responder keeps the walk going. */
    private boolean walkingHistory;
    private static @Nullable ListSort lastSort;
    private static boolean lastReversed;
    /** Crafting job notices inside the screen (B09 item 21d). */
    private final JobToastPanel jobToast = new JobToastPanel();
    /** Whether the grid shows only craftable entries; kept between openings like the search. */
    private static boolean craftFilter;
    private static Component lastTitle = Component.empty();
    /** Grid ids at or below this stand for craftable keys that are not stored: {@code CRAFT_ONLY - craftableId}. */
    private static final int CRAFT_ONLY = -2;
    /** What the panel's own strips take left of it (the saved searches and the view filter slots) and right of it. */
    private static final int LEFT_EXTRA = 0;
    private static final int RIGHT_EXTRA = LabelTab.SIZE - 1;
    private static final ResourceLocation VIEW_ALL_ICON = TerminalTab.sprite("view_all");
    private static final ResourceLocation VIEW_ITEMS_ICON = TerminalTab.sprite("view_items");
    private static final ResourceLocation VIEW_FLUIDS_ICON = TerminalTab.sprite("view_fluids");
    /** The kinds panel right of the side strip: width, title and row heights. */
    static final int KINDS_WIDTH = 104;
    private static final int KINDS_ROW = 12;
    private static final int KINDS_TOP = 30;
    private int railX;
    private int railWidth;
    private @Nullable TerminalRail rail;
    private @Nullable FilterPanel filterPanel;
    private @Nullable SearchPopup searchPopup;
    /** The open per-entry menu (alt-right-click on a stored entry), null when closed. */
    private @Nullable EntryMenuPopup entryMenu;
    /** The locate's result panel over the grid, null when closed. */
    private @Nullable LocatePanel locatePanel;
    private int lastMouseX;
    private int lastMouseY;
    /** Whether the view filter slots' popup or the saved searches' popup is open; closed on every new screen. */
    private boolean filtersOpen;
    private boolean searchesOpen;
    /** How many saved searches the rail was built with, to build it again when the list changes. */
    private int railSearches;

    /** The crafting panel's clear button: a cross. */
    private static final dev.silencebound.maxtech.lib.api.client.gui.Icon CLEAR_ICON = dev.silencebound.maxtech.lib.api.client.gui.Icon
            .glyph("#....#", ".#..#.", "..##..", "..##..", ".#..#.", "#....#");

    /**
     * The size button's icons, in {@link TerminalSize} order: a low box, a taller one, a tall one, a box between two
     * arrows.
     */
    private static final List<dev.silencebound.maxtech.lib.api.client.gui.Icon> SIZE_ICONS = List.of(
            dev.silencebound.maxtech.lib.api.client.gui.Icon.glyph("########", "#......#", "#......#", "#......#",
                    "########"),
            dev.silencebound.maxtech.lib.api.client.gui.Icon.glyph("########", "#......#", "#......#", "#......#",
                    "#......#", "#......#", "#......#", "########"),
            dev.silencebound.maxtech.lib.api.client.gui.Icon.glyph("########", "#......#", "#......#", "#......#",
                    "#......#", "#......#", "#......#", "#......#", "#......#", "#......#", "########"),
            dev.silencebound.maxtech.lib.api.client.gui.Icon.glyph("...##...", "..####..", "........", "########",
                    "#......#", "#......#", "########", "........", "..####..", "...##..."));

    /** The sizes in the order of {@link #SIZE_ICONS}. */
    private static final List<TerminalSize> SIZES = List.of(TerminalSize.SMALL, TerminalSize.MEDIUM, TerminalSize.TALL,
            TerminalSize.FIT);

    private static final int SEARCH_ROW = 12;

    private final SyncedListIndex<StoredKey<?>> index;
    private final SyncedListIndex<StoredKey<?>> craftIndex;
    private final Object2IntOpenHashMap<StoredKey<?>> storedIds = new Object2IntOpenHashMap<>();
    private int storedVersion = -1;
    private @Nullable IntList arrangedCraftFrom;
    private boolean arrangedFilter;
    private final TerminalPrefs<StoredKey<?>> prefs;
    private final IntArrayList arranged = new IntArrayList();
    private @Nullable IntList arrangedFrom;
    private int arrangedVersion = -1;
    private final Int2ObjectOpenHashMap<Icon> icons = new Int2ObjectOpenHashMap<>();
    private @Nullable EditBox search;
    private @Nullable VirtualGrid grid;
    private boolean dragFromSlot;
    /** The stored entry under the mouse at the last frame, -1 for none; the locate key acts on it. */
    private int hoveredEntry = -1;
    private final int rows;
    private final int statusY;
    private final Inventory inventory;
    private final TerminalKind kind;
    /** Set when the window's height asks for another layout; the screen is made again on the next tick. */
    private boolean relayoutWanted;
    /** What the screen this one replaced showed, applied on the first {@link #init}; null for a fresh screen. */
    private @Nullable Carried carried;
    /** A carried scroll row, applied once the grid has its entries (it clamps to them); -1 for none. */
    private int pendingScroll = -1;
    /** The view filters the grid's filter was built from, by slot; compared each tick, rebuilt only on a change. */
    private final @Nullable CellFilter[] shownFilters = new CellFilter[TerminalLayout.FILTER_SLOTS];
    private @Nullable ResourceTypeChoice filterView;
    private @Nullable Predicate<StoredKey<?>> gridFilter;
    /** The pattern terminal's panel; null for other terminals. */
    private final @Nullable PatternPanelView patternView;
    /**
     * A pattern terminal's entry the mouse went down on with an empty hand and no slot selected, -1 for none: let go
     * over a draft slot it sets that slot, let go over the entry it takes a stack as on any terminal.
     */
    private int pressedEntry = -1;
    /** The {@link TerminalTooltips#generation} the indexes' tooltips were built in. */
    private int tooltipGeneration = TerminalTooltips.generation();

    /**
     * The client-only state a size change or window resize carries into the rebuilt screen: the grid's scroll row, the
     * pattern panel's selected slot and whether the search box had focus.
     */
    private record Carried(int scroll, int patternSelected, boolean searchFocused) {
    }

    /** A cached icon for one list entry; rebuilt when the id names another key. */
    private record Icon(StoredKey<?> key, ItemStack stack) {
    }

    public TerminalScreen(TerminalMenu menu, Inventory inventory, Component title) {
        this(menu, inventory, title, Minecraft.getInstance().getWindow().getGuiScaledHeight(), null);
    }

    /** The screen for a window {@code windowHeight} GUI pixels high: the menu's slots move to the layout first. */
    private TerminalScreen(TerminalMenu menu, Inventory inventory, Component title, int windowHeight,
            @Nullable Carried carried) {
        super(menu, inventory, title, WIDTH, prepare(menu, inventory, windowHeight).height());
        this.carried = carried;
        this.inventory = inventory;
        this.kind = kind(menu);
        this.rows = menu.layout().itemRows();
        this.statusY = menu.layout().statusY();
        PatternPanel pattern = menu.patternPanel();
        this.patternView = pattern == null ? null : new PatternPanelView(menu, pattern);
        this.index = new SyncedListIndex<>(menu.clientList(), TerminalTooltips.INSTANCE);
        this.craftIndex = new SyncedListIndex<>(menu.craftingData().craftables(), TerminalTooltips.INSTANCE);
        storedIds.defaultReturnValue(-1);
        this.prefs = TerminalPrefsFile.get(inventory.player.registryAccess());
        this.inventoryLabelX = TerminalMenu.INVENTORY_X;
        this.inventoryLabelY = menu.inventoryY() - 11;
        this.titleLabelY = -100;
    }

    private static TerminalKind kind(TerminalMenu menu) {
        return TerminalKind.of(menu.craftingPanel() != null, menu.patternPanel() != null);
    }

    /** The layout of the player's size for this kind in a window {@code windowHeight} high. */
    private static TerminalLayout layoutFor(TerminalMenu menu, TerminalPrefs<StoredKey<?>> prefs, int windowHeight) {
        return TerminalLayout.of(prefs.size(kind(menu)), windowHeight,
                menu.craftingPanel() != null || menu.patternPanel() != null);
    }

    /** Moves the menu's slots to the layout this screen will have, before the screen takes its height from it. */
    private static TerminalLayout prepare(TerminalMenu menu, Inventory inventory, int windowHeight) {
        TerminalLayout layout = layoutFor(menu, TerminalPrefsFile.get(inventory.player.registryAccess()), windowHeight);
        menu.relayout(layout);
        return layout;
    }

    /**
     * Makes the screen again for the current size and window when that changes the layout: the panel's height is fixed
     * when a screen is made, and the slots move with it. The menu, its list and the player's cursor stay.
     */
    private void relayoutIfNeeded() {
        if (!layoutFor(menu, prefs, height).equals(menu.layout())) {
            remake();
        }
    }

    /** Makes the screen again, keeping the grid's scroll, the pattern panel's slot and the search focus. */
    private void remake() {
        if (minecraft != null) {
            VirtualGrid current = grid;
            EditBox box = search;
            PatternPanelView pattern = patternView;
            // The search text, sort, view and craftable filter are kept between screens already.
            Carried state = new Carried(current == null ? 0 : current.scroll(),
                    pattern == null ? -1 : pattern.selected(), box != null && box.isFocused());
            minecraft.setScreen(new TerminalScreen(menu, inventory, title, height, state));
        }
    }

    @Override
    protected void init() {
        super.init();
        RailLayout.Placement placed = RailLayout.place(width, imageWidth, LEFT_EXTRA, RIGHT_EXTRA,
                prefs.railExpanded());
        leftPos = placed.contentLeft();
        railX = placed.railX();
        railWidth = placed.railWidth();
        // A resize, or a return from a sub-screen after one, may ask for another layout.
        relayoutWanted = !layoutFor(menu, prefs, height).equals(menu.layout());
        addRenderableWidget(LabelTab.of(this, menu, leftPos, topPos, imageWidth, imageHeight));
        lastTitle = title;
        startSort();
        EditBox box = new EditBox(font, leftPos + GRID_X + 4, topPos + 10, SEARCH_WIDTH - 8, 10,
                Component.translatable(TerminalContent.SEARCH_KEY));
        box.setBordered(false);
        box.setMaxLength(100);
        box.setTextColor(AccentFrame.TEXT);
        box.setHint(Component.translatable(TerminalContent.SEARCH_KEY));
        box.setTooltip(Tooltip.create(Component.translatable(TerminalContent.SEARCH_HELP_KEY)));
        if (StorageClientConfig.jeiSearchSync()) {
            String shared = TerminalSearchSync.get();
            if (shared != null) {
                lastSearch = shared;
            }
        }
        box.setValue(lastSearch);
        box.setResponder(text -> {
            lastSearch = text;
            if (!walkingHistory) {
                prefs.history().resetCursor();
            }
            if (StorageClientConfig.jeiSearchSync()) {
                TerminalSearchSync.set(text);
            }
        });
        search = addRenderableWidget(box);
        int buttonX = leftPos + GRID_X + SEARCH_WIDTH + 3;
        addRenderableWidget(new SortButton(buttonX, topPos + 7, SORT_WIDTH));
        addRenderableWidget(new DirectionButton(buttonX + SORT_WIDTH + 2, topPos + 7));
        addRenderableWidget(IconButton.cycle(buttonX + SMALL_BUTTON + SORT_WIDTH + 4, topPos + 7, SIZE_ICONS,
                () -> SIZES.indexOf(prefs.size(kind)), state -> Component.translatable(TerminalContent.SIZE_KEY,
                        Component.translatable(sizeKey(SIZES.get(state)))),
                forward -> {
                    prefs.setSize(kind, prefs.size(kind).step(forward));
                    relayoutIfNeeded();
                }).size(SMALL_BUTTON));
        grid = addRenderableWidget(new VirtualGrid(leftPos + GRID_X, topPos + GRID_Y, COLUMNS, rows, CELL,
                Component.translatable(TerminalContent.SEARCH_KEY), this::renderCell, this::cellClicked));
        menu.showViewFilters(false);
        railSearches = prefs.tabs().size();
        rail = null;
        if (placed.visible()) {
            rail = addRenderableWidget(new TerminalRail(railX, topPos, placed.expanded(), height - topPos, menu, prefs,
                    null, new RailView(), new TerminalRail.Actions(() -> {
                    }, tab -> {
                        if (minecraft != null) {
                            prefs.setGroupTab(groupOf(tab), tab.id().toString());
                            Screen next = tab.opener().open(this, menu);
                            if (next != null) {
                                minecraft.setScreen(next);
                            }
                        }
                    }, this::remake)));
        }
        filterPanel = new FilterPanel(leftPos + TerminalLayout.FILTER_STRIP_X, topPos + TerminalLayout.FILTER_STRIP_Y);
        searchPopup = new SearchPopup(kindsX(), rail == null ? topPos : rail.searchesRowY());
        if (menu.craftingPanel() != null) {
            TerminalLayout layout = menu.layout();
            // The grid goes back to the network.
            addRenderableWidget(IconButton.of(leftPos + layout.clearX(), topPos + layout.clearY(), CLEAR_ICON,
                    Component.translatable(CraftingTerminalContent.CLEAR_KEY),
                    () -> send(TerminalAction.Kind.GRID_CLEAR, -1)));
            // As the crafting tablet's: orders jobs for what the grid lacks of the recipe a viewer sent last.
            Component request = Component.translatable(CraftingTabletContent.REQUEST_KEY);
            addRenderableWidget(new AccentButton(leftPos + layout.requestX(), topPos + layout.requestY(),
                    Math.min(layout.requestWidth(), AccentButton.width(font, request)), AccentButton.HEIGHT, request,
                    menu::networked, () -> send(TerminalAction.Kind.GRID_REQUEST, -1))
                    .tooltip(Component.translatable(CraftingTabletContent.REQUEST_TOOLTIP_KEY)));
        }
        PatternPanelView pattern = patternView;
        if (pattern != null) {
            pattern.init(leftPos, topPos, this::addRenderableWidget);
        }
        Carried state = carried;
        if (state != null) {
            carried = null;
            pendingScroll = state.scroll();
            if (pattern != null) {
                pattern.select(state.patternSelected());
            }
            if (state.searchFocused()) {
                setFocused(search);
            }
        }
        // The server sends nothing until asked, so the dump cannot arrive before this menu exists on the client.
        send(TerminalAction.Kind.REFRESH, -1);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        LocatePayloads.Result answer = LocatePayloads.take(menu.containerId);
        if (answer != null) {
            locatePanel = new LocatePanel(answer, leftPos + GRID_X, topPos + GRID_Y, COLUMNS * CELL);
            LocateHighlights.show(answer.outlines());
        }
        if (tooltipGeneration != TerminalTooltips.generation()) {
            // Resources or the language were reloaded while the screen was open.
            tooltipGeneration = TerminalTooltips.generation();
            index.invalidateTooltips();
            craftIndex.invalidateTooltips();
        }
        if (relayoutWanted) {
            relayoutWanted = false;
            relayoutIfNeeded();
        }
        if (rail != null && rail.listsSearches() && prefs.tabs().size() != railSearches) {
            // The rail lists the saved searches, so its height changes with them.
            remake();
        }
        if (patternView != null) {
            patternView.tick();
        }
        Predicate<StoredKey<?>> filter = gridFilter(prefs.choice(kind));
        index.setFilter(filter);
        index.setSearch(lastSearch);
        index.setSort(sort(), lastReversed);
        craftIndex.setFilter(filter);
        craftIndex.setSearch(lastSearch);
        craftIndex.setSort(sort() == ListSort.COUNT ? ListSort.NAME : sort(), lastReversed);
    }

    /**
     * The grid's filter: the view's kinds and the view filters in the filter slots. The filters' lists are compared
     * with the ones the last filter was built from, so a new filter object (and an index rebuild) comes only when a
     * filter was put in, taken out or changed.
     */
    private @Nullable Predicate<StoredKey<?>> gridFilter(ResourceTypeChoice view) {
        if (!menu.hasViewFilters()) {
            return view.filter();
        }
        boolean changed = !view.equals(filterView);
        for (int i = 0; i < TerminalLayout.FILTER_SLOTS; i++) {
            ItemStack stack = menu.viewFilterSlot(i).getItem();
            CellFilter filter = ViewFilterItem.is(stack) ? ViewFilterItem.filter(stack) : null;
            if (!Objects.equals(filter, shownFilters[i])) {
                shownFilters[i] = filter;
                changed = true;
            }
        }
        if (changed) {
            filterView = view;
            List<CellFilter> filters = new ArrayList<>(TerminalLayout.FILTER_SLOTS);
            for (CellFilter filter : shownFilters) {
                if (filter != null) {
                    filters.add(filter);
                }
            }
            gridFilter = ViewFilters.of(view, filters);
        }
        return gridFilter;
    }

    /** The teal rule of the panel's title tab, between the item grid, the crafting section and the inventory. */
    private void accentLine(GuiGraphicsExtractor graphics, int y) {
        graphics.fill(leftPos + 3, y, leftPos + imageWidth - 3, y + 1, AccentFrame.ACCENT);
    }

    /** The crafting arrow from the grid to the result: teal while there is a result, dim otherwise. */
    private static void drawArrow(GuiGraphicsExtractor graphics, int x, int y, boolean lit) {
        int colour = lit ? AccentFrame.BAR_TOP : AccentFrame.ACCENT_DIM;
        graphics.fill(x, y + 2, x + 17, y + 4, colour);
        int[] heights = {6, 6, 4, 4, 2, 2};
        for (int c = 0; c < heights.length; c++) {
            int top = y + (6 - heights[c]) / 2;
            graphics.fill(x + 17 + c, top, x + 18 + c, top + heights[c], colour);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        VirtualGrid under = grid;
        if (under != null) {
            // The filter popup lies over the grid and must get the mouse.
            under.active = !overFilterPanel(mouseX, mouseY);
        }
        graphics.fill(leftPos + GRID_X, topPos + 7, leftPos + GRID_X + SEARCH_WIDTH, topPos + 21,
                AccentFrame.SLOT_EDGE);
        graphics.fill(leftPos + GRID_X + 1, topPos + 8, leftPos + GRID_X + SEARCH_WIDTH - 1, topPos + 20,
                AccentFrame.SLOT);
        accentLine(graphics, topPos + menu.inventoryY() - 13);
        if (menu.craftingPanel() != null) {
            // The crafting section: an inset frame with its own title, spaced from the grid and the status line.
            TerminalLayout layout = menu.layout();
            AccentFrame.box(graphics, leftPos + TerminalLayout.SECTION_X, topPos + layout.sectionY(),
                    TerminalLayout.SECTION_WIDTH, TerminalLayout.SECTION_HEIGHT);
            graphics.text(font, Component.translatable(CraftingTerminalContent.TITLE_KEY),
                    leftPos + TerminalLayout.SECTION_X + TerminalLayout.SECTION_PAD, topPos + layout.sectionTitleY(),
                    AccentFrame.LABEL, false);
            accentLine(graphics, topPos + layout.panelY());
        }
        for (int i = 0; i < menu.slots.size(); i++) {
            if (menu.slots.get(i).isActive()) {
                AccentFrame.slot(graphics, leftPos + menu.slots.get(i).x, topPos + menu.slots.get(i).y);
            }
        }
        // Every cell gets its slot here; the grid only calls renderCell for cells that hold an entry.
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                AccentFrame.slot(graphics, leftPos + GRID_X + column * CELL + 1, topPos + GRID_Y + row * CELL + 1);
            }
        }
        CraftingPanel panel = menu.craftingPanel();
        if (panel != null) {
            TerminalLayout layout = menu.layout();
            drawArrow(graphics, leftPos + layout.arrowX(), topPos + layout.arrowY(), !panel.result().isEmpty());
        }
        if (patternView != null) {
            patternView.background(graphics);
        }
        VirtualGrid current = grid;
        if (current != null) {
            current.setEntries(arranged());
            if (pendingScroll >= 0) {
                current.setScroll(pendingScroll);
                pendingScroll = -1;
            }
        }
        hoveredEntry = current != null && overCells(mouseX, mouseY) && !overFilterPanel(mouseX, mouseY)
                ? current.entryAt(mouseX, mouseY)
                : -1;
    }

    /** The search's matches with pinned and recent entries first; rearranged only when something changed. */
    @SuppressWarnings("ReferenceEquality") // the indexes hand out a new list object whenever their view changed
    private IntList arranged() {
        IntList view = index.view();
        IntList craftView = craftIndex.view();
        if (view != arrangedFrom || prefs.version() != arrangedVersion || craftView != arrangedCraftFrom
                || arrangedFilter != craftFilter || (craftFilter && storedVersion != menu.clientList().version())) {
            arrangedFrom = view;
            arrangedVersion = prefs.version();
            arrangedCraftFrom = craftView;
            arrangedFilter = craftFilter;
            if (craftFilter) {
                arranged.clear();
                for (int i = 0; i < craftView.size(); i++) {
                    int craftable = craftView.getInt(i);
                    StoredKey<?> key = menu.craftingData().craftables().entry(craftable);
                    int stored = key == null ? -1 : storedId(key);
                    arranged.add(stored >= 0 ? stored : CRAFT_ONLY - craftable);
                }
            } else {
                TerminalOrder.arrange(view, this::pinned, this::recentRank, TerminalPrefs.RECENT, arranged);
                // Craftable keys the network does not hold come last, so they can be requested from the grid.
                for (int i = 0; i < craftView.size(); i++) {
                    int craftable = craftView.getInt(i);
                    StoredKey<?> key = menu.craftingData().craftables().entry(craftable);
                    if (key != null && storedId(key) < 0) {
                        arranged.add(CRAFT_ONLY - craftable);
                    }
                }
            }
        }
        return arranged;
    }

    /**
     * The keys the grid lists now, in its order: the current search and craftable filter, pinned and recent entries
     * first, then craftable ones the network does not hold (M7C item 10's "only what is shown" export). Allocates.
     */
    public List<StoredKey<?>> shownKeys() {
        IntList ids = arranged();
        List<StoredKey<?>> keys = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            StoredKey<?> key = keyOf(ids.getInt(i));
            if (key != null) {
                keys.add(key);
            }
        }
        return keys;
    }

    /** The contents id of {@code key}, or -1 when it is not stored; the lookup is rebuilt when the contents change. */
    private int storedId(StoredKey<?> key) {
        if (storedVersion != menu.clientList().version()) {
            storedVersion = menu.clientList().version();
            storedIds.clear();
            for (IntIterator it = menu.clientList().ids().iterator(); it.hasNext();) {
                int id = it.nextInt();
                StoredKey<?> stored = menu.clientList().entry(id);
                if (stored != null) {
                    storedIds.put(stored, id);
                }
            }
        }
        return storedIds.getInt(key);
    }

    /** The key a grid id shows: a stored entry, or a craftable one that is not stored. */
    private @Nullable StoredKey<?> keyOf(int id) {
        return id <= CRAFT_ONLY ? menu.craftingData().craftables().entry(CRAFT_ONLY - id) : menu.clientList().entry(id);
    }

    private boolean craftable(@Nullable StoredKey<?> key) {
        return key != null && menu.craftingData().isCraftable(key);
    }

    /** Opens the planner for {@code key}, one craft's worth by default. */
    private void request(StoredKey<?> key) {
        if (minecraft != null) {
            minecraft.setScreen(new CraftRequestScreen(menu, this, title, key, 1, false));
        }
    }

    /** The title of the terminal screen opened last; a crafting screen opened from a recipe viewer goes back to it. */
    public static Component lastTitle() {
        return lastTitle;
    }

    /**
     * Where draft slot {@code slot} of a pattern terminal is on the screen, for a recipe viewer's drag; null on other
     * terminals and for slots the draft's mode does not use.
     */
    public @Nullable Rect2i patternSlotArea(int slot) {
        PatternPanelView pattern = patternView;
        return pattern == null ? null : pattern.slotArea(slot);
    }

    /** A recipe viewer's ingredient dropped on draft slot {@code slot}: the slot is set to it, no item moves. */
    public void dropOnPattern(int slot, StoredKey<?> key) {
        PatternPanelView pattern = patternView;
        if (pattern != null) {
            pattern.ghost(slot, key);
        }
    }

    /** The areas the terminal draws outside its panel (the tab strips), for recipe viewers to keep clear. */
    public List<Rect2i> extraAreas() {
        List<Rect2i> areas = new ArrayList<>(3);
        TerminalRail current = rail;
        if (current != null) {
            areas.add(new Rect2i(current.getX(), current.getY(), current.getWidth(), current.railHeight()));
        }
        FilterPanel panel = filterPanel;
        if (filtersOpen && panel != null) {
            areas.add(new Rect2i(panel.getX(), panel.getY(), KINDS_WIDTH, panel.getHeight()));
        }
        SearchPopup searches = searchPopup;
        if (searchesOpen && searches != null) {
            searches.sync();
            areas.add(new Rect2i(searches.getX(), searches.getY(), KINDS_WIDTH, searches.getHeight()));
        }
        return areas;
    }

    /** Whether {@code mouseX}, {@code mouseY} is over the open filter popup. */
    private boolean overFilterPanel(double mouseX, double mouseY) {
        FilterPanel panel = filterPanel;
        return filtersOpen && panel != null && panel.contains(mouseX, mouseY);
    }

    /** Whether {@code mouseX}, {@code mouseY} is over one of the filter slots in the open popup. */
    private boolean overFilterSlot(double mouseX, double mouseY) {
        if (!filtersOpen || !menu.hasViewFilters()) {
            return false;
        }
        for (int i = 0; i < TerminalLayout.FILTER_SLOTS; i++) {
            Slot slot = menu.viewFilterSlot(i);
            if (ScreenComponents.isHovering(leftPos + slot.x, topPos + slot.y, 16, 16, (int) mouseX, (int) mouseY)) {
                return true;
            }
        }
        return false;
    }

    /** A click on the filter popup's frame is no click outside the screen, so it never throws the carried stack. */
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int portButton) {
        if (!super.hasClickedOutside(mouseX, mouseY, left, top, portButton)) {
            return false;
        }
        return !overFilterPanel(mouseX, mouseY);
    }

    private boolean pinned(int id) {
        StoredKey<?> key = menu.clientList().entry(id);
        return key != null && prefs.isPinned(key);
    }

    private int recentRank(int id) {
        StoredKey<?> key = menu.clientList().entry(id);
        return key == null ? -1 : prefs.recentRank(key);
    }

    private void renderCell(GuiGraphicsExtractor graphics, int id, int x, int y, boolean hovered) {
        Icon icon = icon(id);
        if (icon == null) {
            return;
        }
        if (icon.stack().isEmpty()) {
            ResourceIcons.draw(graphics, icon.key(), x + 1, y + 1);
        } else {
            graphics.item(icon.stack(), x + 1, y + 1);
        }
        OverItems.push(graphics);
        renderCellOverlay(graphics, icon, id, x, y);
        OverItems.pop(graphics);
    }

    private void renderCellOverlay(GuiGraphicsExtractor graphics, Icon icon, int id, int x, int y) {
        if (id <= CRAFT_ONLY) {
            // Not stored, only craftable: a greyed icon with the craftable mark and "craftable" under it.
            graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x90101215);
            craftableMark(graphics, x, y);
            String label = Component.translatable(RequestContent.CRAFTABLE_KEY).getString();
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 17 - font.width(label) / 2.0F, y + 13);
            graphics.pose().scale(0.5F, 0.5F);
            TextScale.text(graphics, font, label, 0, 0, AccentFrame.BAR_TOP, true);
            graphics.pose().popMatrix();
            return;
        }
        if (craftable(icon.key())) {
            craftableMark(graphics, x, y);
        }
        if (prefs.isPinned(icon.key())) {
            // A cyan corner marks a pin.
            graphics.fill(x + 1, y + 1, x + 4, y + 2, AccentFrame.BAR_TOP);
            graphics.fill(x + 1, y + 2, x + 2, y + 4, AccentFrame.BAR_TOP);
        }
        long amount = menu.clientList().count(id);
        // Every kind but items is labelled like fluids: in buckets when it counts in parts of one.
        boolean fluid = icon.key().type() != ResourceTypes.ITEM;
        graphics.itemDecorations(font, icon.stack(), x + 1, y + 1, "");
        boolean full = StorageClientConfig.amountStyle() == StorageClientConfig.AmountStyle.FULL;
        String label = fluid
                ? icon.key().type().unit().perBucket() > 1 ? AmountFormat.fluid(amount) : AmountFormat.compact(amount)
                : full ? AmountFormat.full(amount) : AmountFormat.compact(amount);
        if (!fluid && label.length() <= 3) {
            if (amount > 1) {
                TextScale.text(graphics, font, label, x + 18 - font.width(label), y + 10, 0xFFFFFFFF, true);
            }
            return;
        }
        // Long labels in half-size text, so they stay inside the cell.
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 17 - font.width(label) / 2.0F, y + 13);
        graphics.pose().scale(0.5F, 0.5F);
        TextScale.text(graphics, font, label, 0, 0, fluid ? AccentFrame.BAR_TOP : 0xFFFFFFFF, true);
        graphics.pose().popMatrix();
    }

    /** A small cyan "C" on a dark backing at the cell's top right: the entry can be crafted. */
    private static void craftableMark(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x + 12, y + 1, x + 17, y + 7, 0xC00C0E10);
        graphics.fill(x + 13, y + 2, x + 16, y + 3, AccentFrame.BAR_TOP);
        graphics.fill(x + 13, y + 3, x + 14, y + 5, AccentFrame.BAR_TOP);
        graphics.fill(x + 13, y + 5, x + 16, y + 6, AccentFrame.BAR_TOP);
    }

    private @Nullable Icon icon(int id) {
        StoredKey<?> key = keyOf(id);
        if (key == null) {
            return null;
        }
        Icon icon = icons.get(id);
        if (icon == null || !icon.key().equals(key)) {
            ItemStack stack = switch (key.key()) {
                case ItemKey item -> item.toStack(1);
                case FluidKey fluid -> {
                    ItemStack bucket = new ItemStack(fluid.fluid().getBucket());
                    yield bucket.isEmpty() ? new ItemStack(Items.BUCKET) : bucket;
                }
                // Other kinds draw through their look (ResourceIcons).
                default -> ItemStack.EMPTY;
            };
            icon = new Icon(key, stack);
            icons.put(id, icon);
        }
        return icon;
    }

    private void cellClicked(int id, MouseButtonEvent event) {
        StoredKey<?> clicked = keyOf(id);
        PatternPanelView pattern = patternView;
        if (pattern != null && clicked != null && pattern.selected() >= 0 && plainLeft(event)) {
            // A draft slot is selected: the entry only names what goes there.
            if (StorageKeys.storable(clicked)) {
                pattern.ghostSelected(clicked);
            }
            return;
        }
        if (clicked != null && menu.getCarried().isEmpty() && requests(id, clicked, event)) {
            request(clicked);
            return;
        }
        if (id <= CRAFT_ONLY) {
            return;
        }
        if (!menu.getCarried().isEmpty()) {
            depositOrFill(id, event);
            return;
        }
        int button = event.button();
        if (button == 1 && event.hasAltDown()) {
            openEntryMenu(id, event);
            return;
        }
        if (button == 1 && event.hasShiftDown()) {
            StoredKey<?> key = menu.clientList().entry(id);
            if (key != null) {
                prefs.togglePin(key);
            }
            return;
        }
        if (!(StorageKeys.inner(menu.clientList().entry(id)) instanceof ItemKey)) {
            return;
        }
        TerminalAction.Kind kind;
        if (button == 2 || (button == 0 && event.hasControlDown())) {
            kind = TerminalAction.Kind.TAKE_ONE;
        } else if (button == 1) {
            kind = TerminalAction.Kind.TAKE_HALF;
        } else if (event.hasShiftDown()) {
            kind = TerminalAction.Kind.TAKE_TO_INVENTORY;
        } else {
            kind = TerminalAction.Kind.TAKE_STACK;
        }
        StoredKey<?> key = menu.clientList().entry(id);
        if (key != null) {
            prefs.used(key);
        }
        send(kind, id);
    }

    /**
     * Whether a click with an empty cursor on entry {@code id} requests crafting: any left or middle click on a
     * craftable entry the network does not hold; on a stored craftable one a middle, control or alt click (AE2's
     * bindings; alt is the older one), which on other entries take one item.
     */
    private boolean requests(int id, StoredKey<?> clicked, MouseButtonEvent event) {
        int button = event.button();
        if (id <= CRAFT_ONLY) {
            return button == 0 || button == 2;
        }
        return craftable(clicked) && (button == 2 || (button == 0 && (event.hasControlDown() || event.hasAltDown())));
    }

    /**
     * A click with a stack on the cursor: on a fluid (or an entry of another kind but items) it fills the container,
     * elsewhere it stores.
     */
    private void depositOrFill(int id, MouseButtonEvent event) {
        StoredKey<?> entry = id >= 0 ? menu.clientList().entry(id) : null;
        if (entry != null && entry.type() != ResourceTypes.ITEM) {
            send(TerminalAction.Kind.FILL_CONTAINER, id);
        } else if (event.button() == 1) {
            // The server empties a fluid container, or stores one item of anything else.
            send(TerminalAction.Kind.DEPOSIT_ONE, -1);
        } else {
            send(TerminalAction.Kind.DEPOSIT_ALL, -1);
        }
    }

    /** Opens the per-entry menu on the stored entry {@code id} at the click. */
    private void openEntryMenu(int id, MouseButtonEvent event) {
        StoredKey<?> key = menu.clientList().entry(id);
        if (key == null) {
            return;
        }
        entryMenu = EntryMenuPopup.open(new EntryMenu.Target() {
            @Override
            public StoredKey<?> key() {
                return key;
            }

            @Override
            public int entryId() {
                return id;
            }

            @Override
            public boolean networked() {
                return menu.networked();
            }

            @Override
            public boolean pinned() {
                return prefs.isPinned(key);
            }

            @Override
            public void togglePin() {
                prefs.togglePin(key);
            }

            @Override
            public void send(TerminalAction.Kind kind) {
                TerminalScreen.this.send(kind, id);
            }
        }, font, (int) event.x(), (int) event.y(), width, height);
    }

    private void send(TerminalAction.Kind kind, int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, new TerminalAction(kind, id).buttonId());
        }
    }

    private boolean overCells(double mouseX, double mouseY) {
        return ScreenComponents.isHovering(leftPos + GRID_X, topPos + GRID_Y, COLUMNS * CELL, rows * CELL, (int) mouseX,
                (int) mouseY);
    }

    /** A left click with an empty hand and no modifier keys. */
    private boolean plainLeft(MouseButtonEvent event) {
        return event.button() == 0 && menu.getCarried().isEmpty() && !event.hasShiftDown() && !event.hasControlDown()
                && !event.hasAltDown();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        dragFromSlot = false;
        pressedEntry = -1;
        LocatePanel located = locatePanel;
        if (located != null && entryMenu == null) {
            if (located.contains(event.x(), event.y())) {
                if (event.button() == 0) {
                    located.click(event.x(), event.y());
                }
                return true;
            }
            locatePanel = null;
        }
        EntryMenuPopup entries = entryMenu;
        if (entries != null) {
            entryMenu = null;
            if (entries.click(event.x(), event.y())) {
                return true;
            }
            if (entries.contains(event.x(), event.y())) {
                return true;
            }
        }
        FilterPanel panel = filterPanel;
        SearchPopup searches = searchPopup;
        if (searches != null && searchesOpen && searches.isMouseOver(event.x(), event.y())) {
            return searches.mouseClicked(event, doubleClick);
        }
        if (panel != null && overFilterPanel(event.x(), event.y())) {
            if (!overFilterSlot(event.x(), event.y())) {
                return panel.mouseClicked(event, doubleClick);
            }
            // The popup's slots, over the grid.
            VirtualGrid under = grid;
            if (under != null) {
                under.active = false;
            }
            return super.mouseClicked(event, doubleClick);
        }
        TerminalRail onRail = rail;
        boolean overRail = onRail != null && onRail.isMouseOver(event.x(), event.y());
        if ((filtersOpen || searchesOpen) && !overRail) {
            // A click anywhere else closes the popups and goes on.
            closePopups();
        }
        if (event.button() == 0
                && jobToast.clicked(this, menu, font, leftPos, topPos, imageWidth, imageHeight, event.x(), event.y())) {
            return true;
        }
        PatternPanelView pattern = patternView;
        if (pattern != null && pattern.mouseClicked(event)) {
            return true;
        }
        if (pattern != null && grid != null && plainLeft(event) && overCells(event.x(), event.y())) {
            int entry = grid.entryAt(event.x(), event.y());
            StoredKey<?> key = entry == -1 ? null : keyOf(entry);
            if (key != null && pattern.selected() >= 0) {
                if (StorageKeys.storable(key)) {
                    pattern.ghostSelected(key);
                }
                return true;
            }
            if (key != null && entry >= 0) {
                // Taken on release, unless it is let go over a draft slot.
                pressedEntry = entry;
                return true;
            }
        }
        if (!menu.getCarried().isEmpty() && overCells(event.x(), event.y())) {
            // Empty cells too: the grid only reports clicks on entries.
            VirtualGrid current = grid;
            depositOrFill(current == null ? -1 : current.entryAt(event.x(), event.y()), event);
            return true;
        }
        if (menu.getCarried().isEmpty() && (event.button() == 0 || event.button() == 2)
                && overCells(event.x(), event.y()) && grid != null
                && grid.entryAt(event.x(), event.y()) <= CRAFT_ONLY) {
            // Lib's grid reports clicks on ids from 0 up only, so craftable-only entries are handled here.
            cellClicked(grid.entryAt(event.x(), event.y()), event);
            return true;
        }
        if (menu.getCarried().isEmpty() && hoveredSlot != null && hoveredSlot.hasItem()) {
            dragFromSlot = true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        PatternPanelView pattern = patternView;
        if (pattern != null && pattern.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int pressed = pressedEntry;
        PatternPanelView pattern = patternView;
        if (pressed >= 0 && pattern != null) {
            pressedEntry = -1;
            StoredKey<?> key = keyOf(pressed);
            int slot = pattern.slotAt(event.x(), event.y());
            if (key != null && StorageKeys.storable(key) && slot >= 0) {
                pattern.ghost(slot, key);
            } else if (grid != null && overCells(event.x(), event.y())
                    && grid.entryAt(event.x(), event.y()) == pressed) {
                cellClicked(pressed, event);
            }
            return true;
        }
        boolean handled = super.mouseReleased(event);
        if (dragFromSlot && !menu.getCarried().isEmpty() && overCells(event.x(), event.y())) {
            send(TerminalAction.Kind.DEPOSIT_ALL, -1);
            handled = true;
        }
        dragFromSlot = false;
        return handled;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (overFilterPanel(lastMouseX, lastMouseY) && !overFilterSlot(lastMouseX, lastMouseY)) {
            // The popup covers the slot under the mouse: no hotbar swaps or drops on it.
            hoveredSlot = null;
        }
        if (event.isEscape() && entryMenu != null) {
            entryMenu = null;
            return true;
        }
        if (event.isEscape() && locatePanel != null) {
            locatePanel = null;
            return true;
        }
        if (event.isEscape() && (filtersOpen || searchesOpen)) {
            closePopups();
            return true;
        }
        EditBox box = search;
        if (box != null && box.isFocused() && (event.isUp() || event.isDown())) {
            String text = event.isUp() ? prefs.history().older(box.getValue()) : prefs.history().newer();
            if (text != null) {
                walkingHistory = true;
                box.setValue(text);
                walkingHistory = false;
            }
            return true;
        }
        if (box != null && box.isFocused() && !event.isEscape()) {
            if (event.isConfirmation()) {
                prefs.recordSearch(box.getValue());
            }
            // Printable keys arrive through charTyped; this keeps "e" and the hotbar keys from acting on the screen.
            box.keyPressed(event.key(), event.scancode(), event.modifiers());
            return true;
        }
        if (TerminalKeys.DEPOSIT.matches(event.key(), event.scancode())) {
            send(TerminalAction.Kind.DEPOSIT_STORED, -1);
            return true;
        }
        if (TerminalKeys.RESTOCK.matches(event.key(), event.scancode())) {
            send(TerminalAction.Kind.RESTOCK_HOTBAR, -1);
            return true;
        }
        if (TerminalKeys.LOCATE.matches(event.key(), event.scancode()) && hoveredEntry >= 0 && menu.networked()) {
            send(TerminalAction.Kind.LOCATE, hoveredEntry);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        super.removed();
        prefs.recordSearch(lastSearch);
        menu.showViewFilters(false);
        if (minecraft != null && minecraft.player != null) {
            TerminalPrefsFile.save(minecraft.player.registryAccess());
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY + 1, AccentFrame.LABEL,
                false);
        TerminalStatus status = menu.status();
        Component state = Component.translatable(status.translationKey());
        TextScale.text(graphics, font, state, GRID_X, statusY,
                status == TerminalStatus.ONLINE || status == TerminalStatus.LOCAL ? AccentFrame.TEXT : 0xFFD9A05B,
                false);
        Component summary = patternView != null && patternView.result() != null
                ? patternView.result()
                : summary(status);
        if (summary != null) {
            // Right-aligned in the room the status leaves; the tooltip over the line has the details.
            int left = GRID_X + font.width(state) + 6;
            int width = Math.min(font.width(summary), imageWidth - 8 - left);
            int colour = patternView != null && patternView.result() != null
                    ? patternView.encoded() ? AccentFrame.TEXT : AccentFrame.BAR_TOP
                    : AccentFrame.LABEL;
            AccentFrame.text(graphics, font, summary, imageWidth - 8 - width, statusY, width, colour, xm, ym);
        }
        if (patternView != null) {
            patternView.labels(graphics);
        }
    }

    private @Nullable Component summary(TerminalStatus status) {
        if (status == TerminalStatus.LOCAL) {
            return Component.translatable(TerminalContent.SLOTS_KEY, menu.data(TerminalMenu.USED_SLOTS),
                    menu.data(TerminalMenu.SLOTS));
        }
        if (status == TerminalStatus.NO_NETWORK) {
            return null;
        }
        return Component.translatable(TerminalContent.SUMMARY_KEY, menu.data(TerminalMenu.CHANNELS),
                AmountFormat.compact(menu.data(TerminalMenu.ENERGY)));
    }

    @Override
    public void jobToast(Component title, Component detail, AccentToast.Kind kind, @Nullable UUID job) {
        jobToast.show(title, detail, kind, job);
    }

    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(portGraphics);
        FilterPanel panel = filterPanel;
        if (panel != null && filtersOpen) {
            // Over the slots, which draw above the widgets; the popup draws its own filter slots again.
            portGraphics.pose().pushPose();
            portGraphics.pose().translate(0.0F, 0.0F, 300.0F);
            panel.render(portGraphics, mouseX, mouseY, 0.0F);
            portGraphics.pose().popPose();
        }
        SearchPopup searches = searchPopup;
        if (searches != null && searchesOpen) {
            searches.sync();
            portGraphics.pose().pushPose();
            portGraphics.pose().translate(0.0F, 0.0F, 300.0F);
            searches.render(portGraphics, mouseX, mouseY, 0.0F);
            portGraphics.pose().popPose();
        }
        jobToast.draw(graphics, font, leftPos, topPos, imageWidth, imageHeight);
        super.renderTooltip(portGraphics, mouseX, mouseY);
        LocatePanel located = locatePanel;
        if (located != null) {
            portGraphics.pose().pushPose();
            portGraphics.pose().translate(0.0F, 0.0F, 350.0F);
            located.render(graphics, font, mouseX, mouseY);
            portGraphics.pose().popPose();
        }
        EntryMenuPopup entries = entryMenu;
        if (entries != null) {
            portGraphics.pose().pushPose();
            portGraphics.pose().translate(0.0F, 0.0F, 400.0F);
            entries.render(graphics, font, mouseX, mouseY);
            portGraphics.pose().popPose();
        }
        PatternPanelView pattern = patternView;
        if (pressedEntry >= 0) {
            // The entry being dragged towards a draft slot follows the mouse.
            Icon dragged = icon(pressedEntry);
            if (dragged != null) {
                graphics.item(dragged.stack(), mouseX - 8, mouseY - 8);
            }
            return;
        }
        List<Component> patternLines = pattern == null ? null : pattern.tooltip(mouseX, mouseY);
        if (patternLines != null) {
            ScreenComponents.tooltip(graphics, font, patternLines, mouseX, mouseY);
            return;
        }
        Slot slot = hoveredSlot;
        if (slot != null && !slot.hasItem() && menu.getCarried().isEmpty() && menu.hasViewFilters()
                && menu.isViewFilterSlot(slot.index)) {
            ScreenComponents.tooltip(graphics, font, List.of(Component.translatable(ViewFilterContent.SLOTS_KEY),
                    Component.translatable(ViewFilterContent.SLOTS_HINT_KEY)), mouseX, mouseY);
            return;
        }
        if (slot != null || !menu.getCarried().isEmpty()) {
            return;
        }
        VirtualGrid current = grid;
        int id = current == null || !overCells(mouseX, mouseY) ? -1 : current.entryAt(mouseX, mouseY);
        Icon icon = id == -1 ? null : icon(id);
        if (icon != null && minecraft != null && id <= CRAFT_ONLY) {
            List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, icon.stack()));
            lines.add(Component.translatable(RequestContent.CRAFTABLE_KEY).withColor(AccentFrame.BAR_TOP));
            lines.add(Component.translatable(RequestContent.CRAFT_HINT_KEY));
            ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
        } else if (icon != null && minecraft != null) {
            long amount = menu.clientList().count(id);
            List<Component> lines = new ArrayList<>();
            if (icon.key().key() instanceof FluidKey fluid) {
                lines.add(StackKeys.toResource(fluid).getHoverName());
                lines.add(Component.translatable(TerminalContent.FLUID_STORED_KEY, String.format("%,d", amount)));
                lines.add(Component.translatable(TerminalContent.FLUID_HINT_KEY));
            } else if (icon.key().type() != ResourceTypes.ITEM) {
                lines.add(ResourceIcons.name(icon.key()));
                lines.add(Component.translatable(TerminalContent.KIND_STORED_KEY,
                        icon.key().type().unit().format(amount)));
                lines.add(Component.translatable(TerminalContent.FLUID_HINT_KEY));
            } else {
                lines.addAll(Screen.getTooltipFromItem(minecraft, icon.stack()));
                lines.add(Component.translatable(TerminalContent.STORED_KEY, String.format("%,d", amount)));
            }
            if (prefs.isPinned(icon.key())) {
                lines.add(Component.translatable(TerminalContent.PINNED_KEY));
            }
            if (craftable(icon.key())) {
                lines.add(Component.translatable(RequestContent.CRAFTABLE_KEY).withColor(AccentFrame.BAR_TOP));
                lines.add(Component.translatable(RequestContent.CRAFT_HINT_KEY));
            }
            lines.add(Component.translatable(TerminalContent.PIN_HINT_KEY));
            if (menu.networked()) {
                lines.add(Component.translatable(TerminalContent.LOCATE_HINT_KEY,
                        TerminalKeys.LOCATE.getTranslatedKeyMessage()));
            }
            ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
        } else if (menu.craftingPanel() != null
                && ScreenComponents.isHovering(leftPos + menu.layout().arrowX(), topPos + menu.layout().arrowY() - 4,
                        TerminalLayout.ARROW_WIDTH, TerminalLayout.ARROW_HEIGHT + 8, mouseX, mouseY)) {
            ScreenComponents.tooltip(graphics, font, List.of(
                    Component.translatable(CraftingTerminalContent.RESULT_HINT_KEY, CraftingPanel.MAX_SHIFT_CRAFTS)),
                    mouseX, mouseY);
        } else if (ScreenComponents.isHovering(leftPos + GRID_X, topPos + statusY - 1, COLUMNS * CELL, 10, mouseX,
                mouseY) && menu.status() != TerminalStatus.NO_NETWORK && menu.status() != TerminalStatus.LOCAL) {
            ScreenComponents.tooltip(graphics, font,
                    List.of(Component.translatable(TerminalContent.ENERGY_KEY, menu.data(TerminalMenu.ENERGY),
                            menu.data(TerminalMenu.CAPACITY)),
                            Component.translatable(TerminalContent.LINK_KEY, menu.data(TerminalMenu.CHANNELS),
                                    menu.data(TerminalMenu.LOAD)),
                            Component.translatable(TerminalContent.KINDS_KEY, menu.data(TerminalMenu.KINDS))),
                    mouseX, mouseY);
        }
    }

    /** The client config's sort, on the first opening in a session; later openings keep the player's choice. */
    private static void startSort() {
        if (lastSort == null) {
            lastSort = StorageClientConfig.sort();
            lastReversed = StorageClientConfig.ascending();
        }
    }

    private static ListSort sort() {
        ListSort sort = lastSort;
        return sort == null ? ListSort.COUNT : sort;
    }

    private static Component sortName(ListSort sort) {
        return Component.translatable(switch (sort) {
            case COUNT -> TerminalContent.SORT_COUNT_KEY;
            case NAME -> TerminalContent.SORT_NAME_KEY;
            case MOD -> TerminalContent.SORT_MOD_KEY;
        });
    }

    /** Cycles the sort key: count, name, mod. */
    private final class SortButton extends ExtractButton {
        SortButton(int x, int y, int width) {
            super(x, y, width, 14, Component.empty());
        }

        @Override
        public void onPress(InputWithModifiers input) {
            for (int i = 0; i < SORTS.length; i++) {
                if (SORTS[i] == sort()) {
                    lastSort = SORTS[(i + 1) % SORTS.length];
                    break;
                }
            }
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            setMessage(Component.translatable(TerminalContent.SORT_KEY, sortName(sort())));
            AccentFrame.button(graphics, font, getX(), getY(), width, height, sortName(sort()), isHovered(), mouseX,
                    mouseY);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private static String sizeKey(TerminalSize size) {
        return switch (size) {
            case SMALL -> TerminalContent.SIZE_SMALL_KEY;
            case MEDIUM -> TerminalContent.SIZE_MEDIUM_KEY;
            case TALL -> TerminalContent.SIZE_TALL_KEY;
            case FIT -> TerminalContent.SIZE_FIT_KEY;
        };
    }

    /** The kinds tab's state name: everything, items only, everything but items, nothing or some kinds. */
    static Component choiceName(ResourceTypeChoice choice) {
        String key;
        if (choice.equals(ResourceTypeChoice.ALL)) {
            key = TerminalContent.VIEW_ALL_KEY;
        } else if (choice.equals(ResourceTypeChoice.of(TerminalView.ITEMS))) {
            key = TerminalContent.VIEW_ITEMS_KEY;
        } else if (choice.equals(ResourceTypeChoice.of(TerminalView.FLUIDS))) {
            key = TerminalContent.VIEW_FLUIDS_KEY;
        } else if (choice.equals(ResourceTypeChoice.NONE)) {
            key = TerminalContent.VIEW_NONE_KEY;
        } else {
            key = TerminalContent.VIEW_SOME_KEY;
        }
        return Component.translatable(key);
    }

    /**
     * The kinds tab's icon: items only, everything but items, else the all icon (a mix or nothing get a mark drawn on
     * top, {@link SideStrip}).
     */
    static ResourceLocation choiceIcon(ResourceTypeChoice choice) {
        if (choice.equals(ResourceTypeChoice.of(TerminalView.ITEMS))) {
            return VIEW_ITEMS_ICON;
        }
        if (choice.equals(ResourceTypeChoice.of(TerminalView.FLUIDS))) {
            return VIEW_FLUIDS_ICON;
        }
        return VIEW_ALL_ICON;
    }

    /** A kind's name: Lib's {@code kind.<namespace>.<path>}, else the id's path. */
    private static Component kindName(ResourceType<?> kind) {
        return Component.translatableWithFallback(FaceTexts.storedKey(kind), kind.id().getPath());
    }

    private int kindsX() {
        return kindsX(railX + railWidth, width);
    }

    /**
     * Where a popup beside the rail goes: right of the rail, over the panel's left side, shifted left as far as the
     * window's right edge needs, so it never leaves the screen.
     */
    static int kindsX(int railRight, int screenWidth) {
        return Math.max(0, Math.min(railRight + 2, screenWidth - KINDS_WIDTH));
    }

    /** Opens one popup and closes the others. */
    private void closePopups() {
        filtersOpen = false;
        searchesOpen = false;
        menu.showViewFilters(false);
    }

    private void toggleFilterPopup() {
        boolean open = !filtersOpen;
        closePopups();
        filtersOpen = open;
        menu.showViewFilters(open);
    }

    /** The id of the rail group {@code tab} belongs to, or its own id. */
    private static String groupOf(TerminalTab tab) {
        ResourceLocation group = tab.group();
        return (group != null ? group : tab.id()).toString();
    }

    /** The y a popup {@code popupHeight} tall opens at beside a rail row at {@code rowY}, kept on the screen. */
    private int popupY(int rowY, int popupHeight) {
        return Math.max(0, Math.min(rowY, height - popupHeight));
    }

    /** The rail's View and Searches rows: the popups' state, the craftable filter and the saved searches. */
    private final class RailView implements TerminalRail.View {
        @Override
        public boolean filterOpen() {
            return filtersOpen;
        }

        @Override
        public void toggleFilter() {
            toggleFilterPopup();
        }

        @Override
        public boolean filterActive() {
            return !prefs.choice(kind).equals(ResourceTypeChoice.ALL) || craftFilter || filtersSet();
        }

        @Override
        public ResourceTypeChoice choice() {
            return prefs.choice(kind);
        }

        @Override
        public boolean craftableOnly() {
            return craftFilter;
        }

        private boolean filtersSet() {
            for (int i = 0; menu.hasViewFilters() && i < TerminalLayout.FILTER_SLOTS; i++) {
                if (ViewFilterItem.is(menu.viewFilterSlot(i).getItem())) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean searchesOpen() {
            return searchesOpen;
        }

        @Override
        public void toggleSearches() {
            boolean open = !searchesOpen;
            closePopups();
            searchesOpen = open;
        }

        @Override
        public List<String> searches() {
            return prefs.tabs();
        }

        @Override
        public String activeSearch() {
            return lastSearch.strip();
        }

        @Override
        public boolean canSaveSearch() {
            return prefs.tabs().size() < TerminalPrefs.MAX_TABS;
        }

        @Override
        public void selectSearch(int index) {
            EditBox box = search;
            if (box != null && index >= 0 && index < prefs.tabs().size()) {
                box.setValue(prefs.tabs().get(index));
            }
        }

        @Override
        public void removeSearch(int index) {
            prefs.removeTab(index);
        }

        @Override
        public void saveSearch() {
            prefs.addTab(lastSearch);
        }
    }

    /**
     * The saved searches as a popup beside the rail, for a collapsed rail or a window with no room for them in the
     * rail: click searches for one, right-click removes it, and the last line saves the search in the box.
     */
    private final class SearchPopup extends ExtractWidget {
        private final int baseY;

        SearchPopup(int x, int y) {
            super(x, y, KINDS_WIDTH, 0, Component.translatable(TerminalContent.RAIL_SEARCHES_KEY));
            this.baseY = y;
            sync();
        }

        private int lines() {
            return prefs.tabs().size() + (prefs.tabs().size() < TerminalPrefs.MAX_TABS ? 1 : 0);
        }

        /** Sizes the popup for the list as it is now and keeps it on the screen. */
        void sync() {
            height = KINDS_TOP - 16 + lines() * SEARCH_ROW + 4;
            setY(popupY(baseY, height));
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            sync();
            return searchesOpen && super.isMouseOver(mouseX, mouseY);
        }

        @Override
        protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
            return buttonInfo.button() == 0 || buttonInfo.button() == 1;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            int row = ((int) event.y() - getY() - (KINDS_TOP - 16)) / SEARCH_ROW;
            List<String> tabs = prefs.tabs();
            if (row < 0 || event.y() - getY() < KINDS_TOP - 16) {
                return;
            }
            EditBox box = search;
            if (row < tabs.size()) {
                if (event.button() == 1) {
                    prefs.removeTab(row);
                } else if (box != null) {
                    box.setValue(tabs.get(row));
                }
            } else if (row == tabs.size() && event.button() == 0) {
                prefs.addTab(lastSearch);
            }
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            if (!searchesOpen) {
                return;
            }
            sync();
            AccentFrame.box(graphics, getX(), getY(), width, height);
            graphics.text(font, getMessage(), getX() + 4, getY() + 4, AccentFrame.LABEL, false);
            List<String> tabs = prefs.tabs();
            for (int i = 0; i < lines(); i++) {
                int y = getY() + KINDS_TOP - 16 + i * SEARCH_ROW;
                boolean save = i >= tabs.size();
                String text = save ? Component.translatable(TerminalContent.RAIL_SAVE_KEY).getString() : tabs.get(i);
                boolean hovered = isHovered() && mouseY >= y && mouseY < y + SEARCH_ROW;
                boolean active = !save && text.equals(lastSearch.strip());
                if (active || hovered) {
                    graphics.fill(getX() + 3, y, getX() + width - 3, y + SEARCH_ROW, AccentFrame.SLOT);
                }
                graphics.text(font, TextFit.fit(text, width - 12, font::width), getX() + 6, y + 2,
                        active || hovered ? AccentFrame.BAR_TOP : save ? AccentFrame.LABEL : AccentFrame.TEXT, false);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    /**
     * The filter popup (owner 2026-12-01), opened by the rail's Filter entry: the view filter slots (real menu slots,
     * drawn again here because slots draw under widgets), a checkbox for each kind the network can store (any mix, with
     * All and None; kept per terminal type in the prefs) and the craftable filter. It sits at the panel's top left,
     * over the grid, and takes the mouse where it covers other slots.
     */
    private final class FilterPanel extends ExtractWidget {
        FilterPanel(int x, int y) {
            super(x, y, KINDS_WIDTH, 0, Component.translatable(TerminalContent.RAIL_FILTERS_KEY));
            height = totalHeight();
        }

        /** The height of the slot band: title and the slots' row; none without view filter slots. */
        private int band() {
            return menu.hasViewFilters() ? TerminalLayout.FILTER_STRIP_HEIGHT : 0;
        }

        private boolean listsCraftable() {
            return RailModel.listsScreens(menu.status());
        }

        private int totalHeight() {
            return band() + KINDS_TOP + ResourceTypeChoice.listedKinds().size() * KINDS_ROW + 4
                    + (listsCraftable() ? 14 : 0);
        }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= getX() && mouseX < getX() + width && mouseY >= getY() && mouseY < getY() + height;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return filtersOpen && contains(mouseX, mouseY);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            int dy = (int) event.y() - getY() - band();
            int dx = (int) event.x() - getX();
            ResourceTypeChoice choice = prefs.choice(kind);
            if (dy >= 14 && dy < 26) {
                prefs.setChoice(kind, dx < KINDS_WIDTH / 2 ? ResourceTypeChoice.ALL : ResourceTypeChoice.NONE);
                return;
            }
            List<ResourceType<?>> kinds = ResourceTypeChoice.listedKinds();
            int row = (dy - KINDS_TOP) / KINDS_ROW;
            if (dy >= KINDS_TOP && row >= 0 && row < kinds.size()) {
                ResourceLocation id = kinds.get(row).id();
                prefs.setChoice(kind, choice.with(id, !choice.shows(id)));
            } else if (listsCraftable() && RailModel.screensEnabled(menu.status())
                    && dy >= KINDS_TOP + kinds.size() * KINDS_ROW + 2
                    && dy < KINDS_TOP + kinds.size() * KINDS_ROW + 14) {
                craftFilter = !craftFilter;
            }
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            if (!filtersOpen) {
                return;
            }
            height = totalHeight();
            AccentFrame.box(graphics, getX(), getY(), width, height);
            int top = getY() + band();
            if (menu.hasViewFilters()) {
                graphics.text(font, Component.translatable(TerminalContent.RAIL_FILTERS_KEY), getX() + 4, getY() + 4,
                        AccentFrame.LABEL, false);
                for (int i = 0; i < TerminalLayout.FILTER_SLOTS; i++) {
                    Slot slot = menu.viewFilterSlot(i);
                    AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
                    graphics.item(slot.getItem(), leftPos + slot.x, topPos + slot.y);
                    if (slot.equals(hoveredSlot)) {
                        graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16,
                                0x80FFFFFF);
                    }
                }
                graphics.fill(getX() + 3, top - 2, getX() + width - 3, top - 1, AccentFrame.SLOT_EDGE);
            }
            graphics.text(font, Component.translatable(TerminalContent.KINDS_TITLE_KEY), getX() + 4, top + 4,
                    AccentFrame.LABEL, false);
            int half = (KINDS_WIDTH - 12) / 2;
            boolean overButtons = contains(mouseX, mouseY) && mouseY >= top + 14 && mouseY < top + 26;
            AccentFrame.button(graphics, font, getX() + 4, top + 14, half, 12,
                    Component.translatable(TerminalContent.KINDS_ALL_KEY),
                    overButtons && mouseX < getX() + KINDS_WIDTH / 2);
            AccentFrame.button(graphics, font, getX() + 8 + half, top + 14, half, 12,
                    Component.translatable(TerminalContent.KINDS_NONE_KEY),
                    overButtons && mouseX >= getX() + KINDS_WIDTH / 2);
            ResourceTypeChoice choice = prefs.choice(kind);
            List<ResourceType<?>> kinds = ResourceTypeChoice.listedKinds();
            for (int i = 0; i < kinds.size(); i++) {
                ResourceType<?> listed = kinds.get(i);
                int y = top + KINDS_TOP + i * KINDS_ROW;
                boolean hovered = contains(mouseX, mouseY) && mouseY >= y && mouseY < y + KINDS_ROW;
                checkbox(graphics, getX() + 4, y, kindName(listed), choice.shows(listed.id()), hovered, true);
            }
            if (listsCraftable()) {
                int y = top + KINDS_TOP + kinds.size() * KINDS_ROW + 2;
                boolean enabled = RailModel.screensEnabled(menu.status());
                boolean hovered = enabled && contains(mouseX, mouseY) && mouseY >= y && mouseY < y + KINDS_ROW;
                checkbox(graphics, getX() + 4, y, Component.translatable(TerminalContent.RAIL_CRAFTABLE_KEY),
                        craftFilter, hovered, enabled);
            }
        }

        private void checkbox(GuiGraphicsExtractor graphics, int x, int y, Component label, boolean on, boolean hovered,
                boolean enabled) {
            graphics.fill(x, y + 1, x + 9, y + 10, AccentFrame.SLOT_EDGE);
            graphics.fill(x + 1, y + 2, x + 8, y + 9, AccentFrame.SLOT);
            if (on && enabled) {
                graphics.fill(x + 2, y + 3, x + 7, y + 8, AccentFrame.BAR_TOP);
            }
            graphics.text(font, label, x + 13, y + 2,
                    !enabled ? AccentFrame.LABEL : hovered ? AccentFrame.BAR_TOP : AccentFrame.TEXT, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    /** Flips the sort direction; draws its arrow as pixels, so it needs no glyph or texture. */
    private final class DirectionButton extends ExtractButton {
        DirectionButton(int x, int y) {
            super(x, y, SMALL_BUTTON, SMALL_BUTTON, Component.empty());
        }

        @Override
        public void onPress(InputWithModifiers input) {
            lastReversed = !lastReversed;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            setMessage(Component
                    .translatable(lastReversed ? TerminalContent.ASCENDING_KEY : TerminalContent.DESCENDING_KEY));
            AccentFrame.button(graphics, font, getX(), getY(), width, height, Component.empty(), isHovered(), mouseX,
                    mouseY);
            int centreX = getX() + width / 2;
            for (int row = 0; row < 4; row++) {
                // Down-pointing by default (largest first); up when reversed.
                int half = lastReversed ? row : 3 - row;
                int y = getY() + 5 + row;
                graphics.fill(centreX - half - 1, y, centreX + half, y + 1, AccentFrame.TEXT);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
