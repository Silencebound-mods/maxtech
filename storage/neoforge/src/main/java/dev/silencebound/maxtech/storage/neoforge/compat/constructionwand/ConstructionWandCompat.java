package dev.silencebound.maxtech.storage.neoforge.compat.constructionwand;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Construction Wands Revived: wands take building items from the network of a pocket uplink carried in the inventory or
 * a Curios slot ({@link UplinkContainerHandler}). The wand places first and takes after, and takes a block back out of
 * the world when the take falls short, so a failed placement takes nothing.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ConstructionWandCompat {
    public static final String MOD_ID = "constructionwand";

    private ConstructionWandCompat() {
    }

    // FML's work queue logs a failed task and fails the loading itself.
    @SuppressWarnings("FutureReturnValueIgnored")
    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded(MOD_ID)) {
            // The wand fills its handler list in its own common setup; enqueued work runs after all of them.
            event.enqueueWork(UplinkContainerHandler::register);
        }
    }
}
