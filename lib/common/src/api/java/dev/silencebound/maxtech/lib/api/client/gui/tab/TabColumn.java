package dev.silencebound.maxtech.lib.api.client.gui.tab;

import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.menu.FlyoutSlot;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/**
 * A screen's declared side tabs, built on {@link SideTabs}. The column rules: one column on the panel's right edge,
 * always in the order the tabs were given ({@link #tab}'s {@code order}, lower first, ties in declaration order),
 * showing only the tabs present now ({@link Entry#shown} and a flyout with content, {@link SideTabs.Flyout#hasContent})
 * with no gap for a missing one. A tab carries the accent dot while its settings differ from the defaults
 * ({@link Entry#changed}) and a badge when something needs the player ({@link Entry#badge}, or the column's
 * {@link #badge}). The column always ends with the {@link ScreenSettings} tab ("Screen settings"), so a screen with no
 * tabs of its own has a column holding only that one. A flyout opens right of the column and never under a tab icon
 * ({@link SideTabs#place}); {@link #areas} is the column and the open flyout, which recipe viewers keep clear of.
 *
 * <p>
 * A mod declares its tabs in its screen's constructor:
 *
 * <pre>{@code
 * SettingsFlyout machine = new SettingsFlyout(SettingsFlyout.ROW_WIDTH)
 *         .row(Component.translatable(REDSTONE_KEY), () -> modeName(), () -> click(NEXT), () -> click(BACK), ...);
 * tabs().tab(0, Icon.item(new ItemStack(Items.REDSTONE)), Component.translatable(MACHINE_KEY), machine)
 *         .changed(() -> mode() != RedstoneMode.IGNORE);
 * tabs().upgrades(1, icon, title, menu.upgradeSlots(), menu.upgradesShown(), null, () -> 0);
 * tabs().tab(2, icon, title, new LabelFlyout(binding));
 * }</pre>
 *
 * {@link TabbedScreen} wires the column into the screen; the calls that protocol needs (layout, frame, drawing, key and
 * mouse input) are package-private and not for mods, except {@link #contains}. A subclass may add work to
 * {@link #beforeLayout} and {@link #tick}. The set of tabs shown and each flyout's {@link SideTabs.Flyout#signature}
 * are checked every tick; the screen lays itself out again when they change, keeping the open tab. At most
 * {@link #MAX_TABS} tabs. Client thread only; nothing returns null unless marked {@code @Nullable}.
 */
public class TabColumn {
    /** The most tabs a column takes: one bit each in the mask that tells when the tabs shown changed. */
    public static final int MAX_TABS = 64;

    private final List<Entry> entries = new ArrayList<>();
    /** The screen settings tab, last in every column; not one of {@link #entries}. */
    private final Entry settings = new Entry(Integer.MAX_VALUE, ScreenSettings.icon(), ScreenSettings.title(),
            ScreenSettings.flyout());
    private Supplier<SideTabs.@Nullable Badge> columnBadge = () -> null;
    private @Nullable Entry badgePreferred;
    private @Nullable SideTabs tabs;
    private List<Entry> shown = List.of();
    private long shownMask = -1;
    private int[] signatures = new int[0];
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int screenWidth;
    /** Every widget the tabs added to the screen (tab buttons and the open flyout's widgets). */
    private final List<AbstractWidget> widgets = new ArrayList<>();

    /**
     * One declared tab, returned by {@link #tab}; set its rules with the methods below before the screen opens. Its
     * suppliers are read on the client thread each tick or frame, so they should be cheap.
     */
    public static final class Entry {
        private final int order;
        private final Icon icon;
        private final Component title;
        private final SideTabs.Flyout flyout;
        private @Nullable Runnable press;
        private BooleanSupplier shown = () -> true;
        private BooleanSupplier changed = () -> false;
        private Supplier<SideTabs.@Nullable Badge> badge = () -> null;

        private Entry(int order, Icon icon, Component title, SideTabs.Flyout flyout) {
            this.order = order;
            this.icon = icon;
            this.title = title;
            this.flyout = flyout;
        }

        /** Shows the tab only while {@code shown} is true (and its flyout has content); always by default. */
        public Entry shown(BooleanSupplier shown) {
            this.shown = shown;
            return this;
        }

        /** Shows the accent dot while {@code changed} is true (settings differ from the defaults); never by default. */
        public Entry changed(BooleanSupplier changed) {
            this.changed = changed;
            return this;
        }

        /** Shows the badge {@code badge} returns, none for null; read every frame. */
        public Entry badge(Supplier<SideTabs.@Nullable Badge> badge) {
            this.badge = badge;
            return this;
        }

        /** The tab's place in the column: lower first. */
        public int order() {
            return order;
        }

        /** The tab's title. */
        public Component title() {
            return title;
        }

        /** The tab's flyout. */
        public SideTabs.Flyout flyout() {
            return flyout;
        }

        /** Whether the tab shows now: its {@link #shown} rule and a flyout with content. */
        public boolean isShown() {
            return shown.getAsBoolean() && (press != null || flyout.hasContent());
        }

        boolean isChanged() {
            return changed.getAsBoolean();
        }
    }

    /**
     * Declares a tab at {@code order} in the column, showing {@code icon} with {@code title} as tooltip and flyout
     * title, opening {@code flyout}.
     *
     * @throws IllegalStateException
     *             when the column has {@link #MAX_TABS} tabs already
     */
    public Entry tab(int order, Icon icon, Component title, SideTabs.Flyout flyout) {
        if (entries.size() >= MAX_TABS) {
            throw new IllegalStateException("A tab column takes at most " + MAX_TABS + " tabs");
        }
        Entry entry = new Entry(order, icon, title, flyout);
        entries.add(entry);
        return entry;
    }

    /**
     * Declares an action tab at {@code order}: no flyout, a click runs {@code press} (such as opening a guide page).
     *
     * @throws IllegalStateException
     *             when the column has {@link #MAX_TABS} tabs already
     */
    public Entry action(int order, Icon icon, Component title, Runnable press) {
        Entry entry = tab(order, icon, title, new SettingsFlyout());
        entry.press = press;
        return entry;
    }

    /**
     * Declares the upgrades tab over the menu's {@code slots} ({@link UpgradeSlot}s placed with {@link SideTabLayout}),
     * which read {@code flag}: they show while the tab's flyout is open right of the panel. {@code note} is the line
     * under the slots in {@code noteColour}, null for none. The tab shows while there are slots; its dot while a slot
     * holds a card.
     */
    public Entry upgrades(int order, Icon icon, Component title, List<Slot> slots, UpgradeSlot.Shown flag,
            @Nullable Supplier<@Nullable Component> note, IntSupplier noteColour) {
        UpgradesFlyout flyout = new UpgradesFlyout(slots.size(),
                () -> screenWidth - (panelX + panelWidth + SideTabLayout.CONTENT_RIGHT_OF_PANEL) - SideTabs.PAD, note,
                noteColour, flag);
        return tab(order, icon, title, flyout).shown(() -> !slots.isEmpty()).changed(() -> {
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).hasItem()) {
                    return true;
                }
            }
            return false;
        });
    }

    /**
     * The column's badge (a device's problem): drawn on {@code preferred} while it shows, else on the first tab shown;
     * {@code badge} gives null for none and is read every frame. Replaces an earlier column badge; on its tab it wins
     * over the tab's own badge.
     */
    public TabColumn badge(Supplier<SideTabs.@Nullable Badge> badge, @Nullable Entry preferred) {
        this.columnBadge = badge;
        this.badgePreferred = preferred;
        return this;
    }

    /** Every declared tab, in declaration order. */
    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    /** The tabs that show now, in column order. Pure but for the entries' suppliers; allocates. */
    public List<Entry> shownNow() {
        List<Entry> out = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            if (entry.isShown()) {
                out.add(entry);
            }
        }
        return SideTabs.ordered(out, Entry::order);
    }

    /** The tab that carries the column's badge among {@code shown}: the preferred one when shown, else the first. */
    public @Nullable Entry badgeTab(List<Entry> shown) {
        Entry preferred = badgePreferred;
        if (preferred != null && shown.contains(preferred)) {
            return preferred;
        }
        return shown.isEmpty() ? null : shown.get(0);
    }

    // --- Layout ------------------------------------------------------------------------------------------------

    /** Called at the start of every {@link #layout}; does nothing by default. */
    protected void beforeLayout() {
    }

    /**
     * Lays the tabs out beside the panel at ({@code x}, {@code y}), {@code width} by {@code height}, on a window
     * {@code screenWidth} by {@code screenHeight}; {@link TabbedScreen} calls it from {@code init}. Keeps the open tab
     * open.
     */
    void layout(int x, int y, int width, int height, int screenWidth, int screenHeight, SideTabs.Host host) {
        beforeLayout();
        Entry open = openTab();
        SideTabs old = tabs;
        if (old != null) {
            old.close();
        }
        panelX = x;
        panelY = y;
        panelWidth = width;
        panelHeight = height;
        this.screenWidth = screenWidth;
        shownMask = currentMask();
        signatures = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            signatures[i] = entries.get(i).flyout.signature();
        }
        List<Entry> declared = shownNow();
        Entry badgeTab = badgeTab(declared);
        List<Entry> all = new ArrayList<>(declared);
        all.add(settings);
        shown = List.copyOf(all);
        List<SideTabs.Tab> list = new ArrayList<>(shown.size());
        for (Entry entry : shown) {
            Runnable press = entry.press;
            SideTabs.Tab built = (press != null
                    ? SideTabs.Tab.action(entry.icon, entry.title, press)
                    : SideTabs.Tab.of(entry.icon, entry.title, entry.flyout)).order(entry.order).changed(entry.changed);
            Supplier<SideTabs.@Nullable Badge> own = entry.badge;
            if (entry == badgeTab) {
                Supplier<SideTabs.@Nullable Badge> column = columnBadge;
                built.badge(() -> {
                    SideTabs.Badge badge = column.get();
                    return badge != null ? badge : own.get();
                });
            } else {
                built.badge(own);
            }
            list.add(built);
        }
        SideTabs next = new SideTabs(list);
        tabs = next;
        widgets.clear();
        SideTabs.Host tracking = SideTabs.host(widget -> {
            widgets.add(widget);
            host.add(widget);
        }, widget -> {
            widgets.remove(widget);
            host.remove(widget);
        });
        next.layout(x, y, width, height, screenWidth, screenHeight, tracking);
        if (open != null && shown.contains(open)) {
            next.open(shown.indexOf(open));
        }
    }

    private long currentMask() {
        long mask = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).isShown()) {
                mask |= 1L << i;
            }
        }
        return mask;
    }

    /** The tab open now, null for none. */
    public @Nullable Entry openTab() {
        SideTabs current = tabs;
        int index = current == null ? -1 : current.openIndex();
        return index >= 0 && index < shown.size() ? shown.get(index) : null;
    }

    /** Closes the open flyout, if any; {@link TabbedScreen} calls it when the screen closes. */
    void closeFlyout() {
        SideTabs current = tabs;
        if (current != null) {
            current.close();
        }
    }

    /** Opens {@code entry} when it shows; for tests and screens that open a tab themselves. */
    public void open(Entry entry) {
        SideTabs current = tabs;
        if (current != null && shown.contains(entry) && openTab() != entry) {
            current.open(shown.indexOf(entry));
        }
    }

    // --- Every tick and frame ------------------------------------------------------------------------------------

    /**
     * Called every client tick; returns whether the tabs shown or a flyout's {@link SideTabs.Flyout#signature} changed,
     * so the screen must lay itself out again. Allocates nothing.
     */
    public boolean tick() {
        if (tabs == null) {
            return false;
        }
        if (currentMask() != shownMask || signatures.length != entries.size()) {
            return true;
        }
        for (int i = 0; i < signatures.length; i++) {
            if (entries.get(i).flyout.signature() != signatures[i]) {
                return true;
            }
        }
        return false;
    }

    /** Called every frame before drawing: shows the upgrade slots while their flyout is open where they sit. */
    void frame() {
        SideTabs current = tabs;
        SideTabs.Rect box = current == null ? null : current.flyoutBox();
        Entry open = openTab();
        boolean beside = box != null
                && box.x() + SideTabs.PAD == panelX + panelWidth + SideTabLayout.CONTENT_RIGHT_OF_PANEL
                && box.y() == panelY;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.flyout instanceof UpgradesFlyout flyout) {
                flyout.place(beside && entry == open);
            }
        }
    }

    /**
     * Whether the open flyout or the tab column overlaps the panel: on a window too small for the flyout beside the
     * panel they are pushed over it, and must then draw above the panel's slots and hide them from the mouse.
     */
    boolean coversPanel() {
        SideTabs current = tabs;
        if (current == null) {
            return false;
        }
        SideTabs.Rect box = current.flyoutBox();
        return overlapsPanel(current.columnRect()) || (box != null && overlapsPanel(box));
    }

    private boolean overlapsPanel(SideTabs.Rect rect) {
        return rect.x() < panelX + panelWidth && rect.right() > panelX && rect.y() < panelY + panelHeight
                && rect.bottom() > panelY;
    }

    /** Whether ({@code x}, {@code y}) is on the open flyout or the tab column. */
    boolean overFlyout(double x, double y) {
        SideTabs current = tabs;
        if (current == null) {
            return false;
        }
        SideTabs.Rect box = current.flyoutBox();
        return (box != null && box.contains(x, y)) || current.columnRect().contains(x, y);
    }

    /**
     * Draws the tab buttons and the open flyout's widgets again, for a column drawn above the panel's slots
     * ({@link #coversPanel}).
     */
    void extractFlyoutWidgets(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        SideTabs current = tabs;
        if (current == null) {
            return;
        }
        SideTabs.Rect box = current.flyoutBox();
        SideTabs.Rect column = current.columnRect();
        for (int i = 0; i < widgets.size(); i++) {
            AbstractWidget widget = widgets.get(i);
            if (column.contains(widget.getX(), widget.getY())
                    || (box != null && box.contains(widget.getX(), widget.getY()))) {
                widget.render(graphics.graphics(), mouseX, mouseY, a);
            }
        }
    }

    /** Draws the open flyout's box and content; call from the screen's background after the panel. */
    void extract(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        SideTabs current = tabs;
        if (current != null) {
            current.extractFlyout(graphics, font, mouseX, mouseY);
        }
    }

    /**
     * Escape closes an open flyout; while a text field in the flyout has the focus it takes every other key, so typing
     * never closes the screen or uses the hotbar keys. Returns whether the key was used.
     */
    boolean keyPressed(KeyEvent event, @Nullable GuiEventListener focused) {
        SideTabs current = tabs;
        if (current == null) {
            return false;
        }
        SideTabs.Rect box = current.flyoutBox();
        if (focused instanceof EditBox field && field.isFocused() && box != null
                && box.contains(field.getX(), field.getY()) && !event.isEscape()) {
            field.keyPressed(event.key(), event.scancode(), event.modifiers());
            return true;
        }
        return current.keyPressed(event);
    }

    /**
     * A click: closes the flyout when it lands outside it, and swallows one inside the flyout or the tab column that
     * misses their widgets, except on an upgrade slot the flyout shows. Returns whether the screen must stop there.
     */
    boolean mouseClicked(MouseButtonEvent event, @Nullable Slot hovered) {
        SideTabs current = tabs;
        if (current == null) {
            return false;
        }
        SideTabs.Rect box = current.flyoutBox();
        if (hovered instanceof FlyoutSlot && hovered.isActive() && box != null && box.contains(event.x(), event.y())) {
            return false;
        }
        return current.mouseClicked(event);
    }

    /** Whether ({@code x}, {@code y}) is on the tab column or the open flyout. */
    public boolean contains(double x, double y) {
        SideTabs current = tabs;
        if (current == null) {
            return false;
        }
        for (SideTabs.Rect rect : current.areas()) {
            if (rect.contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    /** The tab column and the open flyout, for recipe viewers to keep clear of; empty before the first layout. */
    public List<Rect2i> areas() {
        SideTabs current = tabs;
        if (current == null) {
            return List.of();
        }
        List<SideTabs.Rect> rects = current.areas();
        List<Rect2i> out = new ArrayList<>(rects.size());
        for (SideTabs.Rect rect : rects) {
            out.add(new Rect2i(rect.x(), rect.y(), rect.width(), rect.height()));
        }
        return out;
    }
}
