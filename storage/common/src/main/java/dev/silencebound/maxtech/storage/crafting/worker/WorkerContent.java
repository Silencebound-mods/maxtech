package dev.silencebound.maxtech.storage.crafting.worker;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDeliveries;
import dev.silencebound.maxtech.storage.registry.ModContent;

/** Workers' texts and listeners (recipe book PR 5). */
public final class WorkerContent {
    /** Caption above the blocking mode button in the interface's mode tab. */
    public static final String BLOCKING_CAPTION_KEY = "gui." + MaxtechStorage.MOD_ID + ".interface_blocking.caption";
    /** The interface's mode tab: how many machines it works as a worker. */
    public static final String MACHINES_KEY = "gui." + MaxtechStorage.MOD_ID + ".interface_craft.machines";

    static {
        BlockingMode.values();
        CraftingDeliveries.listen(WorkerResults.INSTANCE);
        ModContent.CONTENT.translation(BLOCKING_CAPTION_KEY, "Blocking");
        ModContent.CONTENT.translation(MACHINES_KEY, "Machines worked: %s");
    }

    private WorkerContent() {
    }

    /** Loads the class during mod construction so the entries above are queued before registration runs. */
    public static void init() {
    }
}
