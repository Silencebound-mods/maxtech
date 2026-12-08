package dev.silencebound.maxtech.lib.menu;

import dev.silencebound.maxtech.lib.api.inventory.FluidTank;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.inventory.ResourceTank;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.LayoutPlan;
import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlotNote;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.MenuTab;
import dev.silencebound.maxtech.lib.api.menu.PortValue;
import dev.silencebound.maxtech.lib.api.menu.SlotNotes;
import dev.silencebound.maxtech.lib.api.menu.TankValue;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * The menu of a {@link MenuDefinition}, on both sides: the definition's slot groups at the places its layout gives them
 * (in declaration order, then the player's inventory), its shift-click order and its tanks' bucket clicks. Slot
 * positions come from {@link MenuDefinition#plan()}, pure arithmetic, so they are the same on the server and the
 * client. A group the layout lacks (a problem in dev runs) sits far off the panel; the upgrades tab's group sits where
 * its flyout opens ({@code SideTabLayout}) and shows only while the flyout does. Button ids: fluid tank {@code n} of
 * the definition (declaration order, counting only tanks that take bucket clicks) is {@link ToolkitMenu#TANK_BUTTONS}
 * plus n; choice {@code c} (the constant's ordinal) of cycle action {@code a} is {@link ToolkitMenu#ACTION_BUTTONS}
 * plus {@code a * }{@link CycleAction#MAX_CHOICES}{@code  + c}. Mode {@code m} ({@link PortFaceMode#id()}) of face
 * {@code f} ({@code get3DDataValue}, or 6 for all six faces) of kind {@code k} (its position in the value's kinds) of
 * port value {@code p} is {@link ToolkitMenu#PORT_BUTTONS} plus
 * {@code ((p * }{@link PortValue#MAX_KINDS}{@code  + k) * 7 + f) * 3 + m}. Edit {@code e}
 * ({@link MenuDefinition.Filter}'s constants) of filter {@code n} is {@link ToolkitMenu#FILTER_BUTTONS} plus
 * {@code n * }{@link FilterValue#BUTTON_STRIDE}{@code  + e}. Any other id, an ordinal past the enum's constants, a mode
 * the port does not allow for the kind, or a filter edit the filter's shape or the carried item refuses does nothing. A
 * cycle action that is a row of a tab ({@link MenuTab.Setting}) and no button of the layout is taken only while one of
 * its rows can be used: its tab shows and the row is enabled with the host's current values.
 */
public final class DefinedMenu<H> extends ToolkitMenu<H> {
    /** Where slots of a group the layout lacks go: off any screen. */
    private static final int NOWHERE = -10_000;

    private final MenuDefinition<H> definition;
    private final @Nullable H host;
    private static final int FACES = 7;
    private static final int MODES = 3;

    private final int[] tankButtons;
    /** Whether the screen shows the upgrades tab's slots; set on the client only. */
    private final UpgradeSlot.Shown upgradesShown = new UpgradeSlot.Shown();
    /**
     * The tab rows of each cycle action, by action index; null for an action the layout shows as a button or no tab
     * holds, which the server always takes.
     */
    private final MenuTab.Setting[] @Nullable [] rowsOf;
    /** The notes of each menu slot's group, by menu slot index; null for a slot without notes. */
    private final @Nullable SlotNotes<?>[] notes;

    /** The server menu over {@code host}, or with a null host the client menu over empty copies of the slots. */
    public DefinedMenu(MenuDefinition<H> definition, int containerId, Inventory inventory, @Nullable H host) {
        super(definition.type().get(), containerId, inventory.player, definition.values(), host);
        this.definition = definition;
        this.host = host;
        List<MenuItems<H>> items = definition.items();
        ItemSlots[] inventories = new ItemSlots[items.size()];
        for (int i = 0; i < inventories.length; i++) {
            MenuItems<H> handle = items.get(i);
            ItemSlots slots = host != null ? handle.get(host) : handle.shape().build(slot -> {
            });
            if (slots.size() != handle.size()) {
                throw new IllegalArgumentException("Inventory " + i + " of menu " + definition.name() + " has "
                        + slots.size() + " slots, its shape " + handle.size());
            }
            inventories[i] = slots;
        }
        IdentityHashMap<MenuSlots, LayoutPlan.Box> placed = new IdentityHashMap<>();
        LayoutPlan.@Nullable Box playerBox = null;
        for (LayoutPlan.Box box : definition.plan().boxes()) {
            if (box.node() instanceof Layout.Slots slots) {
                placed.putIfAbsent(slots.group(), box);
            } else if (box.node() instanceof Layout.PlayerInventory && playerBox == null) {
                playerBox = box;
            }
        }
        List<MenuSlots> groups = definition.slots();
        SlotGroup[] added = new SlotGroup[groups.size()];
        MenuSlots upgrades = definition.upgradeSlots().orElse(null);
        for (MenuSlots group : groups) {
            if (group == upgrades) {
                added[group.index()] = addUpgradeSlots(inventories[group.items().index()], group.from(), group.to(),
                        definition.plan().panelWidth(), upgradesShown);
                continue;
            }
            LayoutPlan.Box box = placed.get(group);
            int x = box != null ? box.x() + 1 : NOWHERE;
            int y = box != null ? box.y() + 1 : NOWHERE;
            int columns = box != null ? ((Layout.Slots) box.node()).columns() : group.size();
            added[group.index()] = addSlots(inventories[group.items().index()], group.from(), group.to(), x, y,
                    columns);
        }
        if (playerBox != null) {
            addPlayerInventory(inventory, playerBox.x() + 1, playerBox.y() + 1);
        }
        List<MenuSlots> order = definition.shiftOrder();
        SlotGroup[] shift = new SlotGroup[order.size()];
        for (int i = 0; i < shift.length; i++) {
            shift[i] = added[order.get(i).index()];
        }
        shiftClick(shift);
        notes = new SlotNotes<?>[slots.size()];
        for (SlotNotes<?> declared : definition.slotNotes()) {
            SlotGroup group = added[declared.group().index()];
            for (int i = 0; i < group.size(); i++) {
                notes[group.firstMenuSlot() + i] = declared;
            }
        }
        rowsOf = rowsOf(definition);
        List<MenuDefinition.Tank<H, ?>> tanks = definition.tanks();
        tankButtons = new int[tanks.size()];
        for (int i = 0; i < tankButtons.length; i++) {
            MenuDefinition.Tank<H, ?> tank = tanks.get(i);
            if (!tank.buckets()) {
                tankButtons[i] = -1;
                continue;
            }
            // Only Builder.tank(Function) sets buckets, and its getter returns a FluidTank.
            ResourceTank<?> held = host != null ? tank.tank().apply(host) : null;
            tankButtons[i] = addTank((FluidTank) held);
        }
    }

    /** The flag the upgrades tab's slots read: whether the screen shows them. Client thread. */
    public UpgradeSlot.Shown upgradesShown() {
        return upgradesShown;
    }

    /** The menu slots of the upgrades tab, in order; empty for a definition without one. */
    public List<Slot> upgradeSlots() {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : slots) {
            if (slot instanceof ToolkitUpgradeSlot) {
                out.add(slot);
            }
        }
        return out;
    }

    /**
     * Hands {@code label} to the definition's label setter, for the label flyout's edit ({@link LabelPayload}); false
     * for the client menu, a menu {@code player} may no longer use, a definition without a label tab or a label equal
     * to the host's. Server thread.
     */
    public boolean editLabel(Player player, MachineLabel label) {
        H source = host;
        MenuDefinition.Label<H> declared = definition.label().orElse(null);
        if (source == null || declared == null || !stillValid(player)) {
            return false;
        }
        return declared.apply(source, label);
    }

    /** The definition this menu was built from. */
    public MenuDefinition<H> definition() {
        return definition;
    }

    /**
     * The note of {@code slot} if it is dimmed ({@link MenuSlotNote#dimmed()}), as this menu's values have it; null for
     * a slot that is plain or has no notes. Reads two arrays and allocates nothing, so a screen may ask every frame.
     */
    public @Nullable MenuSlotNote dimmed(Slot slot) {
        int index = slot.index;
        if (index < 0 || index >= notes.length || !(slot instanceof ToolkitSlot toolkit)) {
            return null;
        }
        SlotNotes<?> group = notes[index];
        if (group == null) {
            return null;
        }
        MenuSlotNote note = group.get(values(), toolkit.index());
        return note.dimmed() ? note : null;
    }

    /**
     * The {@code clickMenuButton} id of {@code tank}'s bucket clicks, or -1 for a tank that takes none (not a fluid
     * tank) or of another definition.
     */
    public int tankButton(TankValue tank) {
        List<MenuDefinition.Tank<H, ?>> tanks = definition.tanks();
        for (int i = 0; i < tanks.size(); i++) {
            if (tanks.get(i).value() == tank) {
                return tankButtons[i];
            }
        }
        return -1;
    }

    /**
     * The {@code clickMenuButton} id that asks for {@code choice} of {@code action}, or -1 for another definition's.
     */
    @SuppressWarnings("EnumOrdinal") // the ordinal only travels to a server of the same build
    public <E extends Enum<E> & MenuChoice> int cycleButton(CycleAction<E> action, E choice) {
        List<MenuDefinition.Cycle<H, ?>> cycles = definition.cycles();
        int index = action.index();
        if (index >= cycles.size() || cycles.get(index).action() != action) {
            return -1;
        }
        return ACTION_BUTTONS + index * CycleAction.MAX_CHOICES + choice.ordinal();
    }

    /**
     * The {@code clickMenuButton} id that asks for {@code mode} on {@code face} of {@code kind} of {@code port}, or -1
     * for another definition's port value or a kind it does not show.
     */
    public int faceButton(PortValue port, ResourceType<?> kind, Direction face, PortFaceMode mode) {
        List<MenuDefinition.Port<H>> ports = definition.ports();
        int index = port.index();
        int kindIndex = port.kindIndex(kind);
        if (index >= ports.size() || ports.get(index).value() != port || kindIndex < 0) {
            return -1;
        }
        return PORT_BUTTONS + ((index * PortValue.MAX_KINDS + kindIndex) * FACES + face.get3DDataValue()) * MODES
                + mode.id();
    }

    /** The id that asks for {@code mode} on all six faces of {@code kind}; -1 as for {@link #faceButton}. */
    public int allFacesButton(PortValue port, ResourceType<?> kind, PortFaceMode mode) {
        int first = faceButton(port, kind, Direction.DOWN, mode);
        return first < 0 ? -1 : first + MenuDefinition.Port.ALL_FACES * MODES;
    }

    /**
     * The {@code clickMenuButton} id of edit {@code op} ({@link MenuDefinition.Filter}'s constants) of {@code filter},
     * or -1 for another definition's filter or an op past the filter's ids.
     */
    public int filterButton(FilterValue filter, int op) {
        List<MenuDefinition.Filter<H>> filters = definition.filters();
        int index = filter.filterIndex();
        if (index >= filters.size() || filters.get(index).value() != filter || op < 0
                || op >= FilterValue.BUTTON_STRIDE) {
            return -1;
        }
        return FILTER_BUTTONS + index * FilterValue.BUTTON_STRIDE + op;
    }

    /**
     * The button id a click on ghost slot {@code slot} of {@code filter} sends: a left click with {@code carried} not
     * empty names it, any other click clears the slot. -1 as for {@link #filterButton}.
     */
    public int filterSlotClick(FilterValue filter, int slot, boolean right, ItemStack carried) {
        if (slot < 0 || slot >= filter.slots()) {
            return -1;
        }
        return filterButton(filter,
                !right && !carried.isEmpty() ? MenuDefinition.Filter.SET + slot : MenuDefinition.Filter.CLEAR + slot);
    }

    /**
     * The button id a click on tag slot {@code slot} of {@code filter} sends: with {@code carried} not empty the tag of
     * it after (left) or before (right) the one the slot shows in this menu's values, the first or last when it shows
     * none of the item's; with an empty hand a clear. -1 for an item without tags, and as for {@link #filterButton}.
     */
    public int filterTagClick(FilterValue filter, int slot, boolean right, ItemStack carried) {
        if (slot < 0 || slot >= filter.tags()) {
            return -1;
        }
        if (carried.isEmpty()) {
            return filterButton(filter, MenuDefinition.Filter.CLEAR_TAG + slot);
        }
        List<ResourceLocation> choices = FilterValue.tagChoices(carried);
        if (choices.isEmpty()) {
            return -1;
        }
        int at = values().filter(filter).tag(slot).map(choices::indexOf).orElse(-1);
        int size = choices.size();
        int next = right ? (at < 0 ? size - 1 : Math.floorMod(at - 1, size)) : (at + 1) % size;
        return filterButton(filter, MenuDefinition.Filter.SET_TAG + slot * FilterValue.MAX_TAG_CHOICES + next);
    }

    /**
     * Names {@code key} in ghost slot {@code slot} of the filter at {@code filterIndex}, for a recipe viewer's drag
     * ({@link FilterDropPayload}); false for the client menu, a menu {@code player} may no longer use, or what
     * {@link MenuDefinition.Filter#drop} refuses. Server thread.
     */
    public boolean dropOnFilter(Player player, int filterIndex, int slot, ItemKey key) {
        H source = host;
        List<MenuDefinition.Filter<H>> filters = definition.filters();
        if (source == null || filterIndex < 0 || filterIndex >= filters.size() || !stillValid(player)) {
            return false;
        }
        return filters.get(filterIndex).drop(source, slot, key, player.level().registryAccess());
    }

    /**
     * A cycle button (see the class comment) hands its choice to the definition's setter on the server, a face click
     * its mode to the port and a filter edit its result to the filter's setter; tank buttons go to {@link ToolkitMenu}.
     * The client menu has no host and ignores them.
     */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id < ACTION_BUTTONS) {
            return super.clickMenuButton(player, id);
        }
        H source = host;
        if (id >= FILTER_BUTTONS) {
            return source != null && clickFilter(source, player, id - FILTER_BUTTONS);
        }
        if (id >= PORT_BUTTONS) {
            return source != null && clickFace(source, id - PORT_BUTTONS);
        }
        int offset = id - ACTION_BUTTONS;
        int index = offset / CycleAction.MAX_CHOICES;
        List<MenuDefinition.Cycle<H, ?>> cycles = definition.cycles();
        if (source == null || index >= cycles.size()) {
            return false;
        }
        if (!usable(source, index)) {
            return false;
        }
        return cycles.get(index).apply(source, offset % CycleAction.MAX_CHOICES);
    }

    /**
     * Whether a click on cycle action {@code index} may reach its setter: always for an action no row gates, else only
     * while one of its rows is in a tab that shows and is enabled with the host's values read now.
     */
    private boolean usable(H source, int index) {
        MenuTab.Setting @Nullable [] rows = rowsOf[index];
        if (rows == null) {
            return true;
        }
        table().collect(source);
        for (MenuTab.Setting row : rows) {
            if (row.enabledIn(values())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The rows of each cycle action in the tabs that show on the server (every tab of rows with a setting); an empty
     * array for an action only hidden tabs hold, null for one no tab holds or the layout shows.
     */
    @SuppressWarnings("ReferenceEquality") // actions are handles; identity is the point
    private static MenuTab.Setting[] @Nullable [] rowsOf(MenuDefinition<?> definition) {
        int count = definition.cycles().size();
        MenuTab.Setting[] @Nullable [] out = new MenuTab.Setting[count][];
        boolean[] inLayout = new boolean[count];
        for (LayoutPlan.Box box : definition.plan().boxes()) {
            if (box.node() instanceof Layout.CycleButton button) {
                inLayout[button.action().index()] = true;
            }
        }
        for (int i = 0; i < count; i++) {
            if (inLayout[i]) {
                continue;
            }
            CycleAction<?> action = definition.cycles().get(i).action();
            List<MenuTab.Setting> found = new ArrayList<>();
            boolean inTab = false;
            for (MenuTab tab : definition.tabs()) {
                if (!(tab.content() instanceof MenuTab.Rows rows)) {
                    continue;
                }
                boolean shows = tab.present((guide, page) -> true);
                for (MenuTab.Row row : rows.rows()) {
                    if (row instanceof MenuTab.Setting setting && setting.action() == action) {
                        inTab = true;
                        if (shows) {
                            found.add(setting);
                        }
                    }
                }
            }
            if (inTab) {
                out[i] = found.toArray(new MenuTab.Setting[0]);
            }
        }
        return out;
    }

    private boolean clickFilter(H source, Player player, int offset) {
        int index = offset / FilterValue.BUTTON_STRIDE;
        List<MenuDefinition.Filter<H>> filters = definition.filters();
        return index < filters.size() && filters.get(index).apply(source, offset % FilterValue.BUTTON_STRIDE,
                getCarried(), player.level().registryAccess());
    }

    private boolean clickFace(H source, int offset) {
        int mode = offset % MODES;
        int face = offset / MODES % FACES;
        int kind = offset / (MODES * FACES) % PortValue.MAX_KINDS;
        int index = offset / (MODES * FACES * PortValue.MAX_KINDS);
        List<MenuDefinition.Port<H>> ports = definition.ports();
        return index < ports.size() && ports.get(index).apply(source, kind, face, mode);
    }

    @Override
    public boolean stillValid(Player player) {
        H source = host;
        if (source == null) {
            return true;
        }
        BiPredicate<? super H, Player> test = definition.validWhile().orElse(null);
        if (test != null) {
            return test.test(source, player);
        }
        return !(source instanceof BlockEntity blockEntity) || Container.stillValidBlockEntity(blockEntity, player);
    }
}
