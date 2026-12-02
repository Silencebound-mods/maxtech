package dev.silencebound.maxtech.storage.crafting.crafter;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.label.LabelMenu;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Crafter's screen (recipe book PR 6), slotless: its status, crafts in flight of how many at once, and the label
 * tab, whose label is the Crafter's group. Everything comes from data slots read off the live worker. Server state is
 * null on the client.
 */
public final class CrafterMenu extends AbstractContainerMenu implements LabelMenu {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 72;
    private static final int STATUS = 0;
    private static final int IN_FLIGHT = 1;
    private static final int PARALLEL = 2;
    private static final int STUCK = 3;
    private static final int SLOTS = 4;

    private final @Nullable CrafterBlockEntity crafter;
    private final DataSlot[] data = new DataSlot[SLOTS];

    private CrafterMenu(int containerId, @Nullable CrafterBlockEntity crafter) {
        super(ModMenus.CRAFTER.get(), containerId);
        this.crafter = crafter;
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

    /** The client's menu; data slots fill it. */
    public static CrafterMenu fromNetwork(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        buffer.readBlockPos();
        return new CrafterMenu(containerId, null);
    }

    /** Opens {@code crafter}'s screen for {@code player}. */
    public static void open(ServerPlayer player, CrafterBlockEntity crafter, BlockPos pos, Component title) {
        Platform.get().menus().open(player,
                new SimpleMenuProvider((id, inventory, opener) -> new CrafterMenu(id, crafter), title),
                buffer -> buffer.writeBlockPos(pos));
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

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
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
