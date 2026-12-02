package dev.silencebound.maxtech.storage.crafting.cpu;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A crafting CPU storage, lane, cache or co-processor block (M7 C3): a plain block with no block entity, a member of
 * {@link CpuCluster#TYPE}. It calls Lib's multiblock hooks, which join or leave its core's cluster and keep its
 * connections in its block state for the connected-texture model (B09 item 28). No ticker; Lib's block ticks are
 * one-off.
 */
public final class CpuPartBlock extends Block {
    private final CpuPart part;

    public CpuPartBlock(CpuPart part, Properties properties) {
        super(properties);
        this.part = part;
        registerDefaultState(MultiblockConnections.withMask(stateDefinition.any(), 0));
    }

    public CpuPart part() {
        return part;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(properties -> new CpuPartBlock(part, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MultiblockConnections.properties());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this)) {
            Multiblocks.onPlace(CpuCluster.TYPE, level, pos);
            // A part swapped for one of another kind stays a member without an event of Lib's: count again.
            Multiblocks.find(CpuCluster.TYPE, level, pos).ifPresent(cluster -> cluster.state().changed());
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        Multiblocks.onRemove(CpuCluster.TYPE, level, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Multiblocks.tick(CpuCluster.TYPE, level, pos);
    }
}
