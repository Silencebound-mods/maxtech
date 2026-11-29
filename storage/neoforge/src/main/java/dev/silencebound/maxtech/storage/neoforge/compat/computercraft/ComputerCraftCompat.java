package dev.silencebound.maxtech.storage.neoforge.compat.computercraft;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Gives the controller block CC: Tweaked's peripheral capability. Call only with CC: Tweaked loaded. */
public final class ComputerCraftCompat {
    private ComputerCraftCompat() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(ComputerCraftCompat::register);
    }

    private static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(PeripheralCapability.get(), ControllerContent.CONTROLLER_BLOCK_ENTITY.get(),
                (entity, side) -> CcStorage.enabled() ? new ControllerPeripheral(entity) : null);
    }
}
