package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.bench.BenchStatus;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchBlockEntity;
import dev.silencebound.maxtech.farms.bench.ExperimentBenchMenu;
import dev.silencebound.maxtech.farms.hub.HubMenu;
import dev.silencebound.maxtech.farms.research.ExperimentOption;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentDropdown;
import dev.silencebound.maxtech.lib.api.client.gui.AccentReadout;
import dev.silencebound.maxtech.lib.api.client.gui.AccentStatus;
import dev.silencebound.maxtech.lib.api.client.gui.AccentTabRow;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.research.ResearchAction;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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
 * The experiment bench's screen, menu A of the FM3 mockups: a tab row (Experiment now; item 4 adds Research, the grid,
 * before it), the cell selector, the input slots with the cell's inputs as ghost items, the specimen slot with what it
 * needs, the hub's cost on the right, progress, the status line and Start, and the inventory. Built from Lib's api
 * widgets; the cells come from the client's copy of the synced tree and the server's {@link ResearchView} of the bench
 * owner's team; clicks go back as container button ids. Client only.
 */
public final class ExperimentBenchScreen extends ExtractContainerScreen<ExperimentBenchMenu> {
    static final int WIDTH = 236;
    static final int HEIGHT = 214;
    private static final int PAD = 8;
    private static final int RIGHT_X = 128;
    private static final int RIGHT_WIDTH = WIDTH - RIGHT_X - PAD;
    private static final int SELECT_Y = 6;
    private static final int SELECT_WIDTH = 128;
    private static final int PROGRESS_Y = 98;
    private static final int STATUS_Y = 108;
    private static final int START_WIDTH = 56;
    private static final String KEY = "gui.maxtech_farms.experiment_bench.";
    /** Ghost items show at this alpha over the empty slots. */
    private static final int GHOST_SHADE = 0x88171A1D;

    private ResearchTree tree = FarmsResearch.TREE.index(RegistryAccess.EMPTY);
    /** The cells the selector offers, as indices in the tree. */
    private final IntArrayList choices = new IntArrayList();
    private @Nullable ResearchView choicesFor;
    private int choicesSelected = Integer.MIN_VALUE;
    /** The option shown and its inputs' ghost items. */
    private @Nullable ExperimentOption shown;
    private final List<ItemStack> ghosts = new ArrayList<>();
    private @Nullable AccentTabRow tabs;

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
        addRenderableWidget(
                new AccentDropdown(leftPos + PAD, topPos + SELECT_Y, SELECT_WIDTH, AccentButton.COMPACT_HEIGHT,
                        Component.empty(), () -> choices().size(), this::currentChoice, this::choiceName, this::pick)
                        .enabled(() -> menu.runningIndex() < 0).theme(HubMenu.THEME));
        addRenderableWidget(new AccentButton(leftPos + WIDTH - PAD - START_WIDTH, topPos + STATUS_Y - 4, START_WIDTH,
                AccentButton.HEIGHT, Component.translatable(KEY + "start"), () -> menu.status() == BenchStatus.READY,
                () -> send(ExperimentBenchMenu.START)).theme(HubMenu.THEME));
        // The server sends views only when asked, so the first cannot arrive before this screen exists.
        send(new ResearchAction(ResearchAction.Kind.REFRESH, 0, 0).encode());
    }

    private void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    /** The cell shown: the running one, else the selected one; -1 for none. */
    private int shownIndex() {
        int running = menu.runningIndex();
        return running >= 0 ? running : menu.selectedIndex();
    }

    /**
     * The bench cells the owner's team can start, in tree order, and the shown cell whatever its state; built again
     * when a new view arrives or the selection changes.
     */
    private IntArrayList choices() {
        ResearchView view = menu.view();
        int current = shownIndex();
        if (Objects.equals(view, choicesFor) && current == choicesSelected) {
            return choices;
        }
        choicesFor = view;
        choicesSelected = current;
        choices.clear();
        List<ResearchTree.Entry> entries = tree.entries();
        if (view != null && !view.off()) {
            for (int i = 0; i < view.entries().size() && i < entries.size(); i++) {
                if (view.entries().get(i).state() == ResearchView.State.AVAILABLE
                        && ExperimentBenchBlockEntity.experimentOf(entries.get(i)) != null) {
                    choices.add(i);
                }
            }
        }
        if (current >= 0 && current < entries.size() && !choices.contains(current)) {
            choices.add(0, current);
        }
        return choices;
    }

    private int currentChoice() {
        return choices().indexOf(shownIndex());
    }

    private Component choiceName(int choice) {
        IntArrayList list = choices();
        if (choice < 0 || choice >= list.size() || list.getInt(choice) >= tree.entries().size()) {
            return Component.empty();
        }
        return Component.translatable(ResearchEntry.nameKey(tree.entries().get(list.getInt(choice)).id()));
    }

    private void pick(int choice) {
        IntArrayList list = choices();
        if (choice >= 0 && choice < list.size()) {
            send(new ResearchAction(ResearchAction.Kind.OPTION, list.getInt(choice), 0).encode());
        }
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
            Accent.slot(graphics, leftPos + slot.x, topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        AccentTabRow row = tabs;
        if (row != null) {
            row.draw(graphics, font, mouseX - leftPos, mouseY - topPos);
        }
        ExperimentOption option = option();
        if (choices().isEmpty()) {
            TextScale.text(graphics, font, Component.translatable(KEY + "no_cells"), PAD + 4, SELECT_Y + 2,
                    Accent.palette().label(), false);
        }
        TextScale.text(graphics, font, Component.translatable(KEY + "inputs"), PAD, ExperimentBenchMenu.INPUT_Y - 11,
                Accent.palette().label(), false);
        if (option != null) {
            ghosts(graphics);
        }
        TextScale.text(graphics, font, Component.translatable(KEY + "specimen"), PAD,
                ExperimentBenchMenu.SPECIMEN_Y - 11, Accent.palette().label(), false);
        int textX = ExperimentBenchMenu.SPECIMEN_X + 20;
        TextScale.text(graphics, font, specimenLine(option), textX, ExperimentBenchMenu.SPECIMEN_Y,
                Accent.theme(HubMenu.THEME).text(), false);
        if (option != null && option.specimen().isPresent()) {
            TextScale.text(graphics, font, Component.translatable(KEY + "used_up"), textX,
                    ExperimentBenchMenu.SPECIMEN_Y + 9, Accent.palette().label(), false);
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

    private Component specimenLine(@Nullable ExperimentOption option) {
        ExperimentOption.SpecimenNeed need = option == null ? null : option.specimen().orElse(null);
        if (need == null) {
            return Component.translatable(KEY + "specimen.none");
        }
        if (need.dangerClass() > 0) {
            Component danger = Component.translatable(DangerClass.ofLevel(need.dangerClass()).translationKey());
            return need.generation() > 1
                    ? Component.translatable(KEY + "specimen.class_generation", danger, need.generation())
                    : Component.translatable(KEY + "specimen.class", danger);
        }
        return need.generation() > 1
                ? Component.translatable(KEY + "specimen.generation", need.generation())
                : Component.translatable(KEY + "specimen.any");
    }

    /** The hub's cost of the run: medium, MU and time. */
    private void cost(GuiGraphicsExtractor graphics, ExperimentOption option) {
        int y = ExperimentBenchMenu.INPUT_Y - 11;
        TextScale.text(graphics, font, Component.translatable(KEY + "from_hub"), RIGHT_X, y, Accent.palette().label(),
                false);
        int row = AccentReadout.height(font) + 1;
        y += 10;
        readout(graphics, y, "medium", option.medium());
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
        ExperimentOption option = shown;
        if (option == null || !menu.getCarried().isEmpty()) {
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
