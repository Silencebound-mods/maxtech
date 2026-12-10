package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;

/**
 * The controller's slots for hoppers and pipes: Lib's handler of them, except that a tool card goes into a card slot
 * only while no card slot holds its kind, as by hand ({@link StallRowControllerBlockEntity#insertToolCard}). The check
 * reads the handler itself, so a second card put in within the same transaction is refused too.
 */
// PLATFORM-LEAK: NeoForge's item handler is what hoppers and pipes talk to.
final class StallItemHandler implements ResourceHandler<ItemResource> {
    private final ResourceHandler<ItemResource> slots;

    /** {@code slots} is Lib's handler of the controller's slots, roles applied. */
    StallItemHandler(ResourceHandler<ItemResource> slots) {
        this.slots = slots;
    }

    @Override
    public int size() {
        return slots.size();
    }

    @Override
    public ItemResource getResource(int index) {
        return slots.getResource(index);
    }

    @Override
    public long getAmountAsLong(int index) {
        return slots.getAmountAsLong(index);
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        return slots.getCapacityAsLong(index, resource);
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return slots.isValid(index, resource) && !duplicateCard(index, resource);
    }

    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        if (duplicateCard(index, resource)) {
            return 0;
        }
        return slots.insert(index, resource, amount, transaction);
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        return slots.extract(index, resource, amount, transaction);
    }

    /** Whether {@code resource} is a tool card for a card slot while another card slot holds its kind. */
    private boolean duplicateCard(int index, ItemResource resource) {
        if (index < StallRowControllerBlockEntity.CARD_FIRST || index >= StallRowControllerBlockEntity.INPUT_FIRST
                || !(resource.getItem() instanceof ToolCardItem card)) {
            return false;
        }
        for (int slot = StallRowControllerBlockEntity.CARD_FIRST; slot < StallRowControllerBlockEntity.INPUT_FIRST; slot++) {
            if (slot != index && slots.getResource(slot).getItem() instanceof ToolCardItem held
                    && held.kind() == card.kind()) {
                return true;
            }
        }
        return false;
    }
}
