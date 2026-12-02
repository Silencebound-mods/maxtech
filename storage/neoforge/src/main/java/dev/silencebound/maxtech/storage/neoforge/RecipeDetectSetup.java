package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypesListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Loader glue for Recipe Book auto-detection: the datapack map of blocks to recipe types loads as a server reload
 * listener (server start and {@code /reload}); the index reads its recipes again when the server's tags are bound anew,
 * after every listener applied.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class RecipeDetectSetup {
    private RecipeDetectSetup() {
    }

    @SubscribeEvent
    static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new WorkerRecipeTypesListener());
    }
}
