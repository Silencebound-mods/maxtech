package dev.silencebound.maxtech.storage.crafting.cpu.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.client.PlanLayout;
import dev.silencebound.maxtech.storage.crafting.client.PlanTreeWidget;
import dev.silencebound.maxtech.storage.crafting.client.TileGridWidget;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuMenu;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStatus;
import dev.silencebound.maxtech.storage.crafting.job.JobEstimate;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import org.jspecify.annotations.Nullable;

/**
 * A crafting CPU's progress view (owner decision 2026-12-01): the job's target, state, percent, elapsed time and an
 * approximate time left, then the job as its crafting tree (variant B of the mockup) or as a compact step list (variant
 * A), each step with done/total and its state chip, and Cancel. Classic mode, whose jobs carry no tree, shows the jobs
 * screen's tile grid instead. An idle CPU shows its size. The tree and list choice is kept for the game session.
 * Everything comes from {@link CpuMenu}. Client only.
 */
public final class CpuScreen extends ExtractContainerScreen<CpuMenu> {
    public static final int WIDTH = 256;
    public static final int HEIGHT = 214;
    private static final int MARGIN = 8;
    private static final int BODY_Y = 48;
    private static final int BODY_HEIGHT = 7 * PlanTreeWidget.ROW;
    private static final int BUTTON_Y = HEIGHT - MARGIN - 16;

    /** The list instead of the tree; kept while the game runs, like the terminal's sort. */
    private static boolean listView;

    private final CpuNodes nodes;
    private @Nullable PlanTreeWidget tree;
    private @Nullable CpuStepListWidget list;
    private @Nullable TileGridWidget tiles;
    private int shownData = -1;
    private int shownStatus = -1;

    public CpuScreen(CpuMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        this.nodes = new CpuNodes(menu.craftingData());
    }

    private CraftingClientData data() {
        return menu.craftingData();
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + MARGIN;
        int y = topPos + BODY_Y;
        int width = WIDTH - 2 * MARGIN;
        PlanTreeWidget treeWidget = new PlanTreeWidget(font, x, y, width, BODY_HEIGHT);
        treeWidget.setProgress(nodes::remaining);
        treeWidget.setStatus(nodes::treeStatus);
        tree = addRenderableWidget(treeWidget);
        list = addRenderableWidget(new CpuStepListWidget(font, nodes, x, y, width,
                BODY_HEIGHT / CpuStepListWidget.ROW * CpuStepListWidget.ROW));
        tiles = addRenderableWidget(new TileGridWidget(font, x, y, width, BODY_HEIGHT, 2));
        addRenderableWidget(new AccentButton(x, topPos + BUTTON_Y, 60, 16,
                Component.translatable(RequestContent.CANCEL_KEY), this::cancellable, () -> click(CpuMenu.CANCEL)));
        addRenderableWidget(AccentButton.dynamic(leftPos + WIDTH - MARGIN - 50, topPos + BUTTON_Y, 50, 16,
                () -> Component.translatable(listView ? RequestContent.VIEW_TREE_KEY : CpuContent.VIEW_LIST),
                this::treeAvailable, input -> {
                    listView = !listView;
                    showView();
                }));
        shownData = -1;
        shownStatus = -1;
        showView();
        click(CpuMenu.WATCH);
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private boolean running() {
        CpuStatus status = menu.status();
        return status != null && status.job().isPresent();
    }

    private boolean cancellable() {
        return running() && data().job() != null && !data().jobState().finished();
    }

    private boolean treeAvailable() {
        PlanView view = data().jobView();
        return running() && view != null && view.extended() && !view.nodes().isEmpty();
    }

    private void showView() {
        boolean job = running() && data().jobView() != null;
        boolean steps = job && treeAvailable();
        if (tree != null) {
            tree.visible = steps && !listView;
        }
        if (list != null) {
            list.visible = steps && listView;
        }
        if (tiles != null) {
            tiles.visible = job && !steps;
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (shownData != data().version() || shownStatus != menu.statusVersion()) {
            shownData = data().version();
            shownStatus = menu.statusVersion();
            nodes.rebuild(menu.status());
            if (tree != null) {
                tree.setView(data().jobView());
            }
            if (list != null) {
                list.refresh();
            }
            if (tiles != null) {
                tiles.setTiles(data().jobTiles(), TileGridWidget.Kind.STATUS);
                tiles.setEmptyText(Component.translatable(RequestContent.TILES_EMPTY_KEY));
            }
            showView();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        AccentFrame.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY);
        CpuStatus status = menu.status();
        if (status == null) {
            return;
        }
        if (status.conflict()) {
            body(graphics, Component.translatable(CpuContent.INFO_CONFLICT), StatusPalette.warn(), 0);
        } else if (status.job().isEmpty()) {
            body(graphics, Component.translatable(CpuContent.VIEW_IDLE), AccentFrame.TEXT, 0);
            body(graphics,
                    Component.translatable(CpuContent.INFO_STATS, InfoFormat.number(status.stats().steps()),
                            InfoFormat.number(status.stats().lanes()), InfoFormat.number(status.stats().batch())),
                    AccentFrame.LABEL, 1);
            List<FormattedCharSequence> hint = font.split(
                    Component.translatable(CpuContent.VIEW_IDLE_HINT, InfoFormat.number(status.stats().steps())),
                    WIDTH - 2 * MARGIN);
            for (int i = 0; i < hint.size(); i++) {
                TextScale.text(graphics, font, hint.get(i), leftPos + MARGIN, topPos + BODY_Y + 30 + i * 10,
                        AccentFrame.LABEL, false);
            }
        } else {
            header(graphics, status, mouseX, mouseY);
        }
        footer(graphics, status, mouseX, mouseY);
    }

    private void body(GuiGraphicsExtractor graphics, Component text, int colour, int line) {
        AccentFrame.text(graphics, font, text, leftPos + MARGIN, topPos + BODY_Y + line * 12, WIDTH - 2 * MARGIN,
                colour, 0, 0);
    }

    /** Target, state, percent, elapsed and time left, and the overall bar. */
    private void header(GuiGraphicsExtractor graphics, CpuStatus status, int mouseX, int mouseY) {
        PlanView view = data().jobView();
        int textX = leftPos + MARGIN + 20;
        if (view == null) {
            AccentFrame.text(graphics, font, Component.translatable(CpuContent.VIEW_LOADING), leftPos + MARGIN,
                    topPos + 20, WIDTH - 2 * MARGIN, AccentFrame.LABEL, mouseX, mouseY);
            return;
        }
        KeyDisplay.draw(graphics, view.key(), leftPos + MARGIN, topPos + 16);
        String name = KeyDisplay.amount(view.key(), view.amount()) + " x " + KeyDisplay.name(view.key()).getString();
        AccentFrame.text(graphics, font, Component.literal(name), textX, topPos + 17, WIDTH - MARGIN - textX + leftPos,
                AccentFrame.TEXT, mouseX, mouseY);
        long percent = percent(status, data().jobState());
        Component state = status.stalled()
                ? Component.literal(StatusPalette.mark(StatusPalette.Tone.WARN))
                        .append(Component.translatable(CpuContent.VIEW_STALLED))
                : Component.translatable(RequestContent.stateKey(data().jobState()));
        long now = minecraft == null || minecraft.level == null ? 0 : minecraft.level.getGameTime();
        long elapsed = JobEstimate.elapsed(status.startedAt(), now);
        long left = JobEstimate.ticksLeft(elapsed, status.crafts(), status.crafts() - status.remaining());
        Component line = state.copy().append("  ")
                .append(Component.translatable(RequestContent.JOB_PROGRESS_KEY, percent)).append("  ")
                .append(elapsed < 0
                        ? Component.translatable(CpuContent.VIEW_ELAPSED_UNKNOWN)
                        : Component.translatable(CpuContent.VIEW_ELAPSED, PlanLayout.duration(elapsed)));
        int lineX = textX;
        int lineWidth = font.width(line);
        TextScale.text(graphics, font, line, lineX, topPos + 28,
                status.stalled() ? StatusPalette.warn() : AccentFrame.LABEL, false);
        if (left > 0 && left != JobEstimate.UNKNOWN) {
            Component estimate = Component.translatable(CpuContent.VIEW_LEFT, PlanLayout.duration(left));
            int estimateX = leftPos + WIDTH - MARGIN - font.width(estimate);
            if (estimateX > lineX + lineWidth + 4) {
                TextScale.text(graphics, font, estimate, estimateX, topPos + 28, AccentFrame.LABEL, false);
            }
        }
        int barX = leftPos + MARGIN;
        int barWidth = WIDTH - 2 * MARGIN;
        graphics.fill(barX, topPos + 39, barX + barWidth, topPos + 43, AccentFrame.SLOT_EDGE);
        graphics.fill(barX, topPos + 39, barX + (int) (barWidth * percent / 100), topPos + 43,
                status.stalled() ? StatusPalette.warn() : AccentFrame.BAR_TOP);
    }

    /** The notice of the last action, else the CPU's size, between the buttons. */
    private void footer(GuiGraphicsExtractor graphics, CpuStatus status, int mouseX, int mouseY) {
        int x = leftPos + MARGIN + 64;
        int width = WIDTH - 2 * MARGIN - 64 - 54;
        String notice = data().notice();
        Component text = notice != null
                ? Component.literal(StatusPalette.mark(StatusPalette.Tone.BAD)).append(Component.translatable(notice))
                : Component.translatable(CpuContent.VIEW_SIZE, status.tier(), status.stats().steps(),
                        status.stats().lanes());
        AccentFrame.text(graphics, font, text, x, topPos + BUTTON_Y + 4, width,
                notice != null ? StatusPalette.bad() : AccentFrame.LABEL, mouseX, mouseY);
    }

    static long percent(CpuStatus status, JobState state) {
        if (state == JobState.DONE) {
            return 100;
        }
        if (status.crafts() <= 0) {
            return 0;
        }
        return Math.clamp(100 - status.remaining() * 100 / status.crafts(), 0, 100);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Everything is drawn with the panel; vanilla's title and inventory labels are not wanted.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (tree != null && tree.visible) {
            tree.extractTooltip(graphics, mouseX, mouseY);
        }
        if (list != null && list.visible) {
            list.extractTooltip(graphics, mouseX, mouseY);
        }
        if (tiles != null && tiles.visible) {
            tiles.extractTooltip(graphics, mouseX, mouseY);
        }
        CpuStatus status = menu.status();
        if (status != null && status.job().isPresent() && mouseY >= topPos + 27 && mouseY < topPos + 37
                && mouseX >= leftPos + WIDTH / 2 && mouseX < leftPos + WIDTH - MARGIN) {
            ScreenComponents.tooltip(graphics, font, List.of(Component.translatable(CpuContent.VIEW_LEFT_HINT)), mouseX,
                    mouseY);
        }
    }
}
