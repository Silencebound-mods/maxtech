package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * The Gene Bridge's gel tank for pipes, buckets and canisters: it takes nucleotide gel and gives nothing back (owner
 * 2026-12-11, open choice 2a). Every call goes through Lib's tank handler, so each move is one transaction against the
 * real tank.
 */
// PLATFORM-LEAK: NeoForge's fluid handler is what pipes, buckets and canisters talk to.
final class GelTankHandler implements ResourceHandler<FluidResource> {
    private final ResourceHandler<FluidResource> tank;

    /** {@code tank} is Lib's handler of the gel tank, whose filter takes gel only. */
    GelTankHandler(ResourceHandler<FluidResource> tank) {
        this.tank = tank;
    }

    @Override
    public int size() {
        return 1;
    }

    private static void check(int index) {
        if (index != 0) {
            throw new IndexOutOfBoundsException("Gene Bridge tank " + index);
        }
    }

    @Override
    public FluidResource getResource(int index) {
        check(index);
        return tank.getResource(0);
    }

    @Override
    public long getAmountAsLong(int index) {
        check(index);
        return tank.getAmountAsLong(0);
    }

    @Override
    public long getCapacityAsLong(int index, FluidResource resource) {
        check(index);
        return tank.getCapacityAsLong(0, resource);
    }

    @Override
    public boolean isValid(int index, FluidResource resource) {
        check(index);
        return tank.isValid(0, resource);
    }

    @Override
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        check(index);
        return tank.insert(0, resource, amount, transaction);
    }

    @Override
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        check(index);
        return 0;
    }
}
