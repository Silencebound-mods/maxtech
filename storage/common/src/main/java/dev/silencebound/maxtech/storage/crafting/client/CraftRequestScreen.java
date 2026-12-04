package dev.silencebound.maxtech.storage.crafting.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentToast;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.book.BookContent;
import dev.silencebound.maxtech.storage.crafting.book.RecipeFinder;
import dev.silencebound.maxtech.storage.crafting.book.client.RecipeBookScreen;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
import net.minecraft.Util;
import net.minecraft.network.chat.MutableComponent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.RowLayout;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.api.client.gui.input.ButtonPress;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.storage.crafting.order.OrderList;
import dev.silencebound.maxtech.storage.crafting.order.client.OrderScreen;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.request.CraftDestinations;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Requests a craft on one screen (audit 2026-12-03): the amount (a number field between -100/-10/-1 and +1/+10/+100,
 * shift for ten times the step) over the server's plan as a grid of tiles, one per item, with what comes from storage,
 * what is crafted and what is missing (those first). The plan is made again 300 ms after the last change to the amount.
 * Extended mode adds the tree ({@link PlanTreeWidget}) as a second view, a CPU tier choice and "Start partial" for a
 * plan with missing items; classic mode shows the tiles and starts only a complete plan. A "deliver to" dropdown beside
 * the view switch picks where the finished items go ({@link CraftDestinations}). Start queues the job and switches to
 * the jobs screen. Client only.
 */
public final class CraftRequestScreen extends TerminalSubScreen {
    public static final int WIDTH = 256;
    public static final int HEIGHT = 282;
    private static final int MARGIN = 8;
    /** Header row at 8, amount row at 28, options row at 48, each 16 high with 4 between. */
    private static final int AMOUNT_Y = 28;
    private static final int OPTIONS_Y = 48;
    private static final int GRID_Y = 68;
    /** Ticks after the last amount change before the plan is made again (300 ms). */
    private static final int REPLAN_TICKS = 6;
    private static final int AMOUNT_STEP_WIDTH = 26;
    private static final int AMOUNT_BOX_WIDTH = 56;
    private static final int GRID_HEIGHT = GridPanel.MAX_ROWS * TileGridWidget.TILE_HEIGHT + 2;
    /** Everything but the grid: its height stays when a short window takes grid rows away. */
    static final int FIXED_HEIGHT = HEIGHT - GRID_HEIGHT;
    private static final int[] STEPS = {100, 10, 1};
    private static final int CPU_WIDTH = 84;
    /** The CPU tiers a request can ask for: 0 is automatic. */
    private static final int CPU_TIERS = 4;
    /** The offer's head line and rows (two text lines and an icon) when the book has no recipe. */
    private static final int PICK_HEAD = 12;
    private static final int PICK_ROW = 21;
    /** How long the toast with Undo shows after a recipe was added for a request. */
    private static final int UNDO_MILLIS = 8000;

    private final StoredKey<?> key;
    private final long initialAmount;
    /** An order list's requests (M7C item 6), empty for a single request. */
    private final List<CraftingPlanner.Root> order;
    /** The order list's text, for going back to it. */
    private final String orderText;
    private @Nullable EditBox amount;
    private String amountText;
    private @Nullable TileGridWidget tiles;
    private @Nullable PlanTreeWidget tree;
    private boolean treeView;
    private int cpuTier;
    /** Where the finished items go, as {@link CraftDestinations} numbers the choices. */
    private int deliverTo = CraftDestinations.STORAGE;
    private int shownVersion = -1;
    private @Nullable UUID jobBefore;
    private boolean started;
    /** The debounce of a changed amount; one plan in flight, the latest amount sent once its answer is in. */
    private final ReplanTimer replan = new ReplanTimer(REPLAN_TICKS);
    /**
     * The book has no recipe for the key (finding design, item 7): the grid shows the recipes the network's machines
     * could use, Start adds the chosen one and starts the craft.
     */
    private boolean finding;
    private RecipeFinder.@Nullable Found offer;
    private int chosen = -1;
    private boolean askedOffer;
    /** A pick went out and its plan has not come back. */
    private boolean pickPending;
    private RecipeFinder.@Nullable Picked lastPicked;
    private final AccentToast toast = new AccentToast();
    private long undoUntil;
    private @Nullable AccentButton undoButton;

    /**
     * @param autoPlan
     *            plan {@code initialAmount} at once (a recipe viewer asked for exactly that much); otherwise the first
     *            plan follows 300 ms after opening, like after any change
     */
    public CraftRequestScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            StoredKey<?> key, long initialAmount, boolean autoPlan) {
        this(menu, parent, terminalTitle, key, initialAmount, autoPlan, List.of(), "");
    }

    private CraftRequestScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            StoredKey<?> key, long initialAmount, boolean autoPlan, List<CraftingPlanner.Root> order,
            String orderText) {
        super(order.isEmpty()
                ? Component.translatable(RequestContent.REQUEST_TITLE_KEY, KeyDisplay.name(key))
                : Component.translatable(OrderList.ORDER_TITLE_KEY, order.size()), menu, parent, terminalTitle, WIDTH,
                HEIGHT);
        this.order = List.copyOf(order);
        this.orderText = orderText;
        this.key = key;
        this.finding = order.isEmpty() && !menu.craftingData().isCraftable(key);
        this.lastPicked = RecipeFinder.picked(menu.containerId);
        this.initialAmount = Math.clamp(initialAmount, 1, CraftingSession.MAX_AMOUNT);
        this.amountText = Long.toString(this.initialAmount);
        if (autoPlan) {
            plan();
        } else {
            // Opened from a terminal click: a moment to type an amount before the first plan.
            replan.arm();
        }
    }

    /**
     * Plans the order list {@code roots} (M7C item 6) at once and shows its plan; Back returns to the order list with
     * {@code text}.
     */
    public static CraftRequestScreen order(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            List<CraftingPlanner.Root> roots, String text) {
        CraftingPlanner.Root first = roots.getFirst();
        return new CraftRequestScreen(menu, parent, terminalTitle, first.key(), first.amount(), true, roots, text);
    }

    private CraftingClientData data() {
        return menu.craftingData();
    }

    @Override
    protected void init() {
        super.init();
        amount = null;
        tiles = null;
        tree = null;
        shownVersion = -1;
        initPlan();
    }

    private void initPlan() {
        int gridY = top + GRID_Y;
        int gridHeight = gridHeight();
        TileGridWidget grid = new TileGridWidget(font, left + MARGIN, gridY, WIDTH - 2 * MARGIN, gridHeight, 2);
        tiles = addRenderableWidget(grid);
        PlanTreeWidget widget = new PlanTreeWidget(font, left + MARGIN, gridY, WIDTH - 2 * MARGIN,
                gridHeight / PlanTreeWidget.ROW * PlanTreeWidget.ROW);
        tree = addRenderableWidget(widget);
        showView();
        if (order.isEmpty()) {
            initAmount();
        }
        addRenderableWidget(AccentButton.dynamic(left + WIDTH - MARGIN - 40, top + 8, 40, 16,
                () -> Component.translatable(treeView ? RequestContent.VIEW_TILES_KEY : RequestContent.VIEW_TREE_KEY),
                this::treeAvailable, input -> {
                    treeView = !treeView;
                    showView();
                }));
        int deliverWidth = WIDTH - 2 * MARGIN - CPU_WIDTH - 4;
        AccentDropdown deliver = new AccentDropdown(left + MARGIN + CPU_WIDTH + 4, top + OPTIONS_Y, deliverWidth, 16,
                Component.empty(), () -> CraftDestinations.LABEL + destinations().size(), this::deliverTo,
                this::deliverLabel, choice -> deliverTo = choice);
        deliver.setTooltip(Tooltip.create(Component.translatable(CraftDestinations.HINT_KEY)));
        addRenderableWidget(deliver);
        int buttonY = top + panelHeight - MARGIN - 16;
        addBackButton(left + MARGIN, buttonY);
        AccentDropdown cpu = new AccentDropdown(left + MARGIN, top + OPTIONS_Y, CPU_WIDTH, 16, Component.empty(),
                () -> CPU_TIERS, () -> extended() ? cpuTier : 0, CraftRequestScreen::cpuLabel, tier -> cpuTier = tier)
                .enabled(this::extended);
        cpu.setTooltip(Tooltip.create(Component.translatable(RequestContent.CPU_HINT_KEY)));
        addRenderableWidget(cpu);
        addRenderableWidget(AccentButton.dynamic(left + WIDTH - MARGIN - 80, buttonY, 80, 16, this::startLabel,
                this::canStart, input -> start()));
        Component undo = Component.translatable(BookContent.PICK_UNDO);
        int undoWidth = AccentButton.width(font, undo);
        AccentButton undoNow = new AccentButton(left + WIDTH - MARGIN - 80 - 4 - undoWidth, buttonY, undoWidth, 16,
                undo, this::undoShown, this::undo);
        undoNow.tooltip(Component.translatable(BookContent.PICK_UNDO_HINT));
        undoNow.visible = undoShown();
        undoButton = addRenderableWidget(undoNow);
        if (finding && !askedOffer) {
            askedOffer = true;
            Platform.get().network().sendToServer(new RecipeFinder.Find(menu.containerId, key));
        }
    }

    private boolean undoShown() {
        return Util.getMillis() < undoUntil;
    }

    /** Takes the pick back: the server cancels its job and removes the recipe; the screen offers recipes again. */
    private void undo() {
        Platform.get().network().sendToServer(new RecipeFinder.Undo(menu.containerId));
        undoUntil = 0;
        toast.hide();
        started = false;
        pickPending = false;
        finding = true;
        offer = null;
        chosen = -1;
        data().clearPlan();
        Platform.get().network().sendToServer(new RecipeFinder.Find(menu.containerId, key));
        showView();
    }

    @Override
    protected int panelHeight(int screenHeight) {
        return GridPanel.panelHeight(screenHeight, FIXED_HEIGHT);
    }

    private int gridHeight() {
        return panelHeight - FIXED_HEIGHT;
    }

    private boolean extended() {
        PlanView plan = data().plan();
        return plan != null && plan.extended();
    }

    private boolean treeAvailable() {
        PlanView plan = data().plan();
        return plan != null && plan.extended() && !plan.nodes().isEmpty();
    }

    /** The amount row: -100, -10, -1, the number field, +1, +10, +100, centred under the header. */
    private void initAmount() {
        int width = 2 * STEPS.length * AMOUNT_STEP_WIDTH + AMOUNT_BOX_WIDTH + 2 * STEPS.length * 2;
        RowLayout row = RowLayout.at(left + (WIDTH - width) / 2);
        int y = top + AMOUNT_Y;
        for (int i = 0; i < STEPS.length; i++) {
            int by = STEPS[i];
            addRenderableWidget(AccentButton.dynamic(row.next(AMOUNT_STEP_WIDTH), y, AMOUNT_STEP_WIDTH, 16,
                    () -> Component.literal("-" + by), () -> true, input -> add(-by, input)));
        }
        EditBox box = new EditBox(font, row.next(AMOUNT_BOX_WIDTH), y + 2, AMOUNT_BOX_WIDTH, 12,
                Component.translatable(RequestContent.AMOUNT_KEY));
        box.setMaxLength(10);
        box.setFilter(text -> text.isEmpty() || text.chars().allMatch(Character::isDigit));
        box.setValue(amountText);
        box.setResponder(this::amountChanged);
        box.setTextColor(AccentFrame.text());
        box.setTooltip(Tooltip.create(Component.translatable(RequestContent.AMOUNT_HINT_KEY)));
        amount = addRenderableWidget(box);
        setInitialFocus(box);
        for (int i = STEPS.length - 1; i >= 0; i--) {
            int by = STEPS[i];
            addRenderableWidget(AccentButton.dynamic(row.next(AMOUNT_STEP_WIDTH), y, AMOUNT_STEP_WIDTH, 16,
                    () -> Component.literal("+" + by), () -> true, input -> add(by, input)));
        }
    }

    private void amountChanged(String text) {
        amountText = text;
        if (amountValue() > 0) {
            replan.arm();
        } else {
            // Nothing to craft: no plan, and Start stays off.
            replan.cancel();
            data().clearPlan();
        }
    }

    private void showView() {
        boolean showTree = treeView && treeAvailable() && !finding;
        if (tiles != null) {
            tiles.visible = !showTree && !finding;
        }
        if (tree != null) {
            tree.visible = showTree;
        }
    }

    private List<DeviceLabel> destinations() {
        return CraftDestinations.shown(menu.containerId);
    }

    /** The delivery choice, back to storage when the label list it pointed at got shorter. */
    private int deliverTo() {
        if (deliverTo >= CraftDestinations.LABEL + destinations().size()) {
            deliverTo = CraftDestinations.STORAGE;
        }
        return deliverTo;
    }

    private Component deliverLabel(int choice) {
        if (choice == CraftDestinations.STORAGE) {
            return Component.translatable(CraftDestinations.STORAGE_KEY);
        }
        if (choice == CraftDestinations.PLAYER) {
            return Component.translatable(CraftDestinations.PLAYER_KEY);
        }
        return Component.translatable(CraftDestinations.LABEL_KEY,
                destinations().get(choice - CraftDestinations.LABEL).component());
    }

    private static Component cpuLabel(int tier) {
        return tier == 0
                ? Component.translatable(RequestContent.CPU_AUTO_KEY)
                : Component.translatable(RequestContent.CPU_TIER_KEY, tier);
    }

    private boolean partial(PlanView plan) {
        return plan.status() == PlanView.Status.MISSING && plan.extended();
    }

    private Component startLabel() {
        if (finding) {
            return Component.translatable(BookContent.PICK_START);
        }
        PlanView plan = data().plan();
        return Component.translatable(
                plan != null && partial(plan) ? RequestContent.START_PARTIAL_KEY : RequestContent.START_KEY);
    }

    private void add(int by, ButtonPress input) {
        long step = input.hasShiftDown() ? by * 10L : by;
        long next = Math.clamp(Math.max(0, amountValue()) + step, 1, CraftingSession.MAX_AMOUNT);
        amountText = Long.toString(next);
        EditBox box = amount;
        if (box != null) {
            box.setValue(amountText);
        }
    }

    private long amountValue() {
        if (amountText.isEmpty()) {
            return 0;
        }
        try {
            return Math.min(CraftingSession.MAX_AMOUNT, Long.parseLong(amountText));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void plan() {
        long value = amountValue();
        if (value <= 0 || finding) {
            return;
        }
        int request = data().newRequest();
        if (!order.isEmpty()) {
            Platform.get().network().sendToServer(new OrderList.Plan(menu.containerId, request, order));
            return;
        }
        Platform.get().network().sendToServer(new RequestPayloads.Request(menu.containerId, RequestPayloads.Action.PLAN,
                request, Optional.of(key), value, Optional.empty()));
    }

    @Override
    protected void back() {
        if (!order.isEmpty() && minecraft != null) {
            minecraft.setScreen(new OrderScreen(menu, parentTerminal(), terminalTitle(), orderText));
            return;
        }
        super.back();
    }

    private boolean canStart() {
        if (finding) {
            RecipeFinder.Found shown = offer;
            return shown != null && shown.canPick() && chosen >= 0 && chosen < shown.candidates().size() && !started
                    && amountValue() > 0;
        }
        PlanView plan = data().plan();
        return plan != null && (plan.complete() || partial(plan)) && !data().planning() && !started && !replan.armed()
                && amountValue() > 0;
    }

    private void start() {
        jobBefore = data().job();
        started = true;
        data().clearNotice();
        int tier = extended() ? cpuTier : 0;
        RecipeFinder.Found shown = offer;
        if (finding && shown != null && chosen >= 0 && chosen < shown.candidates().size()) {
            pickPending = true;
            Platform.get().network().sendToServer(new RecipeFinder.Pick(menu.containerId, key,
                    shown.candidates().get(chosen).bookId(), amountValue(), data().newRequest(), tier, deliverTo()));
            return;
        }
        Platform.get().network().sendToServer(new RequestPayloads.Request(menu.containerId,
                RequestPayloads.Action.START, deliverTo(), Optional.empty(), tier, Optional.empty()));
    }

    @Override
    public void tick() {
        super.tick();
        CraftingClientData data = data();
        receiveFinder(data);
        AccentButton undoShownButton = undoButton;
        if (undoShownButton != null) {
            undoShownButton.visible = undoShown();
        }
        if (started && data.job() != null && !data.job().equals(jobBefore) && minecraft != null && !undoShown()) {
            minecraft.setScreen(new CraftingJobsScreen(menu, parentTerminal(), terminalTitle()));
            return;
        }
        if (started && data.notice() != null) {
            // The start was refused; the notice says why.
            started = false;
            pickPending = false;
        }
        if (replan.tick(data.planning())) {
            plan();
        }
        if (shownVersion != data.version()) {
            shownVersion = data.version();
            PlanView plan = data.plan();
            if (tiles != null) {
                tiles.setTiles(plan == null ? List.of() : missingFirst(plan.tiles()), TileGridWidget.Kind.PLAN);
            }
            if (tree != null) {
                tree.setView(plan);
            }
            showView();
        }
    }

    /** Takes in the offer, the pick's answer and the plan after a pick. */
    // Each payload arrives as a new object; identity is the cheap per-tick check for a new one.
    @SuppressWarnings("ReferenceEquality")
    private void receiveFinder(CraftingClientData data) {
        RecipeFinder.Found got = RecipeFinder.found(menu.containerId);
        if (finding && got != null && got != offer && got.key().equals(key)) {
            offer = got;
            // The preferred recipe is chosen; Start adds it without asking (design item 7).
            chosen = got.auto();
        }
        RecipeFinder.Picked pick = RecipeFinder.picked(menu.containerId);
        if (pick != null && pick != lastPicked) {
            lastPicked = pick;
            if (pickPending) {
                RecipeFinder.Found shown = offer;
                Component detail = Component.empty();
                if (shown != null) {
                    for (DetectPayloads.Entry entry : shown.candidates()) {
                        if (entry.bookId().equals(pick.bookId())) {
                            detail = RecipeBookScreen.workerName(entry.worker());
                        }
                    }
                }
                long now = Util.getMillis();
                toast.show(Component.translatable(BookContent.PICK_ADDED), detail, AccentToast.Kind.INFO, now,
                        UNDO_MILLIS);
                undoUntil = now + UNDO_MILLIS;
                finding = false;
                showView();
            }
        }
        if (pickPending && !finding && data.plan() != null && !data.planning()) {
            pickPending = false;
            PlanView plan = data.plan();
            if (plan != null && !plan.complete()) {
                // The plan lacks items: it stays for the player to look at, start partial or change the amount.
                started = false;
            }
        }
    }

    /** The tiles with those that lack items first (they are tinted), the rest in the plan's order. */
    static List<PlanView.Tile> missingFirst(List<PlanView.Tile> tiles) {
        List<PlanView.Tile> out = new ArrayList<>(tiles.size());
        for (PlanView.Tile tile : tiles) {
            if (tile.missing() > 0) {
                out.add(tile);
            }
        }
        for (PlanView.Tile tile : tiles) {
            if (tile.missing() <= 0) {
                out.add(tile);
            }
        }
        return out;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        RecipeFinder.Found shown = offer;
        if (finding && shown != null && event.button() == 0) {
            int row = pickRow(event.x(), event.y());
            if (row >= 0 && row < shown.candidates().size()) {
                chosen = row;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** The offer's row at a screen point, or -1. */
    private int pickRow(double x, double y) {
        int listTop = top + GRID_Y + PICK_HEAD;
        if (x < left + MARGIN || x >= left + WIDTH - MARGIN || y < listTop) {
            return -1;
        }
        int row = (int) (y - listTop) / PICK_ROW;
        return row < pickRows() ? row : -1;
    }

    private int pickRows() {
        return Math.max(1, (gridHeight() - PICK_HEAD) / PICK_ROW);
    }

    /** The offer in the grid's place: a line on top, then one row per recipe with its machine, inputs and mods. */
    private void extractOffer(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = left + MARGIN;
        int y = top + GRID_Y;
        int width = WIDTH - 2 * MARGIN;
        RecipeFinder.Found shown = offer;
        Component head;
        if (shown == null) {
            head = Component.translatable(BookContent.LOADING);
        } else if (shown.candidates().isEmpty()) {
            head = Component.translatable(BookContent.PICK_NONE);
        } else if (!shown.canPick()) {
            head = Component.translatable(BookContent.PICK_CANNOT);
        } else {
            head = Component.translatable(shown.auto() >= 0 ? BookContent.PICK_AUTO : BookContent.PICK_CHOOSE);
        }
        AccentFrame.text(graphics, font, head, x, y + 1, width, AccentFrame.label(), mouseX, mouseY);
        if (shown == null) {
            return;
        }
        int rows = Math.min(pickRows(), shown.candidates().size());
        for (int i = 0; i < rows; i++) {
            DetectPayloads.Entry entry = shown.candidates().get(i);
            int rowY = y + PICK_HEAD + i * PICK_ROW;
            if (i == chosen) {
                graphics.fill(x - 1, rowY, x + width, rowY + PICK_ROW - 1, AccentFrame.accentDim());
            } else if (pickRow(mouseX, mouseY) == i) {
                graphics.fill(x - 1, rowY, x + width, rowY + PICK_ROW - 1, Accent.palette().hoverFill());
            }
            AccentFrame.slot(graphics, x + 1, rowY + 2);
            RecipeBookScreen.drawWorker(graphics, entry.worker(), x + 1, rowY + 2);
            MutableComponent name = RecipeBookScreen.workerName(entry.worker()).copy();
            if (entry.rank() >= 0) {
                name.append(" ").append(Component.translatable(BookContent.PREFERRED, entry.rank() + 1)
                        .withColor(AccentFrame.accent()));
            }
            AccentFrame.text(graphics, font, name, x + 22, rowY + 1, width - 24, AccentFrame.text(), mouseX, mouseY);
            AccentFrame.text(graphics, font, inputsLine(entry), x + 22, rowY + 11, width - 24, AccentFrame.label(),
                    mouseX, mouseY);
        }
    }

    /** "2 Raw Iron, 1 Coal · minecraft": what goes in per craft and the recipe's mods. */
    private static Component inputsLine(DetectPayloads.Entry entry) {
        MutableComponent line = Component.empty();
        for (int i = 0; i < entry.inputs().size(); i++) {
            PatternOutput input = entry.inputs().get(i);
            if (i > 0) {
                line.append(", ");
            }
            line.append(KeyDisplay.amount(input.key(), input.amount()) + " ").append(KeyDisplay.name(input.key()));
        }
        if (!entry.sources().isEmpty()) {
            line.append(" · " + String.join(", ", entry.sources()));
        }
        return line;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && canStart() && amount != null && amount.isFocused()) {
            start();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        KeyDisplay.draw(graphics, key, left + MARGIN, top + 8);
        Component header = order.isEmpty() ? KeyDisplay.name(key) : OrderList.summary(order, order.size());
        // The header has the whole row but the Tree/Tiles button.
        AccentFrame.text(graphics, font, header, left + MARGIN + 20, top + 12, WIDTH - 2 * MARGIN - 20 - 44,
                AccentFrame.text(), mouseX, mouseY);
        if (finding) {
            extractOffer(graphics, mouseX, mouseY);
        }
        toast.draw(graphics, font, left + WIDTH - MARGIN, top + GRID_Y + gridHeight(), Util.getMillis());
        CraftingClientData data = data();
        PlanView plan = finding ? null : data.plan();
        int statusY = top + GRID_Y + gridHeight() + 4;
        int infoY = statusY + 11;
        int noticeY = infoY + 11;
        if (data.planning()) {
            TextScale.text(graphics, font, Component.translatable(RequestContent.PLANNING_KEY), left + MARGIN, statusY,
                    AccentFrame.label(), false);
        } else if (plan != null) {
            Component status = plan.status() == PlanView.Status.MISSING
                    ? missingLine(plan)
                    : Component.translatable(statusKey(plan.status()));
            int colour = plan.complete() ? StatusPalette.good() : StatusPalette.bad();
            status = Component
                    .literal(StatusPalette.mark(plan.complete() ? StatusPalette.Tone.GOOD : StatusPalette.Tone.BAD))
                    .append(status);
            Component estimate = plan.ticks() >= 0
                    ? Component.translatable(RequestContent.ESTIMATE_KEY, PlanLayout.duration(plan.ticks()))
                    : plan.extended() && !plan.nodes().isEmpty()
                            ? Component.translatable(RequestContent.ESTIMATE_UNKNOWN_KEY)
                            : Component.empty();
            int estimateX = left + WIDTH - MARGIN - font.width(estimate);
            TextScale.text(graphics, font, estimate, estimateX, statusY, AccentFrame.label(), false);
            AccentFrame.text(graphics, font, status, left + MARGIN, statusY, estimateX - 6 - left - MARGIN, colour,
                    mouseX, mouseY);
        }
        extractNotice(graphics, noticeY, mouseX, mouseY);
        if (plan != null) {
            Component info = null;
            if (plan.stale()) {
                info = Component.translatable(RequestContent.STALE_KEY);
            } else if (partial(plan)) {
                info = Component.translatable(RequestContent.PARTIAL_HINT_KEY);
            } else if (treeView && plan.hidden() > 0 && !plan.nodes().isEmpty()) {
                info = Component.translatable(RequestContent.HIDDEN_KEY, plan.hidden());
            }
            if (info != null) {
                AccentFrame.text(graphics, font, info, left + MARGIN, infoY, WIDTH - 2 * MARGIN, AccentFrame.label(),
                        mouseX, mouseY);
            }
        }
        if (tiles != null && tiles.visible) {
            tiles.extractTooltip(graphics, mouseX, mouseY);
        }
        if (tree != null && tree.visible) {
            tree.extractTooltip(graphics, mouseX, mouseY);
        }
    }

    /** "Some items are missing (3): Iron Ingot x 12": the count and the first missing item. */
    private static Component missingLine(PlanView plan) {
        if (plan.missing().isEmpty()) {
            return Component.translatable(RequestContent.MISSING_WARNING_KEY, 0);
        }
        PlanView.Missing first = plan.missing().getFirst();
        return Component.translatable(RequestContent.MISSING_FIRST_KEY, plan.missing().size(),
                KeyDisplay.name(first.key()), KeyDisplay.amount(first.key(), first.count()));
    }

    /** Draws the last notice below the plan's lines, above the buttons. */
    private void extractNotice(GuiGraphicsExtractor graphics, int y, int mouseX, int mouseY) {
        String notice = data().notice();
        if (notice == null) {
            return;
        }
        Component text = Component.literal(StatusPalette.mark(StatusPalette.Tone.BAD))
                .append(Component.translatable(notice));
        AccentFrame.text(graphics, font, text, left + MARGIN, y, WIDTH - 2 * MARGIN, StatusPalette.bad(), mouseX,
                mouseY);
    }

    static String statusKey(PlanView.Status status) {
        return switch (status) {
            case COMPLETE -> RequestContent.STATUS_COMPLETE_KEY;
            case MISSING -> RequestContent.STATUS_MISSING_KEY;
            case TOO_MANY_NODES -> RequestContent.STATUS_TOO_MANY_KEY;
            case TIME_LIMIT -> RequestContent.STATUS_TIME_KEY;
            case ERROR -> RequestContent.STATUS_ERROR_KEY;
        };
    }
}
