package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.vat.RateLock;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.lib.api.menu.SideTabLayout;
import dev.silencebound.maxtech.lib.api.menu.UpgradeSlot;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The soil rack's screen (FM5 item 3c): the controller's four upgrade slots (in the upgrades side tab) and the player's
 * inventory as real slots; the plots and zones as {@link RackSync} payloads into the client's {@link RackView}; the
 * rack's small numbers as data slots; and the player's edits as {@link RackEdit} payloads. Farms' own menu rather than
 * a Lib {@code MenuDefinition}, since Lib's layouts have no plot map (as the experiment bench).
 * <p>
 * Sync: nothing goes out until the client asks ({@link #REQUEST}, sent when its screen opens, so the first sync never
 * arrives before the screen). Then the rack's shape and every plot once, and after that only changes: the zones when
 * their revision moves, the shape again when the rack's plots change, and every {@link #CHECK_TICKS} ticks the plots
 * whose packed state or plant differ from what was sent. Statuses follow the lab's pass, which has no event per plot,
 * so the menu looks at its plots on that interval while it is open; nothing runs while no screen is open.
 * <p>
 * The screen opens on a plot (A4, {@link #focus()}) or on the overview. It stays valid while the controller exists and
 * the player stays near the block they opened it from. Server and client thread of its side.
 */
@SuppressWarnings("EnumOrdinal") // the ordinals only travel to a client of the same build
public final class SoilRackMenu extends AbstractContainerMenu {
    public static final String TITLE_KEY = "container.maxtech_farms.soil_rack";
    /** The prefix of the screen's lang keys. */
    public static final String SCREEN_KEY = "gui.maxtech_farms.soil_rack.screen.";
    /** The button id the client sends when its screen opens: start sending, everything once. */
    public static final int REQUEST = 0;
    /** The panel's size, for the slots' places; the screen draws to it. */
    public static final int WIDTH = 236;
    public static final int HEIGHT = 222;
    public static final int INVENTORY_X = 38;
    public static final int INVENTORY_Y = 140;
    /** Ticks between two looks at the plots' states while a screen is open. */
    public static final int CHECK_TICKS = 10;
    /** Data slot: the {@link RackScan.Result}'s ordinal. */
    public static final int DATA_RESULT = 0;
    /** Data slot: the rack's rate for plots in no zone, a {@link RateMode} ordinal. */
    public static final int DATA_RACK_RATE = 1;
    /** Data slot: bit 0 Boost may be chosen, bit 1 Auto (researched and no pack lock). */
    public static final int DATA_RATES = 2;
    /** Data slot: one bit per upgrade slot whose card still needs research. */
    public static final int DATA_LOCKED_CARDS = 3;
    /** Data slot: the pack's locked rate's ordinal plus one, 0 while the rate is not locked. */
    public static final int DATA_RATE_LOCK = 4;
    /** Data slot: the hologram settings, packed by {@link #packDisplay}. */
    public static final int DATA_DISPLAY = 5;
    private static final int DATA = 6;
    private static final double REACH = 8.0;
    private static final int PLAYER_SLOTS = 36;

    private static final Registrar<MenuType<?>> MENUS = Registrars.create(MaxtechFarms.MOD_ID, Registries.MENU);
    public static final RegistryEntry<MenuType<?>, MenuType<SoilRackMenu>> MENU = MENUS.register("soil_rack",
            () -> new MenuType<>(SoilRackMenu::new, FeatureFlags.VANILLA_SET));

    private final @Nullable SoilRackControllerBlockEntity controller;
    private final @Nullable ServerPlayer player;
    private final @Nullable BlockPos openedAt;
    private final int focus;
    private final ContainerData data;
    private final UpgradeSlot.Shown upgradesShown = new UpgradeSlot.Shown();
    private final List<Slot> upgradeSlots = new ArrayList<>();
    private final RackView view = new RackView();

    private boolean requested;
    private int sentShape = Integer.MIN_VALUE;
    private int sentZones = Integer.MIN_VALUE;
    private int sentPlotRevision = Integer.MIN_VALUE;
    private int[] sentStates = new int[0];
    private int[] sentPlants = new int[0];
    private long nextCheck;
    /** Whether a shape went out: only the first carries the focus. */
    private boolean sentShapeOnce;

    /** The client's menu. */
    public SoilRackMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(SoilRackControllerBlockEntity.UPGRADES),
                new SimpleContainerData(DATA), null, null, -1);
    }

    private SoilRackMenu(int containerId, Inventory inventory, Container upgrades, ContainerData data,
            @Nullable SoilRackControllerBlockEntity controller, @Nullable BlockPos openedAt, int focus) {
        super(MENU.get(), containerId);
        this.controller = controller;
        this.player = inventory.player instanceof ServerPlayer server ? server : null;
        this.openedAt = openedAt;
        this.focus = focus;
        this.data = data;
        for (int i = 0; i < SoilRackControllerBlockEntity.UPGRADES; i++) {
            upgradeSlots.add(addSlot(new UpgradeSlot(upgrades, i, SideTabLayout.slotX(WIDTH, i), SideTabLayout.slotY(i),
                    upgradesShown)));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 3 * 18 + 4));
        }
        addDataSlots(data);
    }

    /** Registers the menu type and the payloads; once, during mod construction. */
    public static void init() {
        Payloads.registerToClient(MaxtechFarms.MOD_ID, RackSync.TYPE, RackSync.STREAM_CODEC, (sync, receiver) -> {
            if (receiver.containerMenu instanceof SoilRackMenu menu && menu.containerId == sync.containerId()) {
                menu.view.apply(sync);
            }
        });
        Payloads.registerToServer(MaxtechFarms.MOD_ID, RackEdit.TYPE, RackEdit.STREAM_CODEC, (edit, sender) -> {
            if (sender.containerMenu instanceof SoilRackMenu menu && menu.containerId == edit.containerId()
                    && sender instanceof ServerPlayer server) {
                menu.edit(edit, server);
            }
        });
    }

    /**
     * Opens the screen over {@code controller}'s rack for {@code player}, on {@code plot} (null for the overview);
     * {@code openedAt} is the block the player used, which they must stay near. Server thread.
     */
    public static void open(ServerPlayer player, SoilRackControllerBlockEntity controller,
            @Nullable SoilTrayBlockEntity plot, BlockPos openedAt) {
        player.openMenu(provider(controller, plot, openedAt));
    }

    /** The menu provider behind {@link #open}; for GameTests. */
    public static MenuProvider provider(SoilRackControllerBlockEntity controller, @Nullable SoilTrayBlockEntity plot,
            BlockPos openedAt) {
        int focus = plot == null ? -1 : controller.plots().indexOf(plot);
        return new SimpleMenuProvider(
                (id, inventory, opener) -> new SoilRackMenu(id, inventory, new SlotsContainer(controller),
                        new RackData(controller), controller, openedAt.immutable(), focus),
                Component.translatable(TITLE_KEY));
    }

    // ---- what the screen reads

    /** The plots and zones as last synced; client side. */
    public RackView view() {
        return view;
    }

    /** The plot the screen opened on, by index in the rack's plots; -1 for the overview. Server side. */
    public int focus() {
        return focus;
    }

    /** The controller; null on the client. */
    public @Nullable SoilRackControllerBlockEntity controller() {
        return controller;
    }

    /** The upgrade slots, for the screen's upgrades tab. */
    public List<Slot> upgradeSlots() {
        return upgradeSlots;
    }

    /** The flag the upgrade slots read: whether the screen shows them. */
    public UpgradeSlot.Shown upgradesShown() {
        return upgradesShown;
    }

    /** Whether the rack is formed, or why not. */
    public RackScan.Result result() {
        RackScan.Result[] results = RackScan.Result.values();
        int at = data.get(DATA_RESULT);
        return at >= 0 && at < results.length ? results[at] : RackScan.Result.NO_TRAYS;
    }

    /** The rack's rate for plots in no zone. */
    public RateMode rackRate() {
        RateMode[] rates = RateMode.values();
        int at = data.get(DATA_RACK_RATE);
        return at >= 0 && at < rates.length ? rates[at] : RateMode.NORMAL;
    }

    /** Whether the player may choose {@code mode}: researched and not locked by the pack. */
    public boolean mayChoose(RateMode mode) {
        return switch (mode) {
            case NORMAL -> data.get(DATA_RATE_LOCK) == 0;
            case BOOST -> (data.get(DATA_RATES) & 1) != 0;
            case AUTO -> (data.get(DATA_RATES) & 2) != 0;
        };
    }

    /** The pack's locked rate, or null while the player chooses. */
    public @Nullable RateMode lockedRate() {
        int at = data.get(DATA_RATE_LOCK) - 1;
        RateMode[] rates = RateMode.values();
        return at >= 0 && at < rates.length ? rates[at] : null;
    }

    /** The rack's hologram settings (the Hologram tab). */
    public MachineDisplay display() {
        return unpackDisplay(data.get(DATA_DISPLAY));
    }

    /** {@code display} as one int: bit 0 shown, bit 1 always lit, bits 2 and 3 the side's ordinal. */
    @SuppressWarnings("EnumOrdinal") // menu numbers only travel to a client of the same build
    public static int packDisplay(MachineDisplay display) {
        return (display.hologram() ? 1 : 0) | (display.mode() == HologramMode.ALWAYS ? 2 : 0)
                | display.side().ordinal() << 2;
    }

    /** What {@link #packDisplay} packed; the side clamped to a real one. */
    public static MachineDisplay unpackDisplay(int packed) {
        PanelSide[] sides = PanelSide.values();
        return new MachineDisplay((packed & 1) != 0, (packed & 2) != 0 ? HologramMode.ALWAYS : HologramMode.LOOKED_AT,
                sides[Math.min(Math.max(packed >> 2, 0), sides.length - 1)], true);
    }

    /** One bit per upgrade slot whose card still needs research. */
    public int lockedCards() {
        return data.get(DATA_LOCKED_CARDS);
    }

    // ---- sync

    @Override
    public boolean clickMenuButton(Player clicker, int id) {
        if (id == REQUEST) {
            requested = true;
            sentShape = Integer.MIN_VALUE;
            return true;
        }
        return false;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        ServerPlayer viewer = player;
        if (viewer != null) {
            RackSync sync = pendingSync(viewer.serverLevel().getGameTime());
            if (sync != null) {
                Payloads.sendToPlayer(viewer, sync);
            }
        }
    }

    /** What {@link #broadcastChanges} sends now: nothing until the client asked ({@link #REQUEST}). */
    @VisibleForTesting
    public @Nullable RackSync pendingSync(long now) {
        return requested ? collectSync(now) : null;
    }

    /**
     * What changed since the last sync, or null for nothing: the shape and every plot when the rack's plots changed or
     * nothing was sent yet; the zones when their revision moved; the plots whose state or plant changed, looked at on a
     * zone change or once {@code now} reaches the next check. Server side; {@link #broadcastChanges} sends it.
     */
    @VisibleForTesting
    public @Nullable RackSync collectSync(long now) {
        SoilRackControllerBlockEntity rack = controller;
        if (rack == null) {
            return null;
        }
        int revision = rack.shapeRevision();
        ObjectArrayList<SoilTrayBlockEntity> plots = rack.plots();
        boolean zonesMoved = rack.zones().revision() != sentZones;
        List<RackSync.ZoneLine> zones = zonesMoved ? zoneLines(rack) : null;
        sentZones = rack.zones().revision();
        boolean plotsMoved = rack.zones().plotRevision() != sentPlotRevision;
        sentPlotRevision = rack.zones().plotRevision();
        if (revision != sentShape || sentStates.length != plots.size()) {
            sentShape = revision;
            int size = plots.size();
            int[] offsets = new int[size * 3];
            sentStates = new int[size];
            sentPlants = new int[size];
            BlockPos base = rack.getBlockPos();
            for (int i = 0; i < size; i++) {
                SoilTrayBlockEntity tray = plots.get(i);
                BlockPos at = tray.getBlockPos();
                offsets[i * 3] = at.getX() - base.getX();
                offsets[i * 3 + 1] = at.getY() - base.getY();
                offsets[i * 3 + 2] = at.getZ() - base.getZ();
                sentStates[i] = PlotState.of(rack, tray);
                sentPlants[i] = plantId(tray);
            }
            nextCheck = now + CHECK_TICKS;
            int shownFocus = sentShapeOnce ? -1 : focus;
            sentShapeOnce = true;
            return new RackSync(containerId, new RackSync.Shape(revision, shownFocus, offsets), zoneLines(rack),
                    new int[0], sentStates.clone(), sentPlants.clone());
        }
        if (!zonesMoved && !plotsMoved && now < nextCheck) {
            return null;
        }
        nextCheck = now + CHECK_TICKS;
        IntArrayList changed = new IntArrayList();
        IntArrayList states = new IntArrayList();
        IntArrayList plants = new IntArrayList();
        for (int i = 0; i < plots.size(); i++) {
            SoilTrayBlockEntity tray = plots.get(i);
            int state = PlotState.of(rack, tray);
            int plant = plantId(tray);
            if (state != sentStates[i] || plant != sentPlants[i]) {
                sentStates[i] = state;
                sentPlants[i] = plant;
                changed.add(i);
                states.add(state);
                plants.add(plant);
            }
        }
        if (changed.isEmpty() && zones == null) {
            return null;
        }
        return new RackSync(containerId, null, zones, changed.toIntArray(), states.toIntArray(), plants.toIntArray());
    }

    private static List<RackSync.ZoneLine> zoneLines(SoilRackControllerBlockEntity rack) {
        List<RackZones.Zone> zones = rack.zones().zones();
        List<RackSync.ZoneLine> lines = new ArrayList<>(zones.size());
        for (RackZones.Zone zone : zones) {
            lines.add(new RackSync.ZoneLine(zone.id(), zone.name(), zone.rate(), zone.specimen().copy()));
        }
        return lines;
    }

    private static int plantId(SoilTrayBlockEntity tray) {
        return tray.hasPlant() ? BuiltInRegistries.ITEM.getId(tray.plant().asItem()) : 0;
    }

    // ---- edits

    /**
     * Applies an edit the client sent, after checking it: the player is no spectator and may still use the menu, the
     * plot indices are of the rack's current shape and in range, the zone exists, a rate is researched. Returns whether
     * anything changed. Server thread.
     */
    public boolean edit(RackEdit edit, ServerPlayer sender) {
        SoilRackControllerBlockEntity rack = controller;
        if (rack == null || sender.isSpectator() || !stillValid(sender)
                || edit.shapeRevision() != rack.shapeRevision()) {
            return false;
        }
        ObjectArrayList<SoilTrayBlockEntity> plots = rack.plots();
        int[] indices = edit.plots();
        if (indices.length > plots.size()) {
            return false;
        }
        for (int index : indices) {
            if (index < 0 || index >= plots.size()) {
                return false;
            }
        }
        RackZones zones = rack.zones();
        RateMode rate = rateOf(edit.value());
        boolean changed = false;
        switch (edit.op()) {
            case CREATE_ZONE -> {
                int id = rack.createZone(edit.text());
                changed = id != RackZones.NONE;
                for (int index : indices) {
                    if (id != RackZones.NONE) {
                        zones.assign(rack.offsetOf(plots.get(index).getBlockPos()), id);
                    }
                }
            }
            case REMOVE_ZONE -> {
                if (zones.zone(edit.zone()) != null) {
                    give(sender, zones.remove(edit.zone()));
                    changed = true;
                }
            }
            case RENAME_ZONE -> changed = zones.rename(edit.zone(), edit.text());
            case ZONE_RATE -> changed = rate != null && rack.mayChooseRate(rate) && zones.setRate(edit.zone(), rate);
            case ZONE_SPECIMEN -> {
                RackZones.Zone zone = zones.zone(edit.zone());
                ItemStack next = zone == null ? null : swapWithCarried(sender, zone.specimen());
                if (zone != null && next != null) {
                    zones.swapSpecimen(zone.id(), next);
                    changed = true;
                }
            }
            case ASSIGN -> {
                if (edit.zone() == RackZones.NONE || zones.zone(edit.zone()) != null) {
                    for (int index : indices) {
                        changed |= zones.assign(rack.offsetOf(plots.get(index).getBlockPos()), edit.zone());
                    }
                }
            }
            case PLOT_RATE -> {
                if (edit.value() == -1 || (rate != null && rack.mayChooseRate(rate))) {
                    for (int index : indices) {
                        changed |= zones.setRateOverride(rack.offsetOf(plots.get(index).getBlockPos()), rate);
                    }
                }
            }
            case PLOT_SPECIMEN -> {
                if (indices.length == 1) {
                    SoilTrayBlockEntity tray = plots.get(indices[0]);
                    ItemStack next = swapWithCarried(sender, tray.specimen());
                    if (next != null) {
                        tray.setSpecimen(next);
                        changed = true;
                    }
                }
            }
            case CLEAR -> {
                for (int index : indices) {
                    SoilTrayBlockEntity tray = plots.get(index);
                    changed |= zones.setRateOverride(rack.offsetOf(tray.getBlockPos()), null);
                    ItemStack own = tray.take();
                    if (!own.isEmpty()) {
                        give(sender, own);
                        changed = true;
                    }
                }
            }
            case DISPLAY -> {
                MachineDisplay display = unpackDisplay(edit.value());
                if (edit.value() >= 0 && edit.value() < 1 << 4 && !display.equals(rack.display())) {
                    rack.setDisplay(display);
                    changed = true;
                }
            }
            case RACK_RATE -> {
                if (rate != null && rate != rack.chosenRate()
                        && (rate == RateMode.NORMAL || rack.mayChooseRate(rate))) {
                    rack.setChosenRate(rate);
                    changed = rack.chosenRate() == rate;
                }
            }
        }
        return changed;
    }

    private static @Nullable RateMode rateOf(int value) {
        RateMode[] rates = RateMode.values();
        return value >= 0 && value < rates.length ? rates[value] : null;
    }

    /**
     * Swaps {@code held} (a zone's or a tray's specimen) with the player's carried stack: one crop or sapling specimen
     * from the cursor goes in and what was held goes to the cursor, or to the inventory when the cursor still holds
     * more. Returns what to keep, or null when nothing moves (an empty cursor over nothing, or a stack that is not a
     * crop or sapling specimen). Every item ends up in exactly one place.
     */
    private @Nullable ItemStack swapWithCarried(ServerPlayer sender, ItemStack held) {
        ItemStack carried = getCarried();
        if (carried.isEmpty()) {
            if (held.isEmpty()) {
                return null;
            }
            setCarried(held.copy());
            return ItemStack.EMPTY;
        }
        if (!SoilTrayBlockEntity.accepts(carried)) {
            return null;
        }
        ItemStack in = carried.copyWithCount(1);
        carried.shrink(1);
        if (!held.isEmpty()) {
            if (carried.isEmpty()) {
                setCarried(held.copy());
            } else {
                give(sender, held.copy());
            }
        } else if (carried.isEmpty()) {
            setCarried(ItemStack.EMPTY);
        }
        return in;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!stack.isEmpty()) {
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    // ---- slots

    @Override
    public boolean stillValid(Player viewer) {
        SoilRackControllerBlockEntity rack = controller;
        BlockPos at = openedAt;
        if (rack == null || at == null) {
            return true;
        }
        Level level = rack.getLevel();
        return !rack.isRemoved() && level != null && level.dimension().equals(viewer.level().dimension())
                && viewer.distanceToSqr(at.getCenter()) <= REACH * REACH;
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int upgrades = SoilRackControllerBlockEntity.UPGRADES;
        if (index < upgrades) {
            if (!moveItemStackTo(stack, upgrades, upgrades + PLAYER_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!SoilRackControllerBlockEntity.UPGRADE_SLOTS.accepts(stack)
                || !moveItemStackTo(stack, 0, upgrades, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    /** The data slots of a server menu, read from the controller as vanilla asks. */
    private static final class RackData implements ContainerData {
        private final SoilRackControllerBlockEntity rack;

        RackData(SoilRackControllerBlockEntity rack) {
            this.rack = rack;
        }

        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_RESULT -> rack.result().ordinal();
                case DATA_RACK_RATE -> rack.chosenRate().ordinal();
                case DATA_RATES ->
                    (rack.mayChooseRate(RateMode.BOOST) ? 1 : 0) | (rack.mayChooseRate(RateMode.AUTO) ? 2 : 0);
                case DATA_LOCKED_CARDS -> rack.lockedCards();
                case DATA_DISPLAY -> packDisplay(rack.display());
                case DATA_RATE_LOCK -> {
                    RateMode locked = FarmsServerConfig.ratesLockedMode() == RateLock.OFF
                            ? null
                            : FarmsServerConfig.ratesLockedMode().mode();
                    yield locked == null ? 0 : locked.ordinal() + 1;
                }
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA;
        }
    }
}
