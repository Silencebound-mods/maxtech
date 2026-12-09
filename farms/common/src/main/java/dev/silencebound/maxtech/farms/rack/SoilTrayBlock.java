package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import org.jetbrains.annotations.VisibleForTesting;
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
 * with its specimen, creative breaking included. The tray carries its own frame (owner 2026-12-09): its look draws the
 * frame up to a layer two blocks above it and over the aisles beside it ({@link RackParts}), all in its block model.
 */
public final class SoilTrayBlock extends Block implements EntityBlock {
    /** Lang key of the action bar line for a specimen that is not a crop or sapling. */
    public static final String REFUSED_KEY = "message.maxtech_farms.soil_tray.refused";
    private static final MapCodec<SoilTrayBlock> CODEC = simpleCodec(SoilTrayBlock::new);
    private static final VoxelShape TRAY = RackBoxes.TRAY.shape();
    /** The lamp, set from the plot's status ({@link SoilTrayBlockEntity#refreshLook}). */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);
    /** The tray's look on each horizontal side ({@link TraySide}), from its neighbours. */
    public static final EnumProperty<TraySide> NORTH = EnumProperty.create("north", TraySide.class);
    public static final EnumProperty<TraySide> EAST = EnumProperty.create("east", TraySide.class);
    public static final EnumProperty<TraySide> SOUTH = EnumProperty.create("south", TraySide.class);
    public static final EnumProperty<TraySide> WEST = EnumProperty.create("west", TraySide.class);
    /**
     * Whether the tray carries a layer (a rack part two blocks above it): then it stands the frame's corner uprights up
     * to that layer where a corner has a rim on one side, and the grow light under the layer.
     */
    public static final BooleanProperty UP = BlockStateProperties.UP;
    private static final VoxelShape UPRIGHT_NW = Block.box(0, 6, 0, 2, 16, 2);
    private static final VoxelShape UPRIGHT_NE = Block.box(14, 6, 0, 16, 16, 2);
    private static final VoxelShape UPRIGHT_SE = Block.box(14, 6, 14, 16, 16, 16);
    private static final VoxelShape UPRIGHT_SW = Block.box(0, 6, 14, 2, 16, 16);

    public SoilTrayBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAMP, PlotLamp.OFF).setValue(NORTH, TraySide.OPEN)
                .setValue(EAST, TraySide.OPEN).setValue(SOUTH, TraySide.OPEN).setValue(WEST, TraySide.OPEN)
                .setValue(UP, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAMP, NORTH, EAST, SOUTH, WEST, UP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        // The server's state reaches the clients; a client has no server config, so it keeps what it was sent.
        return level.isClientSide() ? state : joined(state, level, pos);
    }

    /** {@code state} with its sides and layer read from the neighbours ({@link RackParts}). */
    static BlockState joined(BlockState state, LevelAccessor level, BlockPos pos) {
        return joined(state, level, pos, FarmsServerConfig.cropsMaxAisleWidth());
    }

    /** {@link #joined(BlockState, LevelAccessor, BlockPos)} for an aisle of at most {@code aisle} cells. */
    @VisibleForTesting
    public static BlockState joined(BlockState state, LevelAccessor level, BlockPos pos, int aisle) {
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        boolean above = RackParts.layerAbove(level, pos, scratch);
        return state.setValue(UP, above)
                .setValue(NORTH, RackParts.side(level, pos, Direction.NORTH, above, aisle, scratch))
                .setValue(EAST, RackParts.side(level, pos, Direction.EAST, above, aisle, scratch))
                .setValue(SOUTH, RackParts.side(level, pos, Direction.SOUTH, above, aisle, scratch))
                .setValue(WEST, RackParts.side(level, pos, Direction.WEST, above, aisle, scratch));
    }

    /** Whether the corner upright between {@code a} and {@code b} stands in {@code state}. */
    public static boolean upright(BlockState state, EnumProperty<TraySide> a, EnumProperty<TraySide> b) {
        return state.getValue(UP) && (state.getValue(a).rim() || state.getValue(b).rim());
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
        if (upright(state, NORTH, WEST)) {
            shape = Shapes.or(shape, UPRIGHT_NW);
        }
        if (upright(state, NORTH, EAST)) {
            shape = Shapes.or(shape, UPRIGHT_NE);
        }
        if (upright(state, SOUTH, EAST)) {
            shape = Shapes.or(shape, UPRIGHT_SE);
        }
        if (upright(state, SOUTH, WEST)) {
            shape = Shapes.or(shape, UPRIGHT_SW);
        }
        return shape;
    }

    /**
     * Only the tray stops a player; the frame's uprights are to look at. The outline holds the uprights' foot in the
     * tray's own block, so using the frame there opens this plot (A4); the rest of the frame stands in the plant's room
     * and the aisles, which are air.
     */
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
