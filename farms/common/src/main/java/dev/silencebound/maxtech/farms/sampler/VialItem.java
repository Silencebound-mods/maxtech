package dev.silencebound.maxtech.farms.sampler;

import net.minecraft.world.item.Item;

/**
 * An empty vial: the sampler uses one up per sample, taking it from the player's inventory. The specimen is its own
 * item; the vial is only consumed. Stacks like any item.
 */
public class VialItem extends Item {
    public VialItem(Item.Properties properties) {
        super(properties);
    }
}
