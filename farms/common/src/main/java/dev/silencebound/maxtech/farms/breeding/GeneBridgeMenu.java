package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Gene Bridge's screen (FM7 item 3b, mockup S1): the canister and offspring slots, two display-only slots showing
 * the parents' specimens, the player's inventory, and the synced numbers the screen draws: the status, the run's
 * progress in ticks, the gel in the tank and the lab's generation cap for the offspring preview. The preview itself is
 * worked out on the client from the parents' specimens ({@link BreedingPreview}) and the synced config. No clicks other
 * than slot moves. Server and client; the server side reads the bridge whenever vanilla looks for changes.
 */
public final class GeneBridgeMenu extends AbstractContainerMenu {
    /** The lang key of the screen's title. */
    public static final String TITLE_KEY = "container.maxtech_farms.gene_bridge";
    /** Menu slot of the canister slot. */
    public static final int CANISTER_SLOT = 0;
    /** Menu slot of the offspring slot. */
    public static final int OUTPUT_SLOT = 1;
    /** Menu slot of the first parent's display slot; the second follows. */
    public static final int PARENT_SLOT = 2;
    /** Data slot: the {@link BridgeStatus} id. */
    public static final int DATA_STATUS = 0;
    /** Data slot: ticks of the run done, at most {@link Short#MAX_VALUE}. */
    public static final int DATA_PROGRESS = 1;
    /** Data slots: mB in the tank, low and high 15 bits. */
    public static final int DATA_GEL_LOW = 2;
    public static final int DATA_GEL_HIGH = 3;
    /** Data slot: the generation cap of the lab tier for the parents' kind, or 0 while there are no parents. */
    public static final int DATA_CAP = 4;
    /** Data slot: 1 while a run goes on. */
    public static final int DATA_RUNNING = 5;
    private static final int DATA = 6;
    private static final int PIECE_BITS = 15;
    private static final int PIECE = (1 << PIECE_BITS) - 1;
    /**
     * The panel's rows from the top, each placed from the one before so the screen and the slots cannot drift apart:
     * the status line, the parent cards, their values, their trait chips, a rule, the offspring row with its values
     * below, the player's inventory and hotbar.
     */
    public static final int STATUS_Y = 6;
    public static final int PARENT_Y = STATUS_Y + 10;
    public static final int VALUES_Y = PARENT_Y + 20;
    public static final int VALUE_STEP = 10;
    public static final int CHIPS_Y = VALUES_Y + 3 * VALUE_STEP;
    public static final int RULE_Y = CHIPS_Y + 13;
    public static final int OUTPUT_Y = RULE_Y + 3;
    public static final int PREVIEW_VALUES_Y = OUTPUT_Y + 21;
    public static final int INVENTORY_Y = PREVIEW_VALUES_Y + 3 * VALUE_STEP + 3;
    /** The panel's height: the inventory's three rows, a gap, the hotbar and the bottom pad. */
    public static final int HEIGHT = INVENTORY_Y + 3 * 18 + 4 + 18 + 7;
    public static final int PARENT_A_X = 8;
    public static final int PARENT_B_X = 130;
    public static final int OUTPUT_X = 8;
    public static final int CANISTER_X = 224;
    public static final int CANISTER_Y = INVENTORY_Y - 21;
    public static final int INVENTORY_X = 43;
    private static final int PLAYER_SLOTS = 36;
    private static final int BRIDGE_SLOTS = 4;
    /** Ticks between looks at the generation cap, which needs a research lookup. */
    private static final int CAP_TICKS = 20;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final @Nullable GeneBridgeBlockEntity bridge;
    private final Container parents;
    private int capAge = CAP_TICKS;
    private int cap;

    /** The client's menu. */
    public GeneBridgeMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainer(2), new SimpleContainerData(DATA), ContainerLevelAccess.NULL,
                null);
    }

    /** The server's menu of {@code bridge}. */
    public GeneBridgeMenu(int containerId, Inventory inventory, GeneBridgeBlockEntity bridge) {
        this(containerId, inventory, new BridgeSlots(bridge), new SimpleContainerData(DATA), ContainerLevelAccess
                .create(bridge.getLevel() == null ? inventory.player.level() : bridge.getLevel(), bridge.getBlockPos()),
                bridge);
    }

    private GeneBridgeMenu(int containerId, Inventory inventory, Container slots, ContainerData data,
            ContainerLevelAccess access, @Nullable GeneBridgeBlockEntity bridge) {
        super(BreedingContent.GENE_BRIDGE_MENU.get(), containerId);
        this.data = data;
        this.access = access;
        this.bridge = bridge;
        this.parents = new SimpleContainer(2);
        addSlot(new Slot(slots, GeneBridgeBlockEntity.CANISTER, CANISTER_X, CANISTER_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(getContainerSlot(), stack);
            }
        });
        addSlot(new Slot(slots, GeneBridgeBlockEntity.OUTPUT, OUTPUT_X, OUTPUT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        addSlot(new DisplaySlot(parents, 0, PARENT_A_X, PARENT_Y));
        addSlot(new DisplaySlot(parents, 1, PARENT_B_X, PARENT_Y));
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

    /** The bridge's status as last synced. */
    public BridgeStatus status() {
        return BridgeStatus.of(data.get(DATA_STATUS));
    }

    /** Ticks of the run done, as last synced. */
    public int progressTicks() {
        return data.get(DATA_PROGRESS);
    }

    /** Whether a run goes on, as last synced. */
    public boolean running() {
        return data.get(DATA_RUNNING) != 0;
    }

    /** The gel in the tank in mB, as last synced. */
    public long gel() {
        return (data.get(DATA_GEL_LOW) & PIECE) | (long) (data.get(DATA_GEL_HIGH) & PIECE) << PIECE_BITS;
    }

    /** The lab's generation cap for the parents' kind as last synced, or 0 while there are no parents. */
    public int cap() {
        return data.get(DATA_CAP);
    }

    /** The specimen shown for parent {@code index} (0 or 1), or null for none. */
    public @Nullable Specimen parent(int index) {
        ItemStack stack = parents.getItem(index);
        return stack.isEmpty() ? null : SpecimenItem.data(stack);
    }

    /** The parents' display stacks; for tests. */
    public ItemStack parentStack(int index) {
        return parents.getItem(index);
    }

    @Override
    public void broadcastChanges() {
        GeneBridgeBlockEntity current = bridge;
        if (current != null && current.getLevel() instanceof ServerLevel level) {
            BreedingParent first = current.firstParent().orElse(null);
            BreedingParent second = current.secondParent().orElse(null);
            ItemStack one = first == null || !first.isAlive() ? ItemStack.EMPTY : first.specimen();
            ItemStack other = second == null || !second.isAlive() ? ItemStack.EMPTY : second.specimen();
            show(0, one);
            show(1, other);
            Specimen a = one.isEmpty() ? null : SpecimenItem.data(one);
            if (a == null || other.isEmpty()) {
                cap = 0;
            } else if (++capAge >= CAP_TICKS || cap == 0) {
                capAge = 0;
                cap = BreedingCap.of(level, current.ownerRecord(), a.kind());
            }
            data.set(DATA_STATUS, current.status().id());
            data.set(DATA_PROGRESS, Math.min(current.progress(), Short.MAX_VALUE));
            long gel = current.gel().amount();
            data.set(DATA_GEL_LOW, (int) (gel & PIECE));
            data.set(DATA_GEL_HIGH, (int) (gel >>> PIECE_BITS & PIECE));
            data.set(DATA_CAP, cap);
            data.set(DATA_RUNNING, current.isRunning() ? 1 : 0);
        }
        super.broadcastChanges();
    }

    private void show(int index, ItemStack stack) {
        if (!ItemStack.matches(parents.getItem(index), stack)) {
            parents.setItem(index, stack.copy());
        }
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        Slot slot = index >= 0 && index < slots.size() ? getSlot(index) : null;
        if (slot == null || !slot.hasItem() || index == PARENT_SLOT || index == PARENT_SLOT + 1) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < BRIDGE_SLOTS) {
            if (!moveItemStackTo(stack, BRIDGE_SLOTS, BRIDGE_SLOTS + PLAYER_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, CANISTER_SLOT, CANISTER_SLOT + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player viewer) {
        return stillValid(access, viewer, BreedingContent.GENE_BRIDGE.get());
    }

    /** A slot that only shows a parent's specimen; nothing goes in or out. */
    private static final class DisplaySlot extends Slot {
        DisplaySlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
