package dev.silencebound.maxtech.farms.breeding;

import net.minecraft.world.item.ItemStack;

/**
 * A specimen block a Gene Bridge breeds from: the mineral vat and the gel vat. It pauses while a bridge holds it
 * ({@link BridgeHold#held()}): its lab does not roll it. Server thread only.
 */
public interface BreedingParent {
    /** The specimen in the block, possibly empty; live, read only. */
    ItemStack specimen();

    /** Whether the block still exists. */
    boolean isAlive();

    /** The block's hold, which a bridge takes while it breeds from it. */
    BridgeHold bridgeHold();

    /** A bridge took or released the hold: the block's lab looks again and the block shows its state. */
    void bridgeHoldChanged();
}
