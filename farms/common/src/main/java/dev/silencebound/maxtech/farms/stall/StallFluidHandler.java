package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * A stall row's two output tanks as one fluid handler for pipes and buckets: both give their fluid, neither takes any.
 * Every call goes through Lib's tank handlers, so each move is one transaction against the real tank.
 */
// PLATFORM-LEAK: NeoForge's fluid handler is what pipes, buckets and canisters talk to.
final class StallFluidHandler implements ResourceHandler<FluidResource> {
    private final ResourceHandler<FluidResource> first;
    private final ResourceHandler<FluidResource> second;

    /** {@code first} and {@code second} are Lib's handlers of the two tanks. */
    StallFluidHandler(ResourceHandler<FluidResource> first, ResourceHandler<FluidResource> second) {
        this.first = first;
        this.second = second;
    }

    @Override
    public int size() {
        return 2;
    }

    private ResourceHandler<FluidResource> of(int index) {
        if (index < 0 || index > 1) {
            throw new IndexOutOfBoundsException("Stall row tank " + index);
        }
        return index == 0 ? first : second;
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
        return false;
    }

    @Override
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        return 0;
    }

    @Override
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        return of(index).extract(0, resource, amount, transaction);
    }
}
