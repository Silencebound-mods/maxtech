package dev.silencebound.maxtech.lib.neoforge.platform;

import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.transfer.BridgeLookup;
import dev.silencebound.maxtech.lib.platform.BlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.TransferHelper;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import java.util.Optional;

final class NeoForgeTransferHelper implements TransferHelper {
    private final BlockLookup<ResourceHandler<ItemResource>> items = new NeoForgeBlockLookup<>(Capabilities.Item.BLOCK);
    private final BlockLookup<ResourceHandler<FluidResource>> fluids = new NeoForgeBlockLookup<>(
            Capabilities.Fluid.BLOCK);

    @Override
    public BlockLookup<ResourceHandler<ItemResource>> items() {
        return items;
    }

    @Override
    public BlockLookup<ResourceHandler<FluidResource>> fluids() {
        return fluids;
    }

    @Override
    public <K> Optional<ResourceLookup<K>> kind(ResourceType<K> kind) {
        return ResourceBridges.get(kind).map(BridgeLookup::new);
    }
}
