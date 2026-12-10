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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The stall ({@link StallBlockEntity}): one stall of a stall row (form E5, owner 2026-12-10), {@link StallSize#width}
 * wide and {@link StallSize#length} long and {@link StallSize#height} tall: the normal stall four blocks (one wide, two
 * long, two tall), the big one ({@link BigStallBlock}) eighteen (two wide). A block is one {@link #depthProperty depth}
 * (0 the front, the aisle side, then the blocks behind it) at one {@link #levelProperty level} (0 the floor, the
 * highest the roof) at one {@link #side} (0 the stall's position, 1 the block beside it, to the left of the aisle's
 * view of the stall). Placing it places them all and fails while one is taken; the front block at the floor and side 0
 * holds the stall's block entity and is the stall's position. Its open side faces the player who placed it, towards the
 * aisle. Breaking any block breaks all and drops one stall carrying its specimen; a creative player's break drops
 * nothing. Registers no ticker. An animal specimen in hand goes in as the stall's own, sneaking with an empty hand
 * takes it out, and an empty hand shows the stall's status in the action bar. Clients draw the animal at the middle of
 * the floor blocks ({@code StallRenderer}); the outline is the whole block, the animal's room is open to collisions.
 * Only the blocks of the front column are cells of the row's scan ({@link StallRows}); a wide stall's second front
 * column is filler cells.
 */
public class StallBlock extends Block implements EntityBlock, RackPlotBlock {
    /** Lang key of the action bar line for a specimen that is not an animal. */
    public static final String REFUSED_KEY = "message.maxtech_farms.stall.refused";
    /** Lang key of the action bar line for an animal that needs the big stall. */
    public static final String NEEDS_BIG_KEY = "message.maxtech_farms.stall.needs_big";
    /** Lang key of the action bar line for an animal no stall holds. */
    public static final String TOO_BIG_KEY = "message.maxtech_farms.stall.too_big";
    private static final MapCodec<StallBlock> CODEC = simpleCodec(StallBlock::new);

    /**
     * The lamp, set from the stall's status ({@link StallBlockEntity#refreshLook}); only the block entity's block shows
     * it.
     */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);
    /** The stall's open side, towards the aisle. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The block's place along the stall of {@link StallSize#NORMAL}: 0 the front with the gate, 1 the back. */
    public static final IntegerProperty DEPTH = IntegerProperty.create("depth", 0, 1);
    /** The block's height in the stall of {@link StallSize#NORMAL}: 0 the floor, 1 the roof. */
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 1);
    /** The block's place along the stall of {@link StallSize#BIG}: 0 the front, 2 the back. */
    public static final IntegerProperty BIG_DEPTH = IntegerProperty.create("depth", 0, 2);
    /** The block's height in the stall of {@link StallSize#BIG}: 0 the floor, 2 the roof. */
    public static final IntegerProperty BIG_LEVEL = IntegerProperty.create("level", 0, 2);
    /** The block's place across a wide stall: 0 the stall's own block, 1 the block beside it. */
    public static final IntegerProperty SIDE = IntegerProperty.create("side", 0, 1);
    private static final VoxelShape FLOOR_ONLY = Block.box(0, 0, 0, 16, StallLook.FLOOR, 16);
    /** The floor with the gate, by facing (2D data value) and place across the stall: alone, side 0, side 1. */
    private static final VoxelShape[][] LOWER = new VoxelShape[4][3];
    private static final VoxelShape UPPER = Block.box(0, StallLook.ROOF_BOTTOM, 0, 16, 16, 16);

    static {
        // The gate's box is made facing north (the open side at z 0), then turned clockwise to each facing. Side 0 of a
        // wide stall has its inner end at x 0 and side 1 at x 16: the gate runs on across the seam.
        float[][] ends = {{StallLook.WALL, 16 - StallLook.WALL}, {0, 16 - StallLook.WALL}, {StallLook.WALL, 16}};
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int turns = (facing.get2DDataValue() + 2) % 4;
            for (int place = 0; place < 3; place++) {
                LOWER[facing.get2DDataValue()][place] = Shapes.or(FLOOR_ONLY, turned(ends[place][0], StallLook.FLOOR, 0,
                        ends[place][1], StallLook.GATE_TOP, StallLook.GATE_RAIL_DEPTH, turns));
            }
        }
    }

    /** The box turned {@code turns} quarter turns clockwise about the block's middle, seen from above. */
    private static VoxelShape turned(float x0, float y0, float z0, float x1, float y1, float z1, int turns) {
        float ax = x0;
        float az = z0;
        float bx = x1;
        float bz = z1;
        for (int i = 0; i < turns; i++) {
            float nx0 = 16 - bz;
            float nx1 = 16 - az;
            float nz0 = ax;
            float nz1 = bx;
            ax = nx0;
            bx = nx1;
            az = nz0;
            bz = nz1;
        }
        return Block.box(ax, y0, az, bx, y1, bz);
    }

    public StallBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(LAMP, PlotLamp.OFF).setValue(FACING, Direction.NORTH)
                .setValue(depthProperty(), 0).setValue(levelProperty(), 0);
        IntegerProperty side = sideProperty();
        registerDefaultState(side == null ? state : state.setValue(side, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAMP, FACING, depthProperty(), levelProperty());
        IntegerProperty side = sideProperty();
        if (side != null) {
            builder.add(side);
        }
    }

    /** The property holding a block's place across a wide stall, null for a stall one block wide. */
    protected @Nullable IntegerProperty sideProperty() {
        return null;
    }

    /** The place of {@code state}'s block across its stall: 0 the stall's own column. */
    public static int side(BlockState state) {
        IntegerProperty side = ((StallBlock) state.getBlock()).sideProperty();
        return side == null ? 0 : state.getValue(side);
    }

    /** The size of this stall. */
    public StallSize size() {
        return StallSize.NORMAL;
    }

    /** The property holding a block's place along the stall; a method, as the state is defined while constructing. */
    protected IntegerProperty depthProperty() {
        return DEPTH;
    }

    /** The property holding a block's height in the stall. */
    protected IntegerProperty levelProperty() {
        return LEVEL;
    }

    /** The place of {@code state}'s block along its stall: 0 the front, with the gate. */
    public static int depth(BlockState state) {
        return state.getValue(((StallBlock) state.getBlock()).depthProperty());
    }

    /** The height of {@code state}'s block in its stall: 0 the floor. */
    public static int level(BlockState state) {
        return state.getValue(((StallBlock) state.getBlock()).levelProperty());
    }

    /** The size of the stall {@code state}'s block belongs to. */
    public static StallSize sizeOf(BlockState state) {
        return ((StallBlock) state.getBlock()).size();
    }

    /** Whether {@code state} is a block at the stall's floor. */
    public static boolean isLower(BlockState state) {
        return level(state) == 0;
    }

    /** Whether {@code state} is a block of the stall's front, the aisle side. */
    public static boolean isFront(BlockState state) {
        return depth(state) == 0;
    }

    /** Whether {@code state} is the stall's front block at the floor, the one with the block entity. */
    public static boolean holdsEntity(BlockState state) {
        return isLower(state) && isFront(state) && side(state) == 0;
    }

    /** The direction from a stall's own column to the one beside it, for a stall facing {@code facing}. */
    public static Direction sideStep(Direction facing) {
        return facing.getCounterClockWise();
    }

    /**
     * The stall's position (its front block at the floor) for a block of a stall at {@code pos}: the blocks below and
     * towards the aisle from it.
     */
    public static BlockPos stallPos(BlockState state, BlockPos pos) {
        if (!(state.getBlock() instanceof StallBlock)) {
            return pos;
        }
        Direction facing = state.getValue(FACING);
        return pos.relative(facing, depth(state)).relative(sideStep(facing).getOpposite(), side(state))
                .below(level(state));
    }

    @Override
    public BlockPos plotPosOf(BlockState state, BlockPos pos) {
        return stallPos(state, pos);
    }

    /**
     * The position of the block at {@code depth}, {@code level} and {@code side} of the stall whose floor front block
     * is {@code pos}.
     */
    private static BlockPos partPos(BlockPos pos, Direction facing, int depth, int level, int side) {
        return pos.relative(facing.getOpposite(), depth).relative(sideStep(facing), side).above(level);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        Direction facing = context.getHorizontalDirection().getOpposite();
        StallSize size = size();
        if (pos.getY() + size.height() > level.getMaxBuildHeight()) {
            return null;
        }
        for (int side = 0; side < size.width(); side++) {
            for (int depth = 0; depth < size.length(); depth++) {
                for (int up = 0; up < size.height(); up++) {
                    if (!level.getBlockState(partPos(pos, facing, depth, up, side)).canBeReplaced(context)) {
                        return null;
                    }
                }
            }
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /** Places the other blocks of the stall, as a door places its upper half. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        placeRest(level, pos, state);
    }

    /**
     * Sets every block of the stall but the front one at the floor, whose state {@code stall} stands at {@code pos}.
     */
    @VisibleForTesting
    public static void placeRest(Level level, BlockPos pos, BlockState stall) {
        StallBlock block = (StallBlock) stall.getBlock();
        BlockState plain = stall.setValue(LAMP, PlotLamp.OFF);
        Direction facing = stall.getValue(FACING);
        IntegerProperty sideProperty = block.sideProperty();
        for (int side = 0; side < block.size().width(); side++) {
            for (int depth = 0; depth < block.size().length(); depth++) {
                for (int up = 0; up < block.size().height(); up++) {
                    if (depth > 0 || up > 0 || side > 0) {
                        BlockState part = plain.setValue(block.depthProperty(), depth).setValue(block.levelProperty(),
                                up);
                        level.setBlock(partPos(pos, facing, depth, up, side),
                                sideProperty == null ? part : part.setValue(sideProperty, side), Block.UPDATE_ALL);
                    }
                }
            }
        }
    }

    /**
     * Whether the neighbour of {@code state}'s block in {@code direction} is the block it needs there: the block next
     * towards the front, the next towards the back, above, below or across (of the same stall), as far as the stall
     * goes that way. A direction the stall does not continue in needs nothing.
     */
    private boolean partnered(BlockState state, Direction direction, BlockState neighbour) {
        Direction facing = state.getValue(FACING);
        int depth = depth(state);
        int level = level(state);
        StallSize size = size();
        int side = side(state);
        int wantDepth = depth;
        int wantLevel = level;
        int wantSide = side;
        if (direction == sideStep(facing)) {
            if (side == size.width() - 1) {
                return true;
            }
            wantSide = side + 1;
        } else if (direction == sideStep(facing).getOpposite()) {
            if (side == 0) {
                return true;
            }
            wantSide = side - 1;
        } else if (direction == facing) {
            if (depth == 0) {
                return true;
            }
            wantDepth = depth - 1;
        } else if (direction == facing.getOpposite()) {
            if (depth == size.length() - 1) {
                return true;
            }
            wantDepth = depth + 1;
        } else if (direction == Direction.UP) {
            if (level == size.height() - 1) {
                return true;
            }
            wantLevel = level + 1;
        } else if (direction == Direction.DOWN) {
            if (level == 0) {
                return true;
            }
            wantLevel = level - 1;
        } else {
            return true;
        }
        return neighbour.is(this) && neighbour.getValue(FACING) == facing && depth(neighbour) == wantDepth
                && level(neighbour) == wantLevel && side(neighbour) == wantSide;
    }

    /** A block whose partner is gone turns to air, as a door's half does. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return partnered(state, direction, neighbour) ? state : Blocks.AIR.defaultBlockState();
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
     * The floor and the gate (turned to the stall's facing) stop a player at the floor, the roof panel at the top; the
     * animal's room stays open.
     */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        if (isLower(state)) {
            if (!isFront(state)) {
                return FLOOR_ONLY;
            }
            int place = size().width() == 1 ? 0 : 1 + side(state);
            return LOWER[state.getValue(FACING).get2DDataValue()][place];
        }
        return level(state) == size().height() - 1 ? UPPER : Shapes.empty();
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
        String refusal = StallBlockEntity.refusal(stack, size());
        if (refusal != null) {
            player.displayClientMessage(Component.translatable(refusal), true);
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
        for (Direction direction : Direction.values()) {
            if (!partnered(state, direction, level.getBlockState(pos.relative(direction)))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                return;
            }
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
