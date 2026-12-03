package dev.silencebound.maxtech.storage.crafting.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.StatusLine;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import dev.silencebound.maxtech.storage.terminal.client.TerminalSubScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The crafting status screen, laid out like AE2's: one job at a time, the arrows cycling through the network's jobs
 * (those on a CPU first, then those waiting for one), its CPU, a progress bar and a live tile grid per item: "Crafting"
 * (in machines now), "Scheduled" (still to send), "Waiting" for items storage lacks (amber) and "Stored" (held in the
 * CPU). Extended mode adds the tree ({@link PlanTreeWidget}, counting crafts down) as a second view and Resume for a
 * partial job. The server sends the job list while this screen is open, the watched job's tiles and its tree's progress
 * as deltas. Client only.
 */
public final class CraftingJobsScreen extends TerminalSubScreen {
    private static final ResourceLocation TAB = MaxtechStorage.id("crafting_jobs");
    public static final int WIDTH = 256;
    public static final int HEIGHT = 250;
    private static final int MARGIN = 8;
    private static final int GRID_Y = 58;
    /** The job strip: one chip per job, from the left edge to the Tree/Tiles button. */
    private static final int CHIP_WIDTH = 30;
    private static final int CHIP_HEIGHT = 18;
    private static final int CHIP_STEP = CHIP_WIDTH + 2;
    private static final int STRIP_WIDTH = WIDTH - 2 * 8 - 40 - 4;
    private static final int RESUME_WIDTH = 50;
    private static final int GRID_HEIGHT = GridPanel.MAX_ROWS * TileGridWidget.TILE_HEIGHT + 2;
    /** Everything but the grid: its height stays when a short window takes grid rows away. */
    static final int FIXED_HEIGHT = HEIGHT - GRID_HEIGHT;
    /** Where the stuck line starts above the panel's bottom: it fills the 12 px between the grid and the buttons. */
    private static final int FIXED_HEIGHT_BELOW_GRID = MARGIN + 16 + 2 + Accent.ROW;

    /** The first chip shown; the strip scrolls when there are more jobs than chips fit. */
    private int stripFrom;
    private final StuckModel stuckModel = new StuckModel();
    private @Nullable StatusLine stuckLine;
    private @Nullable TileGridWidget tiles;
    private @Nullable PlanTreeWidget tree;
    private boolean treeView;
    private int shownVersion = -1;
    /** The data version the stuck line was built for. */
    private int lineVersion = -1;
    private List<RequestPayloads.JobSummary> order = List.of();
    private @Nullable List<RequestPayloads.JobSummary> orderFrom;
    /** A view request sent and not answered yet; keeps the screen from asking again every tick. */
    private @Nullable UUID asked;

    /**
     * The line above the buttons: the last notice, else what holds the job up (workers: the first one and how many,
     * each in its list), else the items a partial job lacks. Hidden when there is none.
     */
    private static final class StuckModel implements StatusLine.Model {
        private AccentStatus tone = AccentStatus.OFF;
        private Component text = Component.empty();
        private final List<Component> names = new ArrayList<>();
        private final List<Component> details = new ArrayList<>();
        private @Nullable String shownNotice;

        @Override
        public AccentStatus tone() {
            return tone;
        }

        @Override
        public int colour() {
            return tone == AccentStatus.ERROR ? StatusPalette.bad() : StatusPalette.warn();
        }

        @Override
        public Component text() {
            return text;
        }

        @Override
        public int count() {
            return names.size();
        }

        @Override
        public int rows() {
            return names.size();
        }

        @Override
        public Component row(int index) {
            return names.get(index);
        }

        @Override
        public Component detail(int index) {
            return details.get(index);
        }

        /** Rebuilds the line from the client data; the texts are kept until the next call. */
        void refresh(CraftingClientData data) {
            names.clear();
            details.clear();
            shownNotice = data.notice();
            if (shownNotice != null) {
                tone = AccentStatus.ERROR;
                text = Component.translatable(shownNotice);
            } else if (data.jobView() != null && !data.jobStuck().isEmpty()) {
                tone = AccentStatus.WARN;
                for (RequestPayloads.Stuck line : data.jobStuck()) {
                    names.add(KeyDisplay.name(line.key()));
                    details.add(placed(line));
                }
                text = Component.translatable(RequestContent.STUCK_UNPLACED_KEY, names.getFirst(),
                        stuckReason(data.jobStuck().getFirst()));
            } else if (data.jobView() != null && !data.jobMissing().isEmpty()) {
                tone = AccentStatus.WARN;
                for (PlanView.Missing line : data.jobMissing()) {
                    names.add(KeyDisplay.name(line.key()));
                    details.add(Component.literal(KeyDisplay.amount(line.key(), line.count())));
                }
                text = Component.translatable(RequestContent.NODE_MISSING_KEY, names.getFirst());
            } else {
                tone = AccentStatus.OFF;
                text = Component.empty();
            }
        }

        private static Component stuckReason(RequestPayloads.Stuck line) {
            return Component.translatable(line.reason().translationKey());
        }

        /** The reason with the worker's place when it has one. */
        private static Component placed(RequestPayloads.Stuck line) {
            return line.reason().placed()
                    ? Component.translatable(RequestContent.STUCK_DETAIL_KEY, line.pos().getX(), line.pos().getY(),
                            line.pos().getZ(), stuckReason(line))
                    : stuckReason(line);
        }
    }

    /** The job to show first once the job list arrives (B09 item 21d: opened from a toast or a badge). */
    private @Nullable UUID focus;

    /** Opened on its own (the crafting tablet's jobs view): leaving closes the menu instead of showing a terminal. */
    private final boolean standalone;

    public CraftingJobsScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle) {
        this(menu, parent, terminalTitle, false);
    }

    private CraftingJobsScreen(TerminalMenu menu, @Nullable TerminalScreen parent, Component terminalTitle,
            boolean standalone) {
        super(Component.translatable(RequestContent.JOBS_TITLE_KEY), menu, parent, terminalTitle, WIDTH, HEIGHT);
        this.standalone = standalone;
    }

    /** The jobs screen over {@code menu} with no terminal behind it: Back and Escape close the menu (B09 item 23). */
    public static CraftingJobsScreen standalone(TerminalMenu menu, Component title) {
        return new CraftingJobsScreen(menu, null, title, true);
    }

    /** Shows job {@code job} first when it is listed, else the first job as usual; null changes nothing. */
    public CraftingJobsScreen focus(@Nullable UUID job) {
        this.focus = job;
        return this;
    }

    /** With no terminal behind it the screen keeps its Back button, which closes the menu. */
    @Override
    protected boolean showsRail() {
        return !standalone;
    }

    @Override
    protected void back() {
        if (standalone) {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.closeContainer();
            }
            return;
        }
        super.back();
    }

    private CraftingClientData data() {
        return menu.craftingData();
    }

    @Override
    protected ResourceLocation railTab() {
        return TAB;
    }

    @Override
    protected void init() {
        super.init();
        int gridY = top + GRID_Y;
        int gridHeight = panelHeight - FIXED_HEIGHT;
        TileGridWidget grid = new TileGridWidget(font, left + MARGIN, gridY, WIDTH - 2 * MARGIN, gridHeight, 2);
        tiles = addRenderableWidget(grid);
        PlanTreeWidget widget = new PlanTreeWidget(font, left + MARGIN, gridY, WIDTH - 2 * MARGIN,
                gridHeight / PlanTreeWidget.ROW * PlanTreeWidget.ROW);
        widget.setProgress(this::remaining);
        tree = addRenderableWidget(widget);
        shownVersion = -1;
        addRenderableWidget(AccentButton.dynamic(left + WIDTH - MARGIN - 40, top + 9, 40, 16,
                () -> Component.translatable(treeView ? RequestContent.VIEW_TILES_KEY : RequestContent.VIEW_TREE_KEY),
                this::treeAvailable, input -> {
                    treeView = !treeView;
                    showView();
                }));
        int buttonY = top + panelHeight - MARGIN - 16;
        addBackButton(left + MARGIN, buttonY);
        addRenderableWidget(new AccentButton(left + WIDTH - MARGIN - 60, buttonY, 60, 16,
                Component.translatable(RequestContent.CANCEL_KEY), this::cancellable,
                () -> act(RequestPayloads.Action.CANCEL_JOB)));
        // Resume sits beside the line that says what is missing.
        int lineY = top + panelHeight - FIXED_HEIGHT_BELOW_GRID;
        stuckLine = addRenderableWidget(
                new StatusLine(left + MARGIN, lineY, WIDTH - 2 * MARGIN - RESUME_WIDTH - 2, stuckModel));
        addRenderableWidget(new AccentButton(left + WIDTH - MARGIN - RESUME_WIDTH, lineY, RESUME_WIDTH, Accent.ROW,
                Component.translatable(RequestContent.RESUME_KEY), this::resumable,
                () -> act(RequestPayloads.Action.RESUME_JOB)));
        stuckModel.refresh(data());
        stuckLine.visible = stuckModel.tone() != AccentStatus.OFF;
        showView();
        send(RequestPayloads.Request.of(menu.containerId, RequestPayloads.Action.WATCH_JOBS));
    }

    @Override
    protected int panelHeight(int screenHeight) {
        return GridPanel.panelHeight(screenHeight, FIXED_HEIGHT);
    }

    @Override
    public void removed() {
        super.removed();
        send(RequestPayloads.Request.of(menu.containerId, RequestPayloads.Action.UNWATCH));
        data().clearJob();
    }

    private static void send(RequestPayloads.Request request) {
        Platform.get().network().sendToServer(request);
    }

    private boolean cancellable() {
        return data().job() != null && !data().jobState().finished();
    }

    private boolean resumable() {
        PlanView view = data().jobView();
        return data().job() != null && data().jobState() == JobState.PARTIAL && view != null && view.extended();
    }

    private boolean treeAvailable() {
        PlanView view = data().jobView();
        return view != null && view.extended() && !view.nodes().isEmpty();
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

    private void act(RequestPayloads.Action action) {
        UUID job = data().job();
        if (job != null) {
            send(new RequestPayloads.Request(menu.containerId, action, 0, Optional.empty(), 0, Optional.of(job)));
        }
    }

    private void view(UUID job) {
        asked = job;
        send(new RequestPayloads.Request(menu.containerId, RequestPayloads.Action.VIEW_JOB, 0, Optional.empty(), 0,
                Optional.of(job)));
    }

    /** The watched job's place in the cycle, -1 when it is not listed (it ended). */
    private int current() {
        UUID job = data().job();
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).id().equals(job)) {
                return i;
            }
        }
        return -1;
    }

    /** Crafts node {@code node} of the watched job still has to run: 0 once done, -1 before progress arrived. */
    private long remaining(int node) {
        ClientSyncedList<StoredKey<?>> progress = data().progress();
        if (progress.size() == 0 && data().jobState() != JobState.DONE) {
            return -1;
        }
        return progress.entry(node) == null ? 0 : progress.count(node);
    }

    /** The jobs in cycle order: one per CPU first, then the ones waiting for a CPU, each in submission order. */
    static List<RequestPayloads.JobSummary> cycleOrder(List<RequestPayloads.JobSummary> jobs) {
        List<RequestPayloads.JobSummary> out = new ArrayList<>(jobs.size());
        for (RequestPayloads.JobSummary job : jobs) {
            if (job.onCpu()) {
                out.add(job);
            }
        }
        for (RequestPayloads.JobSummary job : jobs) {
            if (!job.onCpu()) {
                out.add(job);
            }
        }
        return out;
    }

    @Override
    @SuppressWarnings("ReferenceEquality") // the client data hands out a new list object with every payload
    public void tick() {
        super.tick();
        CraftingClientData data = data();
        if (orderFrom != data.jobs()) {
            orderFrom = data.jobs();
            order = cycleOrder(data.jobs());
        }
        UUID watched = data.job();
        if (watched != null && watched.equals(asked)) {
            asked = null;
        }
        if (watched == null && asked == null && !order.isEmpty()) {
            // Nothing watched yet (opened from the terminal): show the focused job, else the first.
            UUID first = order.getFirst().id();
            UUID wanted = focus;
            focus = null;
            if (wanted != null) {
                for (int i = 0; i < order.size(); i++) {
                    if (order.get(i).id().equals(wanted)) {
                        first = wanted;
                    }
                }
            }
            view(first);
        }
        if (shownVersion != data.version()) {
            shownVersion = data.version();
            if (tiles != null) {
                tiles.setTiles(data.jobTiles(), TileGridWidget.Kind.STATUS);
                tiles.setEmptyText(
                        data.jobView() == null ? null : Component.translatable(RequestContent.TILES_EMPTY_KEY));
            }
            if (tree != null) {
                tree.setView(data.jobView());
            }
            showView();
        }
        if (shownVersion != lineVersion || data.notice() != stuckModel.shownNotice) {
            lineVersion = shownVersion;
            stuckModel.refresh(data);
            if (stuckLine != null) {
                stuckLine.visible = stuckModel.tone() != AccentStatus.OFF;
            }
        }
    }

    private RequestPayloads.@Nullable JobSummary summary() {
        int index = current();
        return index < 0 ? null : order.get(index);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        CraftingClientData data = data();
        PlanView view = data.jobView();
        RequestPayloads.JobSummary summary = summary();
        strip(graphics, mouseX, mouseY);
        int textX = left + MARGIN;
        if (view == null) {
            Component empty = Component
                    .translatable(order.isEmpty() ? RequestContent.JOBS_EMPTY_KEY : RequestContent.PLANNING_KEY);
            AccentFrame.text(graphics, font, empty, textX, top + 31, WIDTH - 2 * MARGIN, AccentFrame.label(), mouseX,
                    mouseY);
        } else {
            JobState state = data.jobState();
            int stateColour = state == JobState.PARTIAL
                    ? StatusPalette.warn()
                    : state == JobState.DONE ? StatusPalette.good() : AccentFrame.text();
            String stateMark = state == JobState.PARTIAL
                    ? StatusPalette.mark(StatusPalette.Tone.WARN)
                    : state == JobState.DONE ? StatusPalette.mark(StatusPalette.Tone.GOOD) : "";
            Component stateText = Component.literal(stateMark)
                    .append(Component.translatable(RequestContent.stateKey(state)));
            int stateX = left + WIDTH - MARGIN - font.width(stateText);
            TextScale.text(graphics, font, stateText, stateX, top + 31, stateColour, false);
            String name = KeyDisplay.amount(view.key(), view.amount()) + " x "
                    + KeyDisplay.name(view.key()).getString();
            AccentFrame.text(graphics, font, Component.literal(name), textX, top + 31, stateX - 6 - textX,
                    AccentFrame.text(), mouseX, mouseY);
            long percent = percent(summary, state);
            Component done = Component.translatable(RequestContent.JOB_PROGRESS_KEY, percent);
            int doneX = left + WIDTH - MARGIN - font.width(done);
            TextScale.text(graphics, font, done, doneX, top + 42, AccentFrame.label(), false);
            AccentFrame.text(graphics, font, cpuLine(summary), left + MARGIN, top + 42, doneX - 6 - left - MARGIN,
                    AccentFrame.label(), mouseX, mouseY);
            int barX = left + MARGIN;
            int barWidth = WIDTH - 2 * MARGIN;
            graphics.fill(barX, top + 53, barX + barWidth, top + 57, AccentFrame.slotEdge());
            graphics.fill(barX, top + 53, barX + (int) (barWidth * percent / 100), top + 57, AccentFrame.barTop());
        }
        if (tiles != null && tiles.visible) {
            tiles.extractTooltip(graphics, mouseX, mouseY);
        }
        if (tree != null && tree.visible) {
            tree.extractTooltip(graphics, mouseX, mouseY);
        }
    }

    /** The job strip: a chip per job (item, state dot), the shown one lit; a hovered chip lists its job. */
    private void strip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int fits = (STRIP_WIDTH + 2) / CHIP_STEP;
        int current = current();
        if (current >= 0) {
            stripFrom = Math.clamp(stripFrom, Math.max(0, current - fits + 1), current);
        }
        stripFrom = Math.clamp(stripFrom, 0, Math.max(0, order.size() - fits));
        int hovered = chipAt(mouseX, mouseY);
        for (int i = 0; i < fits && stripFrom + i < order.size(); i++) {
            RequestPayloads.JobSummary job = order.get(stripFrom + i);
            int x = left + MARGIN + i * CHIP_STEP;
            int y = top + 8;
            boolean shown = stripFrom + i == current;
            AccentFrame.button(graphics, font, x, y, CHIP_WIDTH, CHIP_HEIGHT, Component.empty(), shown || i == hovered);
            KeyDisplay.draw(graphics, job.key(), x + 7, y + 1);
            AccentStatus.dot(graphics, x + CHIP_WIDTH - AccentStatus.SIZE - 2, y + CHIP_HEIGHT - AccentStatus.SIZE - 1,
                    chipColour(job));
        }
        if (hovered >= 0) {
            RequestPayloads.JobSummary job = order.get(stripFrom + hovered);
            List<Component> lines = new ArrayList<>(3);
            lines.add(Component.literal(
                    KeyDisplay.amount(job.key(), job.amount()) + " x " + KeyDisplay.name(job.key()).getString()));
            lines.add(Component.translatable(RequestContent.stateKey(job.state())).copy().append("  ")
                    .append(Component.translatable(RequestContent.JOB_PROGRESS_KEY, percent(job, job.state()))));
            lines.add(cpuLine(job));
            ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
        }
    }

    private static int chipColour(RequestPayloads.JobSummary job) {
        return switch (job.state()) {
            case PARTIAL -> StatusPalette.warn();
            case DONE -> StatusPalette.good();
            case CANCELLED -> StatusPalette.bad();
            default -> job.onCpu() ? AccentFrame.barTop() : StatusPalette.dim();
        };
    }

    /** The chip under the mouse (0 for the first one shown), or -1. */
    private int chipAt(double mouseX, double mouseY) {
        double x = mouseX - left - MARGIN;
        double y = mouseY - top - 8;
        if (x < 0 || x >= STRIP_WIDTH || y < 0 || y >= CHIP_HEIGHT || x % CHIP_STEP >= CHIP_WIDTH) {
            return -1;
        }
        int index = (int) (x / CHIP_STEP);
        return stripFrom + index < order.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int chip = event.button() == 0 ? chipAt(event.x(), event.y()) : -1;
        if (chip >= 0) {
            view(order.get(stripFrom + chip).id());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseY >= top + 8 && mouseY < top + 8 + CHIP_HEIGHT && mouseX >= left + MARGIN
                && mouseX < left + MARGIN + STRIP_WIDTH) {
            stripFrom = Math.max(0, stripFrom - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static Component cpuLine(RequestPayloads.@Nullable JobSummary summary) {
        if (summary == null || !summary.onCpu()) {
            return Component.translatable(RequestContent.JOB_NO_CPU_KEY);
        }
        BlockPos pos = BlockPos.of(summary.cpu());
        return summary.cpuTier() > 0
                ? Component.translatable(RequestContent.JOB_CPU_TIER_KEY, summary.cpuTier(), pos.getX(), pos.getY(),
                        pos.getZ())
                : Component.translatable(RequestContent.JOB_CPU_KEY, pos.getX(), pos.getY(), pos.getZ());
    }

    private static long percent(RequestPayloads.@Nullable JobSummary summary, JobState state) {
        if (state == JobState.DONE) {
            return 100;
        }
        if (summary == null || summary.crafts() == 0) {
            return 0;
        }
        return Math.clamp(100 - summary.remaining() * 100 / summary.crafts(), 0, 100);
    }
}
