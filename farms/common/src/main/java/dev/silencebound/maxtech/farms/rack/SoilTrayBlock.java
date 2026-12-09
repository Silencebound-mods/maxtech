package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The soil tray ({@link SoilTrayBlockEntity}): one plot of a soil rack. Registers no ticker. A crop or sapling specimen
 * in hand goes in as the plot's own, sneaking with an empty hand takes it out, and an empty hand opens the rack's
 * screen on this plot (A4), or shows the plot's status in the action bar while it is in no formed rack. Drops itself
 * with its specimen, creative breaking included.
 */
public final class SoilTrayBlock extends Block implements EntityBlock {
    /** Lang key of the action bar line for a specimen that is not a crop or sapling. */
    public static final String REFUSED_KEY = "message.maxtech_farms.soil_tray.refused";
    private static final MapCodec<SoilTrayBlock> CODEC = simpleCodec(SoilTrayBlock::new);
    private static final VoxelShape TRAY = RackBoxes.TRAY.shape();
    /** The lamp, set from the plot's status ({@link SoilTrayBlockEntity#refreshLook}). */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);
    /** Whether a rack part (tray, post or controller) stands on that side: the rim opens there. */
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;

    /** Whether the frame's corner upright stands above the tray (a post above, an open side at that corner). */
    public static final BooleanProperty NORTH_WEST = RackPostBlock.NORTH_WEST;
    public static final BooleanProperty NORTH_EAST = RackPostBlock.NORTH_EAST;
    public static final BooleanProperty SOUTH_EAST = RackPostBlock.SOUTH_EAST;
    public static final BooleanProperty SOUTH_WEST = RackPostBlock.SOUTH_WEST;
    private static final VoxelShape UPRIGHT_NW = Block.box(0, 6, 0, 2, 16, 2);
    private static final VoxelShape UPRIGHT_NE = Block.box(14, 6, 0, 16, 16, 2);
    private static final VoxelShape UPRIGHT_SE = Block.box(14, 6, 14, 16, 16, 16);
    private static final VoxelShape UPRIGHT_SW = Block.box(0, 6, 14, 2, 16, 16);

    public SoilTrayBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAMP, PlotLamp.OFF).setValue(NORTH, false)
                .setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false).setValue(NORTH_WEST, false)
                .setValue(NORTH_EAST, false).setValue(SOUTH_EAST, false).setValue(SOUTH_WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAMP, NORTH, EAST, SOUTH, WEST, NORTH_WEST, NORTH_EAST, SOUTH_EAST, SOUTH_WEST);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return direction == Direction.DOWN ? state : joined(state, level, pos);
    }

    private static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        int corners = RackParts.corners(level, pos, Direction.UP);
        return state.setValue(NORTH_WEST, (corners & RackParts.NORTH_WEST) != 0)
                .setValue(NORTH_EAST, (corners & RackParts.NORTH_EAST) != 0)
                .setValue(SOUTH_EAST, (corners & RackParts.SOUTH_EAST) != 0)
                .setValue(SOUTH_WEST, (corners & RackParts.SOUTH_WEST) != 0)
                .setValue(NORTH, RackParts.rackAt(level, pos, Direction.NORTH))
                .setValue(EAST, RackParts.rackAt(level, pos, Direction.EAST))
                .setValue(SOUTH, RackParts.rackAt(level, pos, Direction.SOUTH))
                .setValue(WEST, RackParts.rackAt(level, pos, Direction.WEST));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public SoilTrayBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SoilTrayBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = TRAY;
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

    /** Only the tray stops a player; the frame's uprights above it are to look at. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
            CollisionContext context) {
        return TRAY;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray)) {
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
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !tray.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, tray.take());
            return InteractionResult.SUCCESS;
        }
        SoilRacks.open(level, pos, hit.getDirection(), player);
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

    /** The loot table's tray, carrying its specimen. */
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

    /** A creative player gets no drops, so a tray that holds a specimen drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray && !tray.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    tray.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
