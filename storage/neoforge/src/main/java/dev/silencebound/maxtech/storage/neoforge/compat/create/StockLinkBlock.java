package dev.silencebound.maxtech.storage.neoforge.compat.create;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The stock link: a storage device that links on every side and shows its network to a Create packager placed against
 * it. No screen, no facing, no ticker.
 */
public final class StockLinkBlock extends StorageDeviceBlock {
    public static final MapCodec<StockLinkBlock> CODEC = simpleCodec(StockLinkBlock::new);

    public StockLinkBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StockLinkBlockEntity(pos, state);
    }
}
