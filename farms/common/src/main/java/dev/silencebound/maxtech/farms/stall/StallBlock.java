package dev.silencebound.maxtech.farms.stall;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackPlotBlock;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The stall ({@link StallBlockEntity}): one stall of a stall row (form E5, owner 2026-12-10), two blocks tall like a
 * soil tray. Placing it places both halves, like a door, and fails while the block above is taken; the lower half
 * ({@link DoubleBlockHalf#LOWER}) holds the stall's block entity and the animal, the upper half its roof. Its open side
 * faces the player who placed it, towards the aisle. Breaking either half breaks both and drops one stall carrying its
 * specimen; a creative player's break drops nothing. Registers no ticker. An animal specimen in hand goes in as the
 * stall's own, sneaking with an empty hand takes it out, and an empty hand shows the stall's status in the action bar.
 * Clients draw the animal in the lower half ({@code StallRenderer}); the outline is the whole block, the animal's room
 * is open to collisions.
 */
public final class StallBlock extends Block implements EntityBlock, RackPlotBlock {
    /** Lang key of the action bar line for a specimen that is not an animal. */
    public static final String REFUSED_KEY = "message.maxtech_farms.stall.refused";
    private static final MapCodec<StallBlock> CODEC = simpleCodec(StallBlock::new);
    /** Which half of the stall: the floor and animal below, the roof above. */
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** The lamp, set from the stall's status ({@link StallBlockEntity#refreshLook}); the upper half keeps it off. */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);
    /** The stall's open side, towards the aisle. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape LOWER = Shapes.or(Block.box(0, 0, 0, 16, StallLook.FLOOR, 16), Block.box(
            StallLook.WALL, StallLook.FLOOR, 0, 16 - StallLook.WALL, StallLook.GATE_TOP, StallLook.GATE_RAIL_DEPTH));
    private static final VoxelShape UPPER = Block.box(0, StallLook.BEAM_BOTTOM, 0, 16, StallLook.BEAM_TOP,
            StallLook.BEAM_DEPTH);

    public StallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(LAMP, PlotLamp.OFF)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, LAMP, FACING);
    }

    /** Whether {@code state} is a stall's lower half, with the block entity. */
    public static boolean isLower(BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    /** The stall's position for a block of a stall at {@code pos}: itself, or the half below a roof. */
    public static BlockPos stallPos(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof StallBlock && !isLower(state) ? pos.below() : pos;
    }

    @Override
    public BlockPos plotPosOf(BlockState state, BlockPos pos) {
        return stallPos(state, pos);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** Places the roof on the stall, as a door places its upper half. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        placeRoof(level, pos, state);
    }

    /** Sets the roof of the stall {@code stall} at {@code pos} on the block above it. */
    @VisibleForTesting
    public static void placeRoof(Level level, BlockPos pos, BlockState stall) {
        level.setBlock(pos.above(), stall.setValue(HALF, DoubleBlockHalf.UPPER).setValue(LAMP, PlotLamp.OFF),
                Block.UPDATE_ALL);
    }

    /** A half whose other half is gone turns to air, as a door's does. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        boolean lower = isLower(state);
        if (direction == (lower ? Direction.UP : Direction.DOWN)) {
            return neighbour.is(this) && isLower(neighbour) != lower ? state : Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable StallBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isLower(state) ? new StallBlockEntity(pos, state) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    /** The floor and the gate stop a player in the lower half, the beam in the upper; the animal's room stays open. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return isLower(state) ? LOWER : UPPER;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(stallPos(state, pos)) instanceof StallBlockEntity stall)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!stall.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!StallBlockEntity.accepts(stack)) {
            player.displayClientMessage(Component.translatable(REFUSED_KEY), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the stall, in creative too: it is a culture, not a material.
        if (stall.insert(stack)) {
            stack.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide() || !(level.getBlockEntity(stallPos(state, pos)) instanceof StallBlockEntity stall)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !stall.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, stall.take());
            return InteractionResult.SUCCESS;
        }
        StallRows.open(level, pos, hit.getDirection(), player);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            StallRows.blockChanged(level, pos);
            // The lower half is placed before its roof, so the partner is checked a tick later; this catches a half
            // set by a command or a structure, which no neighbour update validates.
            if (!level.isClientSide()) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    /** Removes a half whose partner is missing, without drops, as {@link #updateShape} does. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean lower = isLower(state);
        BlockState other = level.getBlockState(lower ? pos.above() : pos.below());
        if (!other.is(this) || isLower(other) == lower) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(this)) {
            StallRows.blockChanged(level, pos);
        }
    }

    /** The loot table's stall, carrying its specimen; the loot table gives nothing for the roof. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof StallBlockEntity stall) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    stall.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /**
     * A creative player breaking the roof takes the stall with it without drops, as vanilla does for a door; breaking
     * the stall drops nothing already.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild && !isLower(state)) {
            BlockPos below = pos.below();
            BlockState stall = level.getBlockState(below);
            if (stall.is(this) && isLower(stall)) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, below, Block.getId(stall));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
