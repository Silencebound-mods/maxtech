package dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.junit.jupiter.api.Test;

/**
 * The storage bus's moves on 1.21.1 handlers ({@link LegacyDirectJournal}): each happens at once and counts what the
 * handler really moved; a rollback does exactly the opposite, newest first. Strings as resources for the handler's
 * misbehaviour; the item and fluid cases use NeoForge 21.1's handlers and need FML (skipped in plain JUnit).
 */
class LegacyDirectJournalTest {
    private static final String STONE = "stone";

    @Test
    void aCommittedStoreStaysAndIsForgotten() {
        var handler = new Handler(0, 64);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(10, journal.insert(handler, STONE, 10, root));
            root.commit();
        }
        assertEquals(10, handler.count);
        assertEquals(0, journal.pending());
    }

    @Test
    void aRolledBackStoreTakesOutExactlyWhatWentIn() {
        // The handler takes 7 of 10; the rollback takes those 7 back and leaves the 20 it held.
        var handler = new Handler(20, 27);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(7, journal.insert(handler, STONE, 10, root));
            assertEquals(27, handler.count);
        }
        assertEquals(20, handler.count);
        assertEquals(0, journal.pending());
    }

    @Test
    void aRolledBackTakePutsBackExactlyWhatCameOut() {
        var handler = new Handler(5, 64);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(5, journal.extract(handler, STONE, 30, root));
            assertEquals(0, handler.count);
        }
        assertEquals(5, handler.count);
    }

    @Test
    void anInnerRollbackUndoesOnlyItsOwnMoves() {
        var handler = new Handler(10, 64);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            journal.insert(handler, STONE, 4, root);
            try (var inner = Transaction.open(root)) {
                journal.extract(handler, STONE, 9, inner);
                journal.insert(handler, STONE, 2, inner);
            }
            assertEquals(14, handler.count);
            root.commit();
        }
        assertEquals(14, handler.count);
    }

    @Test
    void movesAreUndoneNewestFirst() {
        // Full at 64: taking 64 and storing 64 again only undoes when the store goes back out first.
        var handler = new Handler(64, 64);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(64, journal.extract(handler, STONE, 64, root));
            assertEquals(64, journal.insert(handler, STONE, 64, root));
        }
        assertEquals(64, handler.count);
        assertEquals(0, handler.lost);
    }

    @Test
    void whatTheHandlerWillNotGiveBackStaysThere() {
        // A handler that gives at most 3 at a time: the rollback takes 3 of the 8 back, the other 5 stay (logged).
        var handler = new Handler(0, 64);
        handler.extractLimit = 3;
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(8, journal.insert(handler, STONE, 8, root));
        }
        assertEquals(5, handler.count);
        assertEquals(0, journal.pending());
        assertEquals(1, journal.shortUndos(), "the short undo is logged");
    }

    @Test
    void aTakeFromAnOutputThatRefusesInsertsIsLoggedAsLost() {
        // A furnace's output slot: the bus takes 6 at once; on rollback the slot takes nothing back (logged as lost).
        var handler = new Handler(6, 0);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(6, journal.extract(handler, STONE, 64, root));
        }
        assertEquals(0, handler.count);
        assertEquals(1, journal.shortUndos());
        assertEquals(6, handler.lost);
    }

    @Test
    void anExactUndoLogsNothing() {
        var handler = new Handler(5, 64);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            journal.extract(handler, STONE, 5, root);
            journal.insert(handler, STONE, 9, root);
        }
        assertEquals(5, handler.count);
        assertEquals(0, journal.shortUndos());
    }

    @Test
    void itemsGoBackIntoA121Handler() {
        assumeTrue(GameBootstrap.available(), "needs the game bootstrapped (FML unit tests)");
        var inventory = new ItemStackHandler(2);
        inventory.setStackInSlot(1, new ItemStack(Items.STONE, 40));
        var handler = new LegacyItemHandler(inventory);
        var stone = ItemResource.of(Items.STONE);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(40, journal.extract(handler, stone, 64, root));
            assertEquals(30, journal.insert(handler, ItemResource.of(Items.DIRT), 30, root));
            assertEquals(0, inventory.getStackInSlot(1).getCount());
        }
        assertEquals(40, inventory.getStackInSlot(0).getCount() + inventory.getStackInSlot(1).getCount());
        assertEquals(Items.STONE, firstFilled(inventory).getItem());
        assertEquals(0, count(inventory, Items.DIRT.getDefaultInstance()));
    }

    @Test
    void fluidGoesBackIntoA121Tank() {
        assumeTrue(GameBootstrap.available(), "needs the game bootstrapped (FML unit tests)");
        var tank = new FluidTank(4000);
        tank.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
        var handler = new LegacyFluidHandler(tank);
        var water = FluidResource.of(Fluids.WATER);
        var journal = new LegacyDirectJournal();
        try (var root = Transaction.openRoot()) {
            assertEquals(3000, journal.insert(handler, water, 5000, root));
            try (var inner = Transaction.open(root)) {
                assertEquals(4000, journal.extract(handler, water, 4000, inner));
            }
            assertEquals(4000, tank.getFluidAmount());
        }
        assertEquals(1000, tank.getFluidAmount());
    }

    private static ItemStack firstFilled(ItemStackHandler inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (!inventory.getStackInSlot(slot).isEmpty()) {
                return inventory.getStackInSlot(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    private static int count(ItemStackHandler inventory, ItemStack like) {
        int sum = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (ItemStack.isSameItem(inventory.getStackInSlot(slot), like)) {
                sum += inventory.getStackInSlot(slot).getCount();
            }
        }
        return sum;
    }

    /** One slot of stone without transactions, up to {@code capacity}. */
    private static final class Handler implements LegacyDirect<String> {
        int count;
        final int capacity;
        int extractLimit = Integer.MAX_VALUE;
        int lost;

        Handler(int count, int capacity) {
            this.count = count;
            this.capacity = capacity;
        }

        @Override
        public boolean direct() {
            return true;
        }

        @Override
        public int simulateInsertNow(String resource, int amount) {
            return Math.max(0, Math.min(amount, capacity - count));
        }

        @Override
        public int simulateExtractNow(String resource, int amount) {
            return Math.min(Math.min(amount, extractLimit), count);
        }

        @Override
        public int insertNow(String resource, int amount) {
            int accepted = simulateInsertNow(resource, amount);
            count += accepted;
            lost += amount - accepted;
            return accepted;
        }

        @Override
        public int extractNow(String resource, int amount) {
            int given = simulateExtractNow(resource, amount);
            count -= given;
            return given;
        }
    }
}
