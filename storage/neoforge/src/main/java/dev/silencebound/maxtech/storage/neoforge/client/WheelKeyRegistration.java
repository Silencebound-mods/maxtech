package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.wheel.client.WheelEntryRow;
import dev.silencebound.maxtech.storage.tool.wheel.client.WheelKeys;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/**
 * Registers the request wheel's key, which acts in the world only, polls it each client tick, and adds the terminal
 * entry menu's "Add to request wheel" row.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class WheelKeyRegistration {
    private WheelKeyRegistration() {
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        WheelKeys.OPEN.setKeyConflictContext(KeyConflictContext.IN_GAME);
        event.register(WheelKeys.OPEN);
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        WheelEntryRow.register();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        WheelKeys.tick(Minecraft.getInstance());
    }
}
