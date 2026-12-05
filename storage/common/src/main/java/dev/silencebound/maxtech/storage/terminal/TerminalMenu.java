package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.lib.sync.ServerSyncedList;
import dev.silencebound.maxtech.lib.sync.SyncedListHolder;
import dev.silencebound.maxtech.lib.sync.SyncedListType;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenu;
import dev.silencebound.maxtech.lib.gui.transfer.IngredientSource;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingPanel;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminal;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.terminal.crafting.TerminalGrid;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingLayout;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPanel;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPayloads;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminal;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import dev.silencebound.maxtech.storage.network.NetworkActor;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.ContentsWatcher;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterItem;
import dev.silencebound.maxtech.storage.devicetab.UpgradeSlot;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterSlots;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
// PLATFORM-LEAK: fluid containers are reached through NeoForge's item fluid capability (ADR-0002 allows it).
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
// PLATFORM-LEAK: see above; the cursor access swaps an empty bucket for a filled one.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
// PLATFORM-LEAK: player transfers run in NeoForge transactions, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import org.jspecify.annotations.Nullable;

/**
 * The GUI of the item terminal and the storage chest: the player's inventory below a grid of everything the
 * {@link TerminalSource} holds. The grid is Lib's synced list: the screen asks for a full dump when it opens
 * ({@link TerminalAction.Kind#REFRESH}), then the source's changes arrive as deltas, merged per key and sent at most
 * {@code sync.listUpdatesPerSecond} times a second, to this player only and only while the menu is open. Each menu
 * sends on its own phase of that interval ({@link #syncTick}), so many open menus spread their sends over the ticks
 * instead of all sending on one; a change the player made themselves goes out on the next broadcast. Search and sort
 * run on the client. Clicks come back as {@link TerminalAction}s through vanilla's button packet and run as one
 * transaction each, after an access check; shift-clicking an inventory slot stores the stack. Status values travel as
 * data slots. A network terminal's menu also runs a {@link CraftingSession} for autocrafting requests (M7c). A crafting
 * terminal's menu ({@link CraftingTerminal}, its own menu type) adds the {@link CraftingPanel}: the grid's nine slots
 * and the result after the player's inventory, filled by a recipe viewer's "+" instead of the inventory. A source with
 * view filter slots ({@link TerminalSource#viewFilters}) adds them last; their filters reach the client through the
 * slot sync and only the client filters with them (B09 item 24). The client's slots follow the screen's size
 * ({@link #relayout}). An encoding terminal's menu ({@link EncodingTerminal}, its own menu type) adds the
 * {@link EncodingPanel} after the player's inventory instead: ghost slots for the recipe being written, which never
 * hold or move real items, and the mode and substitute switches as data slots; its slots keep the encoding screen's
 * fixed places.
 */
public final class TerminalMenu extends AbstractContainerMenu
        implements
            SyncedListHolder,
            ContentsWatcher,
            CraftingGridMenu,
            LabelMenu {
    public static final int STATUS = 0;
    public static final int ENERGY = 1;
    public static final int CAPACITY = 2;
    public static final int CHANNELS = 3;
    public static final int LOAD = 4;
    public static final int KINDS = 5;
    public static final int USED_SLOTS = 6;
    public static final int SLOTS = 7;
    private static final int DATA = 8;
    /**
     * Fewest ticks between two full dumps a client may ask for. A performance bound against a client that keeps asking,
     * not a balance value; the first dump is never delayed.
     */
    static final int REFRESH_TICKS = 10;
    public static final int INVENTORY_X = TerminalLayout.INVENTORY_X;
    public static final int INVENTORY_Y = TerminalLayout.BASE_INVENTORY_Y;
    /** The first grid slot of a crafting terminal's menu, after the player's 36. */
    public static final int GRID_SLOT = 36;
    /** The result slot of a crafting terminal's menu. */
    public static final int RESULT_SLOT = GRID_SLOT + TerminalGrid.SIZE;

    private final @Nullable TerminalSource source;
    private final @Nullable CraftingSession crafting;
    private final CraftingClientData craftingData = new CraftingClientData();
    private final @Nullable Player player;
    private final @Nullable ServerSyncedList<StoredKey<?>> list;
    private final ClientSyncedList<StoredKey<?>> clientList = new ClientSyncedList<>();
    private final ContainerData data;
    private boolean opened;
    /** The client's layout follows the screen's size ({@link #relayout}); the server's stays the base one. */
    private TerminalLayout layout;
    private final @Nullable CraftingPanel panel;
    private final @Nullable EncodingPanel encoding;
    /** The first view filter slot, -1 for a source without them; the four come after every other slot. */
    private final int firstFilter;
    /** Whether the screen shows the view filter slots (its popup is open); client side, false on the server. */
    private final UpgradeSlot.Shown filtersShown = new UpgradeSlot.Shown();
    /** Whether the client's menu was opened from a universal terminal; read from the open buffer. */
    private boolean universal;
    /**
     * Whether the source tells this menu about changes. Set by the client's first refresh, not in the constructor: a
     * menu that never reaches the player never gets {@link #removed}, and would stay in the source's list.
     */
    private boolean watching;
    private boolean dumpWanted;
    private long lastDump = Long.MIN_VALUE / 2;
    private long lastLocate = Long.MIN_VALUE / 2;
    /** The encoding recipe's version last sent to the client; -1 before the first. */
    private int sentEncoding = -1;
    /**
     * Server menus opened so far. Each takes the next number as its sync phase on its first dump, so menus opened
     * together (one network's viewers, a soak's fake players) land on different ticks of the interval. Server thread
     * only.
     */
    private static int menusOpened;
    /** Which tick of the list's send interval this menu sends on; see {@link #syncTick}. */
    private int syncPhase;
    /** A change from this menu's player's own action waits for the next broadcast, not for the menu's phase. */
    private boolean ownChange;

    private TerminalMenu(MenuType<?> type, int containerId, Inventory inventory, @Nullable TerminalSource source,
            ContainerData data, ServerSyncedList.@Nullable Sink<StoredKey<?>> sink,
            @Nullable Consumer<CustomPacketPayload> payloads, @Nullable TerminalGrid grid, @Nullable Container filters,
            @Nullable EncodingPanel encoding) {
        super(type, containerId);
        this.source = source;
        this.data = data;
        this.encoding = encoding;
        // Slot positions matter only on the client, which moves them to its screen's size; the server keeps the base.
        this.layout = new TerminalLayout(0, grid != null);
        {
            Container portInventory = inventory;
            int portLeft = encoding != null ? EncodingPanel.INVENTORY_X : INVENTORY_X;
            int portTop = inventoryY();
            for (int portRow = 0; portRow < 3; portRow++) {
                for (int portColumn = 0; portColumn < 9; portColumn++) {
                    addSlot(new Slot(portInventory, portColumn + (portRow + 1) * 9, portLeft + portColumn * 18,
                            portTop + portRow * 18));
                }
            }
            int hotbarTop = encoding != null ? encoding.layout().hotbarY() : portTop + 58;
            for (int portColumn = 0; portColumn < 9; portColumn++) {
                addSlot(new Slot(portInventory, portColumn, portLeft + portColumn * 18, hotbarTop));
            }
        }
        if (grid != null) {
            CraftingPanel crafting = new CraftingPanel(grid, source, inventory.player, layout);
            for (Slot slot : crafting.gridSlots()) {
                addSlot(slot);
            }
            addSlot(crafting.resultSlot());
            this.panel = crafting;
        } else {
            this.panel = null;
        }
        if (encoding != null) {
            for (Slot slot : encoding.slots()) {
                addSlot(slot);
            }
        }
        if (filters != null) {
            this.firstFilter = slots.size();
            for (int i = 0; i < TerminalLayout.FILTER_SLOTS; i++) {
                addSlot(new ViewFilterSlots.FilterSlot(filters, i, layout.filterX(i), layout.filterY(i), filtersShown));
            }
        } else {
            this.firstFilter = -1;
        }
        addDataSlots(data);
        if (source != null && sink != null) {
            this.player = inventory.player;
            this.list = new ServerSyncedList<>(TerminalContent.LIST, containerId, id -> listed(source, id), sink,
                    TerminalContent.LIST.sizer(inventory.player.registryAccess()));
            this.crafting = payloads == null
                    ? null
                    : new CraftingSession(containerId, inventory.player, source::network, payloads);
        } else {
            this.player = null;
            this.list = null;
            this.crafting = null;
        }
    }

    /**
     * The server's menu over {@code source}, sending its list through {@code sink}: the player's connection normally, a
     * recorder in tests.
     */
    public static TerminalMenu server(int containerId, Inventory inventory, TerminalSource source,
            ServerSyncedList.Sink<StoredKey<?>> sink) {
        return server(containerId, inventory, source, sink, payload -> {
        });
    }

    /**
     * The server's menu over {@code source}, sending its list through {@code sink} and its crafting payloads
     * ({@link CraftingSession}) through {@code payloads}.
     */
    public static TerminalMenu server(int containerId, Inventory inventory, TerminalSource source,
            ServerSyncedList.Sink<StoredKey<?>> sink, Consumer<CustomPacketPayload> payloads) {
        ContainerData data = new StatusData(source);
        if (source instanceof CraftingTerminal terminal) {
            return new TerminalMenu(CraftingTerminalContent.MENU.get(), containerId, inventory, source, data, sink,
                    payloads, terminal.grid(), source.viewFilters(), null);
        }
        if (source instanceof EncodingTerminal terminal) {
            return new TerminalMenu(EncodingTerminalContent.MENU.get(), containerId, inventory, source, data, sink,
                    payloads, null, source.viewFilters(), EncodingPanel.server(terminal.encoding()));
        }
        return new TerminalMenu(ModMenus.TERMINAL.get(), containerId, inventory, source, data, sink, payloads, null,
                source.viewFilters(), null);
    }

    /**
     * Moves the client's slots to {@code next}, the layout of the screen's size (B09 item 21c): the inventory follows
     * the item grid's rows, the crafting grid the panel, the view filters the panel's bottom. {@code Slot} positions
     * are final, so each slot is replaced by a copy at its new place, with the same index; the server never sees a
     * difference. Client only, before a screen is made for this menu.
     */
    public void relayout(TerminalLayout next) {
        // The encoding screen has one fixed size.
        if (encoding != null || next.equals(layout)) {
            return;
        }
        int dy = next.inventoryY() - layout.inventoryY();
        layout = next;
        for (int i = 0; i < GRID_SLOT; i++) {
            Slot old = slots.get(i);
            replace(i, new Slot(old.container, old.getContainerSlot(), old.x, old.y + dy));
        }
        CraftingPanel crafting = panel;
        if (crafting != null) {
            crafting.relayout(next);
            for (int cell = 0; cell < TerminalGrid.SIZE; cell++) {
                replace(GRID_SLOT + cell, crafting.gridSlots().get(cell));
            }
            replace(RESULT_SLOT, crafting.resultSlot());
        }
        if (firstFilter >= 0) {
            for (int i = 0; i < TerminalLayout.FILTER_SLOTS; i++) {
                Slot old = slots.get(firstFilter + i);
                replace(firstFilter + i, new ViewFilterSlots.FilterSlot(old.container, i, next.filterX(i),
                        next.filterY(i), filtersShown));
            }
        }
    }

    /**
     * Moves the client's slots to the encoding screen's {@code next} layout: the inventory and the hotbar follow the
     * network grid's rows, and so do the ghost slots. As {@link #relayout}, each slot is replaced by a copy at its new
     * place. Client only, before the screen lays out.
     */
    public void relayoutEncoding(EncodingLayout next) {
        EncodingPanel ghosts = encoding;
        if (ghosts == null || next.equals(ghosts.layout())) {
            return;
        }
        ghosts.relayout(next);
        for (int i = 0; i < GRID_SLOT; i++) {
            Slot old = slots.get(i);
            int y = i < 27 ? next.inventoryY() + i / 9 * 18 : next.hotbarY();
            replace(i, new Slot(old.container, old.getContainerSlot(), old.x, y));
        }
        for (int i = 0; i < ghosts.slots().size(); i++) {
            replace(GRID_SLOT + i, ghosts.slots().get(i));
        }
    }

    private void replace(int index, Slot slot) {
        slot.index = index;
        slots.set(index, slot);
    }

    /** Shows or hides the view filter slots on the client; hidden slots take no clicks and are not drawn. */
    public void showViewFilters(boolean shown) {
        filtersShown.set(shown);
    }

    /** Whether the menu has view filter slots (every source but the tablet's jobs view). */
    public boolean hasViewFilters() {
        return firstFilter >= 0;
    }

    /** Whether menu slot {@code index} is a view filter slot. */
    public boolean isViewFilterSlot(int index) {
        return firstFilter >= 0 && index >= firstFilter && index < firstFilter + TerminalLayout.FILTER_SLOTS;
    }

    /** View filter slot {@code i} (0 to 3); only when {@link #hasViewFilters}. */
    public Slot viewFilterSlot(int i) {
        return slots.get(firstFilter + i);
    }

    /** The y of the player's inventory in the GUI. */
    public int inventoryY() {
        EncodingPanel ghosts = encoding;
        return ghosts != null ? ghosts.layout().inventoryY() : layout.inventoryY();
    }

    /** Where the GUI puts things: the client's layout, the base one on the server. */
    public TerminalLayout layout() {
        return layout;
    }

    /** The crafting terminal's grid and result; null for every other terminal. */
    public @Nullable CraftingPanel craftingPanel() {
        return panel;
    }

    /** The encoding terminal's ghost slots and switches; null for every other terminal. */
    public @Nullable EncodingPanel encodingPanel() {
        return encoding;
    }

    /**
     * The encoding panel when {@code player} may change it: an encoding terminal's server menu whose terminal lets the
     * player in; null otherwise.
     */
    public @Nullable EncodingPanel encodingPanelFor(Player player) {
        TerminalSource from = source;
        return encoding != null && from != null && from.canAccess(player) ? encoding : null;
    }

    /** The client's menu; its list and status are filled from the server. */
    public static TerminalMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new TerminalMenu(ModMenus.TERMINAL.get(), containerId, inventory, null, new SimpleContainerData(DATA),
                null, null, null, clientFilters(buffer), null).readUniversal(buffer);
    }

    private TerminalMenu readUniversal(RegistryFriendlyByteBuf buffer) {
        universal = buffer.readBoolean();
        return this;
    }

    /**
     * Whether the menu was opened from a universal terminal, so its screen offers the universal terminal's other
     * screens; the client reads it from the open buffer, the server from the source.
     */
    public boolean universal() {
        TerminalSource own = source;
        return own != null ? own.universal() : universal;
    }

    /** The client's stand-in for the view filter slots, when {@link #open} said the source has them. */
    private static @Nullable Container clientFilters(RegistryFriendlyByteBuf buffer) {
        return buffer.readBoolean() ? new SimpleContainer(TerminalLayout.FILTER_SLOTS) : null;
    }

    /** The client's crafting terminal menu: a terminal menu with a grid that mirrors the server's. */
    public static TerminalMenu fromNetworkCrafting(int containerId, Inventory inventory,
            RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new TerminalMenu(CraftingTerminalContent.MENU.get(), containerId, inventory, null,
                new SimpleContainerData(DATA), null, null, TerminalGrid.detached(), clientFilters(buffer), null)
                .readUniversal(buffer);
    }

    /** The client's encoding terminal menu: a terminal menu with ghost slots that mirror the server's. */
    public static TerminalMenu fromNetworkEncoding(int containerId, Inventory inventory,
            RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new TerminalMenu(EncodingTerminalContent.MENU.get(), containerId, inventory, null,
                new SimpleContainerData(DATA), null, null, null, clientFilters(buffer), EncodingPanel.client())
                .readUniversal(buffer);
    }

    /** Opens {@code source}'s GUI at {@code pos} for {@code player}, titled {@code title}. */
    public static void open(ServerPlayer player, TerminalSource source, BlockPos pos, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> server(id, inventory, source,
                        update -> Platform.get().network().sendToPlayer(player, update),
                        payload -> Platform.get().network().sendToPlayer(player, payload)), title),
                buffer -> {
                    buffer.writeBlockPos(pos);
                    buffer.writeBoolean(source.viewFilters() != null);
                    buffer.writeBoolean(source.universal());
                });
        opened(player, source);
    }

    /**
     * Tells {@code source}'s network that {@code player} opened it, when the player's open menu is a terminal's (logic
     * graphs may wait for a player at a terminal, M7L2); one check when nothing listens. {@link #open} calls it; public
     * for GameTests, whose players cannot receive the open-screen packet.
     */
    public static void opened(Player player, TerminalSource source) {
        NetworkState network = source.network();
        if (network != null && player.containerMenu instanceof TerminalMenu) {
            network.terminalOpened(source instanceof NetworkDevice device ? device : null);
        }
    }

    @Override
    @SuppressWarnings("unchecked") // the menu holds exactly one list, of this type
    public <E> @Nullable ClientSyncedList<E> syncedList(SyncedListType<E> type) {
        if (type.payloadType().equals(TerminalContent.LIST.payloadType())) {
            return (ClientSyncedList<E>) clientList;
        }
        if (type.payloadType().equals(RequestContent.CRAFTABLES.payloadType())) {
            return (ClientSyncedList<E>) craftingData.craftables();
        }
        if (type.payloadType().equals(RequestContent.PROGRESS.payloadType())) {
            return (ClientSyncedList<E>) craftingData.progress();
        }
        return null;
    }

    /** The server's crafting session; null on the client and for menus built without a payload sink. */
    public @Nullable CraftingSession crafting() {
        return crafting;
    }

    /** What the server's menu shows; null on the client. */
    public @Nullable TerminalSource source() {
        return source;
    }

    /** The client's copy of the crafting state; empty on the server. */
    public CraftingClientData craftingData() {
        return craftingData;
    }

    /** Whether this menu's source can be a network (and so offer crafting); the client reads it from the status. */
    public boolean networked() {
        TerminalStatus status = status();
        return status != TerminalStatus.LOCAL && status != TerminalStatus.NO_NETWORK;
    }

    /**
     * The key the list sends for {@code id}: the source's own interned key when the network stores its kind (items,
     * fluids, Mekanism's chemicals...), else null, so the client never learns of energy or of an unknown resource
     * (ADR-0017).
     */
    private static @Nullable StoredKey<?> listed(TerminalSource source, int id) {
        StoredKey<?> key = source.key(id);
        return key != null && StorageKeys.storable(key) ? key : null;
    }

    /** The client's copy of the contents: every stored kind but energy and unknown resources. */
    public ClientSyncedList<StoredKey<?>> clientList() {
        return clientList;
    }

    public int data(int field) {
        return data.get(field);
    }

    public TerminalStatus status() {
        return TerminalStatus.byIndex(data.get(STATUS));
    }

    /** Whether the client asked for the contents and got its dump; tests use it. */
    public boolean isOpened() {
        return opened;
    }

    @Override
    public void changed(int id, long total) {
        ServerSyncedList<StoredKey<?>> current = list;
        if (opened && current != null) {
            current.changed(id, total);
            Player viewer = player;
            if (!ownChange && viewer != null && NetworkActor.is(viewer)) {
                ownChange = true;
            }
        }
    }

    @Override
    public void released(int id) {
        ServerSyncedList<StoredKey<?>> current = list;
        Player viewer = player;
        if (opened && current != null && viewer != null && current.owes(id)) {
            // The id may name another key soon; whatever the client still has to learn about it goes now. Only a menu
            // that still owes it sends, so the release tick does not line every menu up again.
            current.tick(viewer.level().getGameTime(), 0);
        }
    }

    /** The source's contents were replaced (another network): the client gets a new dump. */
    public void reset() {
        if (opened) {
            dumpWanted = true;
        }
        if (crafting != null) {
            crafting.reset();
        }
    }

    /** A recipe selector asks for the result again after a pick; the grid itself did not change. */
    @Override
    public void slotsChanged(Container container) {
        CraftingPanel gridPanel = panel;
        if (gridPanel != null) {
            gridPanel.invalidate();
        }
        super.slotsChanged(container);
    }

    @Override
    public void broadcastChanges() {
        CraftingPanel gridPanel = panel;
        Player viewer = player;
        if (gridPanel != null && viewer != null) {
            // Before the slots go out, so a changed grid sends its new result with it.
            gridPanel.refresh(viewer);
        }
        StatusData status = data instanceof StatusData server ? server : null;
        if (status != null) {
            status.hold();
        }
        try {
            super.broadcastChanges();
        } finally {
            if (status != null) {
                status.release();
            }
        }
        EncodingPanel ghosts = encoding;
        CraftingSession session = crafting;
        if (ghosts != null && session != null && ghosts.state().version() != sentEncoding) {
            // The recipe with its fluids and amounts goes as one value; the slots only show the item cells.
            sentEncoding = ghosts.state().version();
            session.send(new EncodingPayloads.Sync(containerId, ghosts.state().recipe()));
        }
        ServerSyncedList<StoredKey<?>> current = list;
        TerminalSource from = source;
        if (current == null || from == null || viewer == null) {
            return;
        }
        long now = viewer.level().getGameTime();
        if (dumpWanted) {
            dumpWanted = false;
            if (!opened) {
                syncPhase = menusOpened++;
            }
            opened = true;
            lastDump = now;
            current.open(from.contents(), now);
        } else if (opened && (ownChange || syncTick(now))) {
            current.tick(now, 0);
        }
        ownChange = false;
        if (opened && crafting != null) {
            crafting.tick(now);
        }
    }

    /**
     * Whether {@code gameTime} is this menu's tick to send its merged changes: once every
     * {@code sync.listUpdatesPerSecond} interval, on the tick its phase picks. Menus opened one after another take
     * consecutive phases, so n open menus send to at most ceil(n / interval) players on any tick. A change waits at
     * most interval - 1 ticks for its menu's tick; changes in between stay merged in the list's pending map.
     */
    private boolean syncTick(long gameTime) {
        int interval = ServerSyncedList.intervalTicks(ServerConfig.LIST_UPDATES_PER_SECOND.getAsInt());
        return Math.floorMod(gameTime + syncPhase, interval) == 0;
    }

    /** Which phase of the send interval this menu sends on; tests use it. */
    public int syncPhase() {
        return syncPhase;
    }

    /** Every action runs for {@code clicker}, so a ledger module records who took or stored what. */
    @Override
    public boolean clickMenuButton(Player clicker, int buttonId) {
        UUID previous = NetworkActor.begin(clicker);
        try {
            return click(clicker, buttonId);
        } finally {
            NetworkActor.end(previous);
        }
    }

    private boolean click(Player clicker, int buttonId) {
        TerminalSource from = source;
        TerminalAction action = TerminalAction.decode(buttonId);
        if (from == null || action == null) {
            return false;
        }
        if (action.kind() == TerminalAction.Kind.REFRESH) {
            if (!watching && list != null) {
                watching = true;
                from.watch(this);
            }
            long now = clicker.level().getGameTime();
            if (!opened || now - lastDump >= REFRESH_TICKS) {
                dumpWanted = true;
                return true;
            }
            return false;
        }
        if (!from.canAccess(clicker)) {
            return false;
        }
        // A security module may let a player see and deposit without taking.
        return switch (action.kind()) {
            case TAKE_STACK, TAKE_HALF, TAKE_ONE, TAKE_TO_INVENTORY ->
                from.canTake(clicker) && take(from, clicker, action);
            case DEPOSIT_ALL -> from.canDeposit(clicker) && deposit(from, getCarried().getCount());
            case DEPOSIT_ONE -> from.canDeposit(clicker) && (empty(from, clicker) || deposit(from, 1));
            case FILL_CONTAINER -> from.canTake(clicker) && fill(from, clicker, action.keyId());
            case DEPOSIT_STORED -> from.canDeposit(clicker) && TerminalComfort.depositStored(from, clicker) > 0;
            case RESTOCK_HOTBAR -> from.canTake(clicker) && TerminalComfort.restockHotbar(from, clicker) > 0;
            case LOCATE -> locate(from, clicker, action.keyId());
            case GRID_CLEAR ->
                panel != null && clicker instanceof ServerPlayer serverPlayer && panel.clear(serverPlayer);
            case GRID_REQUEST ->
                panel != null && clicker instanceof ServerPlayer serverPlayer && panel.requestMissing(serverPlayer);
            case ENCODING -> encoding != null && encoding.apply(action.keyId(), clicker.level());
            case REFRESH -> false;
        };
    }

    /**
     * Sends the player the result panel for the entry {@code keyId} and outlines the blocks ({@link ItemLocator}); only
     * for a source with a network, at most once every {@link #REFRESH_TICKS}.
     */
    private boolean locate(TerminalSource from, Player clicker, int keyId) {
        NetworkState network = from.network();
        StoredKey<?> key = from.key(keyId);
        long now = clicker.level().getGameTime();
        if (network == null || key == null || !StorageKeys.storable(key)
                || !(clicker instanceof ServerPlayer serverPlayer) || now - lastLocate < REFRESH_TICKS) {
            return false;
        }
        // A wireless terminal pays one operation for it, as for a transfer (B09 item 23).
        if (!RemoteCost.pay(from)) {
            return false;
        }
        lastLocate = now;
        ItemLocator.locate(serverPlayer, network, key, name(key), containerId);
        return true;
    }

    /** The name of {@code key} as a player sees it. */
    private static Component name(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1).getHoverName();
            case FluidKey fluid -> StackKeys.toResource(fluid).getHoverName();
            default -> ResourceDescriptions.name(key);
        };
    }

    private boolean take(TerminalSource from, Player clicker, TerminalAction action) {
        boolean toInventory = action.kind() == TerminalAction.Kind.TAKE_TO_INVENTORY;
        StoredKey<?> storedKey = from.key(action.keyId());
        if (storedKey == null || !(storedKey.key() instanceof ItemKey item)
                || (!toInventory && !getCarried().isEmpty())) {
            return false;
        }
        long stored = from.amount(action.keyId());
        ItemStack sample = item.toStack(1);
        int max = sample.getMaxStackSize();
        long wanted = switch (action.kind()) {
            case TAKE_HALF -> (Math.min(stored, max) + 1) / 2;
            case TAKE_ONE -> 1;
            default -> max;
        };
        if (toInventory) {
            wanted = Math.min(wanted, TerminalComfort.room(clicker, sample));
        }
        if (wanted <= 0) {
            return false;
        }
        long taken;
        try (Transaction transaction = Transaction.openRoot()) {
            taken = from.extract(storedKey, wanted, transaction);
            transaction.commit();
        }
        if (taken <= 0) {
            return false;
        }
        ItemStack stack = item.toStack((int) taken);
        if (toInventory) {
            // Room was counted first, so everything fits; a stack the inventory still refuses is dropped, never lost.
            if (!clicker.getInventory().add(stack) && !stack.isEmpty()) {
                clicker.drop(stack, false);
            }
        } else {
            setCarried(stack);
        }
        return true;
    }

    private boolean deposit(TerminalSource from, int count) {
        ItemStack carried = getCarried();
        if (carried.isEmpty() || count <= 0) {
            return false;
        }
        long stored = store(from, carried, Math.min(count, carried.getCount()));
        if (stored <= 0) {
            return false;
        }
        carried.shrink((int) stored);
        setCarried(carried);
        return true;
    }

    private static long store(TerminalSource from, ItemStack stack, int count) {
        try (Transaction transaction = Transaction.openRoot()) {
            long stored = from.insert(StorageKeys.of(ItemKey.of(stack)), count, transaction);
            transaction.commit();
            return stored;
        }
    }

    /**
     * Fills the carried container (one at a time from a stack) from the fluid entry {@code keyId}; for an entry of
     * another kind, a container of that kind ({@link ResourceContainers}).
     */
    private boolean fill(TerminalSource from, Player clicker, int keyId) {
        StoredKey<?> storedKey = from.key(keyId);
        if (storedKey == null || getCarried().isEmpty()) {
            return false;
        }
        if (!(storedKey.key() instanceof FluidKey fluid)) {
            return storedKey.type() != ResourceTypes.ITEM && StorageKeys.storable(storedKey)
                    && ResourceContainers.fill(from, getCarried(), storedKey, from.amount(keyId));
        }
        ItemAccess access = ItemAccess.forPlayerCursor(clicker, this).oneByOne();
        ResourceHandler<FluidResource> container = access.getCapability(Capabilities.Fluid.ITEM);
        if (container == null) {
            return false;
        }
        FluidResource resource = StackKeys.toResource(fluid);
        int wanted = (int) Math.min(Integer.MAX_VALUE, from.amount(keyId));
        try (Transaction transaction = Transaction.openRoot()) {
            int room;
            try (Transaction probe = Transaction.open(transaction)) {
                room = container.insert(resource, wanted, probe);
            }
            if (room <= 0) {
                return false;
            }
            long taken = from.extract(storedKey, room, transaction);
            // A container that takes only whole buckets refuses a partial amount: then nothing moves.
            if (taken <= 0 || container.insert(resource, (int) taken, transaction) != taken) {
                return false;
            }
            transaction.commit();
            return true;
        }
    }

    /**
     * Empties the carried container (one at a time from a stack) into the source: a fluid container, else a container
     * of another kind ({@link ResourceContainers}).
     */
    private boolean empty(TerminalSource from, Player clicker) {
        if (getCarried().isEmpty()) {
            return false;
        }
        ItemAccess access = ItemAccess.forPlayerCursor(clicker, this).oneByOne();
        ResourceHandler<FluidResource> container = access.getCapability(Capabilities.Fluid.ITEM);
        if (container == null) {
            return ResourceContainers.empty(from, getCarried());
        }
        for (int index = 0; index < container.size(); index++) {
            FluidResource resource = container.getResource(index);
            if (resource.isEmpty()) {
                continue;
            }
            try (Transaction transaction = Transaction.openRoot()) {
                int available;
                try (Transaction probe = Transaction.open(transaction)) {
                    available = container.extract(resource, Integer.MAX_VALUE, probe);
                }
                if (available <= 0) {
                    continue;
                }
                long stored = from.insert(StorageKeys.of(resource), available, transaction);
                if (stored <= 0 || container.extract(resource, (int) stored, transaction) != stored) {
                    continue;
                }
                transaction.commit();
                return true;
            }
        }
        return false;
    }

    /** The crafting terminal's grid slots; a plain terminal has no grid and is never filled through them. */
    @Override
    public int gridSlot(int cell) {
        if (panel == null) {
            throw new UnsupportedOperationException("A terminal has no crafting grid");
        }
        return GRID_SLOT + cell;
    }

    @Override
    public IngredientSource ingredientSource(ServerPlayer player) {
        CraftingPanel gridPanel = panel;
        return gridPanel == null ? IngredientSource.NONE : gridPanel.ingredients(player);
    }

    /**
     * A recipe viewer's "+" on a crafting recipe: a crafting terminal fills its grid ({@link CraftingPanel}); any other
     * terminal pulls the ingredients from the source into the player's inventory (one set, or as many as fit a stack
     * with {@code maxTransfer}).
     */
    @Override
    public void receiveRecipe(ServerPlayer player, List<List<ItemStack>> cells, boolean maxTransfer) {
        TerminalSource from = source;
        CraftingPanel gridPanel = panel;
        if (gridPanel != null) {
            if (from != null && from.canAccess(player)) {
                gridPanel.receiveRecipe(this, player, cells, maxTransfer);
            }
            return;
        }
        if (from != null && from.canAccess(player) && from.canTake(player)) {
            UUID previous = NetworkActor.begin(player);
            try {
                TerminalComfort.pullRecipe(from, player, cells, maxTransfer);
            } finally {
                NetworkActor.end(previous);
            }
        }
    }

    /**
     * Shift-clicking an inventory or grid slot stores its stack (as far as it fits); on the result it crafts as many as
     * it can ({@link CraftingPanel#craftMany}). A view filter goes into a free filter slot first, and one shift-clicked
     * out of a filter slot goes back to the inventory. Nothing happens on the client.
     */
    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        TerminalSource from = source;
        CraftingPanel gridPanel = panel;
        if (gridPanel != null && index == RESULT_SLOT) {
            if (from != null && clicker instanceof ServerPlayer serverPlayer) {
                gridPanel.craftMany(serverPlayer);
            }
            // Empty, so vanilla does not call this again.
            return ItemStack.EMPTY;
        }
        if (from == null || index < 0 || index >= slots.size() || !from.canDeposit(clicker)) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty() || !slot.mayPickup(clicker)) {
            return ItemStack.EMPTY;
        }
        if (isViewFilterSlot(index)) {
            if (moveItemStackTo(stack, 0, GRID_SLOT, true)) {
                slot.setChanged();
            }
            return ItemStack.EMPTY;
        }
        if (firstFilter >= 0 && index < GRID_SLOT && ViewFilterItem.is(stack)
                && moveItemStackTo(stack, firstFilter, firstFilter + TerminalLayout.FILTER_SLOTS, false)) {
            slot.setChanged();
            return ItemStack.EMPTY;
        }
        long stored;
        UUID previous = NetworkActor.begin(clicker);
        try {
            stored = store(from, stack, stack.getCount());
        } finally {
            NetworkActor.end(previous);
        }
        if (stored > 0) {
            slot.remove((int) stored);
            slot.setChanged();
        }
        // Empty, so vanilla does not call this again for the rest of the stack.
        return ItemStack.EMPTY;
    }

    /**
     * A double click never collects from the result slot. Ghost slots need no check here: vanilla's pick-all and drag
     * ask {@code mayPickup} and {@code mayPlace} first, and ghosts refuse both.
     */
    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        CraftingPanel gridPanel = panel;
        return (gridPanel == null || !gridPanel.isResults(target.container))
                && super.canTakeItemForPickAll(carried, target);
    }

    /**
     * A click on an encoding ghost slot sets or clears the ghost ({@link EncodingPanel#click}) and nothing else: the
     * cursor and the inventory stay as they are, whatever the click type. Drags pass, since their slots are refused.
     */
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player clicker) {
        EncodingPanel ghosts = encoding;
        if (ghosts != null && slotId >= 0 && slotId < slots.size() && clickType != ClickType.QUICK_CRAFT
                && EncodingPanel.isGhost(slots.get(slotId))) {
            TerminalSource from = source;
            if (from == null || from.canAccess(clicker)) {
                ghosts.click(slots.get(slotId), button, clickType, getCarried(), clicker);
            }
            return;
        }
        super.clicked(slotId, button, clickType, clicker);
    }

    @Override
    public boolean stillValid(Player viewer) {
        TerminalSource from = source;
        return from == null || (from.stillValid(viewer) && from.canAccess(viewer));
    }

    @Override
    public void removed(Player viewer) {
        super.removed(viewer);
        TerminalSource from = source;
        if (from != null && watching) {
            watching = false;
            from.unwatch(this);
        }
        if (from != null) {
            from.closed(this);
        }
        if (crafting != null) {
            crafting.close();
        }
    }

    @Override
    public @Nullable NetworkDevice labelDevice() {
        return LabelMenu.device(source);
    }

    /**
     * The status data slots of a server menu. Vanilla's {@code broadcastChanges} reads every data slot twice (the value
     * and the change check); while a broadcast holds it, each value is read from the source once and kept until it
     * ends. Outside a broadcast every read goes to the source, as before.
     */
    private static final class StatusData implements ContainerData {
        private final TerminalSource source;
        private final int[] values = new int[DATA];
        private int read;
        private boolean held;

        StatusData(TerminalSource source) {
            this.source = source;
        }

        void hold() {
            held = true;
            read = 0;
        }

        void release() {
            held = false;
        }

        @Override
        public int get(int index) {
            if (!held || index < 0 || index >= DATA) {
                return source.status(index);
            }
            int bit = 1 << index;
            if ((read & bit) == 0) {
                values[index] = source.status(index);
                read |= bit;
            }
            return values[index];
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
