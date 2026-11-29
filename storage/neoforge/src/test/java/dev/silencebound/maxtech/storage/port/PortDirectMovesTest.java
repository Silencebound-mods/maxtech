package dev.silencebound.maxtech.storage.port;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirect;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.OperationMoves;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * {@link PortDirectMoves}' multi-slot moves out of a 1.21.1 handler without transactions, over a fake network and
 * handler (inside FML for the registries): the sum of both sides stays the same whatever the handler says or a later
 * slot does.
 */
class PortDirectMovesTest {
    private static final ItemResource STONE = ItemResource.of(Items.STONE);
    private static final ItemResource DIRT = ItemResource.of(Items.DIRT);

    private static long pull(Inventory handler, Network network) {
        return PortDirectMoves.pullSlots(handler, handler, 0, new PortFilter(() -> {
        }), 1000, StackKey.Kind.ITEM, network, new OperationMoves());
    }

    @Test
    void aShortRedoInTheMiddleOfAMultiSlotMoveKeepsBothSidesExact() {
        // Both slots hold 30 and simulate 30, but the handler gives only 10 of each.
        var handler = new Inventory(30, 30);
        handler.givesAtMost = 10;
        var network = new Network();
        assertEquals(20, pull(handler, network));
        assertEquals(20, network.count, "the network keeps what the handler gave");
        assertEquals(40, handler.count[0] + handler.count[1], "the handler gave the same 20");
        assertEquals(1, network.paid, "one operation, paid once");
        assertEquals(20, network.paidFor);
    }

    @Test
    void aLaterSlotThatThrowsLeavesTheEarlierSlotsMovedOnBothSides() {
        var handler = new Inventory(30, 30);
        var network = new Network();
        network.failOn = Items.DIRT;
        assertThrows(IllegalStateException.class, () -> pull(handler, network));
        assertEquals(30, network.count, "slot 1 moved into the network and stays there");
        assertEquals(0, handler.count[0], "slot 1 left the handler for real");
        assertEquals(30, handler.count[1], "slot 2 never moved");
        assertEquals(30, network.paidFor, "what moved is paid");
    }

    /** The network's transactional side: one counter, rolled back with an aborted transaction. */
    private static final class Network extends SnapshotJournal<Long> implements StorageTransfer {
        long count;
        int paid;
        long paidFor;
        /** An insert of this item throws, as a broken network would. */
        @Nullable
        Item failOn;

        @Override
        public NetworkState network() {
            throw new UnsupportedOperationException("the report to the observer is not under test");
        }

        @Override
        public long batchLimit(StackKey.Kind kind) {
            return Long.MAX_VALUE;
        }

        @Override
        public boolean canOperate() {
            return true;
        }

        @Override
        public long insert(StackKey key, long amount, TransactionContext transaction) {
            if (failOn != null && key instanceof ItemKey item && item.item().equals(failOn)) {
                throw new IllegalStateException("broken network");
            }
            updateSnapshots(transaction);
            count += amount;
            return amount;
        }

        @Override
        public long extract(StackKey key, long amount, TransactionContext transaction) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long beginOperation(StackKey.Kind kind) {
            return Long.MAX_VALUE;
        }

        @Override
        public boolean finishOperation(StackKey.Kind kind, long moved, TransactionContext transaction) {
            paid++;
            paidFor += moved;
            return true;
        }

        @Override
        public int retryTicks() {
            return 1;
        }

        @Override
        protected Long createSnapshot() {
            return count;
        }

        @Override
        protected void revertToSnapshot(Long snapshot) {
            count = snapshot;
        }
    }

    /** A 1.21.1 handler: slot 0 holds stone, slot 1 dirt; no transactions; moves at once. */
    private static final class Inventory implements ResourceHandler<ItemResource>, LegacyDirect<ItemResource> {
        final int[] count;
        int givesAtMost = Integer.MAX_VALUE;

        Inventory(int stone, int dirt) {
            count = new int[]{stone, dirt};
        }

        private int slot(ItemResource resource) {
            return resource.equals(STONE) ? 0 : 1;
        }

        @Override
        public boolean direct() {
            return true;
        }

        @Override
        public int simulateInsertNow(ItemResource resource, int amount) {
            return 0;
        }

        @Override
        public int simulateExtractNow(ItemResource resource, int amount) {
            return Math.min(amount, count[slot(resource)]);
        }

        @Override
        public int insertNow(ItemResource resource, int amount) {
            return 0;
        }

        @Override
        public int extractNow(ItemResource resource, int amount) {
            int slot = slot(resource);
            int taken = Math.min(Math.min(amount, givesAtMost), count[slot]);
            count[slot] -= taken;
            return taken;
        }

        @Override
        public int size() {
            return 2;
        }

        @Override
        public ItemResource getResource(int index) {
            return index == 0 ? STONE : DIRT;
        }

        @Override
        public long getAmountAsLong(int index) {
            return count[index];
        }

        @Override
        public long getCapacityAsLong(int index, ItemResource resource) {
            return 64;
        }

        @Override
        public boolean isValid(int index, ItemResource resource) {
            return true;
        }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
            throw new UnsupportedOperationException();
        }
    }
}
