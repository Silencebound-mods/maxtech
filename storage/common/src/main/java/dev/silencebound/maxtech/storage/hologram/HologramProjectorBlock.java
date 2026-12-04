package dev.silencebound.maxtech.storage.hologram;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A hologram projector: projects a floating see-through panel showing what a display shows, above itself and facing the
 * way its front faces ({@link #FACING}, towards the player who placed it). Basic and advanced projectors differ only in
 * the largest panel they project ({@link #maxSize}); same-facing projectors side by side or stacked merge into one
 * screen ({@link ProjectorGroups}). Right-click opens the projection settings for players who may configure it. No
 * ticker.
 */
public final class HologramProjectorBlock extends StorageDeviceBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final int maxSize;

    public HologramProjectorBlock(Properties properties, int maxSize) {
        super(properties);
        this.maxSize = maxSize;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    /** The largest panel side, in blocks, one projector of this block projects on its own. */
    public int maxSize() {
        return maxSize;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(properties -> new HologramProjectorBlock(properties, maxSize));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HologramProjectorBlockEntity(pos, state);
    }

    /** The block entity does not exist yet here, so the group re-forms on the next block tick. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !oldState.is(this)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        ProjectorGroups.reform(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            ProjectorGroups.removed(serverLevel, pos, state.getValue(FACING));
        }
    }

    /** Opens the projection settings of the projector's group for players who may configure it. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof HologramProjectorBlockEntity projector) {
            HologramProjectorBlockEntity lead = projector.leadEntity();
            if (NetworkAccess.canConfigure(player, lead)) {
                ProjectorMenu.open(serverPlayer, lead, getName());
            }
        }
        return InteractionResult.SUCCESS;
    }
}
