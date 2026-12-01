package dev.silencebound.maxtech.storage.tool.wheel.client;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.tool.wheel.RequestWheel;
import dev.silencebound.maxtech.storage.tool.wheel.WheelContent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * The key that opens the request wheel (V by default, rebindable). A press with no screen open asks the server
 * ({@link RequestWheel.Open}), which answers with the player's pins or says why the wheel cannot open. The loader glue
 * registers it and calls {@link #tick} each client tick. Client only.
 */
public final class WheelKeys {
    public static final KeyMapping OPEN = new KeyMapping(WheelContent.KEY_NAME, GLFW.GLFW_KEY_V,
            "key.category." + MaxtechStorage.MOD_ID + ".gadgets");

    private WheelKeys() {
    }

    /** Sends one open request per press while in a world with no screen open; drops presses made in a screen. */
    public static void tick(Minecraft minecraft) {
        boolean playing = minecraft.player != null && minecraft.screen == null;
        while (OPEN.consumeClick()) {
            if (playing) {
                Platform.get().network().sendToServer(new RequestWheel.Open());
            }
        }
    }

    /** Whether a key press in a screen is this key. */
    public static boolean isOpen(int key, int scancode) {
        return OPEN.matches(key, scancode);
    }

}
