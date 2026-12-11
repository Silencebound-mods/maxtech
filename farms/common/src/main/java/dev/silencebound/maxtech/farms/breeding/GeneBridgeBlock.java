package dev.silencebound.maxtech.farms.breeding;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.rack.SoilRacks;
import dev.silencebound.maxtech.farms.stall.StallRows;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
// PLATFORM-LEAK: NeoForge's fluid transfer helper fills the gel tank from buckets and canisters.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidUtil;

/**
 * The Gene Bridge block ({@link GeneBridgeBlockEntity}); a plain placeholder until its look and screen (FM7 item 3b).
 * Placed beside a soil tray or a stall's front it becomes a two-block cell of the rack or row ({@link BridgeHalf},
 * {@link BridgeCells}; FM7 item 4): the upper half goes on the block above, as a door's, and placing fails without room
 * for it; breaking either half breaks both and drops one bridge. Registers no ticker. A click with a gel bucket or
 * canister fills the tank; sneaking puts a canister into the canister slot instead; an empty hand takes the offspring
 * out, else the canister, else shows the status. Drops itself with everything it holds, creative breaking included.
 */
public final class GeneBridgeBlock extends Block implements EntityBlock {
    private static final MapCodec<GeneBridgeBlock> CODEC = simpleCodec(GeneBridgeBlock::new);
    /** The one-block bridge, or a cell's lower or upper half. */
    public static final EnumProperty<BridgeHalf> HALF = EnumProperty.create("half", BridgeHalf.class);

    public GeneBridgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, BridgeHalf.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF);
    }

    /** Whether {@code state} is a cell's upper half, which has no block entity. */
    public static boolean isUpper(BlockState state) {
        return state.getValue(HALF) == BridgeHalf.UPPER;
    }

    /** The position of the block entity for the bridge block {@code state} at {@code pos}: below an upper half. */
    public static BlockPos bridgePos(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof GeneBridgeBlock && isUpper(state) ? pos.below() : pos;
    }

    /** A cell beside a plot's floor block, with room for its upper half; else the one-block bridge. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (!BridgeCells.besidePlot(level, pos)) {
            return defaultBlockState();
        }
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(HALF, BridgeHalf.LOWER);
    }

    /** Sets the upper half of the cell whose lower half stands at {@code pos}. */
    public static void placeTop(Level level, BlockPos pos, BlockState lower) {
        level.setBlock(pos.above(), lower.setValue(HALF, BridgeHalf.UPPER), Block.UPDATE_ALL);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable GeneBridgeBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isUpper(state) ? null : new GeneBridgeBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (state.getValue(HALF) == BridgeHalf.LOWER) {
            placeTop(level, pos, state);
        }
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge) {
            bridge.placedBy(GelVat.ownedBy(player.getUUID()));
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, from, movedByPiston);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge) {
            bridge.neighbourChanged();
        }
    }

    /**
     * A cell's half whose other half is gone turns to air, as a door's does: the lower half's drops carry what it
     * holds, the upper half drops nothing.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        BridgeHalf half = state.getValue(HALF);
        if (half == BridgeHalf.LOWER && direction == Direction.UP) {
            return neighbour.is(this) && isUpper(neighbour) ? state : Blocks.AIR.defaultBlockState();
        }
        if (half == BridgeHalf.UPPER && direction == Direction.DOWN) {
            return neighbour.is(this) && neighbour.getValue(HALF) == BridgeHalf.LOWER
                    ? state
                    : Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (state.getValue(HALF) != BridgeHalf.SINGLE && !old.is(this)) {
            rackCellChanged(level, pos);
            // The lower half is placed before the upper, so the partner is checked a tick later; this catches a half
            // set by a command or a structure, which no neighbour update validates.
            if (!level.isClientSide()) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (state.getValue(HALF) != BridgeHalf.SINGLE && !next.is(this)) {
            rackCellChanged(level, pos);
        }
    }

    /** A cell's half was placed or removed: the soil racks and stall rows it may join or leave look again. */
    private static void rackCellChanged(Level level, BlockPos pos) {
        SoilRacks.blockChanged(level, pos);
        StallRows.blockChanged(level, pos);
    }

    /** Removes a cell's half whose partner is missing, without drops, as {@link #updateShape} does. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BridgeHalf half = state.getValue(HALF);
        if (half == BridgeHalf.SINGLE) {
            return;
        }
        BlockState other = level.getBlockState(half == BridgeHalf.LOWER ? pos.above() : pos.below());
        boolean partnered = other.is(this)
                && other.getValue(HALF) == (half == BridgeHalf.LOWER ? BridgeHalf.UPPER : BridgeHalf.LOWER);
        if (!partnered) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos at = bridgePos(state, pos);
        if (!(level.getBlockEntity(at) instanceof GeneBridgeBlockEntity bridge)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        ItemSlots slots = bridge.slots();
        if (player.isSecondaryUseActive() && slots.accepts(GeneBridgeBlockEntity.CANISTER, stack)) {
            int inserted = slots.insert(GeneBridgeBlockEntity.CANISTER, stack, false);
            if (inserted > 0 && !player.hasInfiniteMaterials()) {
                stack.shrink(inserted);
            }
            return inserted > 0
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (FluidUtil.interactWithFluidHandler(player, hand, at, bridge.fluidHandler(), null)) {
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()
                && level.getBlockEntity(bridgePos(state, pos)) instanceof GeneBridgeBlockEntity bridge) {
            ItemSlots slots = bridge.slots();
            int slot = !slots.stack(GeneBridgeBlockEntity.OUTPUT).isEmpty()
                    ? GeneBridgeBlockEntity.OUTPUT
                    : GeneBridgeBlockEntity.CANISTER;
            ItemStack taken = slots.stack(slot).copy();
            if (!taken.isEmpty() && slots.extract(slot, taken.getCount(), false) == taken.getCount()) {
                if (!player.getInventory().add(taken)) {
                    player.drop(taken, false);
                }
            } else {
                player.displayClientMessage(Component
                        .translatable(GeneBridgeBlockEntity.GEL_LINE_KEY, bridge.gel().amount(),
                                bridge.gel().capacity())
                        .append(" ").append(Component.translatable(bridge.status().translationKey())), true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** The loot table's bridge, carrying what it holds. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GeneBridgeBlockEntity bridge) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    bridge.writeContents(drop, params.getLevel().registryAccess());
                }
            }
        }
        return drops;
    }

    /**
     * A creative player gets no drops, so a bridge that holds something drops itself here, like a shulker box. A
     * creative player breaking a cell's upper half takes the lower half with it without its loot, as vanilla's
     * {@code DoublePlantBlock.preventDropFromBottomPart} does for a door; otherwise the half left behind turns to air
     * in {@link #updateShape} and the lower half's drops carry what it holds.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild) {
            BlockPos at = bridgePos(state, pos);
            if (level.getBlockEntity(at) instanceof GeneBridgeBlockEntity bridge && !bridge.isPristine()) {
                ItemEntity entity = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5,
                        bridge.toItemStack(level.registryAccess()));
                entity.setDefaultPickUpDelay();
                level.addFreshEntity(entity);
            }
            BlockState lower = level.getBlockState(at);
            if (isUpper(state) && lower.is(this)) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, at, Block.getId(lower));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
