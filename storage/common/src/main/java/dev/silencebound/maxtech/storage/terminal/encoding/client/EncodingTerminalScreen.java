package dev.silencebound.maxtech.storage.terminal.encoding.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTag;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.IconButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.client.gui.OverItems;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.client.gui.VirtualGrid;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractButton;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.InputWithModifiers;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.sync.ListSort;
import dev.silencebound.maxtech.lib.sync.SyncedListIndex;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.book.client.RecipeBookScreen;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.terminal.ResourceTypeChoice;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalView;
import dev.silencebound.maxtech.storage.terminal.client.ResourceIcons;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTab;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTooltips;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPanel;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingState;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The encoding terminal's screen (owner 2026-12-04, mockup "Compact encoding terminal"): a 190 x 288 window with the
 * network's grid on top (search, sort, view, take and store as in the terminal), an inset encoding panel (clear and
 * substitute toggles, the 3 x 3 ghost inputs, the arrow, the output, Save, the gear and in processing the worker chip)
 * and the player's inventory; a toolbar sits outside on the left and the mode tabs outside on the right, level with the
 * panel. Save builds the panel's recipe into a Recipe Book draft and sends it as the editor's Save does. The gear,
 * help, settings and Recipe Book buttons do nothing yet. Client only.
 */
public final class EncodingTerminalScreen extends ExtractContainerScreen<TerminalMenu> {
    public static final int WIDTH = 190;
    public static final int HEIGHT = 288;
    /** The toolbar's width and its gap to the window. */
    private static final int TOOLBAR = 24;
    private static final int TOOLBAR_GAP = 2;
    private static final int TAB_WIDTH = 22;
    private static final int TAB_HEIGHT = 17;
    private static final int GRID_X = 8;
    private static final int GRID_Y = 22;
    private static final int COLUMNS = 9;
    private static final int ROWS = 5;
    private static final int CELL = 18;
    private static final int PANEL_X = 5;
    private static final int PANEL_Y = 116;
    private static final int PANEL_HEIGHT = 76;
    private static final int ARROW_X = 68;
    private static final int ARROW_Y = 155;
    private static final int SAVE_X = 124;
    private static final int SAVE_Y = 119;
    private static final int TOOL = 14;
    private static final ListSort[] SORTS = ListSort.values();
    private static final List<ResourceTypeChoice> VIEWS = List.of(ResourceTypeChoice.ALL,
            ResourceTypeChoice.of(TerminalView.ITEMS), ResourceTypeChoice.of(TerminalView.FLUIDS));
    private static final List<String> VIEW_KEYS = List.of(TerminalContent.VIEW_ALL_KEY, TerminalContent.VIEW_ITEMS_KEY,
            TerminalContent.VIEW_FLUIDS_KEY);
    private static final Icon CLEAR_ICON = Icon.glyph("#......#", ".#....#.", "..#..#..", "...##...", "...##...",
            "..#..#..", ".#....#.", "#......#");
    private static final Icon ITEM_SUBSTITUTES_ICON = Icon.glyph(".#####..", "#.....#.", "#....###", "#.....#.",
            ".#......", "###....#", ".#.....#", "..#####.");
    private static final Icon FLUID_SUBSTITUTES_ICON = Icon.glyph("...#....", "...#....", "..###...", ".#####..",
            "#######.", "#######.", ".#####..", "..###...");
    private static final Icon GEAR_ICON = Icon.glyph("...##...", ".#.##.#.", "..####..", "###..###", "###..###",
            "..####..", ".#.##.#.", "...##...");
    private static final Icon HELP_ICON = Icon.glyph(".####.", "#....#", "....#.", "...#..", "...#..", "......",
            "...#..");
    private static final List<ItemStack> MODE_ICONS = List.of(new ItemStack(Items.CRAFTING_TABLE),
            new ItemStack(Items.FURNACE), new ItemStack(Items.SMITHING_TABLE), new ItemStack(Items.STONECUTTER));
    private static final List<String> MODE_KEYS = List.of(EncodingTerminalContent.MODE_CRAFTING_KEY,
            EncodingTerminalContent.MODE_PROCESSING_KEY, EncodingTerminalContent.MODE_SMITHING_KEY,
            EncodingTerminalContent.MODE_STONECUTTING_KEY);

    private static String lastSearch = "";
    private static ListSort sort = ListSort.COUNT;
    private static int view;

    private final SyncedListIndex<StoredKey<?>> index;
    private final Int2ObjectOpenHashMap<CellIcon> icons = new Int2ObjectOpenHashMap<>();
    private final EncodingPanel panel;
    private @Nullable VirtualGrid grid;
    /** What the last draft was built from, to build again only after a change. */
    private final ItemStack[] builtFrom = new ItemStack[EncodingState.SIZE];
    private Recipe.@Nullable Mode builtMode;
    private Recipe.@Nullable Substitutes builtSubstitutes;
    private Optional<WorkerType> builtWorker = Optional.empty();
    private RecipeDraft.Built built = new RecipeDraft.Built(Optional.empty(),
            Optional.of(RecipeDraft.Problem.NO_INPUT));
    private @Nullable Recipe sentSave;
    private EditorPayloads.@Nullable Saved lastSaved;

    public EncodingTerminalScreen(TerminalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        EncodingPanel ghosts = menu.encodingPanel();
        if (ghosts == null) {
            throw new IllegalArgumentException("not an encoding terminal's menu");
        }
        this.panel = ghosts;
        this.index = new SyncedListIndex<>(menu.clientList(), TerminalTooltips.INSTANCE);
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 196;
    }

    @Override
    protected void init() {
        super.init();
        // The toolbar and the tabs stick out on both sides; the whole row stays centred.
        leftPos = (width - WIDTH - TOOLBAR - TOOLBAR_GAP - TAB_WIDTH + 1) / 2 + TOOLBAR + TOOLBAR_GAP;
        EditBox box = new EditBox(font, leftPos + 78, topPos + 6, 100, 10,
                Component.translatable(TerminalContent.SEARCH_KEY));
        box.setBordered(false);
        box.setMaxLength(100);
        box.setTextColor(AccentFrame.text());
        box.setHint(Component.translatable(TerminalContent.SEARCH_KEY));
        box.setValue(lastSearch);
        box.setResponder(text -> lastSearch = text);
        addRenderableWidget(box);
        grid = addRenderableWidget(new VirtualGrid(leftPos + GRID_X, topPos + GRID_Y, COLUMNS, ROWS, CELL,
                Component.translatable(TerminalContent.SEARCH_KEY), this::renderCell, this::cellClicked));
        addToolbar();
        int y = topPos + SAVE_Y;
        addRenderableWidget(IconButton
                .of(leftPos + 9, y, CLEAR_ICON, Component.translatable(EncodingTerminalContent.CLEAR_KEY),
                        () -> send(TerminalAction.Kind.ENCODING, EncodingPanel.action(EncodingPanel.CLEAR, 0)))
                .size(TOOL));
        addRenderableWidget(IconButton.toggle(leftPos + 25, y, ITEM_SUBSTITUTES_ICON, () -> panel.substitutes().items(),
                () -> switchTooltip(EncodingTerminalContent.ITEM_SUBSTITUTES_KEY, panel.substitutes().items(),
                        EncodingTerminalContent.ITEM_SUBSTITUTES_HINT_KEY),
                () -> send(TerminalAction.Kind.ENCODING,
                        EncodingPanel.action(EncodingPanel.TOGGLE_ITEM_SUBSTITUTES, 0)))
                .size(TOOL));
        addRenderableWidget(
                IconButton.toggle(leftPos + 41, y, FLUID_SUBSTITUTES_ICON, () -> panel.substitutes().fluids(),
                        () -> switchTooltip(EncodingTerminalContent.FLUID_SUBSTITUTES_KEY, panel.substitutes().fluids(),
                                EncodingTerminalContent.FLUID_SUBSTITUTES_HINT_KEY),
                        () -> send(TerminalAction.Kind.ENCODING,
                                EncodingPanel.action(EncodingPanel.TOGGLE_FLUID_SUBSTITUTES, 0)))
                        .size(TOOL));
        addRenderableWidget(new AccentButton(leftPos + SAVE_X, y, 40, AccentButton.HEIGHT,
                Component.translatable(BookContent.SAVE), () -> saveBlocked() == null && sentSave == null, this::save)
                .tooltip(() -> saveBlocked() == null ? 0 : 1, state -> saveTooltip()));
        addRenderableWidget(IconButton.of(leftPos + SAVE_X + 43, y + 1, GEAR_ICON,
                soon(EncodingTerminalContent.MORE_KEY, EncodingTerminalContent.MORE_HINT_KEY), () -> {
                }).size(TOOL));
        for (int i = 0; i < EncodingState.MODES.size(); i++) {
            addRenderableWidget(new ModeTab(i, leftPos + WIDTH - 1, topPos + 118 + i * 18));
        }
        // The server sends the list only when asked, and the editor's state (may save, workers) on its own ask.
        send(TerminalAction.Kind.REFRESH, -1);
        Platform.get().network().sendToServer(new EditorPayloads.AskInfo(menu.containerId));
    }

    /** Help, sort, view, settings and the Recipe Book, outside the window on the left. */
    private void addToolbar() {
        int x = leftPos - TOOLBAR - TOOLBAR_GAP + 3;
        int y = topPos + 12;
        addRenderableWidget(new ToolbarButton(x, y, HELP_ICON,
                () -> soon(EncodingTerminalContent.HELP_KEY, EncodingTerminalContent.SOON_KEY), forward -> {
                }));
        addRenderableWidget(new ToolbarButton(x, y + 18, Icon.sprite(TerminalTab.sprite("rail_filter"), 16, 16),
                () -> Component.translatable(TerminalContent.SORT_KEY, sortName(sort)), forward -> {
                    int at = List.of(SORTS).indexOf(sort) + (forward ? 1 : SORTS.length - 1);
                    sort = SORTS[at % SORTS.length];
                }));
        addRenderableWidget(new ToolbarButton(x, y + 36, null,
                () -> Component.translatable(TerminalContent.VIEW_KEY, Component.translatable(VIEW_KEYS.get(view))),
                forward -> view = (view + (forward ? 1 : VIEWS.size() - 1)) % VIEWS.size()));
        addRenderableWidget(new ToolbarButton(x, y + 54, Icon.sprite(TerminalTab.sprite("rail_automation"), 16, 16),
                () -> soon(EncodingTerminalContent.SETTINGS_KEY, EncodingTerminalContent.SOON_KEY), forward -> {
                }));
        addRenderableWidget(new ToolbarButton(x, y + 72, Icon.sprite(TerminalTab.sprite("tab_book"), 16, 16),
                () -> soon(EncodingTerminalContent.BOOK_KEY, EncodingTerminalContent.SOON_KEY), forward -> {
                }));
    }

    private static Component soon(String name, String hint) {
        return Component.translatable(name).append("\n")
                .append(Component.translatable(hint).withColor(AccentFrame.label()));
    }

    private static Component switchTooltip(String key, boolean on, String hint) {
        return Component
                .translatable(key, Component.translatable(
                        on ? EncodingTerminalContent.SUBSTITUTES_ON_KEY : EncodingTerminalContent.SUBSTITUTES_OFF_KEY))
                .append("\n").append(Component.translatable(hint).withColor(AccentFrame.label()));
    }

    private static Component sortName(ListSort value) {
        return Component.translatable(switch (value) {
            case COUNT -> TerminalContent.SORT_COUNT_KEY;
            case NAME -> TerminalContent.SORT_NAME_KEY;
            case MOD -> TerminalContent.SORT_MOD_KEY;
        });
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        index.setFilter(VIEWS.get(view).filter());
        index.setSearch(lastSearch);
        index.setSort(sort, false);
        rebuildIfChanged();
        receive();
    }

    // ---- recipe and Save

    /**
     * The worker a processing recipe runs on until the "More" popup can pick one: the first machine kind the network's
     * workers offer, as the server last told; empty for a table mode or when there is none.
     */
    private Optional<WorkerType> worker() {
        EditorPayloads.Info info = EditorPayloads.info(menu.containerId);
        if (panel.mode() != Recipe.Mode.PROCESSING || info == null) {
            return Optional.empty();
        }
        for (WorkerType type : info.workers()) {
            if (!(type instanceof WorkerType.Crafter)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    /** Builds the recipe again when a cell, the mode, the switches or the worker changed. */
    private void rebuildIfChanged() {
        Optional<WorkerType> worker = worker();
        EncodingState state = panel.state();
        boolean changed = state.mode() != builtMode || !state.substitutes().equals(builtSubstitutes)
                || !worker.equals(builtWorker);
        for (int i = 0; i < EncodingState.SIZE && !changed; i++) {
            ItemStack was = builtFrom[i];
            changed = was == null || !ItemStack.matches(was, state.getItem(i));
        }
        if (!changed || minecraft == null || minecraft.level == null) {
            return;
        }
        for (int i = 0; i < EncodingState.SIZE; i++) {
            builtFrom[i] = state.getItem(i).copy();
        }
        builtMode = state.mode();
        builtSubstitutes = state.substitutes();
        builtWorker = worker;
        built = state.draft(worker).build(minecraft.level, UUID.randomUUID());
    }

    /** Why Save cannot run now, null when it can; as the editor's checks. */
    private @Nullable Component saveBlocked() {
        EditorPayloads.Info info = EditorPayloads.info(menu.containerId);
        if (info == null) {
            return Component.translatable(BookContent.LOADING);
        }
        if (built.problem().isPresent()) {
            return Component.translatable(BookContent.problem(built.problem().get()));
        }
        if (!info.canEdit()) {
            return Component.translatable(BookContent.VIEW_ONLY);
        }
        return switch (info.library().state()) {
            case READY -> null;
            case NO_LIBRARY -> Component.translatable(BookContent.BANNER_NO_LIBRARY);
            case CONFLICT -> Component.translatable(BookContent.BANNER_CONFLICT);
            case FULL -> Component.translatable(BookContent.BANNER_FULL);
            case OVER -> Component.translatable(BookContent.BANNER_OVER);
        };
    }

    private Component saveTooltip() {
        Component blocked = saveBlocked();
        Component hint = Component.translatable(EncodingTerminalContent.SAVE_HINT_KEY);
        return blocked == null
                ? hint
                : hint.copy().append("\n").append(blocked.copy().withColor(Accent.palette().amber()));
    }

    /** Sends the built recipe as a new one, through the editor's Save. */
    private void save() {
        Recipe recipe = built.recipe().orElse(null);
        if (recipe == null || saveBlocked() != null) {
            return;
        }
        sentSave = recipe;
        Platform.get().network().sendToServer(new EditorPayloads.Save(menu.containerId, recipe, true));
    }

    // Each answer arrives as a new object; identity is the cheap per-tick check for a new one.
    @SuppressWarnings("ReferenceEquality")
    private void receive() {
        EditorPayloads.Saved saved = EditorPayloads.saved(menu.containerId);
        Recipe sent = sentSave;
        if (saved == null || saved == lastSaved || sent == null || !saved.bookId().equals(sent.id())) {
            return;
        }
        lastSaved = saved;
        sentSave = null;
        // A new id for the next Save, so the same recipe can be saved twice on purpose.
        builtMode = null;
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(BookContent.result(saved.result()))
                    .withColor(saved.result() == EditorPayloads.Result.SAVED
                            ? Accent.palette().green()
                            : Accent.palette().amber()),
                    true);
        }
    }

    // ---- network grid

    private void send(TerminalAction.Kind kind, int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, new TerminalAction(kind, id).buttonId());
        }
    }

    /** The stack drawn for entry {@code id}: an item, a fluid's bucket, or empty for kinds drawn by their look. */
    private ItemStack icon(int id, StoredKey<?> key) {
        CellIcon icon = icons.get(id);
        if (icon == null || !icon.key().equals(key)) {
            ItemStack stack = switch (key.key()) {
                case ItemKey item -> item.toStack(1);
                case FluidKey fluid -> {
                    ItemStack bucket = new ItemStack(fluid.fluid().getBucket());
                    yield bucket.isEmpty() ? new ItemStack(Items.BUCKET) : bucket;
                }
                default -> ItemStack.EMPTY;
            };
            icon = new CellIcon(key, stack);
            icons.put(id, icon);
        }
        return icon.stack();
    }

    private record CellIcon(StoredKey<?> key, ItemStack stack) {
    }

    private void renderCell(GuiGraphicsExtractor graphics, int id, int x, int y, boolean hovered) {
        StoredKey<?> key = menu.clientList().entry(id);
        if (key == null) {
            return;
        }
        ItemStack stack = icon(id, key);
        if (stack.isEmpty()) {
            ResourceIcons.draw(graphics, key, x + 1, y + 1);
        } else {
            graphics.item(stack, x + 1, y + 1);
        }
        OverItems.push(graphics);
        long amount = menu.clientList().count(id);
        boolean item = key.type() == ResourceTypes.ITEM;
        String label = item
                ? AmountFormat.compact(amount)
                : key.type().unit().perBucket() > 1 ? AmountFormat.fluid(amount) : AmountFormat.compact(amount);
        if (item && label.length() <= 3) {
            if (amount > 1) {
                TextScale.text(graphics, font, label, x + 18 - font.width(label), y + 10, 0xFFFFFFFF, true);
            }
        } else {
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 17 - font.width(label) / 2.0F, y + 13);
            graphics.pose().scale(0.5F, 0.5F);
            TextScale.text(graphics, font, label, 0, 0, item ? 0xFFFFFFFF : AccentFrame.barTop(), true);
            graphics.pose().popMatrix();
        }
        OverItems.pop(graphics);
    }

    /** As the terminal: take a stack, half (right), one (middle or control) or into the inventory (shift). */
    private void cellClicked(int id, MouseButtonEvent event) {
        if (!menu.getCarried().isEmpty()) {
            depositOrFill(id, event);
            return;
        }
        if (!(StorageKeys.inner(menu.clientList().entry(id)) instanceof ItemKey)) {
            return;
        }
        int button = event.button();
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
        send(kind, id);
    }

    /** A click with a stack on the cursor: fills a container from a fluid entry, else stores (one on right-click). */
    private void depositOrFill(int id, MouseButtonEvent event) {
        StoredKey<?> entry = id >= 0 ? menu.clientList().entry(id) : null;
        if (entry != null && entry.type() != ResourceTypes.ITEM) {
            send(TerminalAction.Kind.FILL_CONTAINER, id);
        } else if (event.button() == 1) {
            send(TerminalAction.Kind.DEPOSIT_ONE, -1);
        } else {
            send(TerminalAction.Kind.DEPOSIT_ALL, -1);
        }
    }

    private boolean overCells(double mouseX, double mouseY) {
        return ScreenComponents.isHovering(leftPos + GRID_X, topPos + GRID_Y, COLUMNS * CELL, ROWS * CELL, (int) mouseX,
                (int) mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!menu.getCarried().isEmpty() && overCells(event.x(), event.y())) {
            // Empty cells too: the grid only reports clicks on entries.
            VirtualGrid current = grid;
            depositOrFill(current == null ? -1 : current.entryAt(event.x(), event.y()), event);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (getFocused() instanceof EditBox box && box.isFocused() && !event.isEscape()) {
            // Printable keys arrive through charTyped; this keeps "e" and the hotbar keys from acting on the screen.
            box.keyPressed(event.key(), event.scancode(), event.modifiers());
            return true;
        }
        return super.keyPressed(event);
    }

    // ---- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.box(graphics, leftPos - TOOLBAR - TOOLBAR_GAP, topPos + 8, TOOLBAR, 100);
        AccentFrame.box(graphics, leftPos, topPos, imageWidth, imageHeight);
        graphics.fill(leftPos + 74, topPos + 3, leftPos + 182, topPos + 17, AccentFrame.slotEdge());
        graphics.fill(leftPos + 75, topPos + 4, leftPos + 181, topPos + 16, AccentFrame.slot());
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                AccentFrame.slot(graphics, leftPos + GRID_X + column * CELL + 1, topPos + GRID_Y + row * CELL + 1);
            }
        }
        Accent.well(graphics, leftPos + PANEL_X, topPos + PANEL_Y, WIDTH - 2 * PANEL_X, PANEL_HEIGHT);
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            if (slot.x == EncodingPanel.RESULT_X && slot.y == EncodingPanel.RESULT_Y) {
                Accent.well(graphics, leftPos + slot.x - 5, topPos + slot.y - 5, 26, 26);
            } else {
                AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
        boolean lit = !panel.state().getItem(EncodingState.INPUTS).isEmpty();
        drawArrow(graphics, leftPos + ARROW_X, topPos + ARROW_Y + 4, lit);
        if (panel.mode() == Recipe.Mode.PROCESSING) {
            Optional<WorkerType> worker = worker();
            String name = worker.map(type -> RecipeBookScreen.workerName(type).getString())
                    .orElse(Component.translatable(EncodingTerminalContent.NO_WORKER_KEY).getString());
            AccentTag.draw(graphics, font, leftPos + SAVE_X, topPos + 141, name,
                    worker.isPresent() ? Accent.palette().green() : Accent.palette().amber());
        }
        VirtualGrid current = grid;
        if (current != null) {
            current.setEntries(index.view());
        }
    }

    /** The arrow from the inputs to the output: teal while there is an output, dim otherwise. */
    private static void drawArrow(GuiGraphicsExtractor graphics, int x, int y, boolean lit) {
        int colour = lit ? AccentFrame.barTop() : AccentFrame.accentDim();
        graphics.fill(x, y + 2, x + 17, y + 4, colour);
        int[] heights = {6, 6, 4, 4, 2, 2};
        for (int c = 0; c < heights.length; c++) {
            int top = y + (6 - heights[c]) / 2;
            graphics.fill(x + 17 + c, top, x + 18 + c, top + heights[c], colour);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TextScale.text(graphics, font, Component.translatable(EncodingTerminalContent.TITLE_KEY), 8, 6,
                AccentFrame.text(), false);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, AccentFrame.label(),
                false);
    }

    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(portGraphics);
        Slot slot = hoveredSlot;
        if (slot != null && EncodingPanel.isGhost(slot) && menu.getCarried().isEmpty()) {
            List<Component> lines = new ArrayList<>();
            if (slot.hasItem() && minecraft != null) {
                lines.addAll(Screen.getTooltipFromItem(minecraft, slot.getItem()));
            }
            boolean result = slot.x == EncodingPanel.RESULT_X && slot.y == EncodingPanel.RESULT_Y;
            if (!result) {
                lines.add(
                        Component.translatable(EncodingTerminalContent.GHOST_HINT_KEY).withColor(AccentFrame.label()));
            } else if (panel.mode() == Recipe.Mode.STONECUTTING) {
                lines.add(
                        Component.translatable(EncodingTerminalContent.CYCLE_HINT_KEY).withColor(AccentFrame.label()));
            }
            if (!lines.isEmpty()) {
                ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
            }
            return;
        }
        super.renderTooltip(portGraphics, mouseX, mouseY);
        if (slot != null || !menu.getCarried().isEmpty() || minecraft == null) {
            return;
        }
        VirtualGrid current = grid;
        int id = current == null || !overCells(mouseX, mouseY) ? -1 : current.entryAt(mouseX, mouseY);
        StoredKey<?> key = id < 0 ? null : menu.clientList().entry(id);
        if (key == null) {
            return;
        }
        long amount = menu.clientList().count(id);
        List<Component> lines = new ArrayList<>();
        if (key.key() instanceof FluidKey fluid) {
            lines.add(StackKeys.toResource(fluid).getHoverName());
            lines.add(Component.translatable(TerminalContent.FLUID_STORED_KEY, String.format("%,d", amount)));
        } else if (key.key() instanceof ItemKey item) {
            lines.addAll(Screen.getTooltipFromItem(minecraft, item.toStack(1)));
            lines.add(Component.translatable(TerminalContent.STORED_KEY, String.format("%,d", amount)));
        } else {
            lines.add(ResourceIcons.name(key));
            lines.add(Component.translatable(TerminalContent.KIND_STORED_KEY, key.type().unit().format(amount)));
        }
        ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
    }

    /** A toolbar button, 18 x 16: an icon, or the view's own icon, with a tooltip; left steps on, right back. */
    private static final class ToolbarButton extends ExtractButton {
        private final @Nullable Icon icon;
        private final java.util.function.Supplier<Component> tooltip;
        private final IconButton.Stepper action;

        ToolbarButton(int x, int y, @Nullable Icon icon, java.util.function.Supplier<Component> tooltip,
                IconButton.Stepper action) {
            super(x, y, 18, 16, tooltip.get());
            this.icon = icon;
            this.tooltip = tooltip;
            this.action = action;
        }

        @Override
        protected boolean isValidClickButton(
                dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo buttonInfo) {
            return buttonInfo.button() == 0 || buttonInfo.button() == 1;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            action.step(event.button() != 1);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.step(!input.hasShiftDown());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            Component text = tooltip.get();
            if (!text.equals(getMessage())) {
                setMessage(text);
                setTooltip(net.minecraft.client.gui.components.Tooltip.create(text));
            }
            Accent.face(graphics, getX(), getY(), width, height, isHovered());
            int colour = isHovered() ? AccentFrame.text() : AccentFrame.label();
            Icon shown = icon;
            if (shown == null) {
                ResourceLocation sprite = TerminalTab.sprite(switch (view) {
                    case 1 -> "view_items";
                    case 2 -> "view_fluids";
                    default -> "view_all";
                });
                shown = Icon.sprite(sprite, 10, 10);
            }
            shown.drawCentred(graphics, getX(), getY(), width, height, colour);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }

    /** A mode tab right of the window: the mode's table as its icon, lit while the mode is on. */
    private final class ModeTab extends ExtractButton {
        private final int mode;

        ModeTab(int mode, int x, int y) {
            super(x, y, TAB_WIDTH, TAB_HEIGHT, Component.translatable(MODE_KEYS.get(mode)));
            this.mode = mode;
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(getMessage()));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            send(TerminalAction.Kind.ENCODING, EncodingPanel.action(EncodingPanel.SET_MODE, mode));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            if (EncodingState.MODES.get(mode) == panel.mode()) {
                Accent.litFace(graphics, getX(), getY(), width, height);
            } else {
                Accent.face(graphics, getX(), getY(), width, height, isHovered());
            }
            graphics.fakeItem(MODE_ICONS.get(mode), getX() + 3, getY() + 1);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }
}
