package dev.silencebound.maxtech.storage.tool.wand;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.module.DimensionBridge;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkReach;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSupply;
import dev.silencebound.maxtech.storage.world.WorldActors;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
// PLATFORM-LEAK: blocks leave and enter the network in NeoForge transactions, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;

/**
 * What the network builder's wand does to the world, with blocks from the network its bound link reaches
 * ({@link UplinkReach}, full access; across dimensions each take and store pays the bridge's surcharge).
 *
 * <p>
 * Every placement goes through {@link ItemStack#useOn} as the player, so placement events, claim and protection mods
 * apply, after the position is checked as the cable layer checks it ({@code mayBuild}, {@code mayInteract},
 * replaceable, unobstructed). One item leaves the network per placement in its own transaction; whatever the world did
 * not take goes back to the network, or to the player when the network takes it no more. Every removal (replace and
 * undo) first asks the loader's break event ({@link WorldActors#mayBreak}) and stores the block's item in the network
 * in a transaction that commits only once the block is gone. Replace leaves unbreakable blocks, liquids, blocks with a
 * block entity and blocks whose silk-touch drop is not exactly their own item alone, so the network gets back exactly
 * the item that undo would place again. A short stock places only what the network has.
 *
 * <p>
 * Each player's last action is kept in memory (not saved; gone on a server stop) for one undo. Undo removes only blocks
 * that still stand where the action put them, returns the item that paid for each (nothing for a placement that took no
 * item, as in creative), and puts a replaced block back only when its item can still be taken from the network, so an
 * undo after the stock or the world changed creates nothing. Server thread.
 */
public final class WandActions {
    /** Why an action ended. */
    public enum Outcome {
        /** Every position was done or passed over. */
        DONE,
        /** Some positions were blocked, protected or not loaded; the rest are done. */
        SKIPPED,
        /** The network ran out of the block; what it had is placed. */
        SHORT,
        /** The network took no more removed blocks; what it took is done. */
        FULL,
        /** The shape is larger than {@code tools.wand.maxBlocks}; nothing done. */
        TOO_LARGE,
        /** No bound network in reach with full access; nothing done. */
        NO_NETWORK,
        /** No block picked; nothing done. */
        NO_BLOCK,
        /** There is no action to undo. */
        NOTHING,
        /** The action to undo was in another dimension; nothing done, it stays. */
        OTHER_LEVEL
    }

    /**
     * What one action did: {@code done} blocks placed, replaced or (for undo) taken back, {@code restored} blocks undo
     * put back, {@code skipped} positions left alone, and {@code size} the size of a refused shape.
     */
    public record Result(Outcome outcome, int done, int restored, int skipped, long size) {
        static Result of(Outcome outcome) {
            return new Result(outcome, 0, 0, 0, 0);
        }
    }

    /**
     * One change of an action: {@code placed} the block the wand put at {@code pos} (null when nothing stands there
     * from it), paid for with one {@code paidWith} (null when the placement took no item); {@code removed} the block
     * replace took away there, whose item {@code removedItem} went into the network.
     */
    record Change(BlockPos pos, @Nullable Block placed, @Nullable Item paidWith, @Nullable BlockState removed,
            @Nullable Item removedItem) {
    }

    /** An action to undo: where it happened and its changes in order. */
    record Action(ResourceKey<Level> dimension, List<Change> changes) {
    }

    private static final Map<UUID, Action> LAST = new HashMap<>();

    private WandActions() {
    }

    /** Forgets every action when the server stops; once, during mod construction. */
    static void init() {
        Platform.get().lifecycle().onServerStopped(server -> LAST.clear());
    }

    /** Forgets {@code player}'s last action when they log out. */
    public static void loggedOut(ServerPlayer player) {
        LAST.remove(player.getUUID());
    }

    /** Most blocks one use changes, from config; any thread. */
    public static int maxBlocks() {
        return (int) StorageServerConfig.loadedOr(() -> StorageServerConfig.WAND_MAX_BLOCKS.getAsInt(), 0);
    }

    /** Whether {@code player} has an action to undo. */
    public static boolean canUndo(ServerPlayer player) {
        return LAST.containsKey(player.getUUID());
    }

    /** Whether the wand builds with {@code block}: one with an item of its own and without a block entity. */
    public static boolean buildable(Block block) {
        return !new ItemStack(block).isEmpty() && !(block instanceof EntityBlock);
    }

    /**
     * Builds {@code mode}'s shape between {@code a} and {@code b} with {@code wand}'s picked block for {@code player};
     * placements click {@code face}.
     */
    public static Result build(ServerPlayer player, ItemStack wand, WandMode mode, BlockPos a, BlockPos b,
            Direction face) {
        Block block = wand.get(WandContent.BLOCK.get());
        if (block == null || !buildable(block)) {
            return Result.of(Outcome.NO_BLOCK);
        }
        long size = WandShapes.size(mode, a, b);
        if (size > maxBlocks()) {
            return new Result(Outcome.TOO_LARGE, 0, 0, 0, size);
        }
        NetworkState network = network(player, wand);
        if (network == null) {
            return Result.of(Outcome.NO_NETWORK);
        }
        return place(player, wand, network, block, WandShapes.positions(mode, a, b), face);
    }

    /** Adds one layer to the surface {@code player} clicked at {@code clicked} through {@code face}. */
    public static Result extend(ServerPlayer player, ItemStack wand, BlockPos clicked, Direction face) {
        ServerLevel level = player.serverLevel();
        Block block = level.getBlockState(clicked).getBlock();
        if (!buildable(block)) {
            return Result.of(Outcome.NO_BLOCK);
        }
        NetworkState network = network(player, wand);
        if (network == null) {
            return Result.of(Outcome.NO_NETWORK);
        }
        return place(player, wand, network, block, WandShapes.surface(level, clicked, face, maxBlocks()), face);
    }

    private static Result place(ServerPlayer player, ItemStack wand, NetworkState network, Block block,
            List<BlockPos> positions, Direction face) {
        ServerLevel level = player.serverLevel();
        ItemKey key = ItemKey.of(block.asItem());
        BlockState shape = block.defaultBlockState();
        CollisionContext collision = CollisionContext.of(player);
        List<Change> changes = new ArrayList<>();
        int placed = 0;
        int skipped = 0;
        boolean ranOut = false;
        for (BlockPos pos : positions) {
            if (!canPlace(player, level, pos, shape, collision)) {
                if (!level.getBlockState(pos).is(block)) {
                    skipped++;
                }
                continue;
            }
            if (UplinkSupply.take(player, wand, network, key, 1, false) < 1) {
                ranOut = true;
                break;
            }
            Change change = placeOne(player, level, network, pos, face, key, false);
            if (change == null) {
                skipped++;
            } else {
                changes.add(change);
                placed++;
            }
        }
        remember(player, level, changes);
        Outcome outcome = ranOut ? Outcome.SHORT : skipped > 0 ? Outcome.SKIPPED : Outcome.DONE;
        return new Result(outcome, placed, 0, skipped, positions.size());
    }

    /**
     * Places the one {@code key} item just taken from the network at {@code pos} and gives back what the world did not
     * take; the change it made, or null when nothing was placed. With {@code consume} a placed block always uses the
     * item up, though creative placement keeps the stack (an undo's restore took that item from the network).
     */
    private static @Nullable Change placeOne(ServerPlayer player, ServerLevel level, NetworkState network, BlockPos pos,
            Direction face, ItemKey key, boolean consume) {
        BlockState before = level.getBlockState(pos);
        ItemStack one = key.toStack(1);
        boolean paid;
        BlockState after;
        try {
            one.useOn(new UseOnContext(level, player, InteractionHand.MAIN_HAND, one,
                    new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false)));
        } finally {
            after = level.getBlockState(pos);
            // Read before the give-back empties the stack: in creative the placement keeps the item.
            paid = one.isEmpty();
            if (consume && !after.equals(before) && !after.canBeReplaced()) {
                one.setCount(0);
            }
            giveBack(player, network, one);
        }
        if (after.equals(before) || after.canBeReplaced()) {
            return null;
        }
        return new Change(pos, after.getBlock(), paid ? key.item() : null, null, null);
    }

    /** Swaps every block in the box between {@code a} and {@code b} for {@code wand}'s picked block. */
    public static Result replace(ServerPlayer player, ItemStack wand, BlockPos a, BlockPos b, Direction face) {
        Block block = wand.get(WandContent.BLOCK.get());
        if (block == null || !buildable(block)) {
            return Result.of(Outcome.NO_BLOCK);
        }
        long size = WandShapes.size(WandMode.REPLACE, a, b);
        if (size > maxBlocks()) {
            return new Result(Outcome.TOO_LARGE, 0, 0, 0, size);
        }
        NetworkState network = network(player, wand);
        if (network == null) {
            return Result.of(Outcome.NO_NETWORK);
        }
        ServerLevel level = player.serverLevel();
        ItemKey key = ItemKey.of(block.asItem());
        ItemStack silk = silkTool(level);
        BlockState shape = block.defaultBlockState();
        CollisionContext collision = CollisionContext.of(player);
        List<Change> changes = new ArrayList<>();
        int replaced = 0;
        int skipped = 0;
        Outcome stop = null;
        for (BlockPos pos : WandShapes.positions(WandMode.REPLACE, a, b)) {
            if (!level.isLoaded(pos)) {
                skipped++;
                continue;
            }
            BlockState old = level.getBlockState(pos);
            if (old.isAir() || old.is(block)) {
                continue;
            }
            Item oldItem = removable(player, level, pos, old, silk);
            if (oldItem == null || !shape.canSurvive(level, pos) || !level.isUnobstructed(shape, pos, collision)) {
                skipped++;
                continue;
            }
            if (UplinkSupply.take(player, wand, network, key, 1, false) < 1) {
                stop = Outcome.SHORT;
                break;
            }
            Removal removal = remove(player, wand, network, level, pos, old, oldItem);
            if (removal != Removal.DONE) {
                giveBack(player, network, key.toStack(1));
                if (removal == Removal.FULL) {
                    stop = Outcome.FULL;
                    break;
                }
                skipped++;
                continue;
            }
            Change placed = placeOne(player, level, network, pos, face, key, false);
            if (placed == null && restore(player, wand, network, level, pos, old, oldItem)) {
                // The world refused the new block: the old one is back and nothing changed.
                skipped++;
                continue;
            }
            changes.add(new Change(pos, placed == null ? null : placed.placed(),
                    placed == null ? null : placed.paidWith(), old, oldItem));
            if (placed == null) {
                skipped++;
            } else {
                replaced++;
            }
        }
        remember(player, level, changes);
        Outcome outcome = stop != null ? stop : skipped > 0 ? Outcome.SKIPPED : Outcome.DONE;
        return new Result(outcome, replaced, 0, skipped, size);
    }

    /**
     * The item that goes into the network when the wand removes {@code state}, or null when it may not: air, liquids,
     * unbreakable blocks, blocks with a block entity, blocks whose silk-touch drop is not exactly one of their own
     * item, and positions {@code player} may not change or break.
     */
    private static @Nullable Item removable(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state,
            ItemStack silk) {
        if (state.isAir() || state.liquid() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0
                || !player.mayBuild() || !level.mayInteract(player, pos)) {
            return null;
        }
        Item item = state.getBlock().asItem();
        if (new ItemStack(item).isEmpty()) {
            return null;
        }
        List<ItemStack> drops = Block.getDrops(state, level, pos, null, player, silk);
        if (drops.size() != 1 || drops.getFirst().getCount() != 1 || !drops.getFirst().is(item)
                || !drops.getFirst().getComponentsPatch().isEmpty()) {
            return null;
        }
        return WorldActors.get().mayBreak(level, pos, state, player) ? item : null;
    }

    /** The tool replace judges drops with: a netherite pickaxe with silk touch, so any block drops itself if it can. */
    private static ItemStack silkTool(ServerLevel level) {
        ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
        tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),
                1);
        return tool;
    }

    /**
     * Stores one {@code item} in the network and removes {@code state} at {@code pos}, both or neither: the store
     * commits only once the block is gone. FULL when the network took nothing (or the bridge could not be paid), FAILED
     * when the world kept the block.
     */
    private static Removal remove(ServerPlayer player, ItemStack wand, NetworkState network, ServerLevel level,
            BlockPos pos, BlockState state, Item item) {
        boolean crossing = UplinkReach.crossing(player, wand);
        try (Transaction transaction = Transaction.openRoot()) {
            long stored = network.insert(network.storedKey(ItemKey.of(item)), 1, transaction, player);
            if (stored < 1 || (crossing && !DimensionBridge.pay(network, transaction))) {
                return Removal.FULL;
            }
            if (!level.getBlockState(pos).equals(state) || !level.destroyBlock(pos, false, player)) {
                return Removal.FAILED;
            }
            transaction.commit();
            return Removal.DONE;
        }
    }

    private enum Removal {
        DONE, FULL, FAILED
    }

    /** Undoes {@code player}'s last action with {@code wand}'s network. */
    public static Result undo(ServerPlayer player, ItemStack wand) {
        Action action = LAST.get(player.getUUID());
        if (action == null) {
            return Result.of(Outcome.NOTHING);
        }
        ServerLevel level = player.serverLevel();
        if (!action.dimension().equals(level.dimension())) {
            return Result.of(Outcome.OTHER_LEVEL);
        }
        NetworkState network = network(player, wand);
        if (network == null) {
            return Result.of(Outcome.NO_NETWORK);
        }
        LAST.remove(player.getUUID());
        int back = 0;
        int restored = 0;
        int skipped = 0;
        List<Change> changes = action.changes();
        for (int i = changes.size() - 1; i >= 0; i--) {
            Change change = changes.get(i);
            BlockPos pos = change.pos();
            if (!level.isLoaded(pos)) {
                skipped++;
                continue;
            }
            Block placed = change.placed();
            if (placed != null) {
                if (!takeBack(player, wand, network, level, pos, placed, change.paidWith())) {
                    skipped++;
                    continue;
                }
                back++;
            }
            BlockState removed = change.removed();
            Item removedItem = change.removedItem();
            if (removed != null && removedItem != null) {
                if (restore(player, wand, network, level, pos, removed, removedItem)) {
                    restored++;
                } else {
                    skipped++;
                }
            }
        }
        Outcome outcome = skipped > 0 ? Outcome.SKIPPED : Outcome.DONE;
        return new Result(outcome, back, restored, skipped, changes.size());
    }

    /**
     * Removes the {@code placed} block the action left at {@code pos} if it still stands and {@code player} may break
     * it, storing the {@code paidWith} item in the network (nothing when it took none).
     */
    private static boolean takeBack(ServerPlayer player, ItemStack wand, NetworkState network, ServerLevel level,
            BlockPos pos, Block placed, @Nullable Item paidWith) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(placed) || state.hasBlockEntity() || !player.mayBuild() || !level.mayInteract(player, pos)
                || !WorldActors.get().mayBreak(level, pos, state, player)) {
            return false;
        }
        if (paidWith == null) {
            return level.destroyBlock(pos, false, player);
        }
        return remove(player, wand, network, level, pos, state, paidWith) == Removal.DONE;
    }

    /** Puts {@code removed} back at {@code pos} with one {@code item} from the network, if it has one. */
    private static boolean restore(ServerPlayer player, ItemStack wand, NetworkState network, ServerLevel level,
            BlockPos pos, BlockState removed, Item item) {
        if (!canPlace(player, level, pos, removed, CollisionContext.of(player))) {
            return false;
        }
        ItemKey key = ItemKey.of(item);
        if (UplinkSupply.take(player, wand, network, key, 1, false) < 1) {
            return false;
        }
        return placeOne(player, level, network, pos, Direction.UP, key, true) != null;
    }

    private static boolean canPlace(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state,
            CollisionContext collision) {
        return level.isLoaded(pos) && player.mayBuild() && level.mayInteract(player, pos)
                && level.getBlockState(pos).canBeReplaced() && level.isUnobstructed(state, pos, collision);
    }

    /** Returns {@code stack}'s items to the network, the rest to the player. */
    private static void giveBack(ServerPlayer player, NetworkState network, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        long stored;
        try (Transaction transaction = Transaction.openRoot()) {
            stored = network.insert(network.storedKey(ItemKey.of(stack)), stack.getCount(), transaction, player);
            transaction.commit();
        }
        ItemStack rest = stack.copyWithCount(stack.getCount() - (int) stored);
        stack.setCount(stack.getCount() - (int) stored);
        if (!rest.isEmpty()) {
            player.getInventory().placeItemBackInInventory(rest);
        }
    }

    private static void remember(ServerPlayer player, ServerLevel level, List<Change> changes) {
        if (!changes.isEmpty()) {
            LAST.put(player.getUUID(), new Action(level.dimension(), List.copyOf(changes)));
        }
    }

    private static @Nullable NetworkState network(ServerPlayer player, ItemStack wand) {
        return player.isSpectator() ? null : UplinkReach.network(player, wand, AccessLevel.FULL);
    }
}
