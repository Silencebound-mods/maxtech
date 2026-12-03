package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.client.gui.accent.GuiSettings;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Puts {@link GuiSettings}' corner button on every MaxTech screen: drawn after the screen (above its items and
 * tooltips), and given left clicks and Escape before the screen. It is not one of the screen's widgets, so screens and
 * their layout checks never see it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class GuiSettingsClient {
    private static final String PACKAGE = "dev.silencebound.maxtech.";
    /** The showcase capture screen, which must stay clean for screenshots. */
    private static final String SCREENSHOT = "ScreenshotScreen";
    /** Above items (up to about 250) and tooltips (400) drawn by the screen. */
    private static final float Z = 500.0F;

    private GuiSettingsClient() {
    }

    private static boolean decorated(Screen screen) {
        return screen.getClass().getName().startsWith(PACKAGE) && !SCREENSHOT.equals(screen.getClass().getSimpleName());
    }

    @SubscribeEvent
    static void opened(ScreenEvent.Init.Post event) {
        GuiSettings.close();
    }

    @SubscribeEvent
    static void drawn(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!decorated(screen)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, Z);
        Minecraft minecraft = Minecraft.getInstance();
        boolean tip = GuiSettings.draw(GuiGraphicsExtractor.of(graphics), minecraft.font, screen.width,
                event.getMouseX(), event.getMouseY());
        if (tip) {
            graphics.renderTooltip(minecraft.font, Component.translatable(GuiSettings.TITLE_KEY), event.getMouseX(),
                    event.getMouseY());
        }
        pose.popPose();
    }

    @SubscribeEvent
    static void clicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && decorated(event.getScreen())
                && GuiSettings.click(event.getScreen().width, event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void key(ScreenEvent.KeyPressed.Pre event) {
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE && GuiSettings.isOpen() && decorated(event.getScreen())) {
            GuiSettings.close();
            event.setCanceled(true);
        }
    }
}
