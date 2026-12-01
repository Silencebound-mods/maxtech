package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/**
 * Registers each research tree's datapack registry, synced so a mod's research screen can draw it. Trees register
 * during mod construction, which is over when this event fires; later registrations throw.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
final class LibResearchSetup {
    private LibResearchSetup() {
    }

    @SubscribeEvent
    static void registries(DataPackRegistryEvent.NewRegistry event) {
        for (TreeSpec tree : ResearchTrees.closeRegistration()) {
            event.dataPackRegistry(tree.registryKey(), tree.entryCodec(), tree.entryCodec());
        }
    }
}
