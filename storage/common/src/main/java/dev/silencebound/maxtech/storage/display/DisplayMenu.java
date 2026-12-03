package dev.silencebound.maxtech.storage.display;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.condition.ConditionMenu;
import dev.silencebound.maxtech.storage.display.task.TaskBoardSync;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

/**
 * A screen's settings GUI in the Accent Frame style: one ghost slot for the counted item (whose tags the tag count
 * steps through, as the condition switch does) and buttons for the rest, sent as vanilla menu button clicks, so it
 * needs no payload of its own. Settings travel back as data slots. The line and bar modes need the {@code holo_graphs}
 * research of the player's team; without it the mode button skips them. A panel's GUI sets its whole wall.
 */
public final class DisplayMenu extends AbstractContainerMenu implements LabelMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 218;
    public static final int SLOT_X = 8;
    public static final int SLOT_Y = 83;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 138;

    public static final int CYCLE_MODE = 0;
    public static final int NEXT_TAG = 2;
    public static final int CYCLE_WINDOW = 3;
    public static final int CYCLE_ACCENT = 4;
    /** A history chart's sample interval ({@link ChartSettings#INTERVALS}). */
    public static final int CYCLE_INTERVAL = 5;
    /** The status light's thresholds ({@link StyleSettings#nextLight}). */
    public static final int CYCLE_LIGHT = 6;
    /** A tag count's icon: cycling through the tag's items, or the counted item only. */
    public static final int TOGGLE_ICON_PIN = 7;
    /** Drops a custom display's template, so it shows its preset again. */
    public static final int BACK_TO_PRESET = 8;
    /** Button ids from here to {@link #SOURCE_BASE} + 31 pick the source with that network id (the source picker). */
    public static final int SOURCE_BASE = 32;
    /** Button ids from here to {@link #SET_MODE_BASE} - 1 apply the {@link DisplayPreset} at that index. */
    public static final int PRESET_BASE = 64;
    /** How many ids each "set" range holds. */
    public static final int RANGE = 32;
    /** Button ids from here set the mode at that index of {@link DisplayControls#modes} for the source (dropdowns). */
    public static final int SET_MODE_BASE = 96;
    /** Button ids from here set the window at that index of {@link DisplaySettings#WINDOWS}, or a chart's hours. */
    public static final int SET_WINDOW_BASE = SET_MODE_BASE + RANGE;
    /** Button ids from here set the accent at that index of {@link DisplaySettings#ACCENTS}. */
    public static final int SET_ACCENT_BASE = SET_WINDOW_BASE + RANGE;
    /** Button ids from here set a chart's interval at that index of {@link ChartSettings#INTERVALS}. */
    public static final int SET_INTERVAL_BASE = SET_ACCENT_BASE + RANGE;

    private static final int MODE = 0;
    private static final int SOURCE = 1;
    private static final int WINDOW = 2;
    private static final int ACCENT = 3;
    private static final int TAG = 4;
    private static final int LOCKED = 5;
    private static final int INTERVAL = 6;
    private static final int CHART_HOURS = 7;
    private static final int STYLE = 8;
    private static final int ICON_PIN = 9;
    private static final int SLOTS = 10;

    private final @Nullable DisplayDevice device;
    private final Container ghost;
    /** Where the screen is (its panel, or its cable), and the part's face or -1; for the client's text editor. */
    private final BlockPos pos;
    private final int side;
    private final DataSlot[] data = new DataSlot[SLOTS];
    /** The task editor's board as the server last sent it; client side. */
    private @Nullable TaskBoardSync tasks;
    private int tasksVersion;
    private @Nullable DisplayTemplateReply templateReply;
    private int templateReplies;
    /** Whether the client's screen is in a view without the slots (presets, source picker); client side. */
    private boolean slotHidden;

    private DisplayMenu(int containerId, Inventory inventory, @Nullable DisplayDevice device, Container ghost,
            BlockPos pos, int side) {
        super(ModMenus.DISPLAY.get(), containerId);
        this.device = device;
        this.ghost = ghost;
        this.pos = pos;
        this.side = side;
        addSlot(new GhostSlot(ghost, SLOT_X, SLOT_Y, this));
        // As addStandardInventorySlots, but hidden behind the preset grid and the source picker.
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new ViewSlot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new ViewSlot(inventory, col, INVENTORY_X + col * 18, INVENTORY_Y + 58));
        }
        for (int i = 0; i < SLOTS; i++) {
            data[i] = device == null ? DataSlot.standalone() : new Live(device, inventory.player, i);
            addDataSlot(data[i]);
        }
    }

    /** The client's menu; data slots and slot sync fill it. */
    public static DisplayMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        int side = buffer.readVarInt();
        return new DisplayMenu(containerId, inventory, null, new SimpleContainer(1), pos, side);
    }

    /** The server's menu over {@code device}'s live settings; GameTests build it directly. */
    public static DisplayMenu forDevice(int containerId, Inventory inventory, DisplayDevice device) {
        return new DisplayMenu(containerId, inventory, device, new SimpleContainer(1), BlockPos.ZERO, -1);
    }

    /** The screen the menu configures; null on the client. */
    public @Nullable DisplayDevice device() {
        return device;
    }

    /**
     * The client's copy of the screen's settings (with its text), from the panel or part the opening packet named; the
     * defaults if the client does not have it. Client side.
     */
    public DisplaySettings clientSettings(Level level) {
        DisplaySettings settings = DisplayTargets.settings(level, pos, side);
        return settings == null ? DisplaySettings.DEFAULT : settings;
    }

    /** Takes the board the server sent for the task editor; client side. */
    public void acceptTasks(TaskBoardSync sync) {
        tasks = sync;
        tasksVersion++;
    }

    /** The task editor's board as the server last sent it, or null before the first; client side. */
    public @Nullable TaskBoardSync tasks() {
        return tasks;
    }

    /** Counts the boards received; the editor rebuilds its list when it changed. */
    public int tasksVersion() {
        return tasksVersion;
    }

    /** Takes the server's answer to a template save; client side. */
    public void acceptTemplateReply(DisplayTemplateReply reply) {
        templateReply = reply;
        templateReplies++;
    }

    /** The server's answer to the last template save, or null before the first; client side. */
    public @Nullable DisplayTemplateReply templateReply() {
        return templateReply;
    }

    /** Counts the template save answers received; the editor reacts when it changed. */
    public int templateReplies() {
        return templateReplies;
    }

    /** Whether this GUI configures a part rather than a panel wall. */
    public boolean isPart() {
        return side >= 0;
    }

    /** The screen's size in blocks as the client knows it: its wall's panels, or a part's 12 px. Client side. */
    public Vec2 clientSize(Level level) {
        if (side >= 0) {
            return new Vec2(0.75F, 0.75F);
        }
        if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel
                && level.getBlockEntity(panel.anchor()) instanceof DisplayPanelBlockEntity anchor) {
            return new Vec2(anchor.wallWidth(), anchor.wallHeight());
        }
        return new Vec2(1, 1);
    }

    /** The client's view of the screen (its live values), or null if the client does not have it. Client side. */
    public @Nullable DisplayView clientView(Level level) {
        if (side < 0 && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel) {
            // A wall's values live in its anchor's view.
            return DisplayTargets.view(level, panel.anchor(), -1);
        }
        return DisplayTargets.view(level, pos, side);
    }

    /** Opens the GUI of the screen at {@code pos} ({@code side} -1 for a panel, else the part's face). */
    public static void open(ServerPlayer player, DisplayDevice device, BlockPos pos, int side, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> forDevice(id, inventory, device), title), buffer -> {
                    buffer.writeBlockPos(pos);
                    buffer.writeVarInt(side);
                });
    }

    public DisplayMode mode() {
        return DisplayMode.byId(data[MODE].get());
    }

    public DisplaySourceKind source() {
        return DisplaySourceKind.byId(data[SOURCE].get());
    }

    public int windowSeconds() {
        return data[WINDOW].get();
    }

    public int accent() {
        return data[ACCENT].get();
    }

    /** The synced tag index in the counted item's tags ({@link ConditionMenu#tags}), -1 for none. */
    public int tagIndex() {
        return (short) data[TAG].get();
    }

    /** A history chart's chosen sample interval in ticks. */
    public int chartInterval() {
        return data[INTERVAL].get();
    }

    /** A history chart's window in hours. */
    public int chartHours() {
        return data[CHART_HOURS].get();
    }

    /** The status light's warn percent (amber). */
    public int lightWarn() {
        return data[STYLE].get() & 0x7F;
    }

    /** The status light's bad percent (red). */
    public int lightBad() {
        return data[STYLE].get() >> 7 & 0x7F;
    }

    /** Whether a low value is the bad one for the status light. */
    public boolean lightLowBad() {
        return (data[STYLE].get() >> 14 & 1) != 0;
    }

    /** Whether a tag count's icon shows the counted item only instead of cycling. */
    public boolean iconPinned() {
        return data[ICON_PIN].get() != 0;
    }

    /** Whether the graph modes wait for research. */
    public boolean graphsLocked() {
        return data[LOCKED].get() != 0;
    }

    /** Hides or shows the slots while the client's screen is in a view without them; client side. */
    public void setSlotHidden(boolean hidden) {
        slotHidden = hidden;
    }

    /** The ghost slot's item: the counted item, or the tag's source item. */
    public ItemStack countedItem() {
        return slots.get(0).getItem();
    }

    @Override
    public void broadcastChanges() {
        DisplayDevice current = device;
        if (current != null) {
            ItemStack shown = current.settings().item()
                    .map(key -> key.key() instanceof ItemKey item ? item.toStack(1) : ItemStack.EMPTY)
                    .orElse(ItemStack.EMPTY);
            if (!ItemStack.isSameItemSameComponents(shown, ghost.getItem(0))) {
                ghost.setItem(0, shown);
            }
        }
        super.broadcastChanges();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        DisplayDevice current = device;
        if (current == null || !NetworkAccess.canConfigure(player, current)) {
            return false;
        }
        DisplaySettings settings = current.settings();
        DisplaySettings changed = switch (id) {
            case CYCLE_MODE -> settings.withMode(nextMode(settings.source(), settings.mode(), player));
            case NEXT_TAG -> settings.withTag(nextTag(settings).orElse(null));
            case CYCLE_WINDOW -> settings.source() == DisplaySourceKind.HISTORY
                    ? settings.withChart(settings.chart().nextWindow())
                    : settings.withWindow(nextWindow(settings.windowSeconds()));
            case CYCLE_INTERVAL -> settings.withChart(settings.chart().nextInterval());
            case CYCLE_LIGHT -> settings.withStyle(settings.style().nextLight());
            case TOGGLE_ICON_PIN -> settings.withStyle(settings.style().withPinIcon(!settings.style().pinIcon()));
            case CYCLE_ACCENT -> settings.withAccent((settings.accent() + 1) % DisplaySettings.ACCENTS.size());
            case BACK_TO_PRESET -> settings.custom() ? settings.withTemplate("") : null;
            default -> pick(settings, id, player);
        };
        if (changed == null) {
            return false;
        }
        current.applySettings(changed);
        return true;
    }

    /** The settings after the source picker's or a preset's button {@code id}, or null for an id that is neither. */
    private static @Nullable DisplaySettings pick(DisplaySettings settings, int id, Player player) {
        if (id >= SET_MODE_BASE && id < SET_INTERVAL_BASE + RANGE) {
            return set(settings, id, player);
        }
        if (id >= PRESET_BASE && id < SET_MODE_BASE) {
            DisplayPreset preset = DisplayPreset.byIndex(id - PRESET_BASE);
            return preset == null ? null : preset.apply(settings).withTemplate("");
        }
        if (id >= SOURCE_BASE && id < PRESET_BASE) {
            DisplaySourceKind source = DisplaySourceKind.byId(id - SOURCE_BASE);
            // An unknown id reads as the item count; only the id of a real source counts.
            if (source.id() != id - SOURCE_BASE || (source == DisplaySourceKind.HISTORY && !graphsUnlocked(player))) {
                return null;
            }
            return settings.withSource(source).withMode(DisplayControls.modeFor(source, settings.mode()))
                    .withTemplate("");
        }
        return null;
    }

    /**
     * The settings after a dropdown's "set" button {@code id}: the picked mode, window, accent or interval, or null for
     * an index out of range or a graph the player's team has not unlocked.
     */
    private static @Nullable DisplaySettings set(DisplaySettings settings, int id, Player player) {
        int range = (id - SET_MODE_BASE) / RANGE;
        int index = (id - SET_MODE_BASE) % RANGE;
        return switch (range) {
            case 0 -> setMode(settings, index, player);
            case 1 -> setWindow(settings, index);
            case 2 -> index < DisplaySettings.ACCENTS.size() ? settings.withAccent(index) : null;
            default -> index < ChartSettings.INTERVALS.size()
                    ? settings.withChart(new ChartSettings(settings.chart().value(),
                            ChartSettings.INTERVALS.getInt(index), settings.chart().windowHours()))
                    : null;
        };
    }

    private static @Nullable DisplaySettings setMode(DisplaySettings settings, int index, Player player) {
        List<DisplayMode> modes = DisplayControls.modes(settings.source());
        if (index >= modes.size() || (modes.get(index).isGraph() && !graphsUnlocked(player))) {
            return null;
        }
        return settings.withMode(modes.get(index));
    }

    private static @Nullable DisplaySettings setWindow(DisplaySettings settings, int index) {
        if (settings.source() == DisplaySourceKind.HISTORY) {
            return index < ChartSettings.WINDOWS.size()
                    ? settings.withChart(new ChartSettings(settings.chart().value(), settings.chart().intervalTicks(),
                            ChartSettings.WINDOWS.getInt(index)))
                    : null;
        }
        return index < DisplaySettings.WINDOWS.size()
                ? settings.withWindow(DisplaySettings.WINDOWS.getInt(index))
                : null;
    }

    private static boolean graphsUnlocked(Player player) {
        return ResearchUnlocks.isUnlocked(player, DisplayContent.HOLO_GRAPHS);
    }

    /**
     * The mode after {@code mode} among the styles {@code source} can draw, skipping the graphs while the player's team
     * lacks their research.
     */
    static DisplayMode nextMode(DisplaySourceKind source, DisplayMode mode, Player player) {
        List<DisplayMode> modes = DisplayControls.modes(source);
        int at = modes.indexOf(mode);
        boolean graphs = graphsUnlocked(player);
        for (int step = 1; step <= modes.size(); step++) {
            DisplayMode next = modes.get(Math.floorMod(at + step, modes.size()));
            if (graphs || !next.isGraph()) {
                return next;
            }
        }
        return mode;
    }

    static int nextWindow(int seconds) {
        int index = DisplaySettings.WINDOWS.indexOf(seconds);
        return DisplaySettings.WINDOWS.getInt((index + 1) % DisplaySettings.WINDOWS.size());
    }

    private static Optional<TagKey<Item>> nextTag(DisplaySettings settings) {
        if (settings.item().isEmpty()) {
            return Optional.empty();
        }
        List<TagKey<Item>> tags = tags(settings.item().get());
        if (tags.isEmpty()) {
            return Optional.empty();
        }
        int index = settings.tag().isPresent() ? tags.indexOf(settings.tag().get()) : -1;
        return Optional.of(tags.get((index + 1) % tags.size()));
    }

    /**
     * The tags a tag count of {@code key} can pick: an item's tags, else the tags of the key's own kind (a fluid's, a
     * chemical's) by id. Those travel in the settings' item tag field; the counted key's kind says whose tag it is.
     */
    public static List<TagKey<Item>> tags(StoredKey<?> key) {
        if (key.key() instanceof ItemKey item) {
            return ConditionMenu.tags(item.item());
        }
        List<TagKey<Item>> tags = new ArrayList<>();
        if (key.key() instanceof FluidKey fluid) {
            fluid.fluid().builtInRegistryHolder().tags()
                    .forEach(tag -> tags.add(TagKey.create(Registries.ITEM, tag.location())));
        } else {
            for (ResourceLocation id : ResourceDescriptions.tags(key)) {
                tags.add(TagKey.create(Registries.ITEM, id));
            }
        }
        return tags;
    }

    /**
     * The ghost slot takes the carried item as the counted key, or clears with an empty hand; nothing real moves. A
     * right click with a container counts what it holds instead (a bucket's fluid, a chemical tank's chemical). A new
     * key also picks its first tag, so a tag count works at once.
     */
    @Override
    public void clicked(int slotIndex, int buttonNum, ClickType containerInput, Player player) {
        if (slotIndex == 0) {
            DisplayDevice current = device;
            if (current != null && NetworkAccess.canConfigure(player, current)
                    && (containerInput == ClickType.PICKUP || containerInput == ClickType.QUICK_MOVE)) {
                Optional<StoredKey<?>> contents = containerInput == ClickType.PICKUP && buttonNum == 1
                        ? ResourcePicks.contained(getCarried(), true)
                        : Optional.empty();
                if (contents.isPresent()) {
                    setKey(current, contents.get());
                } else {
                    setItem(current, containerInput == ClickType.PICKUP ? getCarried() : ItemStack.EMPTY);
                }
            }
            return;
        }
        super.clicked(slotIndex, buttonNum, containerInput, player);
    }

    /** A shift-clicked inventory stack becomes the counted item. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        DisplayDevice current = device;
        if (index > 0 && current != null && NetworkAccess.canConfigure(player, current)) {
            ItemStack stack = slots.get(index).getItem();
            if (!stack.isEmpty()) {
                setItem(current, stack);
            }
        }
        return ItemStack.EMPTY;
    }

    private static void setItem(DisplayDevice device, ItemStack stack) {
        DisplaySettings settings = device.settings();
        if (stack.isEmpty()) {
            device.applySettings(settings.withItem((StoredKey<?>) null).withTag(null));
            return;
        }
        setKey(device, StorageKeys.of(ItemKey.of(stack)));
    }

    private static void setKey(DisplayDevice device, StoredKey<?> key) {
        List<TagKey<Item>> tags = tags(key);
        device.applySettings(device.settings().withItem(key).withTag(tags.isEmpty() ? null : tags.get(0)));
    }

    @Override
    public boolean stillValid(Player player) {
        DisplayDevice current = device;
        return current == null || (current.stillValid(player) && NetworkAccess.canConfigure(player, current));
    }

    /** A data slot read from the live settings on the server. */
    private static final class Live extends DataSlot {
        private final DisplayDevice device;
        private final Player player;
        private final int index;
        /** The settings the tag index was worked out for; it needs the item's tag list, so not every tick. */
        private @Nullable DisplaySettings cachedFor;
        private int cachedTag;

        Live(DisplayDevice device, Player player, int index) {
            this.device = device;
            this.player = player;
            this.index = index;
        }

        // Settings are replaced, never changed, so identity says whether they are the ones the cache was made for.
        @SuppressWarnings("ReferenceEquality")
        @Override
        public int get() {
            DisplaySettings settings = device.settings();
            return switch (index) {
                case MODE -> settings.mode().id();
                case SOURCE -> settings.source().id();
                case WINDOW -> settings.windowSeconds();
                case ACCENT -> settings.accent();
                case TAG -> {
                    if (settings != cachedFor) {
                        cachedFor = settings;
                        cachedTag = tagIndex(settings);
                    }
                    yield cachedTag;
                }
                case INTERVAL -> settings.chart().intervalTicks();
                case CHART_HOURS -> settings.chart().windowHours();
                case STYLE -> settings.style().packLight();
                case ICON_PIN -> settings.style().pinIcon() ? 1 : 0;
                default -> ResearchUnlocks.isUnlocked(player, DisplayContent.HOLO_GRAPHS) ? 0 : 1;
            };
        }

        private static int tagIndex(DisplaySettings settings) {
            return settings.item().isPresent() && settings.tag().isPresent()
                    ? tags(settings.item().get()).indexOf(settings.tag().get())
                    : -1;
        }

        @Override
        public void set(int value) {
        }
    }

    /** A player inventory slot of the settings view; the screen hides it in the other views. */
    private final class ViewSlot extends Slot {
        ViewSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return !slotHidden;
        }
    }

    /** A ghost slot: it shows the counted item and cannot be taken from or placed into the vanilla way. */
    private static final class GhostSlot extends Slot {
        private final DisplayMenu menu;

        GhostSlot(Container container, int x, int y, DisplayMenu menu) {
            super(container, 0, x, y);
            this.menu = menu;
        }

        /** Shown only for the sources that count an item, and not behind the presets or the source picker. */
        @Override
        public boolean isActive() {
            return !menu.slotHidden && DisplayControls.usesItem(menu.source());
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    @Override
    public @Nullable NetworkDevice labelDevice() {
        return LabelMenu.device(device);
    }
}
