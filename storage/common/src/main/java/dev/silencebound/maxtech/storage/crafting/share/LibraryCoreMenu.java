package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeMemoryItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Library core's screen (mockup (d)): the book's size and capacity, the memory on the shelves, and the Share
 * row: a slot for recipe data, "Copy selected" and "Import". The slot belongs to the menu, not the core: closing the
 * screen gives the item back, as a crafting table does. Both buttons go through {@link #clickMenuButton}, which vanilla
 * calls only for the player's open menu of that id; the menu checks craft access again ({@link RecipeShare}). The
 * counts the screen shows come as data slots, counted again only when the book, the selection or the item changed.
 */
public final class LibraryCoreMenu extends AbstractContainerMenu {
    public static final int WIDTH = 256;
    public static final int HEIGHT = 208;
    public static final int DATA_X = 8;
    public static final int DATA_Y = 70;
    public static final int INVENTORY_X = 48;
    public static final int INVENTORY_Y = 126;
    /** The button id {@link #clickMenuButton} takes to copy the selected recipes onto the item. */
    public static final int COPY = 0;
    /** The button id {@link #clickMenuButton} takes to import the item's recipes. */
    public static final int IMPORT = 1;

    /** What the library does, as the {@link #STATUS} slot sends it. */
    public static final int WORKING = 0;
    public static final int STANDBY = 1;
    public static final int CONFLICT = 2;
    public static final int NOT_FORMED = 3;

    private static final int SIZE = 0;
    private static final int CAPACITY = 1;
    private static final int SHELVES = 2;
    private static final int TIERS = 3;
    private static final int STATUS = TIERS + RecipeMemoryItem.TIERS;
    private static final int SELECTED = STATUS + 1;
    private static final int ITEM_RECIPES = SELECTED + 1;
    private static final int HELD = ITEM_RECIPES + 1;
    private static final int CAN_SHARE = HELD + 1;
    private static final int OUTCOME = CAN_SHARE + 1;
    private static final int COUNT = OUTCOME + 1;
    private static final int SKIPPED = COUNT + 1;
    private static final int LEFT = SKIPPED + 1;
    private static final int RESULTS = LEFT + 1;
    private static final int NO_DATA = RESULTS + 1;
    private static final int DATA = NO_DATA + 1;

    private final @Nullable LibraryCoreBlockEntity core;
    private final Container held = new SimpleContainer(1);
    private final ContainerData data;
    /** What the selected and held counts were last counted against. */
    private long selectionSeen = -1;
    private long bookSeen = -1;
    private long storeSeen = -1;
    private @Nullable RecipeDataRef itemSeen;
    private boolean itemCounted;
    /** The player the counts are for: the one who opened the menu. */
    private @Nullable Player viewer;

    private LibraryCoreMenu(int containerId, Inventory inventory, @Nullable LibraryCoreBlockEntity core) {
        super(ShareContent.MENU.get(), containerId);
        this.core = core;
        this.data = new SimpleContainerData(DATA);
        addSlot(new DataSlot(held, DATA_X, DATA_Y));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + (row + 1) * 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
        addDataSlots(data);
        if (core != null) {
            refresh(inventory.player);
        }
    }

    /** The client's menu; data slots and slot sync fill it. */
    public static LibraryCoreMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new LibraryCoreMenu(containerId, inventory, null);
    }

    /** The server's menu over {@code core}. */
    public static LibraryCoreMenu server(int containerId, Inventory inventory, LibraryCoreBlockEntity core) {
        return new LibraryCoreMenu(containerId, inventory, core);
    }

    /** Opens {@code core}'s screen for {@code player}. */
    public static void open(ServerPlayer player, LibraryCoreBlockEntity core, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> server(id, inventory, core), title),
                buffer -> buffer.writeBlockPos(core.getBlockPos()));
    }

    /** The data slot; for tests, which put the item in and take it out. */
    public Slot dataSlot() {
        return slots.get(0);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        LibraryCoreBlockEntity current = core;
        if (current == null || (id != COPY && id != IMPORT)) {
            return false;
        }
        RecipeShare.Result result = id == COPY
                ? RecipeShare.copy(player, current, held.getItem(0))
                : RecipeShare.importInto(player, current, held.getItem(0));
        data.set(OUTCOME, result.outcome().id());
        data.set(COUNT, result.count());
        data.set(SKIPPED, result.skipped());
        data.set(LEFT, result.left());
        data.set(RESULTS, data.get(RESULTS) + 1);
        if (result.outcome() == RecipeShare.Outcome.COPIED) {
            held.setChanged();
        }
        refresh(player);
        return true;
    }

    /** What the last copy or import did; for tests. */
    public RecipeShare.Result lastResult() {
        return new RecipeShare.Result(RecipeShare.Outcome.byId(data.get(OUTCOME)), data.get(COUNT), data.get(SKIPPED),
                data.get(LEFT));
    }

    @Override
    public void broadcastChanges() {
        LibraryCoreBlockEntity current = core;
        if (current != null && !current.isRemoved()) {
            Player player = viewer;
            if (player != null) {
                refresh(player);
            }
        }
        super.broadcastChanges();
    }

    /** Counts what the screen shows; the selected and held counts only when their inputs changed. */
    // An unchanged item keeps its data object; identity is the cheap per-tick check for new data.
    @SuppressWarnings("ReferenceEquality")
    private void refresh(Player player) {
        LibraryCoreBlockEntity current = core;
        if (current == null) {
            return;
        }
        viewer = player;
        int status = current.standby()
                ? STANDBY
                : current.conflict() ? CONFLICT : current.formed() ? WORKING : NOT_FORMED;
        data.set(STATUS, status);
        RecipeBook book = current.book();
        data.set(SIZE, book.size());
        data.set(CAPACITY, current.capacity());
        data.set(SHELVES, current.shelves());
        for (int tier = 1; tier <= RecipeMemoryItem.TIERS; tier++) {
            data.set(TIERS + tier - 1, current.memories(tier));
        }
        data.set(CAN_SHARE, RecipeShare.allowed(player, current) ? 1 : 0);
        RecipeDataRef item = RecipeDataItem.ref(held.getItem(0)).orElse(null);
        boolean bookChanged = book.version() != bookSeen;
        if (bookChanged || RecipeSelection.version() != selectionSeen) {
            data.set(SELECTED, RecipeShare.selected(player, current).size());
            selectionSeen = RecipeSelection.version();
        }
        long store = storeVersion(current);
        if (bookChanged || !itemCounted || item != itemSeen || store != storeSeen) {
            RecipeData entry = RecipeShare.entry(current, held.getItem(0)).orElse(RecipeData.EMPTY);
            data.set(ITEM_RECIPES, entry.size());
            data.set(HELD, RecipeShare.held(entry, book));
            data.set(NO_DATA, item != null && RecipeShare.noData(current, held.getItem(0)) ? 1 : 0);
            itemSeen = item;
            itemCounted = true;
            storeSeen = store;
        }
        bookSeen = book.version();
    }

    /** Recipes in the book. */
    public int size() {
        return data.get(SIZE);
    }

    /** Recipes the book may hold. */
    public int capacity() {
        return data.get(CAPACITY);
    }

    /** Shelves of the library. */
    public int shelves() {
        return data.get(SHELVES);
    }

    /** Memory of {@code tier} on the shelves. */
    public int memories(int tier) {
        return data.get(TIERS + tier - 1);
    }

    /** {@link #WORKING}, {@link #STANDBY}, {@link #CONFLICT} or {@link #NOT_FORMED}. */
    public int status() {
        return data.get(STATUS);
    }

    /** The player's selected recipes of this book. */
    public int selected() {
        return data.get(SELECTED);
    }

    /** Recipes of the item's entry in this world. */
    public int itemRecipes() {
        return data.get(ITEM_RECIPES);
    }

    /** Whether the item carries an entry this world does not hold: it shows "no data" and imports nothing. */
    public boolean noData() {
        return data.get(NO_DATA) != 0;
    }

    private static long storeVersion(LibraryCoreBlockEntity core) {
        Level level = core.getLevel();
        MinecraftServer server = level == null ? null : level.getServer();
        return server == null ? -1 : RecipeDataStore.get(server).version();
    }

    /** Recipes on the item the book holds already. */
    public int held() {
        return data.get(HELD);
    }

    /** Whether the player may copy and import here. */
    public boolean canShare() {
        return data.get(CAN_SHARE) != 0;
    }

    /** Counts the copies and imports done in this menu; the screen shows a result when it changes. */
    public int results() {
        return data.get(RESULTS);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!(stack.getItem() instanceof RecipeDataItem) || !moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        LibraryCoreBlockEntity current = core;
        return current == null || Container.stillValidBlockEntity(current, player);
    }

    /** The item goes back to the player, as from a crafting table's grid. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (core != null) {
            clearContainer(player, held);
        }
    }

    /** The data slot: recipe data only, one at a time. */
    private static final class DataSlot extends Slot {
        DataSlot(Container container, int x, int y) {
            super(container, 0, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return stack.getItem() instanceof RecipeDataItem;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }
}
