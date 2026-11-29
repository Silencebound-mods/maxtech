package dev.silencebound.maxtech.storage.shim;

import net.minecraft.world.entity.EquipmentSlot;
import org.jspecify.annotations.Nullable;

/**
 * Port only: 26.1's {@code Item.inventoryTick} gets the equipment slot the stack ticks in (the main hand for the
 * selected hotbar slot, the armour and off-hand slots, else {@code null}); NeoForge 21.1's player inventory passes the
 * stack's global index (0 to 35 the main slots, 36 to 39 feet to head, 40 the off hand) and whether it is the selected
 * one. Any thread.
 */
public final class TickSlots {
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST,
            EquipmentSlot.HEAD};

    private TickSlots() {
    }

    /** The equipment slot of global inventory index {@code index}, or {@code null} for a plain inventory slot. */
    public static @Nullable EquipmentSlot of(int index, boolean selected) {
        if (selected) {
            return EquipmentSlot.MAINHAND;
        }
        if (index >= 36 && index < 40) {
            return ARMOUR[index - 36];
        }
        return index == 40 ? EquipmentSlot.OFFHAND : null;
    }
}
