package dev.silencebound.maxtech.storage.crafting.cpu;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A crafting CPU storage, lane, cache or co-processor block (M7 C3): a plain block with no block entity, a member of
 * {@link CpuCluster#TYPE}. It calls Lib's multiblock hooks, which join or leave its core's cluster and keep its
 * connections in its block state for the connected-texture model (B09 item 28). A right click opens its core's progress
 * view. No ticker; Lib's block ticks are one-off.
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

    /** A block in hand is placed against the part, as building a cluster needs, rather than opening the view. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem
                ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * Opens the progress view of the cluster's core, as a click on the core does ({@link CpuMenu}); a part in no
     * cluster does nothing and passes. The client cannot tell a loose part from a clustered one, so it passes too; the
     * server's success for a clustered part makes the arm swing.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.PASS;
        }
        Multiblock<CpuCluster.State> cluster = Multiblocks.find(CpuCluster.TYPE, server, pos).orElse(null);
        if (cluster == null) {
            return InteractionResult.PASS;
        }
        BlockPos corePos = BlockPos.of(cluster.core());
        if (player instanceof ServerPlayer serverPlayer
                && server.getBlockEntity(corePos) instanceof CpuCoreBlockEntity core) {
            CpuMenu.use(serverPlayer, core, core.getBlockState().getBlock().getName(), pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Multiblocks.tick(CpuCluster.TYPE, level, pos);
    }
}
