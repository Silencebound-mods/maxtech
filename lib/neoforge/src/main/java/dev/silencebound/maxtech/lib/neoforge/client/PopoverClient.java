package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.gui.Popover;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Draws the open {@link Popover} after its screen (above the screen's items and tooltips, below the GUI settings
 * button's popover) and gives it the mouse and Escape before the screen. A screen that lays itself out again or closes
 * closes it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class PopoverClient {
    /** Above items (up to about 250) and tooltips (400) drawn by the screen; under the settings popover (500). */
    private static final float Z = 450.0F;

    private PopoverClient() {
    }

    @SubscribeEvent
    static void laidOut(ScreenEvent.Init.Post event) {
        Popover.Holder.close();
    }

    @SubscribeEvent
    static void closing(ScreenEvent.Closing event) {
        Popover.Holder.close();
    }

    @SubscribeEvent
    static void drawn(ScreenEvent.Render.Post event) {
        if (!Popover.anyOpen()) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, Z);
        Popover.Holder.render(event.getScreen(), GuiGraphicsExtractor.of(graphics), Minecraft.getInstance().font,
                event.getMouseX(), event.getMouseY());
        pose.popPose();
    }

    // After the GUI settings button, which is drawn above this popover.
    @SubscribeEvent(priority = EventPriority.LOW)
    static void clicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (Popover.Holder.click(event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void scrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (Popover.Holder.scroll(event.getScreen(), event.getMouseX(), event.getMouseY(), event.getScrollDeltaY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void key(ScreenEvent.KeyPressed.Pre event) {
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE && Popover.Holder.escape(event.getScreen())) {
            event.setCanceled(true);
        }
    }
}
