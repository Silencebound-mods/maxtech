package dev.silencebound.maxtech.storage.neoforge.compat.create;

import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** The stock link's block entity: its {@link StockLinkView} on the block's own network node. Never ticks. */
public final class StockLinkBlockEntity extends StorageDeviceBlockEntity {
    private final StockLinkView view;

    public StockLinkBlockEntity(BlockPos pos, BlockState state) {
        super(StockLinkContent.BLOCK_ENTITY.get(), pos, state);
        view = new StockLinkView(deviceLink(), this::getLevel, this::isRemoved);
    }

    @Override
    public Role role() {
        return Role.OTHER;
    }

    /** The network as one inventory; Create's packager reaches it through {@link CreateCompat}. */
    public StockLinkView view() {
        return view;
    }
}
