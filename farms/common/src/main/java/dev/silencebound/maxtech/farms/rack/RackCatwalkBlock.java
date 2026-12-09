package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The rack catwalk (FM5 item 3b, mockup A3): a three pixel plate to walk on with a railing on every side that has no
 * rack part, catwalk or ladder beside it, so a catwalk along a rack's front is open to the rack and railed elsewhere.
 * Plain decoration: no block entity, no ticker, no part of the rack's forming rule.
 */
public final class RackCatwalkBlock extends Block {
    /** Whether a rack part, catwalk or ladder stands on that side: the railing opens there. */
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    private static final MapCodec<RackCatwalkBlock> CODEC = simpleCodec(RackCatwalkBlock::new);
    private static final VoxelShape PLATE = RackBoxes.PLATE.shape();
    /** The outline and the collision of the railing on each side, indexed by {@link #index}. */
    private static final VoxelShape[] SHAPES = new VoxelShape[16];
    private static final VoxelShape[] COLLISIONS = new VoxelShape[16];

    static {
        for (int mask = 0; mask < 16; mask++) {
            VoxelShape shape = PLATE;
            VoxelShape collision = PLATE;
            for (int side = 0; side < 4; side++) {
                if ((mask & 1 << side) == 0) {
                    shape = Shapes.or(shape, rail(side, RackBoxes.RAIL.y1()));
                    collision = Shapes.or(collision, rail(side, RackBoxes.RAIL_COLLISION_TOP));
                }
            }
            SHAPES[mask] = shape;
            COLLISIONS[mask] = collision;
        }
    }

    public RackCatwalkBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false)
                .setValue(WEST, false));
    }

    /** The railing on side 0 north, 1 east, 2 south, 3 west, {@code top} pixels high. */
    private static VoxelShape rail(int side, double top) {
        return switch (side) {
            case 0 -> Block.box(0, 3, 0, 16, top, 2);
            case 1 -> Block.box(14, 3, 0, 16, top, 16);
            case 2 -> Block.box(0, 3, 14, 16, top, 16);
            default -> Block.box(0, 3, 0, 2, top, 16);
        };
    }

    private static int index(BlockState state) {
        return (state.getValue(NORTH) ? 1 : 0) | (state.getValue(EAST) ? 2 : 0) | (state.getValue(SOUTH) ? 4 : 0)
                | (state.getValue(WEST) ? 8 : 0);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return direction.getAxis().isHorizontal() ? joined(state, level, pos) : state;
    }

    private static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        return state.setValue(NORTH, RackParts.walkwayAt(level, pos, Direction.NORTH))
                .setValue(EAST, RackParts.walkwayAt(level, pos, Direction.EAST))
                .setValue(SOUTH, RackParts.walkwayAt(level, pos, Direction.SOUTH))
                .setValue(WEST, RackParts.walkwayAt(level, pos, Direction.WEST));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[index(state)];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return COLLISIONS[index(state)];
    }
}
