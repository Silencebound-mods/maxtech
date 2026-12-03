package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.EachItems;
import dev.silencebound.maxtech.storage.logic.controller.LogicTemplateListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/**
 * Loader glue for the logic rule templates (M7L2): their files load as a server reload listener, on server start and
 * {@code /reload}. Also forgets the tag items For each nodes went through (M7L2 row 18) when the server's tags are
 * bound anew.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class LogicTemplateSetup {
    private LogicTemplateSetup() {
    }

    @SubscribeEvent
    static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new LogicTemplateListener());
    }

    @SubscribeEvent
    static void tagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            return;
        }
        EachItems.tagsChanged();
    }
}
