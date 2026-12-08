package dev.silencebound.maxtech.lib.api.client.gui.tab;

import dev.silencebound.maxtech.lib.api.menu.FlyoutSlot;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractContainerScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A container screen with side tabs: the subclass declares its tabs on {@link #tabs()} in its constructor and keeps
 * only what the block is about in its panel. This class lays the tabs out beside the panel in {@code init}, draws the
 * panel ({@link #extractPanel}) and then the open flyout, hands it keys and clicks first (Escape closes it, clicks
 * inside never reach the panel), treats the tabs and the flyout as inside the screen (a carried stack is not thrown
 * there) and lays itself out again when the set of tabs changes. Subclasses draw their panel in {@link #extractPanel}
 * and call {@code super} in {@code init}, {@code keyPressed} and {@code mouseClicked}. Client thread only.
 *
 * @param <M>
 *            the screen's menu
 */
public abstract class TabbedScreen<M extends AbstractContainerMenu> extends ExtractContainerScreen<M> {
    private final TabColumn column;

    /** A screen with an empty {@link TabColumn}. */
    protected TabbedScreen(M menu, Inventory inventory, Component title, int width, int height) {
        this(menu, inventory, title, width, height, new TabColumn());
    }

    /** A screen with {@code column}, for a mod's own {@link TabColumn} subclass. */
    protected TabbedScreen(M menu, Inventory inventory, Component title, int width, int height, TabColumn column) {
        super(menu, inventory, title, width, height);
        this.column = column;
    }

    /** The screen's tab column; declare tabs on it in the constructor. */
    protected TabColumn tabs() {
        return column;
    }

    @Override
    protected void init() {
        super.init();
        placePanel();
        column.layout(leftPos, topPos, panelWidth(), panelHeight(), width, height,
                SideTabs.host(this::addRenderableWidget, this::removeWidget));
    }

    /**
     * Moves the panel before the tabs are laid out beside it: a screen that sizes itself to the window sets
     * {@code leftPos} and {@code topPos} here (vanilla centres the panel alone, which can push the tab column off a
     * small window). Does nothing by default.
     */
    protected void placePanel() {
    }

    /**
     * The panel's width, which the tabs go beside: {@code imageWidth}, or less for a screen that sizes its panel to the
     * window ({@code imageWidth} is final and keeps the size the screen was made with).
     */
    protected int panelWidth() {
        return imageWidth;
    }

    /** The panel's height; see {@link #panelWidth}. */
    protected int panelHeight() {
        return imageHeight;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (column.tick()) {
            rebuildWidgets();
        }
    }

    /**
     * Draws the screen's background, the panel ({@link #extractPanel}) and then the open flyout's box and text, so a
     * flyout pushed over the panel on a small window stays readable; widgets draw over all of it.
     */
    @Override
    public final void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        column.frame();
        super.extractBackground(graphics, mouseX, mouseY, a);
        extractPanel(graphics, mouseX, mouseY, a);
        if (!column.coversPanel()) {
            column.extract(graphics, font, mouseX, mouseY);
        }
    }

    /**
     * The panel, its slots and widgets as usual; then a flyout pushed over the panel (a small window) draws above the
     * slots in a later stratum with its widgets, and a slot under the open flyout is neither highlighted for tooltips
     * nor clicked (clicks there stop at the flyout). Upgrade slots, which sit in their flyout, stay usable.
     */
    @Override
    public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractContents(graphics, mouseX, mouseY, a);
        if (column.overFlyout(mouseX, mouseY) && !(hoveredSlot instanceof FlyoutSlot)) {
            hoveredSlot = null;
        }
        if (column.coversPanel()) {
            graphics.graphics().pose().translate(0.0F, 0.0F, 200.0F);
            column.extract(graphics, font, mouseX, mouseY);
            column.extractFlyoutWidgets(graphics, mouseX, mouseY, a);
        }
    }

    /** Draws the panel and its slots' frames; called by {@link #extractBackground}. */
    protected abstract void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a);

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (column.keyPressed(event, getFocused())) {
            if (event.isEscape()) {
                setFocused(null);
            }
            return true;
        }
        return super.keyPressed(event);
    }

    /**
     * Closes the open flyout before the menu closes, so a flyout that sends its edit on close (the label flyout) sends
     * it while the server still has the menu open.
     */
    @Override
    public void onClose() {
        column.closeFlyout();
        super.onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (column.mouseClicked(event, hoveredSlot)) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** The tabs and the open flyout count as inside, so a click there never throws the carried stack. */
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int portButton) {
        return super.hasClickedOutside(mouseX, mouseY, left, top, portButton) && !column.contains(mouseX, mouseY);
    }

    /** The tab column and the open flyout, for recipe viewers to keep clear of; empty before the first layout. */
    public List<Rect2i> tabAreas() {
        return column.areas();
    }

    /** {@link #tabAreas()} of {@code screen} when it is a tabbed screen; empty otherwise. */
    public static List<Rect2i> areasOf(Screen screen) {
        return screen instanceof TabbedScreen<?> tabbed ? tabbed.tabAreas() : List.of();
    }
}
