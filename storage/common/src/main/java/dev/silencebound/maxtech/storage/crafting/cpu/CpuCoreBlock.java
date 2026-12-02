package dev.silencebound.maxtech.storage.crafting.cpu;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A crafting CPU core of one tier (M7 C3, C4): a storage device whose block entity runs jobs, and the designated core
 * of a {@link CpuCluster#TYPE} multiblock. It calls Lib's multiblock hooks, which find its parts, tell other cores it
 * touches of the conflict and keep its connections in its block state (B09 item 28). A right click opens the progress
 * view of its job ({@link CpuMenu}). No ticker; Lib's block ticks are one-off.
 */
public final class CpuCoreBlock extends StorageDeviceBlock {
    private final CpuTier tier;

    public CpuCoreBlock(CpuTier tier, Properties properties) {
        super(properties);
        this.tier = tier;
        registerDefaultState(MultiblockConnections.withMask(stateDefinition.any(), 0));
    }

    public CpuTier tier() {
        return tier;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(properties -> new CpuCoreBlock(tier, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MultiblockConnections.properties());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CpuCoreBlockEntity(pos, state);
    }

    /**
     * Opens the progress view of the core's job ({@link CpuMenu}), or says why not; both sides report success so the
     * client swings the arm.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof CpuCoreBlockEntity core) {
            CpuMenu.use(serverPlayer, core, getName());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this)) {
            Multiblocks.onPlace(CpuCluster.TYPE, level, pos);
        }
    }

    /**
     * Lib's one-off block ticks, and the one a load schedules ({@link CpuCoreBlockEntity#onLoad}): a loaded core that
     * Lib does not know yet (the cluster is not saved) joins once as if placed now, which finds its parts.
     */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof CpuCoreBlockEntity core && core.takeJoin()) {
            Multiblocks.onPlace(CpuCluster.TYPE, level, pos);
            core.joined();
        }
        Multiblocks.tick(CpuCluster.TYPE, level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        Multiblocks.onRemove(CpuCluster.TYPE, level, pos);
    }
}
