package dev.silencebound.maxtech.storage.neoforge.compat.polymorph;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Polymorph: the entry points, without a single Polymorph class in this file. {@link PolymorphChooser} (server side)
 * and {@link PolymorphWidgets} (client side) are only touched when Polymorph is loaded.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
public final class PolymorphCompat {
    /** Polymorph's mod id. */
    public static final String MOD_ID = "polymorph";

    private PolymorphCompat() {
    }

    /**
     * Installs the server side when {@code loaded}; called from the mod constructor with whether Polymorph is there.
     */
    public static void install(boolean loaded) {
        if (loaded) {
            PolymorphChooser.install();
        }
    }

    // FML's work queue logs a failed task and fails the loading itself.
    @SuppressWarnings("FutureReturnValueIgnored")
    @SubscribeEvent
    static void clientSetup(FMLClientSetupEvent event) {
        if (ModList.get().isLoaded(MOD_ID)) {
            event.enqueueWork(PolymorphWidgets::register);
        }
    }
}
