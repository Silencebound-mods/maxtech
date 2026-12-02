package dev.silencebound.maxtech.storage.neoforge.compat.buildinggadgets;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.StorageContents;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSupply;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongMaps;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jspecify.annotations.Nullable;

/**
 * A carried pocket uplink as an extract-only item handler over its network's block items, the way Building Gadgets 2
 * reads bags in the player's inventory and Curios slots. One handler per capability lookup: the first call finds the
 * player carrying this very stack and the network it reaches ({@link UplinkSupply}), and fixes the slots for the
 * handler's life. Nothing is found off the server thread or for an uplink nobody carries, so the handler is empty
 * there.
 * <p>
 * Building Gadgets checks only the counts it sees before it places, and ignores what a later extract returns, so the
 * counts here are what a take can really deliver: none when the network cannot pay one item's operation, at most what
 * one probe take of the first slot could pay for, and at most one stack. The gadget looks the handler up several times
 * per placed block, so the listing is kept while the network's contents are unchanged and the probe's result while
 * nothing about it changed in the same tick (holder, network, contents, stored energy). Stacks with an item handler of
 * their own (shulker boxes, backpacks) are left out, since the gadget would empty a copy of them. Inserting is refused
 * and each slot's limit is its count, so items the gadget gives back go to the player instead of being lost here.
 */
final class UplinkItemHandler implements IItemHandler {
    private static final Listing EMPTY = new Listing(new ItemKey[0], new ItemStack[0]);

    /** The listing of the network last listed, while its contents' generation is unchanged. Server thread only. */
    private static WeakReference<@Nullable NetworkState> listedNetwork = new WeakReference<>(null);
    private static long listedGeneration = -1;
    private static Listing listed = EMPTY;
    /** The last probe: its uplink, holder and network by identity, the tick, contents and energy, and its result. */
    private static WeakReference<@Nullable ItemStack> probedUplink = new WeakReference<>(null);
    private static WeakReference<@Nullable ServerPlayer> probedHolder = new WeakReference<>(null);
    private static WeakReference<@Nullable NetworkState> probedNetwork = new WeakReference<>(null);
    private static long probedTick = -1;
    private static long probedGeneration = -1;
    private static long probedEnergy = -1;
    /** The probe's cap; 0 when it could not pay one item. */
    private static int probedCap;

    private final ItemStack uplink;
    private final Function<ItemStack, @Nullable ServerPlayer> holders;
    private boolean resolved;
    private @Nullable ServerPlayer player;
    private @Nullable NetworkState network;
    private Listing listing = EMPTY;
    /** The most any slot shows, from the probe take. */
    private int cap = Integer.MAX_VALUE;

    UplinkItemHandler(ItemStack uplink, Function<ItemStack, @Nullable ServerPlayer> holders) {
        this.uplink = uplink;
        this.holders = holders;
    }

    private void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        ServerPlayer holder = holders.apply(uplink);
        NetworkState reached = holder == null ? null : UplinkSupply.network(holder, uplink);
        if (holder == null || reached == null) {
            return;
        }
        Listing all = listing(reached);
        if (all.keys.length == 0) {
            return;
        }
        int most = probe(holder, reached, all);
        if (most <= 0) {
            return;
        }
        cap = most;
        player = holder;
        network = reached;
        listing = all;
    }

    /**
     * The most a slot may show, from a simulated take of the first slot's shown count (a short take means the energy
     * pays for no more items, the cost being the same per item); 0 when it pays for none.
     */
    // Uplinks, holders and networks are compared by identity.
    @SuppressWarnings("ReferenceEquality")
    private int probe(ServerPlayer holder, NetworkState reached, Listing all) {
        long tick = reached.level().getGameTime();
        long generation = reached.contents().generation();
        long energy = reached.storedEnergy();
        if (probedUplink.get() == uplink && probedHolder.get() == holder && probedNetwork.get() == reached
                && probedTick == tick && probedGeneration == generation && probedEnergy == energy) {
            return probedCap;
        }
        int want = all.stacks[0].getCount();
        long paid = UplinkSupply.take(holder, uplink, reached, all.keys[0], want, true);
        probedCap = paid <= 0 ? 0 : paid < want ? (int) paid : Integer.MAX_VALUE;
        probedUplink = new WeakReference<>(uplink);
        probedHolder = new WeakReference<>(holder);
        probedNetwork = new WeakReference<>(reached);
        probedTick = tick;
        probedGeneration = generation;
        probedEnergy = energy;
        return probedCap;
    }

    // Networks are compared by identity.
    @SuppressWarnings("ReferenceEquality")
    private static Listing listing(NetworkState network) {
        StorageContents contents = network.contents();
        long generation = contents.generation();
        if (listedNetwork.get() == network && listedGeneration == generation) {
            return listed;
        }
        List<ItemKey> keys = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        for (Int2LongMap.Entry entry : Int2LongMaps.fastIterable(contents.snapshot().totals())) {
            if (entry.getLongValue() <= 0) {
                continue;
            }
            StoredKey<?> key = network.storedKey(entry.getIntKey());
            if (key == null || !(key.key() instanceof ItemKey item) || !(item.item() instanceof BlockItem)) {
                continue;
            }
            ItemStack stack = item.toStack(1);
            if (stack.getCapability(Capabilities.ItemHandler.ITEM) != null) {
                continue;
            }
            stack.setCount((int) Math.min(entry.getLongValue(), stack.getMaxStackSize()));
            keys.add(item);
            stacks.add(stack);
        }
        listed = new Listing(keys.toArray(new ItemKey[0]), stacks.toArray(new ItemStack[0]));
        listedNetwork = new WeakReference<>(network);
        listedGeneration = generation;
        return listed;
    }

    @Override
    public int getSlots() {
        resolve();
        return listing.keys.length;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        resolve();
        if (slot < 0 || slot >= listing.stacks.length) {
            return ItemStack.EMPTY;
        }
        // A copy: the listing is shared by every handler until the contents change.
        ItemStack stack = listing.stacks[slot];
        return stack.copyWithCount(Math.min(stack.getCount(), cap));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return stack;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        resolve();
        ServerPlayer holder = player;
        NetworkState reached = network;
        if (holder == null || reached == null || amount <= 0 || slot < 0 || slot >= listing.keys.length) {
            return ItemStack.EMPTY;
        }
        ItemKey key = listing.keys[slot];
        int most = Math.min(amount, shown(slot));
        long taken = UplinkSupply.take(holder, uplink, reached, key, most, simulate);
        return taken <= 0 ? ItemStack.EMPTY : key.toStack((int) taken);
    }

    @Override
    public int getSlotLimit(int slot) {
        resolve();
        return shown(slot);
    }

    /** The count slot {@code slot} shows; 0 for no such slot. */
    private int shown(int slot) {
        return slot < 0 || slot >= listing.stacks.length ? 0 : Math.min(listing.stacks[slot].getCount(), cap);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return false;
    }

    /** The block items a network lists, by slot, each stack with its count; never handed out. */
    private static final class Listing {
        final ItemKey[] keys;
        final ItemStack[] stacks;

        Listing(ItemKey[] keys, ItemStack[] stacks) {
            this.keys = keys;
            this.stacks = stacks;
        }
    }
}
