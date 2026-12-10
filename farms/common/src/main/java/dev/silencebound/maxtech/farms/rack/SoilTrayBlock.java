package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.VisibleForTesting;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The soil tray ({@link SoilTrayBlockEntity}): one plot of a soil rack, a shelf unit two blocks tall (owner
 * 2026-12-09). Placing it places both halves, like a door, and fails while the block above is taken; the lower half
 * ({@link DoubleBlockHalf#LOWER}) is the tray with the plot's block entity and soil, the upper half its frame: corner
 * legs, the grow light and the top shelf, with the plant growing up into it. The next unit stacks on the shelf.
 * Breaking either half breaks both and drops one tray carrying its specimen; a creative player's break drops nothing.
 * Registers no ticker. A crop or sapling specimen in hand goes in as the plot's own, sneaking with an empty hand takes
 * it out, and an empty hand opens the rack's screen on this plot (A4), or shows the plot's status in the action bar
 * while it is in no formed rack; either half does all of that. The whole frame is in the block models
 * ({@link RackParts}).
 */
public final class SoilTrayBlock extends Block implements EntityBlock, RackPlotBlock {
    /** Lang key of the action bar line for a specimen that is not a crop or sapling. */
    public static final String REFUSED_KEY = "message.maxtech_farms.soil_tray.refused";
    private static final MapCodec<SoilTrayBlock> CODEC = simpleCodec(SoilTrayBlock::new);
    /** Which half of the unit: the tray below, the frame above. */
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** The lamp, set from the plot's status ({@link SoilTrayBlockEntity#refreshLook}); the upper half keeps it off. */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);
    /**
     * The look on each horizontal side ({@link TraySide}), from the neighbours at the half's own height: the tray opens
     * its rim towards a rack part beside it; the frame also draws a beam over an aisle at its top.
     */
    public static final EnumProperty<TraySide> NORTH = EnumProperty.create("north", TraySide.class);
    public static final EnumProperty<TraySide> EAST = EnumProperty.create("east", TraySide.class);
    public static final EnumProperty<TraySide> SOUTH = EnumProperty.create("south", TraySide.class);
    public static final EnumProperty<TraySide> WEST = EnumProperty.create("west", TraySide.class);
    private static final VoxelShape TRAY = RackBoxes.TRAY.shape();
    private static final VoxelShape SHELF = RackBoxes.SHELF.shape();
    private static final VoxelShape[] FOOT = legs(RackBoxes.TRAY.y1(), 16);
    private static final VoxelShape[] LEG = legs(0, RackBoxes.SHELF.y0());

    private final Map<BlockState, VoxelShape> collisions;

    public SoilTrayBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(LAMP, PlotLamp.OFF)
                .setValue(NORTH, TraySide.OPEN).setValue(EAST, TraySide.OPEN).setValue(SOUTH, TraySide.OPEN)
                .setValue(WEST, TraySide.OPEN));
        collisions = getShapeForEachState(SoilTrayBlock::collision);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, LAMP, NORTH, EAST, SOUTH, WEST);
    }

    /** The four corner legs (north-west, north-east, south-east, south-west), 2x2 pixels, from y0 to y1. */
    private static VoxelShape[] legs(double y0, double y1) {
        return new VoxelShape[]{Block.box(0, y0, 0, 2, y1, 2), Block.box(14, y0, 0, 16, y1, 2),
                Block.box(14, y0, 14, 16, y1, 16), Block.box(0, y0, 14, 2, y1, 16)};
    }

    private static VoxelShape collision(BlockState state) {
        boolean lower = isLower(state);
        VoxelShape shape = lower ? TRAY : SHELF;
        VoxelShape[] legs = lower ? FOOT : LEG;
        for (int corner = 0; corner < 4; corner++) {
            if (leg(state, corner)) {
                shape = Shapes.or(shape, legs[corner]);
            }
        }
        return shape;
    }

    /** Whether {@code state} is a unit's lower half, the tray with the plot. */
    public static boolean isLower(BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    /**
     * The plot's position for a block of a unit at {@code pos}: the tray itself, or the tray below the frame. For any
     * other block {@code pos} itself.
     */
    public static BlockPos plotPos(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof SoilTrayBlock && !isLower(state) ? pos.below() : pos;
    }

    @Override
    public BlockPos plotPosOf(BlockState state, BlockPos pos) {
        return plotPos(state, pos);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return joined(defaultBlockState(), level, pos);
    }

    /** Places the frame on the tray, as a door places its upper half. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        placeFrame(level, pos, state);
    }

    /** Sets the frame of the tray {@code tray} at {@code pos} on the block above it. */
    @VisibleForTesting
    public static void placeFrame(Level level, BlockPos pos, BlockState tray) {
        BlockPos above = pos.above();
        level.setBlock(above,
                joined(tray.setValue(HALF, DoubleBlockHalf.UPPER).setValue(LAMP, PlotLamp.OFF), level, above),
                Block.UPDATE_ALL);
    }

    /**
     * A half whose other half is gone turns to air, as a door's does (its drops then come from the tray's block entity,
     * or none for the frame); otherwise the look follows the neighbours.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        boolean lower = isLower(state);
        if (direction == (lower ? Direction.UP : Direction.DOWN)) {
            return neighbour.is(this) && isLower(neighbour) != lower ? state : Blocks.AIR.defaultBlockState();
        }
        // The server's state reaches the clients; a client has no server config, so it keeps what it was sent.
        return level.isClientSide() || direction.getAxis().isVertical() ? state : joined(state, level, pos);
    }

    /** {@code state} with its sides read from the neighbours ({@link RackParts}). */
    static BlockState joined(BlockState state, LevelAccessor level, BlockPos pos) {
        return joined(state, level, pos, FarmsServerConfig.cropsMaxAisleWidth());
    }

    /** {@link #joined(BlockState, LevelAccessor, BlockPos)} for an aisle of at most {@code aisle} cells. */
    @VisibleForTesting
    public static BlockState joined(BlockState state, LevelAccessor level, BlockPos pos, int aisle) {
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        // Only the frame bridges an aisle, at its top.
        int reach = isLower(state) ? 0 : aisle;
        return state.setValue(NORTH, RackParts.side(level, pos, Direction.NORTH, reach, scratch))
                .setValue(EAST, RackParts.side(level, pos, Direction.EAST, reach, scratch))
                .setValue(SOUTH, RackParts.side(level, pos, Direction.SOUTH, reach, scratch))
                .setValue(WEST, RackParts.side(level, pos, Direction.WEST, reach, scratch));
    }

    /**
     * Whether the leg at {@code corner} (0 north-west, 1 north-east, 2 south-east, 3 south-west) stands in
     * {@code state}: at a corner with a rim on either of its two sides, so a bed of units keeps its legs round its edge
     * and none in the middle.
     */
    public static boolean leg(BlockState state, int corner) {
        EnumProperty<TraySide> a = corner < 2 ? NORTH : SOUTH;
        EnumProperty<TraySide> b = corner == 0 || corner == 3 ? WEST : EAST;
        return state.getValue(a).rim() || state.getValue(b).rim();
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable SoilTrayBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isLower(state) ? new SoilTrayBlockEntity(pos, state) : null;
    }

    /**
     * Each half's outline is its whole block, so using any part of a unit, its plant included, opens its plot (A4) and
     * the zone tool can sweep across it.
     */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    /**
     * Only the tray, the legs and the shelf stop a player: the plant's room stays open to see, and the beams over the
     * aisles stand in air cells.
     */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        VoxelShape shape = collisions.get(state);
        return shape != null ? shape : collision(state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(plotPos(state, pos)) instanceof SoilTrayBlockEntity tray)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!tray.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!SoilTrayBlockEntity.accepts(stack)) {
            player.displayClientMessage(Component.translatable(REFUSED_KEY), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the plot, in creative too: it is a culture, not a material.
        if (tray.insert(stack)) {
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
        BlockPos plot = plotPos(state, pos);
        if (level.isClientSide() || !(level.getBlockEntity(plot) instanceof SoilTrayBlockEntity tray)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !tray.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, tray.take());
            return InteractionResult.SUCCESS;
        }
        SoilRacks.open(level, plot, hit.getDirection(), player);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            SoilRacks.blockChanged(level, pos);
            // The lower half is placed before its frame, so the partner is checked a tick later; this catches a half
            // set by a command or a structure, which no neighbour update validates.
            if (!level.isClientSide()) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    /** Removes a half whose partner is missing, without drops, as {@link #updateShape} does. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!hasPartner(state, level, pos)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    private boolean hasPartner(BlockState state, BlockGetter level, BlockPos pos) {
        boolean lower = isLower(state);
        BlockState other = level.getBlockState(lower ? pos.above() : pos.below());
        return other.is(this) && isLower(other) != lower;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(this)) {
            SoilRacks.blockChanged(level, pos);
        }
    }

    /** The loot table's tray, carrying its specimen; the loot table gives nothing for the frame. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SoilTrayBlockEntity tray) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    tray.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /**
     * A creative player breaking the frame takes the tray with it without drops, as vanilla's
     * {@code DoublePlantBlock.preventDropFromBottomPart} does for a door; breaking the tray drops nothing already.
     * Otherwise the half left behind turns to air in {@link #updateShape}, and the tray's drops carry its specimen.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild && !isLower(state)) {
            BlockPos below = pos.below();
            BlockState tray = level.getBlockState(below);
            if (tray.is(this) && isLower(tray)) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, below, Block.getId(tray));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
