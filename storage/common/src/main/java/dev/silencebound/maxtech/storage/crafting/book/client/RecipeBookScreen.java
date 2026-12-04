package dev.silencebound.maxtech.storage.crafting.book.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.RowLayout;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.book.BookList;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTab;
import dev.silencebound.maxtech.storage.terminal.client.TerminalTabs;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The terminal's Recipe Book tab (batch C decisions 1 to 6, mockup "(a) A: one list"): every recipe of the network's
 * book and every detected one in one list with a search, the all / enabled / detected filter, the sort and a worker
 * filter (click a row's worker; click the column head to clear it). Detected recipes not in the book are greyed; the
 * switch on the right adds or removes them, and switches the book's own recipes on and off. A click on a priority edits
 * it. A banner names a missing, conflicting, full or overfull library. The server filters, sorts and pages; the list
 * scrolls over all rows and asks for the pages it shows, one request at a time. Changes need craft access; with less
 * the list is view only. A box left of each manual or recorded recipe selects it to copy onto recipe data at the
 * library core; the box in the column head selects every such recipe the view shows, or clears them (batch D). Finding
 * design: the second toolbar row switches between your machines and all machines, and between one row per output (a
 * strip of machine icons, one per way to make it, preferred first; a click shows that way in the row) and one row per
 * recipe, and opens the preferred machines; "?" lists the search tags; a row's tooltip lists its inputs and outputs.
 * Client only.
 */
public final class RecipeBookScreen extends TerminalSubScreen {
    private static final ResourceLocation TAB = MaxtechStorage.id("recipe_book");
    public static final int WIDTH = 320;
    public static final int HEIGHT = 222;
    private static final int MARGIN = 8;
    /** The second toolbar row: machines, grouping and the preferred machines. */
    private static final int TOOLS_TWO = 37;
    private static final int LIST_TOP = 68;
    /** Two lines a row: the output's name and where the recipe came from. */
    private static final int ROW = Accent.ROW_TWO;
    /** The rows that fit above the footer line. */
    private static final int ROWS = 5;
    /**
     * Where a row's one-line pieces (worker, priority, switch, mark) sit: centred in the row, which starts 1 px above
     * y.
     */
    private static final int MID = (ROW - 8) / 2 - 1;
    /** The toolbar's room between its pieces. */
    private static final int TOOL_GAP = 4;
    private static final BookList.Filter[] FILTERS = BookList.Filter.values();
    private static final BookList.Sort[] SORTS = BookList.Sort.values();
    private static final int LIST_WIDTH = 292;
    private static final int WORKER_X = 196;
    private static final int PRIO_X = 240;
    private static final int ON_X = 266;
    private static final int SWITCH_WIDTH = 16;
    /** The select box column, left of the output's icon (batch D). */
    private static final int CHECK = 8;
    private static final int ICON_X = 12;
    private static final int NAME_X = ICON_X + 21;
    /** A grouped row's strip of machine icons, one per way to make the output (finding design, item 2). */
    private static final int STRIP_X = 158;
    private static final int STRIP_STEP = 18;
    private static final int STRIP_ICONS = 4;
    private static final Machines[] MACHINES = Machines.values();
    private static final Layout[] LAYOUTS = Layout.values();
    /** Ticks before a request with no answer is sent again. */
    private static final int RESEND_TICKS = 40;
    private static final int MESSAGE_TICKS = 60;

    private BookList.View view;
    private int scroll;
    /** Pages of {@link #view} as received, by page number. */
    private final Int2ObjectOpenHashMap<DetectPayloads.Page> pages = new Int2ObjectOpenHashMap<>();
    private int total = -1;
    private boolean canEdit;
    private BookList.Library library = BookList.Library.NONE;
    private int selected;
    private boolean allSelected;
    /** The page asked for and not answered yet, or -1; when it was asked. */
    private int asked = -1;
    private int askedAt;
    private int ticks;
    /** Whether this screen asked for the editor info, which says whether a recording is kept for the player. */
    private boolean askedInfo;
    /** After an edit the next page replaces every kept one, since rows may have moved. */
    private boolean dropOnNext;
    private DetectPayloads.@Nullable Page lastSeen;
    private DetectPayloads.@Nullable Toggled lastToggled;
    private @Nullable Component message;
    private int messageUntil;
    /** The priority being edited and its row's book id, or null. */
    private @Nullable EditBox priorityBox;
    private DetectPayloads.@Nullable Entry priorityRow;
    /** Per grouped output, the variant the player picked from its strip; the best one when none. */
    private final Map<StoredKey<?>, UUID> picked = new HashMap<>();

    /** Which machines' recipes the list shows (design item 1). */
    private enum Machines {
        YOURS, ALL
    }

    /** One row per output or per recipe (design item 2). */
    private enum Layout {
        GROUPED, FLAT
    }

    public RecipeBookScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            BookList.View view) {
        super(Component.translatable(BookContent.TITLE), menu, parent, terminalTitle, WIDTH, HEIGHT);
        this.view = view;
    }

    /** Adds the tab to network terminals' crafting group; called once from client setup. */
    public static void registerTab() {
        TerminalTabs.register(new TerminalTab(TAB, TerminalTab.sprite("tab_book"),
                Component.translatable(BookContent.TITLE), TerminalMenu::networked,
                (parent, menu) -> RecipeDrafts.open(menu.containerId)
                        ? RecipeEditorScreen.forDraft(menu, parent, parent.getTitle())
                        : new RecipeBookScreen(menu, parent, parent.getTitle(), BookList.View.START))
                .inGroup(TerminalTabs.CRAFTING, 3));
    }

    @Override
    protected ResourceLocation railTab() {
        return TAB;
    }

    @Override
    protected void init() {
        super.init();
        // The toolbar from measured widths: filter, sort and New as wide as their texts, the search box takes the rest.
        Component newLabel = Component.translatable(BookContent.NEW);
        Component helpLabel = Component.literal("?");
        int filterWidth = AccentDropdown.width(font, Component.empty(), FILTERS.length,
                i -> Component.translatable(filterKey(FILTERS[i])));
        int sortWidth = AccentDropdown.width(font, Component.empty(), SORTS.length,
                i -> Component.translatable(sortKey(SORTS[i])));
        int newWidth = AccentButton.width(font, newLabel);
        int helpWidth = AccentButton.width(font, helpLabel);
        int searchWidth = WIDTH - 2 * MARGIN - helpWidth - filterWidth - sortWidth - newWidth - 4 * TOOL_GAP;
        RowLayout tools = new RowLayout(left + MARGIN, TOOL_GAP);
        EditBox box = new EditBox(font, tools.next(searchWidth), top + 20, searchWidth, 14,
                Component.translatable(BookContent.SEARCH));
        box.setHint(Component.translatable(BookContent.SEARCH));
        box.setMaxLength(BookList.MAX_QUERY);
        box.setValue(view.query());
        box.setTextColor(AccentFrame.text());
        box.setResponder(text -> setView(view.withQuery(text)));
        addRenderableWidget(box);
        // The search syntax (design item 5) as the help button's tooltip; a click does nothing else.
        AccentButton help = new AccentButton(tools.next(helpWidth), top + 19, helpWidth, AccentButton.HEIGHT, helpLabel,
                () -> {
                });
        help.setTooltip(Tooltip.create(Component.translatable(BookContent.SEARCH_HELP)));
        addRenderableWidget(help);
        AccentDropdown filter = new AccentDropdown(tools.next(filterWidth), top + 19, filterWidth, AccentButton.HEIGHT,
                Component.empty(), () -> FILTERS.length, () -> AccentDropdown.indexOf(FILTERS, view.filter()),
                i -> Component.translatable(filterKey(FILTERS[i])), i -> setView(view.withFilter(FILTERS[i])));
        filter.setTooltip(Tooltip.create(Component.translatable(BookContent.FILTER_HINT)));
        addRenderableWidget(filter);
        AccentDropdown sort = new AccentDropdown(tools.next(sortWidth), top + 19, sortWidth, AccentButton.HEIGHT,
                Component.empty(), () -> SORTS.length, () -> AccentDropdown.indexOf(SORTS, view.sort()),
                i -> Component.translatable(sortKey(SORTS[i])), i -> setView(view.withSort(SORTS[i])));
        sort.setTooltip(Tooltip.create(Component.translatable(BookContent.SORT_HINT)));
        addRenderableWidget(sort);
        addRenderableWidget(new AccentButton(tools.next(newWidth), top + 19, newWidth, AccentButton.HEIGHT, newLabel,
                this::changes, () -> {
                    if (minecraft != null) {
                        minecraft.setScreen(RecipeEditorScreen.create(menu, parent(), terminalTitle(), view));
                    }
                }).tooltip(Component.translatable(BookContent.NEW_HINT)));
        // Second row: whose machines, one row per output or per recipe, and the preferred machines.
        Component prefsLabel = Component.translatable(BookContent.PREFS_OPEN);
        int machinesWidth = AccentDropdown.width(font, Component.empty(), MACHINES.length,
                i -> Component.translatable(machinesKey(MACHINES[i])));
        int layoutWidth = AccentDropdown.width(font, Component.empty(), LAYOUTS.length,
                i -> Component.translatable(layoutKey(LAYOUTS[i])));
        int prefsWidth = AccentButton.width(font, prefsLabel);
        RowLayout second = new RowLayout(left + MARGIN, TOOL_GAP);
        AccentDropdown machines = new AccentDropdown(second.next(machinesWidth), top + TOOLS_TWO, machinesWidth,
                AccentButton.HEIGHT, Component.empty(), () -> MACHINES.length,
                () -> AccentDropdown.indexOf(MACHINES, view.allMachines() ? Machines.ALL : Machines.YOURS),
                i -> Component.translatable(machinesKey(MACHINES[i])),
                i -> setView(view.withAllMachines(MACHINES[i] == Machines.ALL)));
        machines.setTooltip(Tooltip.create(Component.translatable(BookContent.MACHINES_HINT)));
        addRenderableWidget(machines);
        AccentDropdown layout = new AccentDropdown(second.next(layoutWidth), top + TOOLS_TWO, layoutWidth,
                AccentButton.HEIGHT, Component.empty(), () -> LAYOUTS.length,
                () -> AccentDropdown.indexOf(LAYOUTS, view.grouped() ? Layout.GROUPED : Layout.FLAT),
                i -> Component.translatable(layoutKey(LAYOUTS[i])),
                i -> setView(view.withGrouped(LAYOUTS[i] == Layout.GROUPED)));
        layout.setTooltip(Tooltip.create(Component.translatable(BookContent.LAYOUT_HINT)));
        addRenderableWidget(layout);
        addRenderableWidget(new AccentButton(second.next(prefsWidth), top + TOOLS_TWO, prefsWidth, AccentButton.HEIGHT,
                prefsLabel, () -> {
                    if (minecraft != null) {
                        minecraft.setScreen(new MachinePreferencesScreen(menu, parent(), terminalTitle(), view));
                    }
                }).tooltip(Component.translatable(BookContent.PREFS_OPEN_HINT)));
        addRenderableWidget(
                new ScrollBar(left + MARGIN + LIST_WIDTH + 2, top + LIST_TOP, ROWS * ROW, new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return Math.max(0, RecipeBookScreen.this.total);
                    }

                    @Override
                    public int visible() {
                        return ROWS;
                    }

                    @Override
                    public int offset() {
                        return scroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        scroll = Math.clamp(offset, 0, ScrollBar.maxOffset(total(), ROWS));
                    }
                }));
        priorityBox = null;
        priorityRow = null;
        request();
    }

    private static String filterKey(BookList.Filter filter) {
        return switch (filter) {
            case ALL -> BookContent.FILTER_ALL;
            case ENABLED -> BookContent.FILTER_ENABLED;
            case DETECTED -> BookContent.FILTER_DETECTED;
        };
    }

    private static String machinesKey(Machines machines) {
        return machines == Machines.ALL ? BookContent.MACHINES_ALL : BookContent.MACHINES_YOURS;
    }

    private static String layoutKey(Layout layout) {
        return layout == Layout.GROUPED ? BookContent.LAYOUT_GROUPED : BookContent.LAYOUT_FLAT;
    }

    private static String sortKey(BookList.Sort sort) {
        return switch (sort) {
            case NAME -> BookContent.SORT_NAME;
            case WORKER -> BookContent.SORT_WORKER;
            case PRIORITY -> BookContent.SORT_PRIORITY;
        };
    }

    /** Shows {@code next} from its top; kept pages belong to the old view and go. */
    private void setView(BookList.View next) {
        if (next.equals(view)) {
            return;
        }
        view = next;
        scroll = 0;
        pages.clear();
        total = -1;
        asked = -1;
        request();
    }

    /** The view the screen shows; for tests and the editor's way back. */
    public BookList.View view() {
        return view;
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (!askedInfo) {
            askedInfo = true;
            Platform.get().network().sendToServer(new EditorPayloads.AskInfo(menu.containerId));
        }
        receive();
        request();
        openRecording();
    }

    /** A recording kept for the player and not opened yet opens in the editor by itself (batch D decision 7). */
    private void openRecording() {
        EditorPayloads.Info info = EditorPayloads.info(menu.containerId);
        if (info == null || !info.canEdit() || info.recorded().isEmpty() || minecraft == null
                || !RecipeDrafts.recordingNew(info.recorded().get().id())) {
            return;
        }
        minecraft.setScreen(RecipeEditorScreen.recorded(menu, parent(), terminalTitle(), view, info.recorded().get()));
    }

    // Each payload arrives as a new object; identity is the cheap per-tick check for a new one.
    @SuppressWarnings("ReferenceEquality")
    private void receive() {
        DetectPayloads.Toggled toggled = DetectPayloads.toggled(menu.containerId);
        if (toggled != null && toggled != lastToggled) {
            lastToggled = toggled;
            Component said = switch (toggled.result()) {
                case ENABLED, DISABLED -> null;
                case FULL -> Component.translatable(BookContent.BANNER_FULL);
                case NO_LIBRARY -> Component.translatable(BookContent.BANNER_NO_LIBRARY);
                case REFUSED -> Component.translatable(BookContent.RESULT_REFUSED);
            };
            if (said != null) {
                message = said;
                messageUntil = ticks + MESSAGE_TICKS;
            }
        }
        DetectPayloads.Page page = DetectPayloads.received(menu.containerId);
        if (page == null || page == lastSeen) {
            return;
        }
        lastSeen = page;
        if (!page.view().equals(view)) {
            return;
        }
        if (dropOnNext) {
            pages.clear();
            dropOnNext = false;
        }
        pages.put(page.page(), page);
        total = page.total();
        canEdit = page.canEdit();
        library = page.library();
        selected = page.selected();
        allSelected = page.allSelected();
        scroll = Math.clamp(scroll, 0, ScrollBar.maxOffset(total, ROWS));
        if (asked == page.page()) {
            asked = -1;
        }
    }

    /** Asks for the first page the list shows and does not have, unless an answer is still awaited. */
    private void request() {
        if (asked >= 0 && ticks - askedAt < RESEND_TICKS) {
            return;
        }
        int size = pageSize();
        int first = scroll / size;
        int last = (scroll + ROWS - 1) / size;
        for (int page = first; page <= last; page++) {
            if (!pages.containsKey(page) && (total < 0 || page * size < Math.max(total, 1))) {
                send(new DetectPayloads.Ask(menu.containerId, page, view), page);
                return;
            }
        }
    }

    private void send(CustomPacketPayload payload, int page) {
        asked = page;
        askedAt = ticks;
        Platform.get().network().sendToServer(payload);
    }

    /** Rows (or groups, in a grouped view) per page the server sends. */
    private int pageSize() {
        return view.grouped() ? BookList.GROUP_PAGE_SIZE : BookList.PAGE_SIZE;
    }

    /**
     * Row {@code index} of the whole list, or null while its page has not come; in a grouped view the variant of group
     * {@code index} the player picked from its strip, else its best one.
     */
    private DetectPayloads.@Nullable Entry entry(int index) {
        List<DetectPayloads.Entry> variants = variants(index);
        if (variants.isEmpty()) {
            return null;
        }
        UUID chosen = picked.get(variants.getFirst().mainOutput().key());
        if (chosen != null) {
            for (DetectPayloads.Entry variant : variants) {
                if (variant.bookId().equals(chosen)) {
                    return variant;
                }
            }
        }
        return variants.getFirst();
    }

    /** The entries of row {@code index}: its group's variants, best first, or the one row of a flat view. */
    private List<DetectPayloads.Entry> variants(int index) {
        DetectPayloads.Page page = pages.get(index / pageSize());
        return page == null ? List.of() : page.row(index % pageSize());
    }

    /** How many ways group {@code index} has in all, sent or not; 1 in a flat view. */
    private int ways(int index) {
        DetectPayloads.Page page = pages.get(index / pageSize());
        int at = index % pageSize();
        return page == null || at >= page.groups().size() ? 1 : page.groups().get(at).total();
    }

    private boolean changes() {
        return canEdit && library.state().editable();
    }

    /** Whether the switch of {@code entry} does anything now. */
    private boolean switchable(DetectPayloads.Entry entry) {
        if (!changes()) {
            return false;
        }
        if (entry.enabled() || entry.inBook()) {
            return true;
        }
        return entry.canEnable() && library.state().takesNew();
    }

    private void toggle(DetectPayloads.Entry entry) {
        dropOnNext = true;
        int page = scroll / pageSize();
        send(new DetectPayloads.Toggle(menu.containerId, entry.bookId(), !entry.enabled(), page, view), page);
    }

    private void select(DetectPayloads.Entry entry) {
        dropOnNext = true;
        int page = scroll / pageSize();
        send(new DetectPayloads.Select(menu.containerId, Optional.of(entry.bookId()), !entry.selected(), page, view),
                page);
    }

    private void selectAll() {
        dropOnNext = true;
        int page = scroll / pageSize();
        send(new DetectPayloads.Select(menu.containerId, Optional.empty(), !allSelected, page, view), page);
    }

    private void startPriority(DetectPayloads.Entry entry, int x, int y) {
        stopPriority(false);
        EditBox box = new EditBox(font, x, y, 30, 12, Component.translatable(BookContent.COLUMN_PRIORITY));
        box.setMaxLength(4);
        box.setFilter(text -> text.isEmpty() || text.equals("-") || text.matches("-?\\d{1,3}"));
        box.setValue(Integer.toString(entry.priority()));
        box.setTextColor(AccentFrame.text());
        priorityBox = addRenderableWidget(box);
        priorityRow = entry;
        setFocused(box);
        box.setFocused(true);
    }

    /** Ends the priority edit, sending the value when {@code commit} and it is a number in range. */
    private void stopPriority(boolean commit) {
        EditBox box = priorityBox;
        DetectPayloads.Entry row = priorityRow;
        priorityBox = null;
        priorityRow = null;
        if (box == null || row == null) {
            return;
        }
        removeWidget(box);
        if (commit) {
            try {
                int value = Integer.parseInt(box.getValue());
                if (value >= BookList.MIN_PRIORITY && value <= BookList.MAX_PRIORITY && value != row.priority()) {
                    dropOnNext = true;
                    int page = scroll / pageSize();
                    send(new DetectPayloads.Priority(menu.containerId, row.bookId(), value, page, view), page);
                }
            } catch (NumberFormatException e) {
                // Left empty or only a sign: nothing to send.
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (priorityBox != null) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                stopPriority(true);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                stopPriority(false);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        stopPriority(true);
        scroll = Math.clamp(scroll - (scrollY > 0 ? 1 : scrollY < 0 ? -1 : 0), 0,
                ScrollBar.maxOffset(Math.max(total, 0), ROWS));
        request();
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        EditBox box = priorityBox;
        if (box != null && !box.isMouseOver(event.x(), event.y())) {
            stopPriority(true);
        }
        int x = (int) event.x() - left - MARGIN;
        int y = (int) event.y() - top;
        if (event.button() == 0 && canEdit && x >= -1 && x < CHECK + 2 && y >= LIST_TOP - 12 && y < LIST_TOP - 2) {
            selectAll();
            return true;
        }
        if (event.button() == 0 && y >= LIST_TOP - 12 && y < LIST_TOP - 2 && x >= WORKER_X - MARGIN
                && x < PRIO_X - MARGIN - 4 && view.worker().isPresent()) {
            setView(view.withWorker(Optional.empty()));
            return true;
        }
        if (event.button() == 0 && x >= 0 && x < LIST_WIDTH && y >= LIST_TOP && y < LIST_TOP + ROWS * ROW) {
            int index = scroll + (y - LIST_TOP) / ROW;
            DetectPayloads.Entry entry = index < Math.max(total, 0) ? entry(index) : null;
            if (entry != null) {
                int rowTop = top + LIST_TOP + (index - scroll) * ROW;
                if (x >= -1 && x < CHECK + 2) {
                    if (canEdit && entry.selectable()) {
                        select(entry);
                    }
                    return true;
                }
                if (x >= ON_X - MARGIN - 2 && x < ON_X - MARGIN + SWITCH_WIDTH + 2) {
                    if (switchable(entry)) {
                        toggle(entry);
                    }
                    return true;
                }
                if (x >= PRIO_X - MARGIN - 6 && x < ON_X - MARGIN - 4) {
                    if (changes() && entry.inBook()) {
                        startPriority(entry, left + PRIO_X - 8, rowTop + (ROW - 12) / 2 - 1);
                    }
                    return true;
                }
                if (view.grouped() && x >= STRIP_X - MARGIN && x < PRIO_X - MARGIN - 6) {
                    // A strip icon shows that way to make the output in the row.
                    int icon = (x - (STRIP_X - MARGIN)) / STRIP_STEP;
                    List<DetectPayloads.Entry> variants = variants(index);
                    if (icon < Math.min(STRIP_ICONS, variants.size())) {
                        picked.put(entry.mainOutput().key(), variants.get(icon).bookId());
                    }
                    return true;
                }
                if (!view.grouped() && x >= WORKER_X - MARGIN && x < PRIO_X - MARGIN - 6) {
                    setView(view.withWorker(Optional.of(entry.worker())));
                    return true;
                }
                if (x < nameEnd() - MARGIN && minecraft != null) {
                    minecraft.setScreen(RecipeEditorScreen.open(menu, parent(), terminalTitle(), view, entry.bookId()));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        int x = left + MARGIN;
        int head = top + LIST_TOP - 11;
        if (canEdit) {
            drawCheck(graphics, x, head, allSelected);
            if (within(mouseX, mouseY, x - 1, head - 1, CHECK + 2, 10)) {
                graphics.setTooltipForNextFrame(font, Component.translatable(BookContent.SELECT_ALL_HINT), mouseX,
                        mouseY);
            }
        }
        AccentFrame.text(graphics, font, Component.translatable(BookContent.COLUMN_OUTPUT), x + NAME_X, head, 90,
                AccentFrame.label(), mouseX, mouseY);
        Optional<WorkerType> only = view.worker();
        Component workerHead = view.grouped()
                ? Component.translatable(BookContent.COLUMN_MACHINES)
                : only.isPresent()
                        ? Component.translatable(BookContent.COLUMN_WORKER_ONLY, workerName(only.get()))
                        : Component.translatable(BookContent.COLUMN_WORKER);
        int workerX = view.grouped() ? STRIP_X : WORKER_X;
        AccentFrame.text(graphics, font, workerHead, left + workerX, head, PRIO_X - workerX - 10,
                only.isPresent() ? Accent.palette().gold() : AccentFrame.label(), mouseX, mouseY);
        if (only.isPresent() && within(mouseX, mouseY, left + workerX, head, PRIO_X - workerX - 10, 10)) {
            graphics.setTooltipForNextFrame(font, Component.translatable(BookContent.WORKER_CLEAR_HINT), mouseX,
                    mouseY);
        }
        AccentFrame.text(graphics, font, Component.translatable(BookContent.COLUMN_PRIORITY), left + PRIO_X, head, 24,
                AccentFrame.label(), mouseX, mouseY);
        AccentFrame.text(graphics, font, Component.translatable(BookContent.COLUMN_ON), left + ON_X + 2, head, 24,
                AccentFrame.label(), mouseX, mouseY);
        if (total == 0) {
            AccentFrame.text(graphics, font, Component.translatable(BookContent.EMPTY), x + NAME_X, top + LIST_TOP + 6,
                    200, AccentFrame.label(), mouseX, mouseY);
        }
        for (int i = 0; i < ROWS; i++) {
            int index = scroll + i;
            if (total >= 0 && index >= total) {
                break;
            }
            int y = top + LIST_TOP + i * ROW;
            DetectPayloads.Entry entry = total < 0 ? null : entry(index);
            if (entry == null) {
                AccentFrame.text(graphics, font, Component.translatable(BookContent.LOADING), x + NAME_X, y + MID, 200,
                        AccentFrame.label(), mouseX, mouseY);
                continue;
            }
            row(graphics, entry, x, y, mouseX, mouseY);
            if (view.grouped()) {
                strip(graphics, index, entry, y, mouseX, mouseY);
            }
        }
        footer(graphics, mouseX, mouseY);
    }

    /** Where a row's name area ends: before the strip in a grouped view, before the worker column otherwise. */
    private int nameEnd() {
        return view.grouped() ? STRIP_X : WORKER_X;
    }

    /** A grouped row's machine icons, one per way to make its output; the one shown in the row is framed. */
    private void strip(GuiGraphicsExtractor graphics, int index, DetectPayloads.Entry shown, int y, int mouseX,
            int mouseY) {
        List<DetectPayloads.Entry> variants = variants(index);
        int icons = Math.min(STRIP_ICONS, variants.size());
        int iconY = y + (ROW - 18) / 2;
        for (int i = 0; i < icons; i++) {
            DetectPayloads.Entry variant = variants.get(i);
            int iconX = left + STRIP_X + i * STRIP_STEP;
            if (variant.bookId().equals(shown.bookId())) {
                graphics.fill(iconX - 1, iconY - 1, iconX + 17, iconY + 17, AccentFrame.accent());
            }
            graphics.fill(iconX, iconY, iconX + 16, iconY + 16, AccentFrame.slot());
            drawWorker(graphics, variant.worker(), iconX, iconY);
            if (within(mouseX, mouseY, iconX - 1, iconY - 1, STRIP_STEP, 18)) {
                List<Component> tip = new ArrayList<>(4);
                tip.add(workerName(variant.worker()));
                if (!variant.sources().isEmpty()) {
                    tip.add(Component.literal(String.join(", ", variant.sources())).withStyle(ChatFormatting.GRAY));
                }
                if (variant.rank() >= 0) {
                    tip.add(Component.translatable(BookContent.PREFERRED, variant.rank() + 1)
                            .withColor(AccentFrame.accent()));
                }
                tip.add(Component.translatable(BookContent.STRIP_HINT).withStyle(ChatFormatting.GRAY));
                graphics.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
            }
        }
        int more = ways(index) - icons;
        if (more > 0) {
            graphics.text(font, "+" + more, left + STRIP_X + icons * STRIP_STEP, y + MID, AccentFrame.label(), false);
        }
    }

    /** Draws worker {@code worker}'s block as a 16 px icon: a machine's block item, the Crafter's for the Crafter. */
    public static void drawWorker(GuiGraphicsExtractor graphics, WorkerType worker, int x, int y) {
        ItemStack icon = switch (worker) {
            case WorkerType.Crafter crafter -> new ItemStack(CrafterContent.CRAFTER.get());
            case WorkerType.Machine machine -> blockIcon(machine.target());
            case WorkerType.Generator generator -> blockIcon(generator.target());
        };
        graphics.item(icon, x, y);
    }

    private static ItemStack blockIcon(WorkerType.Target target) {
        if (target instanceof WorkerType.Target.Block block && BuiltInRegistries.BLOCK.containsKey(block.id())) {
            return new ItemStack(BuiltInRegistries.BLOCK.get(block.id()).asItem());
        }
        return ItemStack.EMPTY;
    }

    private void row(GuiGraphicsExtractor graphics, DetectPayloads.Entry entry, int x, int y, int mouseX, int mouseY) {
        boolean greyed = !entry.inBook();
        boolean off = !entry.enabled();
        if (greyed) {
            graphics.fill(x - 2, y - 1, x + LIST_WIDTH, y + ROW - 1, 0x40000000);
        } else if (within(mouseX, mouseY, x - 2, y - 1, LIST_WIDTH + 2, ROW)) {
            graphics.fill(x - 2, y - 1, x + LIST_WIDTH, y + ROW - 1, Accent.palette().hoverFill());
        }
        if (entry.reason().isPresent()) {
            graphics.fill(x - 2, y - 1, x + LIST_WIDTH, y + ROW - 1,
                    (Accent.palette().amber() & 0xFFFFFF) | 0x28000000);
        }
        if (canEdit && entry.selectable()) {
            drawCheck(graphics, x, y + (ROW - CHECK) / 2 - 1, entry.selected());
            if (within(mouseX, mouseY, x - 1, y, CHECK + 2, ROW - 2)) {
                graphics.setTooltipForNextFrame(font, Component.translatable(BookContent.SELECT_HINT), mouseX, mouseY);
            }
        }
        AccentFrame.slot(graphics, x + ICON_X, y + 2);
        KeyDisplay.draw(graphics, entry.mainOutput().key(), x + ICON_X, y + 2);
        int main = off ? AccentFrame.label() : AccentFrame.text();
        Component name = KeyDisplay.name(entry.mainOutput().key());
        if (entry.mainOutput().amount() > 1) {
            name = Component.literal(KeyDisplay.amount(entry.mainOutput().key(), entry.mainOutput().amount()) + " ")
                    .append(name);
        }
        int nameWidth = nameEnd() - MARGIN - 4 - NAME_X;
        AccentFrame.text(graphics, font, name, x + NAME_X, y + 1, nameWidth, main, mouseX, mouseY);
        if (within(mouseX, mouseY, x + CHECK + 2, y, nameEnd() - MARGIN - 6 - CHECK, ROW - 2)) {
            graphics.setComponentTooltipForNextFrame(font, recipeTooltip(entry), mouseX, mouseY);
        }
        // A recipe with a reason (it cannot run) gets an amber tint and the reason in place of its source.
        if (entry.reason().isPresent()) {
            AccentFrame.text(graphics, font, Component.translatable(entry.reason().get().key()), x + NAME_X, y + 11,
                    nameWidth, Accent.palette().amber(), mouseX, mouseY);
        } else {
            AccentFrame.text(graphics, font, sourceLine(entry), x + NAME_X, y + 11, nameWidth,
                    greyed ? Accent.palette().dim() : AccentFrame.label(), mouseX, mouseY);
        }
        if (!view.grouped()) {
            AccentFrame.text(graphics, font, workerName(entry.worker()), left + WORKER_X, y + MID,
                    PRIO_X - WORKER_X - 10, main, mouseX, mouseY);
            if (within(mouseX, mouseY, left + WORKER_X, y, PRIO_X - WORKER_X - 10, ROW - 2)
                    && view.worker().isEmpty()) {
                graphics.setTooltipForNextFrame(font, Component.translatable(BookContent.WORKER_HINT), mouseX, mouseY);
            }
        }
        if (priorityRow == null || !priorityRow.bookId().equals(entry.bookId())) {
            String prio = Integer.toString(entry.priority());
            graphics.text(font, prio, left + PRIO_X + 8 - font.width(prio) / 2, y + MID, main, false);
            if (entry.inBook() && changes() && within(mouseX, mouseY, left + PRIO_X - 6, y, 34, ROW - 2)) {
                graphics.setTooltipForNextFrame(font, Component.translatable(BookContent.PRIORITY_HINT), mouseX,
                        mouseY);
            }
        }
        drawSwitch(graphics, entry, left + ON_X, y + MID, mouseX, mouseY);
    }

    /** Where the recipe came from and its mods: "Detected · minecraft, moda". */
    private static Component sourceLine(DetectPayloads.Entry entry) {
        MutableComponent line = Component.translatable(BookContent.source(entry.source()));
        if (!entry.sources().isEmpty()) {
            line.append(" · " + String.join(", ", entry.sources()));
        }
        return line;
    }

    /**
     * The row's tooltip (design item 6): the worker, what goes in and what comes out (by-products with their chance),
     * the preferred place, then what a click does.
     */
    private static List<Component> recipeTooltip(DetectPayloads.Entry entry) {
        List<Component> tip = new ArrayList<>(entry.inputs().size() + entry.outputs().size() + 5);
        tip.add(workerName(entry.worker()).copy().withColor(AccentFrame.accent()));
        if (!entry.inputs().isEmpty()) {
            tip.add(Component.translatable(BookContent.TIP_IN).withStyle(ChatFormatting.GRAY));
            for (PatternOutput input : entry.inputs()) {
                tip.add(Component.literal(" " + KeyDisplay.amount(input.key(), input.amount()) + " x ")
                        .append(KeyDisplay.name(input.key())));
            }
        }
        tip.add(Component.translatable(BookContent.TIP_OUT).withStyle(ChatFormatting.GRAY));
        for (PatternOutput output : entry.outputs()) {
            MutableComponent line = Component.literal(" " + KeyDisplay.amount(output.key(), output.amount()) + " x ")
                    .append(KeyDisplay.name(output.key()));
            if (!output.guaranteed()) {
                line.append(" (" + Math.round(output.chance() * 100) + "%)");
            }
            tip.add(line);
        }
        if (entry.rank() >= 0) {
            tip.add(Component.translatable(BookContent.PREFERRED, entry.rank() + 1).withColor(AccentFrame.accent()));
        }
        tip.add(Component.translatable(BookContent.OPEN_HINT).withStyle(ChatFormatting.GRAY));
        return tip;
    }

    /** A select box: an outlined square, filled while {@code on}. */
    private static void drawCheck(GuiGraphicsExtractor graphics, int x, int y, boolean on) {
        graphics.fill(x, y, x + CHECK, y + CHECK, AccentFrame.outline());
        graphics.fill(x + 1, y + 1, x + CHECK - 1, y + CHECK - 1, AccentFrame.slot());
        if (on) {
            graphics.fill(x + 2, y + 2, x + CHECK - 2, y + CHECK - 2, AccentFrame.barTop());
        }
    }

    private void drawSwitch(GuiGraphicsExtractor graphics, DetectPayloads.Entry entry, int x, int y, int mouseX,
            int mouseY) {
        boolean on = entry.enabled();
        boolean live = switchable(entry);
        graphics.fill(x, y, x + SWITCH_WIDTH, y + 8, AccentFrame.outline());
        graphics.fill(x + 1, y + 1, x + SWITCH_WIDTH - 1, y + 7, on ? AccentFrame.accentDim() : AccentFrame.slot());
        int knob = on ? x + SWITCH_WIDTH - 7 : x + 1;
        graphics.fill(knob, y + 1, knob + 6, y + 7,
                live ? (on ? AccentFrame.barTop() : AccentFrame.label()) : Accent.palette().dim());
        if (within(mouseX, mouseY, x - 2, y - 3, SWITCH_WIDTH + 4, 14)) {
            List<Component> lines = new ArrayList<>(2);
            if (on) {
                lines.add(Component.translatable(BookContent.TOGGLE_ON));
            } else if (entry.inBook()) {
                lines.add(Component.translatable(BookContent.TOGGLE_OFF));
            } else {
                lines.add(Component.translatable(BookContent.TOGGLE_DETECTED));
                if (live) {
                    lines.add(Component.translatable(BookContent.TOGGLE_ADD).withColor(AccentFrame.label()));
                }
            }
            Component blocked = blocked(entry);
            if (blocked != null) {
                lines.add(blocked.copy().withColor(Accent.palette().amber()));
            }
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }

    /** Why the switch of {@code entry} does nothing, or null when it works. */
    private @Nullable Component blocked(DetectPayloads.Entry entry) {
        if (switchable(entry)) {
            return null;
        }
        if (!canEdit) {
            return Component.translatable(BookContent.VIEW_ONLY);
        }
        Component banner = banner();
        if (banner != null) {
            return banner;
        }
        return entry.reason().isPresent() ? Component.translatable(entry.reason().get().key()) : null;
    }

    /** The library banner, or null while the book takes changes. */
    private @Nullable Component banner() {
        return switch (library.state()) {
            case READY -> null;
            case NO_LIBRARY -> Component.translatable(BookContent.BANNER_NO_LIBRARY);
            case CONFLICT -> Component.translatable(BookContent.BANNER_CONFLICT);
            case FULL -> Component.translatable(BookContent.BANNER_FULL);
            case OVER -> Component.translatable(BookContent.BANNER_OVER);
        };
    }

    private void footer(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = left + MARGIN;
        int y = top + HEIGHT - MARGIN - 9;
        Component count = Component.translatable(BookContent.COUNT, library.size(), library.capacity());
        int countWidth = font.width(count);
        graphics.text(font, count, left + WIDTH - MARGIN - countWidth, y, AccentFrame.label(), false);
        Component banner = total < 0 ? null : banner();
        Component said = message != null && ticks < messageUntil ? message : null;
        int room = WIDTH - 2 * MARGIN - countWidth - 6;
        Component text = said != null ? said : banner;
        if (text != null) {
            graphics.fill(x - 2, y - 2, x + room, y + 9, Accent.withAlpha(Accent.palette().amber(), 0x40));
            AccentFrame.text(graphics, font, text, x, y, room - 2, Accent.palette().amber(), mouseX, mouseY);
        } else if (canEdit && selected > 0) {
            AccentFrame.text(graphics, font, Component.translatable(BookContent.SELECTED, selected), x, y, room,
                    AccentFrame.accent(), mouseX, mouseY);
        } else {
            AccentFrame.text(graphics, font,
                    Component.translatable(canEdit || total < 0 ? BookContent.GREYED : BookContent.VIEW_ONLY), x, y,
                    room, AccentFrame.label(), mouseX, mouseY);
        }
    }

    private static boolean within(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** The name a worker type shows: the Crafter, a machine block's name, a group's label. */
    public static Component workerName(WorkerType worker) {
        return switch (worker) {
            case WorkerType.Crafter crafter -> Component.translatable(BookContent.WORKER_CRAFTER);
            case WorkerType.Machine machine -> targetName(machine.target());
            case WorkerType.Generator generator -> targetName(generator.target());
        };
    }

    private static Component targetName(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.Block block -> BuiltInRegistries.BLOCK.containsKey(block.id())
                    ? BuiltInRegistries.BLOCK.get(block.id()).getName()
                    : Component.literal(block.id().toString());
            case WorkerType.Target.Group group -> Component.literal(group.label());
            case WorkerType.Target.RecipeType type -> Component.literal(type.id().toString());
        };
    }
}
