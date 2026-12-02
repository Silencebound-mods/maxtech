package dev.silencebound.maxtech.storage.tool.canister;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.controller.module.DimensionBridge;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkReach;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

// PLATFORM-LEAK: every canister move is a NeoForge transfer transaction against the real handler (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;

/**
 * The network canister's moves, each on its active slot. The other side (the network, a block's handler of the kind,
 * the world) moves first, in one root transaction against the real handler; the canister then records exactly what that
 * side reported moved, after the commit. The canister asks for no more than its slot holds or has room for, so its own
 * change cannot fail, and a handler without transactions (Mekanism's) is called once and executes last, as ADR-0017
 * asks: the canister is the side that would roll back. Each method returns the amount moved, 0 when nothing did. Server
 * thread; one move per click, never per tick.
 */
public final class CanisterMoves {
    private CanisterMoves() {
    }

    /** Whether the canister may hold {@code key} at all: every stored kind but items, never energy or unknown. */
    public static boolean holdable(StoredKey<?> key) {
        return key.type() != ResourceTypes.ITEM && StorageKeys.storable(key);
    }

    /** Units of {@code kind} one slot of {@code canister} holds: its tier's buckets times the kind's bucket. */
    public static long capacity(ItemStack canister, ResourceType<?> kind) {
        return canister.getItem() instanceof NetworkCanisterItem item
                ? item.bucketsPerSlot() * kind.unit().perBucket()
                : 0;
    }

    /** Room for {@code key} in {@code slot} of {@code canister}: 0 when the slot is kept for something else. */
    public static long room(ItemStack canister, CanisterContents.Slot slot, StoredKey<?> key) {
        StoredKey<?> held = slot.key();
        if (!holdable(key) || (held != null && !held.equals(key))) {
            return 0;
        }
        return Math.max(0, capacity(canister, key.type()) - slot.amount());
    }

    /** Adds {@code amount} of {@code key} to the active slot, which {@link #room} said takes it. */
    private static void add(ItemStack canister, CanisterContents contents, StoredKey<?> key, long amount) {
        CanisterContents.Slot slot = contents.activeSlot();
        canister.set(CanisterContent.CONTENTS.get(),
                contents.with(contents.active(), new CanisterContents.Slot(key, slot.amount() + amount)));
    }

    /** Takes {@code amount} out of the active slot, which holds at least that; the slot stays kept for its key. */
    private static void remove(ItemStack canister, CanisterContents contents, long amount) {
        CanisterContents.Slot slot = contents.activeSlot();
        canister.set(CanisterContent.CONTENTS.get(),
                contents.with(contents.active(), slot.withAmount(slot.amount() - amount)));
    }

    // ------------------------------------------------------------------------------------------------- the network

    /**
     * Fills the active slot from {@code canister}'s network up to the slot's room, with the resource the slot is kept
     * for. Needs full access and the wireless reach of the uplink; across dimensions the bridge's surcharge.
     */
    public static long fillFromNetwork(ServerPlayer player, ItemStack canister) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        StoredKey<?> key = contents.activeSlot().key();
        if (key == null) {
            PocketUplinkItem.tell(player, Component.translatable(CanisterContent.NO_RESOURCE_KEY));
            return 0;
        }
        long room = room(canister, contents.activeSlot(), key);
        if (room <= 0) {
            return 0;
        }
        NetworkState network = UplinkReach.network(player, canister, AccessLevel.FULL);
        if (network == null) {
            PocketUplinkItem.tell(player, Component.translatable(CanisterContent.NO_NETWORK_KEY));
            return 0;
        }
        long taken;
        try (Transaction root = Transaction.openRoot()) {
            taken = Math.clamp(network.extract(key, room, root, player), 0, room);
            if (taken <= 0 || (UplinkReach.crossing(player, canister) && !DimensionBridge.pay(network, root))) {
                return 0;
            }
            root.commit();
        }
        add(canister, contents, key, taken);
        return taken;
    }

    /** Empties the active slot into {@code canister}'s network, as much as it takes; needs deposit access. */
    public static long emptyIntoNetwork(ServerPlayer player, ItemStack canister) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        CanisterContents.Slot slot = contents.activeSlot();
        StoredKey<?> key = slot.key();
        if (key == null || slot.amount() <= 0 || !holdable(key)) {
            return 0;
        }
        NetworkState network = UplinkReach.network(player, canister, AccessLevel.DEPOSIT);
        if (network == null) {
            PocketUplinkItem.tell(player, Component.translatable(CanisterContent.NO_NETWORK_KEY));
            return 0;
        }
        long put;
        try (Transaction root = Transaction.openRoot()) {
            put = Math.clamp(network.insert(key, slot.amount(), root, player), 0, slot.amount());
            if (put <= 0 || (UplinkReach.crossing(player, canister) && !DimensionBridge.pay(network, root))) {
                return 0;
            }
            root.commit();
        }
        remove(canister, contents, put);
        return put;
    }

    // ---------------------------------------------------------------------------------------- tanks and machines

    /** Whether the block at {@code pos} offers a handler of any kind the canister holds on {@code side}. */
    public static boolean hasStorage(ServerLevel level, BlockPos pos, Direction side) {
        Look look = new Look();
        try {
            for (int i = 0; i < ResourceTypes.count(); i++) {
                ResourceType<?> kind = ResourceTypes.byIndex(i);
                if (kind != ResourceTypes.ITEM && kind != ResourceTypes.ENERGY
                        && look.storage(level, pos, side, kind) != null) {
                    return true;
                }
            }
            return false;
        } finally {
            look.done();
        }
    }

    /** Empties the active slot into the block's handler of its kind on {@code side}, as much as it takes. */
    public static long emptyIntoBlock(ServerLevel level, BlockPos pos, Direction side, ItemStack canister) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        CanisterContents.Slot slot = contents.activeSlot();
        StoredKey<?> key = slot.key();
        if (key == null || slot.amount() <= 0 || !holdable(key)) {
            return 0;
        }
        Look look = new Look();
        try {
            long put = insert(look.storage(level, pos, side, key.type()), key, slot.amount());
            if (put > 0) {
                remove(canister, contents, put);
            }
            return put;
        } finally {
            look.done();
        }
    }

    /**
     * Fills the active slot from the block's handler on {@code side}: with the slot's resource, or for a free slot the
     * first resource of any kind the canister holds that the block gives.
     */
    public static long fillFromBlock(ServerLevel level, BlockPos pos, Direction side, ItemStack canister) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        CanisterContents.Slot slot = contents.activeSlot();
        Look look = new Look();
        try {
            StoredKey<?> held = slot.key();
            if (held != null) {
                return fillWith(canister, contents, look.storage(level, pos, side, held.type()), held);
            }
            for (int i = 0; i < ResourceTypes.count(); i++) {
                ResourceType<?> kind = ResourceTypes.byIndex(i);
                if (kind == ResourceTypes.ITEM || kind == ResourceTypes.ENERGY) {
                    continue;
                }
                long moved = fillAny(canister, contents, look, level, pos, side, kind);
                if (moved > 0) {
                    return moved;
                }
            }
            return 0;
        } finally {
            look.done();
        }
    }

    private static <K> long fillAny(ItemStack canister, CanisterContents contents, Look look, ServerLevel level,
            BlockPos pos, Direction side, ResourceType<K> kind) {
        @Nullable
        ResourceStorage<K> storage = look.storage(level, pos, side, kind);
        if (storage == null) {
            return 0;
        }
        for (int index = 0; index < storage.size(); index++) {
            K resource = storage.resourceAt(index);
            if (resource != null && storage.amountAt(index) > 0) {
                long moved = fillWith(canister, contents, storage, new StoredKey<>(kind, resource));
                if (moved > 0) {
                    return moved;
                }
            }
        }
        return 0;
    }

    private static long fillWith(ItemStack canister, CanisterContents contents, @Nullable ResourceStorage<?> storage,
            StoredKey<?> key) {
        long room = room(canister, contents.activeSlot(), key);
        if (storage == null || room <= 0) {
            return 0;
        }
        long taken = extract(storage, key, room);
        if (taken > 0) {
            add(canister, contents, key, taken);
        }
        return taken;
    }

    /** One root transaction: the handler takes up to {@code amount} of {@code key}; returns what it took. */
    @SuppressWarnings("unchecked") // the storage was looked up for the key's kind
    private static <K> long insert(@Nullable ResourceStorage<K> storage, StoredKey<?> key, long amount) {
        if (storage == null) {
            return 0;
        }
        try (Transaction root = Transaction.openRoot()) {
            long put = Math.clamp(storage.insert((K) key.key(), amount, root), 0, amount);
            root.commit();
            return put;
        }
    }

    /** One root transaction: the handler gives up to {@code amount} of {@code key}; returns what it gave. */
    @SuppressWarnings("unchecked") // the storage was looked up for the key's kind
    private static <K> long extract(ResourceStorage<K> storage, StoredKey<?> key, long amount) {
        try (Transaction root = Transaction.openRoot()) {
            long taken = Math.clamp(storage.extract((K) key.key(), amount, root), 0, amount);
            root.commit();
            return taken;
        }
    }

    /**
     * Block lookups for one click: each kind's cache lives until {@link #done}, when its validity check turns false so
     * the level drops its listener.
     */
    private static final class Look implements BooleanSupplier {
        private boolean alive = true;

        <K> @Nullable ResourceStorage<K> storage(ServerLevel level, BlockPos pos, Direction side,
                ResourceType<K> kind) {
            Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
            if (lookup.isEmpty()) {
                return null;
            }
            CachedBlockLookup<ResourceStorage<K>> cache = lookup.get().cache(level, pos, side, this, Look::nothing);
            return cache.find();
        }

        void done() {
            alive = false;
        }

        @Override
        public boolean getAsBoolean() {
            return alive;
        }

        private static void nothing() {
        }
    }

    // ------------------------------------------------------------------------------------------------- the world

    /**
     * Picks up the fluid source {@code hit} names into the active slot, like an empty bucket, when the slot has room
     * for a bucket of it. Returns the mB picked up.
     */
    public static long pickUp(ServerPlayer player, ItemStack canister, BlockHitResult hit) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = hit.getBlockPos();
        Direction face = hit.getDirection();
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos.relative(face), face, canister)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.isSource() || !(state.getBlock() instanceof BucketPickup pickup)) {
            return 0;
        }
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        StoredKey<?> key = StorageKeys.of(FluidKey.of(fluid.getType()));
        long bucket = ResourceTypes.FLUID.unit().perBucket();
        if (room(canister, contents.activeSlot(), key) < bucket) {
            return 0;
        }
        ItemStack picked = pickup.pickupBlock(player, level, pos, state);
        if (picked.isEmpty()) {
            return 0;
        }
        if (!(picked.getItem() instanceof BucketItem filled) || !filled.content.isSame(fluid.getType())) {
            // The block gave something other than a bucket of its fluid (a mod's block): the player keeps it.
            player.getInventory().placeItemBackInInventory(picked);
            return 0;
        }
        add(canister, contents, key, bucket);
        // Played for everyone, the player included: the client predicted nothing.
        pickup.getPickupSound(state).ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS, 1, 1));
        level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
        return bucket;
    }

    /**
     * Places a bucket of the active slot's fluid at {@code hit}, as a filled bucket does (into a waterloggable block,
     * else beside the clicked face); for a fluid with a bucket, without components, and at least a bucket held. Returns
     * the mB placed.
     */
    public static long place(ServerPlayer player, ItemStack canister, BlockHitResult hit) {
        CanisterContents contents = NetworkCanisterItem.contents(canister);
        Fluid fluid = placeable(contents.activeSlot());
        if (fluid == null || !(fluid.getBucket() instanceof BucketItem bucketItem)) {
            return 0;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = hit.getBlockPos();
        Direction face = hit.getDirection();
        BlockPos beside = pos.relative(face);
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(beside, face, canister)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        BlockPos target = state.getBlock() instanceof LiquidBlockContainer container
                && container.canPlaceLiquid(player, level, pos, state, fluid) ? pos : beside;
        // No player: the bucket plays its sound for everyone but the player, whose client predicted nothing here.
        if (!bucketItem.emptyContents(null, level, target, hit, new ItemStack(bucketItem))) {
            return 0;
        }
        long bucket = ResourceTypes.FLUID.unit().perBucket();
        remove(canister, contents, bucket);
        return bucket;
    }

    /** The fluid of {@code slot} when it holds at least a bucket of a fluid without components; else null. */
    static @Nullable Fluid placeable(CanisterContents.Slot slot) {
        StoredKey<?> key = slot.key();
        if (key == null || slot.amount() < ResourceTypes.FLUID.unit().perBucket()
                || !(key.key() instanceof FluidKey fluid) || !fluid.components().isEmpty()) {
            return null;
        }
        return fluid.fluid();
    }
}
