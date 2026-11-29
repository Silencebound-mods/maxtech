package dev.silencebound.maxtech.storage.display;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The full-block display: a whole cube with its screen on the face towards {@code FACING}, the same screen, settings,
 * sources and styles as the {@link DisplayPanelBlock panel} it extends. It merges into walls only with other full-block
 * displays, and links to cables on its five sides other than the screen's.
 */
public final class DisplayFullBlock extends DisplayPanelBlock {
    public static final MapCodec<DisplayFullBlock> FULL_CODEC = simpleCodec(DisplayFullBlock::new);

    public DisplayFullBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFull() {
        return true;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return FULL_CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }
}
