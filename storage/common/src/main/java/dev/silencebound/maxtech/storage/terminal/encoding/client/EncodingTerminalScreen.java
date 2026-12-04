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
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import dev.silencebound.maxtech.lib.sync.ListSort;
import dev.silencebound.maxtech.lib.sync.SyncedListIndex;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.WorkerNames;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.book.client.RecipeBookScreen;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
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
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingLayout;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPanel;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPayloads;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingRecipe;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingState;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The encoding terminal's screen (owner 2026-12-04, mockup "Compact encoding terminal"): a 190 wide window with the
 * network's grid on top (search, sort, view, take and store as in the terminal; as many rows as fit the screen, see
 * {@link EncodingLayout}), an inset encoding panel (clear and substitute toggles, the 3 x 3 ghost inputs, the arrow,
 * the output, Save, the gear and in processing the worker chip) and the player's inventory; a toolbar sits outside on
 * the left (help, sort, view, Recipe Book) and the mode tabs outside on the right, level with the panel. The gear opens
 * the "More" popup: runs on, priority, the amount of the selected cell and enabled. Ghost cells show keys with amounts,
 * fluids too; the last clicked cell is selected. Save builds the panel's recipe into a Recipe Book draft and sends it
 * as the editor's Save does. Client only.
 */
public final class EncodingTerminalScreen extends ExtractContainerScreen<TerminalMenu> {
    public static final int WIDTH = EncodingLayout.WIDTH;
    private static final int GRID_X = 8;
    private static final int COLUMNS = 9;
    private static final int CELL = EncodingLayout.CELL;
    private static final int PANEL_X = 5;
    private static final int ARROW_X = 68;
    private static final int MORE_FIELD_X = 78;
    private static final int MORE_FIELD_WIDTH = 44;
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
    private EncodingLayout layout = EncodingLayout.DEFAULT;
    private @Nullable VirtualGrid grid;
    /** What the last draft was built from, to build again only after a change. */
    private @Nullable EncodingRecipe builtFrom;
    private Optional<WorkerType> builtFallback = Optional.empty();
    private RecipeDraft.Built built = new RecipeDraft.Built(Optional.empty(),
            Optional.of(RecipeDraft.Problem.NO_INPUT));
    private @Nullable Recipe sentSave;
    private EditorPayloads.@Nullable Saved lastSaved;
    /** The cell the "More" popup's amount edits (outputs from 9): the last one clicked, input 1 at first. */
    private int selected;
    private boolean moreOpen;
    /** The popup's widgets: children for input, drawn by {@link #extractRenderState} over the slots. */
    private final List<AbstractWidget> moreWidgets = new ArrayList<>();
    private @Nullable EditBox priorityBox;
    private @Nullable EditBox amountBox;
    private List<Rect2i> extraAreas = List.of();

    public EncodingTerminalScreen(TerminalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, EncodingLayout.DEFAULT.height());
        EncodingPanel ghosts = menu.encodingPanel();
        if (ghosts == null) {
            throw new IllegalArgumentException("not an encoding terminal's menu");
        }
        this.panel = ghosts;
        this.index = new SyncedListIndex<>(menu.clientList(), TerminalTooltips.INSTANCE);
        this.inventoryLabelX = 8;
    }

    @Override
    protected void init() {
        layout = EncodingLayout.fitting(height);
        menu.relayoutEncoding(layout);
        imageHeight = layout.height();
        inventoryLabelY = layout.inventoryLabelY();
        super.init();
        // The toolbar and the tabs stick out on both sides; the whole row stays centred.
        leftPos = EncodingLayout.left(width);
        extraAreas = List.of(
                new Rect2i(leftPos - EncodingLayout.TOOLBAR - EncodingLayout.TOOLBAR_GAP, topPos + 8,
                        EncodingLayout.TOOLBAR, EncodingLayout.TOOLBAR_HEIGHT),
                new Rect2i(leftPos + WIDTH - 1, topPos + layout.panelY() + 2, EncodingLayout.TAB_WIDTH,
                        EncodingState.MODES.size() * 18));
        EditBox box = new EditBox(font, leftPos + 78, topPos + 6, 100, 10,
                Component.translatable(TerminalContent.SEARCH_KEY));
        box.setBordered(false);
        box.setMaxLength(100);
        box.setTextColor(AccentFrame.text());
        box.setHint(Component.translatable(TerminalContent.SEARCH_KEY));
        box.setValue(lastSearch);
        box.setResponder(text -> lastSearch = text);
        addRenderableWidget(box);
        grid = addRenderableWidget(
                new VirtualGrid(leftPos + GRID_X, topPos + EncodingLayout.GRID_Y, COLUMNS, layout.rows(), CELL,
                        Component.translatable(TerminalContent.SEARCH_KEY), this::renderCell, this::cellClicked));
        addToolbar();
        int y = topPos + layout.toolsY();
        addRenderableWidget(IconButton
                .of(leftPos + 9, y, CLEAR_ICON, Component.translatable(EncodingTerminalContent.CLEAR_KEY),
                        () -> send(TerminalAction.Kind.ENCODING, EncodingPanel.action(EncodingPanel.CLEAR, 0)))
                .size(EncodingLayout.TOOL));
        addRenderableWidget(IconButton
                .toggle(leftPos + 25, y, ITEM_SUBSTITUTES_ICON, () -> panel.substitutes().items(),
                        () -> switchTooltip(EncodingTerminalContent.ITEM_SUBSTITUTES_KEY, panel.substitutes().items(),
                                EncodingTerminalContent.ITEM_SUBSTITUTES_HINT_KEY),
                        () -> send(TerminalAction.Kind.ENCODING,
                                EncodingPanel.action(EncodingPanel.TOGGLE_ITEM_SUBSTITUTES, 0)))
                .size(EncodingLayout.TOOL));
        addRenderableWidget(IconButton
                .toggle(leftPos + 41, y, FLUID_SUBSTITUTES_ICON, () -> panel.substitutes().fluids(),
                        () -> switchTooltip(EncodingTerminalContent.FLUID_SUBSTITUTES_KEY, panel.substitutes().fluids(),
                                EncodingTerminalContent.FLUID_SUBSTITUTES_HINT_KEY),
                        () -> send(TerminalAction.Kind.ENCODING,
                                EncodingPanel.action(EncodingPanel.TOGGLE_FLUID_SUBSTITUTES, 0)))
                .size(EncodingLayout.TOOL));
        addRenderableWidget(new AccentButton(leftPos + EncodingLayout.SAVE_X, y, 40, AccentButton.HEIGHT,
                Component.translatable(BookContent.SAVE), () -> saveBlocked() == null && sentSave == null, this::save)
                .tooltip(() -> saveBlocked() == null ? 0 : 1, state -> saveTooltip()));
        addRenderableWidget(IconButton.toggle(leftPos + EncodingLayout.GEAR_X, y + 1, GEAR_ICON, () -> moreOpen,
                () -> hint(EncodingTerminalContent.MORE_KEY, EncodingTerminalContent.MORE_HINT_KEY), () -> {
                    moreOpen = !moreOpen;
                    rebuildWidgets();
                }).size(EncodingLayout.TOOL));
        for (int i = 0; i < EncodingState.MODES.size(); i++) {
            addRenderableWidget(new ModeTab(i, leftPos + WIDTH - 1, topPos + layout.tabY(i)));
        }
        moreWidgets.clear();
        priorityBox = null;
        amountBox = null;
        if (moreOpen) {
            addMore();
        }
        // The server sends the list only when asked, and the editor's state (may save, workers) on its own ask.
        send(TerminalAction.Kind.REFRESH, -1);
        Platform.get().network().sendToServer(new EditorPayloads.AskInfo(menu.containerId));
    }

    /** Help, sort, view and the Recipe Book, outside the window on the left. */
    private void addToolbar() {
        int x = leftPos - EncodingLayout.TOOLBAR - EncodingLayout.TOOLBAR_GAP + 3;
        int y = topPos + 12;
        // As on the terminal, help is the search syntax; a click does nothing else.
        addRenderableWidget(new ToolbarButton(x, y, HELP_ICON,
                () -> hint(EncodingTerminalContent.HELP_KEY, TerminalContent.SEARCH_HELP_KEY), forward -> {
                }));
        addRenderableWidget(new ToolbarButton(x, y + 18, Icon.sprite(TerminalTab.sprite("rail_filter"), 16, 16),
                () -> Component.translatable(TerminalContent.SORT_KEY, sortName(sort)), forward -> {
                    int at = List.of(SORTS).indexOf(sort) + (forward ? 1 : SORTS.length - 1);
                    sort = SORTS[at % SORTS.length];
                }));
        addRenderableWidget(new ToolbarButton(x, y + 36, null,
                () -> Component.translatable(TerminalContent.VIEW_KEY, Component.translatable(VIEW_KEYS.get(view))),
                forward -> view = (view + (forward ? 1 : VIEWS.size() - 1)) % VIEWS.size()));
        addRenderableWidget(new ToolbarButton(x, y + 54, Icon.sprite(TerminalTab.sprite("tab_book"), 16, 16),
                () -> hint(EncodingTerminalContent.BOOK_KEY, EncodingTerminalContent.BOOK_HINT_KEY),
                forward -> openBook()));
    }

    /** Opens the network's Recipe Book over this menu; its Escape comes back here. */
    private void openBook() {
        if (minecraft != null) {
            minecraft.setScreen(new RecipeBookScreen(menu, null, title, BookList.View.START));
        }
    }

    private static Component hint(String name, String hint) {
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
        followRecipe();
    }

    // ---- the "More" popup

    private int moreLeft() {
        return leftPos + EncodingLayout.MORE_X;
    }

    private int moreTop() {
        return topPos + layout.moreY();
    }

    private boolean overMore(double mouseX, double mouseY) {
        return moreOpen && ScreenComponents.isHovering(moreLeft(), moreTop(), EncodingLayout.MORE_WIDTH,
                EncodingLayout.MORE_HEIGHT, (int) mouseX, (int) mouseY);
    }

    private <W extends AbstractWidget> W more(W widget) {
        moreWidgets.add(widget);
        return addWidget(widget);
    }

    /** Runs on, priority, the selected cell's amount and enabled; each change goes to the server at once. */
    private void addMore() {
        int x = moreLeft() + 8;
        int y = moreTop();
        more(AccentButton
                .dynamic(x, y + 18, EncodingLayout.MORE_WIDTH - 16, 14, this::workerLabel, () -> true,
                        press -> stepWorker(1))
                .onRightClick(() -> stepWorker(-1))
                .tooltip(Component.translatable(EncodingTerminalContent.WORKER_HINT_KEY)));
        EditBox priority = more(new EditBox(font, moreLeft() + MORE_FIELD_X, y + 37, MORE_FIELD_WIDTH, 13,
                Component.translatable(EncodingTerminalContent.PRIORITY_KEY)));
        priority.setMaxLength(4);
        priority.setFilter(text -> text.isEmpty() || text.equals("-") || text.matches("-?\\d{1,3}"));
        priority.setValue(Integer.toString(recipe().priority()));
        priority.setTextColor(AccentFrame.text());
        priority.setResponder(text -> {
            Integer value = number(text);
            if (value != null && value >= BookList.MIN_PRIORITY && value <= BookList.MAX_PRIORITY
                    && value != recipe().priority()) {
                sendSettings(recipe().worker(), value, recipe().enabled());
            }
        });
        priorityBox = priority;
        EditBox amount = more(new EditBox(font, moreLeft() + MORE_FIELD_X, y + 55, MORE_FIELD_WIDTH, 13,
                Component.translatable(EncodingTerminalContent.AMOUNT_KEY)));
        amount.setMaxLength(7);
        amount.setFilter(text -> text.isEmpty() || text.matches("\\d{1,7}"));
        amount.setValue(amountText());
        amount.setTextColor(AccentFrame.text());
        amount.setEditable(amountEditable());
        amount.setResponder(text -> {
            Integer value = number(text);
            if (value != null && value >= 1 && amountEditable() && value != panel.state().amount(selected)) {
                Platform.get().network().sendToServer(new EncodingPayloads.Amount(menu.containerId, selected, value));
            }
        });
        amountBox = amount;
        more(new AccentButton(x, y + 90, EncodingLayout.MORE_WIDTH - 16, 14,
                Component.translatable(EncodingTerminalContent.ENABLED_KEY),
                () -> sendSettings(recipe().worker(), recipe().priority(), !recipe().enabled()))
                .lit(() -> recipe().enabled()));
    }

    private static @Nullable Integer number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private EncodingRecipe recipe() {
        return panel.state().recipe();
    }

    private void sendSettings(Optional<WorkerType> worker, int priority, boolean enabled) {
        Platform.get().network()
                .sendToServer(new EncodingPayloads.Settings(menu.containerId, worker, priority, enabled));
    }

    /** Whether the selected cell's amount can change: a filled cell of a processing recipe. */
    private boolean amountEditable() {
        return panel.mode() == Recipe.Mode.PROCESSING && panel.state().key(selected).isPresent();
    }

    private String amountText() {
        long amount = panel.state().amount(selected);
        return amount > 0 ? Long.toString(amount) : "";
    }

    /** The popup's fields follow the recipe while the player is not typing in them. */
    private void followRecipe() {
        EditBox priority = priorityBox;
        if (priority != null && !priority.isFocused()) {
            String now = Integer.toString(recipe().priority());
            if (!now.equals(priority.getValue())) {
                priority.setValue(now);
            }
        }
        EditBox amount = amountBox;
        if (amount != null) {
            amount.setEditable(amountEditable());
            if (!amount.isFocused() && !amountText().equals(amount.getValue())) {
                amount.setValue(amountText());
            }
        }
    }

    /** The worker types the popup steps through: the default first, then those of the mode the network offers. */
    private List<Optional<WorkerType>> workerChoices() {
        List<Optional<WorkerType>> choices = new ArrayList<>();
        choices.add(Optional.empty());
        boolean table = panel.mode() != Recipe.Mode.PROCESSING;
        EditorPayloads.Info info = EditorPayloads.info(menu.containerId);
        if (info != null) {
            for (WorkerType type : info.workers()) {
                if ((type instanceof WorkerType.Crafter) == table && !type.equals(WorkerType.crafter())) {
                    choices.add(Optional.of(type));
                }
            }
        }
        Optional<WorkerType> current = recipe().worker();
        if (!choices.contains(current)) {
            choices.add(current);
        }
        return choices;
    }

    private void stepWorker(int step) {
        List<Optional<WorkerType>> choices = workerChoices();
        int at = Math.max(0, choices.indexOf(recipe().worker()));
        Optional<WorkerType> next = choices.get(Math.floorMod(at + step, choices.size()));
        sendSettings(next, recipe().priority(), recipe().enabled());
    }

    private Component workerLabel() {
        Optional<WorkerType> picked = recipe().worker();
        if (picked.isPresent()) {
            return RecipeBookScreen.workerName(picked.get());
        }
        return Component.translatable(EncodingTerminalContent.WORKER_DEFAULT_KEY, fallbackName());
    }

    private Component fallbackName() {
        if (panel.mode() != Recipe.Mode.PROCESSING) {
            return Component.translatable(BookContent.WORKER_CRAFTER);
        }
        return fallbackWorker().map(RecipeBookScreen::workerName)
                .orElse(Component.translatable(EncodingTerminalContent.NO_WORKER_KEY));
    }

    // ---- recipe and Save

    /**
     * The worker a processing recipe runs on when none was picked: the first machine kind the network's workers offer,
     * as the server last told; empty for a table mode or when there is none.
     */
    private Optional<WorkerType> fallbackWorker() {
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

    /** The full name the tag shows: the worker's player-facing name, or "No machine". */
    private String workerTagName() {
        return worker().map(type -> RecipeBookScreen.workerName(type).getString())
                .orElse(Component.translatable(EncodingTerminalContent.NO_WORKER_KEY).getString());
    }

    /** Whether the mouse is over the tag. */
    private boolean overTag(int mouseX, int mouseY) {
        if (panel.mode() != Recipe.Mode.PROCESSING) {
            return false;
        }
        int x = leftPos + EncodingLayout.SAVE_X;
        int y = topPos + layout.toolsY() + 22;
        return mouseX >= x && mouseX < x + EncodingLayout.TAG_WIDTH && mouseY >= y
                && mouseY < y + AccentTag.height(font);
    }

    /** The worker Save uses: the one picked, else the fallback. */
    private Optional<WorkerType> worker() {
        Optional<WorkerType> picked = recipe().worker();
        return picked.isPresent() ? picked : fallbackWorker();
    }

    /** Builds the recipe again when the server's recipe or the fallback worker changed. */
    private void rebuildIfChanged() {
        Optional<WorkerType> fallback = fallbackWorker();
        EncodingRecipe now = recipe();
        if ((now.equals(builtFrom) && fallback.equals(builtFallback)) || minecraft == null || minecraft.level == null) {
            return;
        }
        builtFrom = now;
        builtFallback = fallback;
        built = now.draft(fallback).build(minecraft.level, UUID.randomUUID());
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
        builtFrom = null;
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.translatable(BookContent.result(saved.result()))
                    .withColor(saved.result() == EditorPayloads.Result.SAVED
                            ? Accent.palette().green()
                            : Accent.palette().amber()),
                    true);
        }
    }

    // ---- recipe viewers

    /** An active ghost cell a recipe viewer may drop an ingredient on: its cell (outputs from 9) and where it is. */
    public record DropTarget(int cell, Rect2i area) {
    }

    /** The cells the mode uses, for recipe viewers' drag and drop; none while the popup is open. */
    public List<DropTarget> dropTargets() {
        List<DropTarget> targets = new ArrayList<>(EncodingState.SIZE);
        if (moreOpen) {
            return targets;
        }
        for (Slot slot : panel.slots()) {
            if (slot.isActive() && !EncodingPanel.isResult(slot)) {
                targets.add(new DropTarget(EncodingPanel.cellOf(slot),
                        new Rect2i(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18)));
            }
        }
        return targets;
    }

    /** A recipe viewer's ingredient dropped on {@code cell}: one of it (a bucket of a fluid), selected. */
    public void drop(int cell, StoredKey<?> key) {
        long amount = key.type() == ResourceTypes.ITEM ? 1 : key.type().unit().perBucket();
        Platform.get().network()
                .sendToServer(new EncodingPayloads.Ghost(menu.containerId, cell, Optional.of(key), amount));
        selected = cell;
    }

    /**
     * The areas outside the window the screen draws on: the toolbar and the mode tabs. Built in {@link #init}, since
     * recipe viewers ask every frame; read-only.
     */
    public List<Rect2i> extraAreas() {
        return extraAreas;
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
        return ScreenComponents.isHovering(leftPos + GRID_X, topPos + EncodingLayout.GRID_Y, COLUMNS * CELL,
                layout.rows() * CELL, (int) mouseX, (int) mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (moreOpen) {
            for (AbstractWidget widget : moreWidgets) {
                if (widget.isMouseOver(event.x(), event.y())) {
                    return super.mouseClicked(event, doubleClick);
                }
            }
            if (!overMore(event.x(), event.y())) {
                moreOpen = false;
                rebuildWidgets();
            }
            return true;
        }
        if (!menu.getCarried().isEmpty() && overCells(event.x(), event.y())) {
            // Empty cells too: the grid only reports clicks on entries.
            VirtualGrid current = grid;
            depositOrFill(current == null ? -1 : current.entryAt(event.x(), event.y()), event);
            return true;
        }
        for (Slot slot : panel.slots()) {
            if (slot.isActive() && !EncodingPanel.isResult(slot)
                    && isHovering(slot.x, slot.y, 16, 16, event.x(), event.y())) {
                selected = EncodingPanel.cellOf(slot);
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (moreOpen && event.isEscape()) {
            moreOpen = false;
            rebuildWidgets();
            return true;
        }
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
        AccentFrame.box(graphics, leftPos - EncodingLayout.TOOLBAR - EncodingLayout.TOOLBAR_GAP, topPos + 8,
                EncodingLayout.TOOLBAR, EncodingLayout.TOOLBAR_HEIGHT);
        AccentFrame.box(graphics, leftPos, topPos, imageWidth, imageHeight);
        graphics.fill(leftPos + 74, topPos + 3, leftPos + 182, topPos + 17, AccentFrame.slotEdge());
        graphics.fill(leftPos + 75, topPos + 4, leftPos + 181, topPos + 16, AccentFrame.slot());
        for (int row = 0; row < layout.rows(); row++) {
            for (int column = 0; column < COLUMNS; column++) {
                AccentFrame.slot(graphics, leftPos + GRID_X + column * CELL + 1,
                        topPos + EncodingLayout.GRID_Y + row * CELL + 1);
            }
        }
        Accent.well(graphics, leftPos + PANEL_X, topPos + layout.panelY(), WIDTH - 2 * PANEL_X,
                EncodingLayout.PANEL_HEIGHT);
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            if (EncodingPanel.isResult(slot)) {
                Accent.well(graphics, leftPos + slot.x - 5, topPos + slot.y - 5, 26, 26);
            } else {
                AccentFrame.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
        for (Slot slot : panel.slots()) {
            Optional<StoredKey<?>> key = panel.state().key(EncodingPanel.cellOf(slot));
            if (slot.isActive() && key.isPresent() && !(key.get().key() instanceof ItemKey)) {
                KeyDisplay.draw(graphics, key.get(), leftPos + slot.x, topPos + slot.y);
            }
        }
        boolean lit = panel.state().key(EncodingState.INPUTS).isPresent();
        drawArrow(graphics, leftPos + ARROW_X, topPos + layout.resultY() + 4, lit);
        if (panel.mode() == Recipe.Mode.PROCESSING) {
            Optional<WorkerType> worker = worker();
            String full = workerTagName();
            int room = EncodingLayout.TAG_WIDTH - AccentTag.width(0);
            String name = WorkerNames.clip(full, room, text -> TextScale.width(font, text));
            int tagWidth = AccentTag.width(TextScale.width(font, name));
            AccentTag.draw(graphics, font, leftPos + EncodingLayout.SAVE_X, topPos + layout.toolsY() + 22, tagWidth,
                    name, worker.isPresent() ? Accent.palette().green() : Accent.palette().amber());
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
        if (!moreOpen) {
            TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, AccentFrame.label(),
                    false);
        }
        OverItems.push(graphics);
        for (Slot slot : panel.slots()) {
            int cell = EncodingPanel.cellOf(slot);
            Optional<StoredKey<?>> key = panel.state().key(cell);
            if (!slot.isActive() || key.isEmpty()) {
                continue;
            }
            long amount = panel.state().amount(cell);
            if (amount > 1 || key.get().type() != ResourceTypes.ITEM) {
                String text = KeyDisplay.amount(key.get(), amount);
                graphics.pose().pushMatrix();
                graphics.pose().translate(slot.x + 16 - font.width(text) * 0.5f, slot.y + 12);
                graphics.pose().scale(0.5f, 0.5f);
                graphics.text(font, text, 0, 0, Accent.palette().bright(), true);
                graphics.pose().popMatrix();
            }
            if (cell == selected && !EncodingPanel.isResult(slot)) {
                int x = slot.x - 1;
                int y = slot.y - 1;
                int colour = AccentFrame.accent();
                graphics.fill(x, y, x + 18, y + 1, colour);
                graphics.fill(x, y + 17, x + 18, y + 18, colour);
                graphics.fill(x, y + 1, x + 1, y + 17, colour);
                graphics.fill(x + 17, y + 1, x + 18, y + 17, colour);
            }
        }
        OverItems.pop(graphics);
    }

    /** The popup over everything else, slots and items included, then the tooltip. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        extractContents(graphics, mouseX, mouseY, a);
        if (moreOpen) {
            OverItems.push(graphics);
            drawMore(graphics, mouseX, mouseY, a);
            OverItems.pop(graphics);
            if (!overMore(mouseX, mouseY)) {
                renderTooltip(graphics.graphics(), mouseX, mouseY);
            }
            return;
        }
        renderTooltip(graphics.graphics(), mouseX, mouseY);
    }

    private void drawMore(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int x = moreLeft();
        int y = moreTop();
        AccentFrame.box(graphics, x, y, EncodingLayout.MORE_WIDTH, EncodingLayout.MORE_HEIGHT);
        TextScale.text(graphics, font, Component.translatable(EncodingTerminalContent.RUNS_ON_LABEL_KEY), x + 8, y + 8,
                AccentFrame.label(), false);
        TextScale.text(graphics, font, Component.translatable(EncodingTerminalContent.PRIORITY_KEY), x + 8, y + 40,
                AccentFrame.label(), false);
        TextScale.text(graphics, font, Component.translatable(EncodingTerminalContent.AMOUNT_KEY), x + 8, y + 58,
                AccentFrame.label(), false);
        Component of;
        if (!amountEditable()) {
            of = Component.translatable(EncodingTerminalContent.NO_AMOUNT_KEY);
        } else if (selected < EncodingState.INPUTS) {
            of = Component.translatable(EncodingTerminalContent.OF_INPUT_KEY, selected + 1);
        } else {
            of = Component.translatable(EncodingTerminalContent.OF_OUTPUT_KEY, selected - EncodingState.INPUTS + 1);
        }
        TextScale.text(graphics, font, of, x + 8, y + 72, AccentFrame.accentDim(), false);
        for (AbstractWidget widget : moreWidgets) {
            widget.render(graphics.graphics(), mouseX, mouseY, a);
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics portGraphics, int mouseX, int mouseY) {
        GuiGraphicsExtractor graphics = GuiGraphicsExtractor.of(portGraphics);
        Slot slot = hoveredSlot;
        if (slot != null && EncodingPanel.isGhost(slot) && menu.getCarried().isEmpty()) {
            ghostTooltip(graphics, slot, mouseX, mouseY);
            return;
        }
        super.renderTooltip(portGraphics, mouseX, mouseY);
        if (slot == null && overTag(mouseX, mouseY)) {
            ScreenComponents.tooltip(graphics, font, List.of(Component.literal(workerTagName())), mouseX, mouseY);
            return;
        }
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

    private void ghostTooltip(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY) {
        int cell = EncodingPanel.cellOf(slot);
        Optional<StoredKey<?>> key = panel.state().key(cell);
        List<Component> lines = new ArrayList<>();
        if (key.isPresent() && minecraft != null) {
            if (key.get().key() instanceof ItemKey item) {
                lines.addAll(Screen.getTooltipFromItem(minecraft, item.toStack(1)));
            } else {
                lines.add(KeyDisplay.name(key.get()));
            }
            long amount = panel.state().amount(cell);
            if (amount > 1 || key.get().type() != ResourceTypes.ITEM) {
                lines.add(Component.literal(KeyDisplay.amount(key.get(), amount)).withColor(AccentFrame.label()));
            }
        }
        if (!EncodingPanel.isResult(slot)) {
            lines.add(Component.translatable(EncodingTerminalContent.GHOST_HINT_KEY).withColor(AccentFrame.label()));
            if (panel.mode() == Recipe.Mode.PROCESSING) {
                lines.add(
                        Component.translatable(EncodingTerminalContent.FLUID_HINT_KEY).withColor(AccentFrame.label()));
            }
        } else if (panel.mode() == Recipe.Mode.STONECUTTING) {
            lines.add(Component.translatable(EncodingTerminalContent.CYCLE_HINT_KEY).withColor(AccentFrame.label()));
        }
        if (!lines.isEmpty()) {
            ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
        }
    }

    /** A toolbar button, 18 x 16: an icon, or the view's own icon, with a tooltip; left steps on, right back. */
    private static final class ToolbarButton extends ExtractButton {
        private final @Nullable Icon icon;
        private final Supplier<Component> tooltip;
        private final IconButton.Stepper action;

        ToolbarButton(int x, int y, @Nullable Icon icon, Supplier<Component> tooltip, IconButton.Stepper action) {
            super(x, y, 18, 16, tooltip.get());
            this.icon = icon;
            this.tooltip = tooltip;
            this.action = action;
        }

        @Override
        protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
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
                setTooltip(Tooltip.create(text));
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
            super(x, y, EncodingLayout.TAB_WIDTH, EncodingLayout.TAB_HEIGHT,
                    Component.translatable(MODE_KEYS.get(mode)));
            this.mode = mode;
            setTooltip(Tooltip.create(getMessage()));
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
            graphics.fakeItem(MODE_ICONS.get(mode), getX() + 3, getY());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }
}
