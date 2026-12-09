package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The rack post: the frame of a soil rack ({@link RackScan}), the room above a tray that carries the next layer and
 * bridges aisles. No block entity and no ticker. Its shape is the shelf at the top of the block, so a player walks
 * under a post in an aisle. Its look is the shelf with a grow light under it and four corner uprights
 * ({@link #NORTH_WEST} and the others) that stand where the post has a rack part below it and an open side at that
 * corner, so a rack reads as a frame along its edges and shelves over aisles hang from nothing.
 */
public final class RackPostBlock extends Block {
    private static final MapCodec<RackPostBlock> CODEC = simpleCodec(RackPostBlock::new);
    private static final VoxelShape SHELF = RackBoxes.SHELF.shape();
    private static final VoxelShape UPRIGHT_NW = Block.box(0, 0, 0, 2, 14, 2);
    private static final VoxelShape UPRIGHT_NE = Block.box(14, 0, 0, 16, 14, 2);
    private static final VoxelShape UPRIGHT_SE = Block.box(14, 0, 14, 16, 14, 16);
    private static final VoxelShape UPRIGHT_SW = Block.box(0, 0, 14, 2, 14, 16);
    /** Whether the corner upright stands (state properties, set from the neighbours). */
    public static final BooleanProperty NORTH_WEST = BooleanProperty.create("north_west");
    public static final BooleanProperty NORTH_EAST = BooleanProperty.create("north_east");
    public static final BooleanProperty SOUTH_EAST = BooleanProperty.create("south_east");
    public static final BooleanProperty SOUTH_WEST = BooleanProperty.create("south_west");

    public RackPostBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(NORTH_WEST, false).setValue(NORTH_EAST, false)
                .setValue(SOUTH_EAST, false).setValue(SOUTH_WEST, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH_WEST, NORTH_EAST, SOUTH_EAST, SOUTH_WEST);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return uprights(defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return uprights(state, level, pos);
    }

    private static BlockState uprights(BlockState state, BlockGetter level, BlockPos pos) {
        int corners = RackParts.corners(level, pos, Direction.DOWN);
        return state.setValue(NORTH_WEST, (corners & RackParts.NORTH_WEST) != 0)
                .setValue(NORTH_EAST, (corners & RackParts.NORTH_EAST) != 0)
                .setValue(SOUTH_EAST, (corners & RackParts.SOUTH_EAST) != 0)
                .setValue(SOUTH_WEST, (corners & RackParts.SOUTH_WEST) != 0);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = SHELF;
        if (state.getValue(NORTH_WEST)) {
            shape = Shapes.or(shape, UPRIGHT_NW);
        }
        if (state.getValue(NORTH_EAST)) {
            shape = Shapes.or(shape, UPRIGHT_NE);
        }
        if (state.getValue(SOUTH_EAST)) {
            shape = Shapes.or(shape, UPRIGHT_SE);
        }
        if (state.getValue(SOUTH_WEST)) {
            shape = Shapes.or(shape, UPRIGHT_SW);
        }
        return shape;
    }

    /** Only the shelf stops a player: the uprights are frame to look at, and an aisle stays two blocks wide. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return SHELF;
    }

    /** An empty hand opens the rack's screen on the plot behind the post (A4). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            SoilRacks.open(level, pos, hit.getDirection(), player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            SoilRacks.blockChanged(level, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(this)) {
            SoilRacks.blockChanged(level, pos);
        }
    }
}
