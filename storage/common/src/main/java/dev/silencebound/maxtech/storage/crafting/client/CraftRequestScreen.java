package dev.silencebound.maxtech.storage.crafting.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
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
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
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
        boolean showTree = treeView && treeAvailable();
        if (tiles != null) {
            tiles.visible = !showTree;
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
        if (value <= 0) {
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
        PlanView plan = data().plan();
        return plan != null && (plan.complete() || partial(plan)) && !data().planning() && !started && !replan.armed()
                && amountValue() > 0;
    }

    private void start() {
        jobBefore = data().job();
        started = true;
        data().clearNotice();
        int tier = extended() ? cpuTier : 0;
        Platform.get().network().sendToServer(new RequestPayloads.Request(menu.containerId,
                RequestPayloads.Action.START, deliverTo(), Optional.empty(), tier, Optional.empty()));
    }

    @Override
    public void tick() {
        super.tick();
        CraftingClientData data = data();
        if (started && data.job() != null && !data.job().equals(jobBefore) && minecraft != null) {
            minecraft.setScreen(new CraftingJobsScreen(menu, parentTerminal(), terminalTitle()));
            return;
        }
        if (started && data.notice() != null) {
            // The start was refused; the notice says why.
            started = false;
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
        CraftingClientData data = data();
        PlanView plan = data.plan();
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
