package dev.silencebound.maxtech.storage.crafting.cpu.client;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStatus;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractWidget;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuNodeState;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * The compact step list of a CPU's progress view (variant A of the mockup): one row per crafting step in plan order,
 * with its item, name and provider, done/total and the state chip; waiting rows are tinted amber and the chip's tooltip
 * has the reason and the provider's place. The wheel scrolls. Client only.
 */
final class CpuStepListWidget extends ExtractWidget {
    static final int ROW = 22;
    private static final int CHIP_WIDTH = 78;

    private final Font font;
    private final CpuNodes nodes;
    private final IntArrayList rows = new IntArrayList();
    private int scroll;

    CpuStepListWidget(Font font, CpuNodes nodes, int x, int y, int width, int height) {
        super(x, y, width, height, Component.translatable(CpuContent.VIEW_LIST));
        this.font = font;
        this.nodes = nodes;
    }

    /** Lists the crafting steps of the nodes' current view again. */
    void refresh() {
        rows.clear();
        PlanView view = nodes.view();
        if (view != null) {
            for (int i = 0; i < view.nodes().size(); i++) {
                if (view.nodes().get(i).crafts() > 0) {
                    rows.add(i);
                }
            }
        }
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    private int visibleRows() {
        return height / ROW;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - visibleRows());
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        graphics.fill(getX(), getY(), getX() + width, getY() + height, AccentFrame.slot());
        PlanView view = nodes.view();
        if (view == null) {
            return;
        }
        int shown = Math.min(visibleRows(), rows.size() - scroll);
        int chipX = getX() + width - CHIP_WIDTH - 6;
        for (int r = 0; r < shown; r++) {
            int node = rows.getInt(scroll + r);
            int y = getY() + r * ROW;
            CpuNodeState state = nodes.state(node);
            int colour = CpuNodes.colour(state);
            if (state == CpuNodeState.WAITING) {
                graphics.fill(getX(), y, getX() + width, y + ROW, Accent.withAlpha(Accent.palette().amber(), 0x22));
            }
            KeyDisplay.draw(graphics, view.nodeKey(node), getX() + 2, y + 3);
            String count = nodes.count(node);
            int countX = chipX - 6 - font.width(count);
            TextScale.text(graphics, font, count, countX, y + 7,
                    state == CpuNodeState.DONE ? colour : AccentFrame.text(), false);
            int textX = getX() + 22;
            int room = Math.max(0, countX - 4 - textX);
            TextScale.text(graphics, font,
                    TextFit.fit(KeyDisplay.name(view.nodeKey(node)).getString(), room, font::width), textX, y + 2,
                    AccentFrame.text(), false);
            int provider = view.nodes().get(node).provider();
            CpuStatus.Workers group = nodes.workers(node);
            if (group != null) {
                // A Recipe Book step names its worker group's load; the stuck ones are in the tooltip.
                TextScale.text(graphics, font, TextFit.fit(CpuNodes.workersLine(group).getString(), room, font::width),
                        textX, y + 12, group.stuck().isEmpty() ? AccentFrame.label() : StatusPalette.warn(), false);
            } else if (provider >= 0 && provider < view.providers().size()) {
                TextScale.text(graphics, font,
                        TextFit.fit(view.providers().get(provider).getString(), room, font::width), textX, y + 12,
                        AccentFrame.label(), false);
            }
            graphics.fill(chipX, y + 5, chipX + CHIP_WIDTH, y + 17, Accent.palette().hoverFill());
            graphics.fill(chipX, y + 5, chipX + 2, y + 17, colour);
            TextScale.text(graphics, font,
                    TextFit.fit(nodes.chip(node, state).getString(), CHIP_WIDTH - 7, font::width), chipX + 5, y + 7,
                    colour, false);
        }
        if (rows.size() > visibleRows()) {
            int thumb = Math.max(8, height * visibleRows() / rows.size());
            int thumbY = getY() + (height - thumb) * scroll / Math.max(1, maxScroll());
            graphics.fill(getX() + width - 4, getY(), getX() + width - 1, getY() + height, AccentFrame.slotEdge());
            graphics.fill(getX() + width - 4, thumbY, getX() + width - 1, thumbY + thumb, AccentFrame.accent());
        }
    }

    /** The node of the row under the mouse, or -1. */
    private int nodeAt(double mouseX, double mouseY) {
        if (!isMouseOver(mouseX, mouseY)) {
            return -1;
        }
        int row = scroll + (int) ((mouseY - getY()) / ROW);
        return row >= 0 && row < rows.size() ? rows.getInt(row) : -1;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!isMouseOver(x, y)) {
            return false;
        }
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll());
        return true;
    }

    /** Draws the hovered row's tooltip, if any. */
    void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int node = nodeAt(mouseX, mouseY);
        PlanView view = nodes.view();
        if (node < 0 || view == null) {
            return;
        }
        List<Component> lines = new ArrayList<>();
        lines.add(KeyDisplay.name(view.nodeKey(node)));
        lines.addAll(nodes.lines(node, false));
        ScreenComponents.tooltip(graphics, font, lines, mouseX, mouseY);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
