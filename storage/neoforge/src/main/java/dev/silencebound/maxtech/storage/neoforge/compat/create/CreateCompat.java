package dev.silencebound.maxtech.storage.neoforge.compat.create;

import com.simibubi.create.api.packager.InventoryIdentifier;
import com.simibubi.create.api.packager.unpacking.UnpackingHandler;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.storage.network.NetworkState;
import net.createmod.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jspecify.annotations.Nullable;

/**
 * Connects the stock link to Create; call {@link #install} only with Create loaded. A Create packager reads the block
 * it faces through the item handler capability, and a Create stock link on the packager puts that inventory on a
 * logistics network, so the stock link gives its {@link StockLinkView} on a side only to a packager facing it there.
 * Hoppers, funnels and Storage's own ports and buses get nothing, so they cannot drain the whole network or loop it
 * into itself; ports are the way in for those. An {@link InventoryIdentifier} makes every stock link of one network the
 * same inventory, so two packagers on one network are counted once in a Stock Keeper's summary, and an
 * {@link UnpackingHandler} unpacks arriving packages into the network all or nothing.
 */
public final class CreateCompat {
    private CreateCompat() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(EventPriority.HIGH, CreateCompat::register);
    }

    /** Runs once on the main thread after the registries froze, so the block exists and Create's registry is safe. */
    private static void register(RegisterCapabilitiesEvent event) {
        InventoryIdentifier.REGISTRY.register(StockLinkContent.STOCK_LINK.get(), CreateCompat::identify);
        UnpackingHandler.REGISTRY.register(StockLinkContent.STOCK_LINK.get(), CreateCompat::unpack);
        event.registerBlockEntity(Capabilities.Item.BLOCK, StockLinkContent.BLOCK_ENTITY.get(),
                (entity, side) -> side != null && entity.getLevel() != null
                        && packagerFacing(entity.getLevel(), entity.getBlockPos(), side) ? entity.view() : null);
    }

    /**
     * Whether a Create packager (or repackager) sits on {@code side} of {@code pos} and faces it: a packager reads the
     * block behind its front, the one opposite its {@code FACING}, through that block's face toward the packager.
     */
    static boolean packagerFacing(Level level, BlockPos pos, Direction side) {
        BlockPos neighbour = pos.relative(side);
        if (!level.isLoaded(neighbour)) {
            return false;
        }
        BlockState state = level.getBlockState(neighbour);
        return state.getBlock() instanceof PackagerBlock && state.hasProperty(BlockStateProperties.FACING)
                && state.getValue(BlockStateProperties.FACING) == side;
    }

    /**
     * Unpacks a package arriving at the packager into the network, all or nothing in one transaction. Create's default
     * handler inserts without checking what went in, which would void what the network refuses.
     */
    private static boolean unpack(Level level, BlockPos pos, BlockState state, Direction side, List<ItemStack> items,
            @Nullable PackageOrderWithCrafts order, boolean simulate) {
        if (!(level.getBlockEntity(pos) instanceof StockLinkBlockEntity link) || !packagerFacing(level, pos, side)) {
            return false;
        }
        StockLinkView view = link.view();
        try (Transaction transaction = Transaction.openRoot()) {
            for (ItemStack stack : items) {
                if (!stack.isEmpty() && !insertAll(view, ItemResource.of(stack), stack.getCount(), transaction)) {
                    return false;
                }
            }
            if (!simulate) {
                transaction.commit();
            }
            return true;
        }
    }

    /** Inserts {@code amount} in as many operations as it takes; false when the network stops taking any. */
    private static boolean insertAll(StockLinkView view, ItemResource resource, int amount,
            TransactionContext transaction) {
        int left = amount;
        while (left > 0) {
            int moved = view.insert(resource, left, transaction);
            if (moved <= 0) {
                return false;
            }
            left -= moved;
        }
        return true;
    }

    private static @Nullable InventoryIdentifier identify(Level level, BlockState state, BlockFace face) {
        if (level.getBlockEntity(face.getPos()) instanceof StockLinkBlockEntity link) {
            NetworkState network = link.network();
            if (network != null) {
                return new SameNetwork(level, network);
            }
        }
        return null;
    }

    /** Every stock link of one network; equal by network, so Create's summary counts the network once. */
    private static final class SameNetwork implements InventoryIdentifier {
        private final Level level;
        private final NetworkState network;

        SameNetwork(Level level, NetworkState network) {
            this.level = level;
            this.network = network;
        }

        @Override
        public boolean contains(BlockFace face) {
            BlockPos pos = face.getPos();
            return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof StockLinkBlockEntity link
                    && link.network() == network;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof SameNetwork same && same.network == network;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(network);
        }
    }
}
