package dev.silencebound.maxtech.storage.port;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyDirect;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.SnapshotJournal;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.OperationMoves;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
        }), 1000, ResourceTypes.ITEM, network, new OperationMoves<>());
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

    @Test
    void refusedSlotsInFrontAreReadOnceAndTheAcceptedSlotStillMoves() {
        // Three slots of stone the filter refuses, then dirt it accepts.
        var handler = new Slots(new ItemResource[]{STONE, STONE, STONE, DIRT}, new int[]{64, 64, 64, 20});
        var filter = new PortFilter(() -> {
        });
        filter.setItem(0, new ItemStack(Items.DIRT));
        var network = new Network();
        assertEquals(20, PortDirectMoves.pullSlots(handler, handler, 0, filter, 1000, ResourceTypes.ITEM, network,
                new OperationMoves<>()));
        assertEquals(20, network.count, "the network got the dirt");
        assertArrayEquals(new int[]{64, 64, 64, 0}, handler.count, "the stone stays, the dirt left");
        // The read-only look reads the first stone and the dirt, skipping the other stone slots as the resource the
        // filter just refused; the move starts at the dirt and reads it once more.
        assertEquals(3, handler.amountReads, "amount reads");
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
        public long batchLimit(ResourceType<?> kind) {
            return Long.MAX_VALUE;
        }

        @Override
        public StoredKey<?> storedKey(Resource resource) {
            return StorageKeys.of(resource);
        }

        @Override
        public boolean canOperate() {
            return true;
        }

        @Override
        public long insert(StoredKey<?> key, long amount, TransactionContext transaction) {
            if (failOn != null && key.key() instanceof ItemKey item && item.item().equals(failOn)) {
                throw new IllegalStateException("broken network");
            }
            updateSnapshots(transaction);
            count += amount;
            return amount;
        }

        @Override
        public long extract(StoredKey<?> key, long amount, TransactionContext transaction) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long beginOperation(ResourceType<?> kind) {
            return Long.MAX_VALUE;
        }

        @Override
        public boolean finishOperation(ResourceType<?> kind, long moved, TransactionContext transaction) {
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

    /** A 1.21.1 handler with any layout of slots; counts amount reads. */
    private static final class Slots implements ResourceHandler<ItemResource>, LegacyDirect<ItemResource> {
        final ItemResource[] resources;
        final int[] count;
        int amountReads;

        Slots(ItemResource[] resources, int[] count) {
            this.resources = resources;
            this.count = count;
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
            return move(resource, amount, false);
        }

        @Override
        public int insertNow(ItemResource resource, int amount) {
            return 0;
        }

        @Override
        public int extractNow(ItemResource resource, int amount) {
            return move(resource, amount, true);
        }

        private int move(ItemResource resource, int amount, boolean real) {
            int moved = 0;
            for (int i = 0; i < resources.length && moved < amount; i++) {
                if (resources[i].equals(resource)) {
                    int part = Math.min(amount - moved, count[i]);
                    if (real) {
                        count[i] -= part;
                    }
                    moved += part;
                }
            }
            return moved;
        }

        @Override
        public int size() {
            return resources.length;
        }

        @Override
        public ItemResource getResource(int index) {
            return count[index] > 0 ? resources[index] : ItemResource.EMPTY;
        }

        @Override
        public long getAmountAsLong(int index) {
            amountReads++;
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
