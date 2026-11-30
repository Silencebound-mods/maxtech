package dev.silencebound.maxtech.storage.neoforge.compat.emi;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;

/**
 * Storage's EMI plugin: the fill button on the terminals, the pattern terminal and the crafting tablet
 * ({@link EmiTransferHandlers}) and ghost-item drags onto Storage's filter and draft slots ({@link EmiGhostTargets}),
 * and a category for each processing machine ({@link EmiMachineCategories}). EMI finds it by its annotation and loads
 * it only when EMI is installed; Storage compiles against EMI's API only.
 */
@EmiEntrypoint
public final class StorageEmiPlugin implements EmiPlugin {
    @Override
    public void register(EmiRegistry registry) {
        EmiTransferHandlers.register(registry);
        EmiGhostTargets.register(registry);
        EmiMachineCategories.register(registry);
    }
}
