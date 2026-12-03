package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.client.showcase.ScreenshotMode;
import dev.silencebound.maxtech.lib.client.showcase.ShowcaseClient;
import dev.silencebound.maxtech.lib.client.showcase.ShowcaseOverlay;
import dev.silencebound.maxtech.lib.showcase.ShowcaseServer;
import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * The showcase's client glue: the state handler, the showcase key (K: the checklist on a pad, the screenshot toolbar in
 * screenshot mode, else the menu), the HUD layer with the checklist panel, and screenshot mode's captures on the client
 * tick. Client only.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class ShowcaseClientSetup {
    static final KeyMapping KEY = new KeyMapping(ShowcaseTexts.KEY, KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, ShowcaseTexts.KEY_CATEGORY);

    private ShowcaseClientSetup() {
    }

    /** Called from Lib's client entry point during construction. */
    static void init() {
        ShowcaseServer.setClient(ShowcaseClient::accept);
        ShowcaseOverlay.setKeyName(KEY::getTranslatedKeyMessage);
    }

    @SubscribeEvent
    static void keys(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(MaxtechLib.id("showcase"), (graphics, delta) -> ShowcaseOverlay.render(graphics));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        while (KEY.consumeClick()) {
            ShowcaseClient.keyPressed();
        }
        ScreenshotMode.tick();
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ShowcaseClient.clear();
    }
}
