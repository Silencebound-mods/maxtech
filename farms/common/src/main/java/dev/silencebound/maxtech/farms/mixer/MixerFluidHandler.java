package dev.silencebound.maxtech.farms.mixer;

import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * The mixer's two tanks as one fluid handler for pipes and buckets: index 0 takes water and never gives, index 1 gives
 * medium and never takes. Every call goes through Lib's tank handlers, so each move is one transaction against the real
 * tank.
 */
// PLATFORM-LEAK: NeoForge's fluid handler is what pipes, buckets and canisters talk to.
public final class MixerFluidHandler implements ResourceHandler<FluidResource> {
    private final ResourceHandler<FluidResource> water;
    private final ResourceHandler<FluidResource> medium;

    /** {@code water} and {@code medium} are Lib's handlers of the two tanks. */
    public MixerFluidHandler(ResourceHandler<FluidResource> water, ResourceHandler<FluidResource> medium) {
        this.water = water;
        this.medium = medium;
    }

    @Override
    public int size() {
        return 2;
    }

    private ResourceHandler<FluidResource> of(int index) {
        if (index < 0 || index > 1) {
            throw new IndexOutOfBoundsException("Mixer tank " + index);
        }
        return index == 0 ? water : medium;
    }

    @Override
    public FluidResource getResource(int index) {
        return of(index).getResource(0);
    }

    @Override
    public long getAmountAsLong(int index) {
        return of(index).getAmountAsLong(0);
    }

    @Override
    public long getCapacityAsLong(int index, FluidResource resource) {
        return of(index).getCapacityAsLong(0, resource);
    }

    @Override
    public boolean isValid(int index, FluidResource resource) {
        return index == 0 && water.isValid(0, resource);
    }

    @Override
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        return index == 0 ? water.insert(0, resource, amount, transaction) : 0;
    }

    @Override
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        return index == 1 ? medium.extract(0, resource, amount, transaction) : 0;
    }
}
