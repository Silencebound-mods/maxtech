package dev.silencebound.maxtech.storage.crafting.crafter;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.devicetab.DeviceTabLayout;
import dev.silencebound.maxtech.storage.devicetab.UpgradeSlot;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Crafter's screen (recipe book PR 6): its status, crafts in flight of how many at once, the speed card slots
 * ({@code crafting.crafterSpeedCards.slots}, after the player's inventory in slot order, shown in the screen's upgrades
 * flyout) and the label tab, whose label is the Crafter's group. The numbers come from data slots read off the live
 * worker; the card slots are real slots that take speed cards only, and a shift-clicked card goes there. Server state
 * is null on the client.
 */
public final class CrafterMenu extends AbstractContainerMenu implements LabelMenu {
    public static final int WIDTH = 176;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 72;
    public static final int HEIGHT = INVENTORY_Y + 82;
    /** The first card slot's index: after the 36 inventory slots. */
    public static final int FIRST_CARD_SLOT = 36;
    private static final int STATUS = 0;
    private static final int IN_FLIGHT = 1;
    private static final int PARALLEL = 2;
    private static final int STUCK = 3;
    private static final int SLOTS = 4;

    private final @Nullable CrafterBlockEntity crafter;
    private final DataSlot[] data = new DataSlot[SLOTS];
    private final int cardSlots;
    private final UpgradeSlot.Shown cardsShown = new UpgradeSlot.Shown();

    private CrafterMenu(int containerId, Inventory inventory, @Nullable CrafterBlockEntity crafter, Container cards,
            int cardSlots) {
        super(ModMenus.CRAFTER.get(), containerId);
        this.crafter = crafter;
        this.cardSlots = cardSlots;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + (row + 1) * 9, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
        // The card slots show in the screen's upgrades flyout, as a port's do.
        for (int i = 0; i < cardSlots; i++) {
            addSlot(new UpgradeSlot(cards, i, DeviceTabLayout.slotX(WIDTH, i), DeviceTabLayout.slotY(i), cardsShown));
        }
        for (int i = 0; i < SLOTS; i++) {
            data[i] = crafter == null ? DataSlot.standalone() : live(crafter.worker(), i);
            addDataSlot(data[i]);
        }
    }

    // Synced as indices the client reads back with values(); both sides run the same build.
    @SuppressWarnings("EnumOrdinal")
    private static DataSlot live(CrafterWorker worker, int index) {
        return new DataSlot() {
            @Override
            public int get() {
                return switch (index) {
                    case STATUS -> worker.status().ordinal();
                    case IN_FLIGHT -> worker.inFlight();
                    case PARALLEL -> worker.parallel();
                    default -> {
                        StuckReason stuck = worker.stuck();
                        yield stuck == null ? -1 : stuck.ordinal();
                    }
                };
            }

            @Override
            public void set(int value) {
            }
        };
    }

    /**
     * The client's menu; data slots and slot sync fill it. The card slot count comes with the opening, clamped so a bad
     * packet cannot ask for more slots than a Crafter has.
     */
    public static CrafterMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        int cardSlots = Math.clamp(buffer.readVarInt(), 0, CrafterCards.MAX_SLOTS);
        return new CrafterMenu(containerId, inventory, null, new SimpleContainer(CrafterCards.MAX_SLOTS) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                return stack.is(PortContent.SPEED_CARD.get());
            }
        }, cardSlots);
    }

    /** The server's menu over {@code crafter}'s own cards. */
    public static CrafterMenu forCrafter(int containerId, Inventory inventory, CrafterBlockEntity crafter) {
        return new CrafterMenu(containerId, inventory, crafter, crafter.worker().cards(), CrafterCards.slots());
    }

    /** Opens {@code crafter}'s screen for {@code player}. */
    public static void open(ServerPlayer player, CrafterBlockEntity crafter, BlockPos pos, Component title) {
        int cardSlots = CrafterCards.slots();
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> forCrafter(id, inventory, crafter), title),
                buffer -> {
                    buffer.writeBlockPos(pos);
                    buffer.writeVarInt(cardSlots);
                });
    }

    public Worker.Status status() {
        int ordinal = data[STATUS].get();
        Worker.Status[] values = Worker.Status.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : Worker.Status.IDLE;
    }

    public int inFlight() {
        return data[IN_FLIGHT].get();
    }

    public int parallel() {
        return Math.max(1, data[PARALLEL].get());
    }

    /** Why it is stuck, or null. */
    public @Nullable StuckReason stuck() {
        int ordinal = data[STUCK].get();
        StuckReason[] values = StuckReason.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : null;
    }

    /** The card slots, in the menu's slot list. */
    public List<Slot> cardSlots() {
        return slots.subList(FIRST_CARD_SLOT, FIRST_CARD_SLOT + cardSlots);
    }

    /** Whether the screen shows the card slots now (its upgrades flyout is open); client side. */
    public UpgradeSlot.Shown cardsShown() {
        return cardsShown;
    }

    /** A Crafter broken while the screen is open takes no clicks: its cards went with its item. */
    @Override
    public void clicked(int slotIndex, int buttonNum, ClickType containerInput, Player player) {
        if (gone()) {
            return;
        }
        super.clicked(slotIndex, buttonNum, containerInput, player);
    }

    private boolean gone() {
        CrafterBlockEntity at = crafter;
        return at != null && at.isRemoved();
    }

    /** A card slot empties into the inventory; a speed card from the inventory goes into the first free card slot. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (gone() || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index >= FIRST_CARD_SLOT) {
            if (!moveItemStackTo(stack, 0, FIRST_CARD_SLOT, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!stack.is(PortContent.SPEED_CARD.get())
                || !moveItemStackTo(stack, FIRST_CARD_SLOT, FIRST_CARD_SLOT + cardSlots, false)) {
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
        CrafterBlockEntity at = crafter;
        return at == null || at.stillValid(player);
    }

    @Override
    public @Nullable NetworkDevice labelDevice() {
        return crafter;
    }
}
