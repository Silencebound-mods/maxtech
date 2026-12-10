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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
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
 * The stall ({@link StallBlockEntity}): one stall of a stall row (form E5, owner 2026-12-10), one block wide, two long
 * (the aisle side, the front, and the back behind it) and two tall: four blocks, as a bed has two and a door two.
 * Placing it places all four and fails while one of the others is taken; the lower front block
 * ({@link DoubleBlockHalf#LOWER}, not {@link #BACK}) holds the stall's block entity and is the stall's position, the
 * three others the animal's room, its roof and the back. Its open side faces the player who placed it, towards the
 * aisle, and the back stands behind the front. Breaking any block breaks all and drops one stall carrying its specimen;
 * a creative player's break drops nothing. Registers no ticker. An animal specimen in hand goes in as the stall's own,
 * sneaking with an empty hand takes it out, and an empty hand shows the stall's status in the action bar. Clients draw
 * the animal at the middle of the lower blocks ({@code StallRenderer}); the outline is the whole block, the animal's
 * room is open to collisions. Only the front blocks are cells of the row's scan ({@link StallRows}).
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
    /** The back half of the stall's length, behind the front block with the gate. */
    public static final BooleanProperty BACK = BooleanProperty.create("back");
    private static final VoxelShape FLOOR_ONLY = Block.box(0, 0, 0, 16, StallLook.FLOOR, 16);
    private static final VoxelShape LOWER = Shapes.or(Block.box(0, 0, 0, 16, StallLook.FLOOR, 16), Block.box(
            StallLook.WALL, StallLook.FLOOR, 0, 16 - StallLook.WALL, StallLook.GATE_TOP, StallLook.GATE_RAIL_DEPTH));
    private static final VoxelShape UPPER = Block.box(0, StallLook.ROOF_BOTTOM, 0, 16, 16, 16);

    public StallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(LAMP, PlotLamp.OFF)
                .setValue(FACING, Direction.NORTH).setValue(BACK, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, LAMP, FACING, BACK);
    }

    /** Whether {@code state} is a stall's lower half, with the block entity. */
    public static boolean isLower(BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    /** Whether {@code state} is a block of the stall's front, the aisle side, not its back. */
    public static boolean isFront(BlockState state) {
        return !state.getValue(BACK);
    }

    /** Whether {@code state} is the stall's lower front block, the one with the block entity. */
    public static boolean holdsEntity(BlockState state) {
        return isLower(state) && isFront(state);
    }

    /**
     * The stall's position (its lower front block) for a block of a stall at {@code pos}: itself, or the block below a
     * roof, or the block towards the aisle for a back block.
     */
    public static BlockPos stallPos(BlockState state, BlockPos pos) {
        if (!(state.getBlock() instanceof StallBlock)) {
            return pos;
        }
        BlockPos front = isFront(state) ? pos : pos.relative(state.getValue(FACING));
        return isLower(state) ? front : front.below();
    }

    @Override
    public BlockPos plotPosOf(BlockState state, BlockPos pos) {
        return stallPos(state, pos);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos back = pos.relative(facing.getOpposite());
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)
                || !level.getBlockState(back).canBeReplaced(context)
                || !level.getBlockState(back.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /** Places the other three blocks of the stall, as a door places its upper half. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        placeRest(level, pos, state);
    }

    /**
     * Sets the roof, the back and the back's roof of the stall whose lower front block {@code stall} stands at
     * {@code pos}.
     */
    @VisibleForTesting
    public static void placeRest(Level level, BlockPos pos, BlockState stall) {
        BlockState plain = stall.setValue(LAMP, PlotLamp.OFF);
        BlockPos back = pos.relative(stall.getValue(FACING).getOpposite());
        level.setBlock(pos.above(), plain.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        level.setBlock(back, plain.setValue(BACK, true), Block.UPDATE_ALL);
        level.setBlock(back.above(), plain.setValue(BACK, true).setValue(HALF, DoubleBlockHalf.UPPER),
                Block.UPDATE_ALL);
    }

    /** The direction from {@code state}'s block to its vertical partner. */
    private static Direction verticalPartner(BlockState state) {
        return isLower(state) ? Direction.UP : Direction.DOWN;
    }

    /** The direction from {@code state}'s block to its partner along the stall. */
    private static Direction lengthPartner(BlockState state) {
        Direction facing = state.getValue(FACING);
        return isFront(state) ? facing.getOpposite() : facing;
    }

    /**
     * Whether {@code neighbour} is the partner of {@code state} across the length ({@code vertical} false) or height.
     */
    private boolean partnered(BlockState state, BlockState neighbour, boolean vertical) {
        if (!neighbour.is(this) || neighbour.getValue(FACING) != state.getValue(FACING)) {
            return false;
        }
        return vertical
                ? isLower(neighbour) != isLower(state) && isFront(neighbour) == isFront(state)
                : isFront(neighbour) != isFront(state) && isLower(neighbour) == isLower(state);
    }

    /** A block whose partner is gone turns to air, as a door's half does. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        if (direction == verticalPartner(state)) {
            return partnered(state, neighbour, true) ? state : Blocks.AIR.defaultBlockState();
        }
        if (direction == lengthPartner(state)) {
            return partnered(state, neighbour, false) ? state : Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable StallBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return holdsEntity(state) ? new StallBlockEntity(pos, state) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    /**
     * The floor and the gate stop a player in the lower half, the roof panel in the upper; the animal's room stays
     * open.
     */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return isLower(state) ? isFront(state) ? LOWER : FLOOR_ONLY : UPPER;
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
            // The lower front block is placed before the rest, so the partners are checked a tick later; this catches
            // a block set by a command or a structure, which no neighbour update validates.
            if (!level.isClientSide()) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    /** Removes a block whose partner is missing, without drops, as {@link #updateShape} does. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!partnered(state, level.getBlockState(pos.relative(verticalPartner(state))), true)
                || !partnered(state, level.getBlockState(pos.relative(lengthPartner(state))), false)) {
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

    /** The loot table's stall, carrying its specimen; the loot table gives nothing for the other blocks. */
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
     * A creative player breaking any block but the lower front one takes the stall with it without drops, as vanilla
     * does for a door; breaking the lower front block drops nothing already.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild && !holdsEntity(state)) {
            BlockPos stallPos = stallPos(state, pos);
            BlockState stall = level.getBlockState(stallPos);
            if (stall.is(this) && holdsEntity(stall)) {
                level.setBlock(stallPos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, stallPos, Block.getId(stall));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
