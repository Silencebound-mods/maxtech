package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The rack post: the frame of a soil rack ({@link RackScan}), the room above a tray that carries the next layer and
 * bridges aisles. No block entity and no ticker. Its shape is the shelf at the top of the block, so a player walks
 * under a post in an aisle; the posts and shelves of the look come with FM5 item 3b.
 */
public final class RackPostBlock extends Block {
    private static final MapCodec<RackPostBlock> CODEC = simpleCodec(RackPostBlock::new);
    private static final VoxelShape SHELF = Block.box(0, 14, 0, 16, 16, 16);

    public RackPostBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHELF;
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
