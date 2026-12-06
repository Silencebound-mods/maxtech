package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.bench.BenchRequirements;
import dev.silencebound.maxtech.farms.bench.BenchStatus;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.research.ExperimentOption;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentReadout;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTabRow;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The experiment bench's screen, menu A of the FM3 mockups: a tab row above the panel with Research, the grid
 * ({@link ResearchGridView}), and Experiment: the selected cell with Clear, the input slots with the cell's inputs as
 * ghost items, the specimen slot with what it needs, the hub's cost on the right, progress, the status line and Start,
 * and the inventory. A bench cell clicked in the grid is selected and the screen turns to Experiment. Built from Lib's
 * api widgets; the cells come from the client's copy of the synced tree and the server's {@link ResearchView} of the
 * bench owner's team; clicks go back as container button ids. Client only.
 */
public final class ExperimentBenchScreen extends ExtractContainerScreen<ExperimentBenchMenu> {
    static final int WIDTH = 236;
    static final int HEIGHT = 214;
    private static final int PAD = 8;
    private static final int RIGHT_X = 128;
    private static final int RIGHT_WIDTH = WIDTH - RIGHT_X - PAD;
    private static final int SELECT_Y = 6;
    private static final int CLEAR_WIDTH = 40;
    private static final int PROGRESS_Y = 98;
    private static final int STATUS_Y = 108;
    private static final int START_WIDTH = 56;
    /** The pages of the tab row. */
    private static final int RESEARCH = 0;
    private static final int EXPERIMENT = 1;
    private static final String KEY = "gui.maxtech_farms.experiment_bench.";
    /** Ghost items show at this alpha over the empty slots. */
    private static final int GHOST_SHADE = 0x88171A1D;
    /** Between a requirement's glyph and its text, as in Lib's tooltip check rows. */
    private static final int CHECK_GAP = 3;

    private ResearchTree tree = FarmsResearch.TREE.index(RegistryAccess.EMPTY);
    /** The option shown and its inputs' ghost items. */
    private @Nullable ExperimentOption shown;
    private final List<ItemStack> ghosts = new ArrayList<>();
    private @Nullable AccentTabRow tabs;
    private @Nullable ResearchGridView grid;
    private final List<AbstractWidget> experimentWidgets = new ArrayList<>();
    private int page = RESEARCH;

    public ExperimentBenchScreen(ExperimentBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        this.titleLabelY = -100;
        this.inventoryLabelX = ExperimentBenchMenu.INVENTORY_X;
        this.inventoryLabelY = ExperimentBenchMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        ClientPacketListener connection = minecraft == null ? null : minecraft.getConnection();
        if (connection != null) {
            tree = FarmsResearch.TREE.index(connection.registryAccess());
        }
        ResearchGridView view = grid;
        if (view == null) {
            view = new ResearchGridView(font, menu, WIDTH);
            grid = view;
        }
        view.layout(tree);
        List<AccentTabRow.Tab> labels = List.of(
                AccentTabRow.Tab.text(Component.translatable(KEY + "tab.research").getString()),
                AccentTabRow.Tab.text(Component.translatable(KEY + "tab.experiment").getString()));
        int rowWidth = new AccentTabRow(font, 0, 0, labels).width();
        // Above the panel's right end, like the title tab on its left.
        tabs = new AccentTabRow(font, WIDTH - PAD - rowWidth, -AccentButton.COMPACT_HEIGHT + 1, labels)
                .theme(HubMenu.THEME);
        experimentWidgets.clear();
        experimentWidgets.add(addRenderableWidget(new AccentButton(leftPos + WIDTH - PAD - CLEAR_WIDTH,
                topPos + SELECT_Y, CLEAR_WIDTH, AccentButton.COMPACT_HEIGHT, Component.translatable(KEY + "clear"),
                () -> menu.selectedIndex() >= 0 && menu.runningIndex() < 0, () -> send(ExperimentBenchMenu.CLEAR))
                .theme(HubMenu.THEME)));
        experimentWidgets.add(addRenderableWidget(new AccentButton(leftPos + WIDTH - PAD - START_WIDTH,
                topPos + STATUS_Y - 4, START_WIDTH, AccentButton.HEIGHT, Component.translatable(KEY + "start"),
                () -> menu.status() == BenchStatus.READY, () -> send(ExperimentBenchMenu.START)).theme(HubMenu.THEME)));
        showPage(page);
        // The server sends views only when asked, so the first cannot arrive before this screen exists.
        send(new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0).encode());
    }

    /** Shows page {@code shown}: the research grid, or the experiment with its slots and buttons. */
    private void showPage(int shown) {
        page = shown;
        AccentTabRow row = tabs;
        if (row != null) {
            row.setActive(shown);
        }
        boolean experiment = shown == EXPERIMENT;
        menu.showSlots(experiment);
        for (AbstractWidget widget : experimentWidgets) {
            widget.visible = experiment;
        }
    }

    private void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x() - leftPos;
        double y = event.y() - topPos;
        AccentTabRow row = tabs;
        if (event.button() == 0 && row != null) {
            int at = row.tabAt(x, y);
            if (at >= 0) {
                showPage(at);
                return true;
            }
        }
        ResearchGridView view = grid;
        if (event.button() == 0 && page == RESEARCH && view != null) {
            ResearchGridView.Click click = view.click(x, y);
            if (click instanceof ResearchGridView.Click.Send sending) {
                send(sending.action().encode());
                if (sending.toExperiment()) {
                    showPage(EXPERIMENT);
                }
                return true;
            }
            if (click instanceof ResearchGridView.Click.Handled) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** The cell shown: the running one, else the selected one; -1 for none. */
    private int shownIndex() {
        int running = menu.runningIndex();
        return running >= 0 ? running : menu.selectedIndex();
    }

    /** The option of the shown cell, or null; its ghost items are made when it changes. */
    private @Nullable ExperimentOption option() {
        int index = shownIndex();
        ExperimentOption base = index >= 0 && index < tree.entries().size()
                ? ExperimentBenchBlockEntity.experimentOf(tree.entries().get(index))
                : null;
        // The server config is synced, so the costs shown are those Start takes.
        ExperimentOption option = base == null ? null : base.scaled(FarmsServerConfig.researchCostMultiplier());
        if (!Objects.equals(option, shown)) {
            shown = option;
            ghosts.clear();
            if (option != null) {
                for (ExperimentOption.Input input : option.inputs()) {
                    ghosts.add(new ItemStack(ghostItem(input), input.count()));
                }
            }
        }
        return option;
    }

    private static Item ghostItem(ExperimentOption.Input input) {
        if (!input.item().tag()) {
            return BuiltInRegistries.ITEM.getOptional(input.item().id()).orElse(Items.BARRIER);
        }
        return BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, input.item().id()))
                .flatMap(tag -> tag.stream().findFirst()).map(holder -> holder.value()).orElse(Items.BARRIER);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        Accent.panel(graphics, font, leftPos, topPos, imageWidth, imageHeight, title, mouseX, mouseY, HubMenu.THEME);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                Accent.slot(graphics, leftPos + slot.x, topPos + slot.y);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        AccentTabRow row = tabs;
        if (row != null) {
            row.draw(graphics, font, mouseX - leftPos, mouseY - topPos);
        }
        ResearchGridView view = grid;
        if (page == RESEARCH) {
            if (view != null) {
                view.draw(graphics, mouseX - leftPos, mouseY - topPos);
            }
            return;
        }
        ExperimentOption option = option();
        int index = shownIndex();
        boolean picked = index >= 0 && index < tree.entries().size();
        Component name = picked
                ? Component.translatable(ResearchEntry.nameKey(tree.entries().get(index).id()))
                : Component.translatable(KEY + "pick_in_research");
        TextScale.text(graphics, font, name, PAD, SELECT_Y + 2,
                picked ? Accent.theme(HubMenu.THEME).heading() : Accent.palette().label(), false);
        TextScale.text(graphics, font, Component.translatable(KEY + "inputs"), PAD, ExperimentBenchMenu.INPUT_Y - 11,
                Accent.palette().label(), false);
        if (option != null) {
            ghosts(graphics);
        }
        TextScale.text(graphics, font, Component.translatable(KEY + "specimen"), PAD,
                ExperimentBenchMenu.SPECIMEN_Y - 11, Accent.palette().label(), false);
        int textX = ExperimentBenchMenu.SPECIMEN_X + 20;
        List<BenchRequirements.Line> needs = option == null
                ? List.of()
                : BenchRequirements.specimen(option, menu.getSlot(ExperimentBenchBlockEntity.INPUTS).getItem());
        if (needs.isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(KEY + "specimen.none"), textX,
                    ExperimentBenchMenu.SPECIMEN_Y, Accent.theme(HubMenu.THEME).text(), false);
        } else {
            int y = ExperimentBenchMenu.SPECIMEN_Y;
            for (BenchRequirements.Line need : needs) {
                check(graphics, need, textX, y);
                y += TextScale.lineHeight(font);
            }
            TextScale.text(graphics, font, Component.translatable(KEY + "used_up"), textX, y, Accent.palette().label(),
                    false);
        }
        if (option != null) {
            cost(graphics, option);
        }
        Accent.horizontalBar(graphics, PAD, PROGRESS_Y, WIDTH - 2 * PAD, 4, menu.progress(), HubMenu.THEME);
        BenchStatus status = menu.status();
        AccentStatus tone = switch (status.tone()) {
            case GOOD -> AccentStatus.OK;
            case WARN -> AccentStatus.WARN;
            case BAD -> AccentStatus.ERROR;
            case IDLE -> AccentStatus.OFF;
        };
        int lineHeight = TextScale.lineHeight(font);
        AccentStatus.dot(graphics, PAD, AccentStatus.dotY(STATUS_Y, lineHeight), tone.colour());
        TextScale.text(graphics, font, Component.translatable(status.translationKey()), PAD + AccentStatus.SIZE + 3,
                STATUS_Y, Accent.theme(HubMenu.THEME).text(), false);
        TextScale.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Accent.palette().label(),
                false);
    }

    /** The cell's inputs drawn faintly in the empty input slots, in order. */
    private void ghosts(GuiGraphicsExtractor graphics) {
        int slot = 0;
        for (int i = 0; i < ghosts.size() && slot < ExperimentBenchBlockEntity.INPUTS; i++, slot++) {
            if (!menu.getSlot(slot).getItem().isEmpty()) {
                continue;
            }
            int x = ExperimentBenchMenu.INPUT_X + slot * 18;
            ItemStack ghost = ghosts.get(i);
            graphics.fakeItem(ghost, x, ExperimentBenchMenu.INPUT_Y);
            graphics.itemDecorations(font, ghost, x, ExperimentBenchMenu.INPUT_Y);
            graphics.fill(x, ExperimentBenchMenu.INPUT_Y, x + 16, ExperimentBenchMenu.INPUT_Y + 16, GHOST_SHADE);
        }
    }

    /**
     * A requirement as Lib's tooltip check rows draw it: a tick or cross glyph, 3 px, then the text, dimmed when met
     * and white when not.
     */
    private void check(GuiGraphicsExtractor graphics, BenchRequirements.Line line, int x, int y) {
        TooltipIcon icon = line.met() ? TooltipIcon.TICK : TooltipIcon.CROSS;
        for (int r = 0; r < TooltipIcon.SIZE; r++) {
            for (int c = 0; c < TooltipIcon.SIZE; c++) {
                if (icon.pixel(c, r)) {
                    graphics.fill(x + c, y + r, x + c + 1, y + r + 1, icon.argb());
                }
            }
        }
        TextScale.text(graphics, font, line.text(), x + TooltipIcon.SIZE + CHECK_GAP, y,
                0xFF000000 | (line.met() ? TooltipBuilder.MET_TEXT : TooltipBuilder.UNMET_TEXT), true);
    }

    /** The hub's cost of the run: medium, MU and time. */
    private void cost(GuiGraphicsExtractor graphics, ExperimentOption option) {
        int y = ExperimentBenchMenu.INPUT_Y - 11;
        TextScale.text(graphics, font, Component.translatable(KEY + "from_hub"), RIGHT_X, y, Accent.palette().label(),
                false);
        int row = AccentReadout.height(font) + 1;
        y += 10;
        BenchRequirements.Line medium = BenchRequirements.medium(option, menu.medium()).orElse(null);
        if (medium != null) {
            // Where the Medium readout's text sits.
            check(graphics, medium, RIGHT_X, y + 2);
        }
        readout(graphics, y + row, "energy", option.mu());
        AccentReadout.draw(graphics, font, RIGHT_X, y + 2 * row, RIGHT_WIDTH,
                Component.translatable(KEY + "time").getString(),
                Component.translatable(KEY + "time.value", seconds(option.ticks())).getString(), HubMenu.THEME);
    }

    private void readout(GuiGraphicsExtractor graphics, int y, String what, long amount) {
        AccentReadout.draw(graphics, font, RIGHT_X, y, RIGHT_WIDTH, Component.translatable(KEY + what).getString(),
                Component.translatable(KEY + what + ".value", String.format(Locale.ROOT, "%,d", amount)).getString(),
                HubMenu.THEME);
    }

    private static String seconds(int ticks) {
        return ticks % 20 == 0 ? Integer.toString(ticks / 20) : String.format(Locale.ROOT, "%.1f", ticks / 20.0);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        ResearchGridView view = grid;
        if (page == RESEARCH) {
            List<Component> lines = view == null ? List.of() : view.tooltip(mouseX - leftPos, mouseY - topPos);
            if (!lines.isEmpty()) {
                graphics.graphics().renderComponentTooltip(font, lines, mouseX, mouseY);
            }
            return;
        }
        ExperimentOption option = shown;
        if (option == null) {
            return;
        }
        for (int i = 0; i < ghosts.size() && i < ExperimentBenchBlockEntity.INPUTS; i++) {
            int x = leftPos + ExperimentBenchMenu.INPUT_X + i * 18;
            int y = topPos + ExperimentBenchMenu.INPUT_Y;
            if (menu.getSlot(i).getItem().isEmpty() && mouseX >= x && mouseX < x + 16 && mouseY >= y
                    && mouseY < y + 16) {
                ExperimentOption.Input input = option.inputs().get(i);
                Component what = input.item().tag()
                        ? Component.literal("#" + input.item().id())
                        : ghosts.get(i).getHoverName();
                graphics.graphics().renderTooltip(font, Component.translatable(KEY + "needs", input.count(), what),
                        mouseX, mouseY);
            }
        }
    }
}
