package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.client.gui.accent.GuiSettings;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Puts {@link GuiSettings}' button on every MaxTech screen: placed each time the screen lays itself out and again when
 * its widgets change, where it covers no widget, the panel or its title tab ({@link LayoutCheckClient} then checks it
 * with the screen's widgets); drawn after the screen (above its items and tooltips), and given left clicks and Escape
 * before the screen. It is not one of the screen's widgets, so screens never see it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class GuiSettingsClient {
    private static final String PACKAGE = "dev.silencebound.maxtech.";
    /** The showcase capture screen, which must stay clean for screenshots. */
    private static final String SCREENSHOT = "ScreenshotScreen";
    /** Above items (up to about 250) and tooltips (400) drawn by the screen. */
    private static final float Z = 500.0F;

    /** The screen the button is on, decided once per layout; null when the current screen has none. */
    private static @Nullable Screen current;
    private static LayoutCheck.@Nullable Box currentPanel;
    private static LayoutCheck.@Nullable Box currentTab;
    /** How many widgets the screen had when the button was last placed. */
    private static int laidOutChildren;

    private GuiSettingsClient() {
    }

    // The instance that was laid out is meant, not an equal one.
    @SuppressWarnings("ReferenceEquality")
    private static boolean isCurrent(Screen screen) {
        return screen == current;
    }

    private static boolean decorated(Screen screen) {
        return screen.getClass().getName().startsWith(PACKAGE) && !SCREENSHOT.equals(screen.getClass().getSimpleName());
    }

    /** Before the layout check (lowest priority) so it sees the button. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void laidOut(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!decorated(screen)) {
            current = null;
            GuiSettings.attach(null, screen.width, screen.height);
            return;
        }
        LayoutCheck.Box panel = null;
        LayoutCheck.Box tab = null;
        if (screen instanceof AbstractContainerScreen<?> container) {
            panel = new LayoutCheck.Box("panel", container.getGuiLeft(), container.getGuiTop(), container.getXSize(),
                    container.getYSize());
            // Accent.panel's title tab: as wide as the title, at most the panel less 24, plus 12.
            int tabWidth = Math.min(Minecraft.getInstance().font.width(screen.getTitle()),
                    Math.max(0, container.getXSize() - 24)) + 12;
            tab = new LayoutCheck.Box("title tab", container.getGuiLeft() + 6,
                    container.getGuiTop() - Accent.TAB_HEIGHT + 1, tabWidth, Accent.TAB_HEIGHT);
        }
        current = screen;
        currentPanel = panel;
        currentTab = tab;
        GuiSettings.attach(place(screen), screen.width, screen.height);
    }

    private static LayoutCheck.@Nullable Box place(Screen screen) {
        laidOutChildren = screen.children().size();
        return GuiSettings.place(screen.width, screen.height, currentPanel, currentTab,
                LayoutCheck.widgets(screen.children()));
    }

    /**
     * Places the button again when the screen added or removed widgets since, or one now covers it (a screen that adds
     * widgets after laying itself out, or moves them). Costs a walk over the screen's widgets per frame, without
     * allocating, while nothing changed.
     */
    @SubscribeEvent
    static void drawing(ScreenEvent.Render.Pre event) {
        Screen screen = event.getScreen();
        if (!isCurrent(screen)) {
            return;
        }
        List<? extends GuiEventListener> children = screen.children();
        if (children.size() == laidOutChildren && !covered(children)) {
            return;
        }
        LayoutCheck.Box moved = place(screen);
        if (!Objects.equals(moved, GuiSettings.button())) {
            GuiSettings.attach(moved, screen.width, screen.height);
        }
    }

    private static boolean covered(List<? extends GuiEventListener> children) {
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i) instanceof AbstractWidget widget && widget.visible
                    && GuiSettings.covers(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight())) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    static void closing(ScreenEvent.Closing event) {
        if (isCurrent(event.getScreen())) {
            current = null;
            GuiSettings.attach(null, 0, 0);
        }
    }

    @SubscribeEvent
    static void drawn(ScreenEvent.Render.Post event) {
        if (!isCurrent(event.getScreen())) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, Z);
        Minecraft minecraft = Minecraft.getInstance();
        if (GuiSettings.draw(GuiGraphicsExtractor.of(graphics), minecraft.font, event.getMouseX(), event.getMouseY())) {
            graphics.renderTooltip(minecraft.font, Component.translatable(GuiSettings.TITLE_KEY), event.getMouseX(),
                    event.getMouseY());
        }
        pose.popPose();
    }

    @SubscribeEvent
    static void clicked(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && isCurrent(event.getScreen())
                && GuiSettings.click(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void key(ScreenEvent.KeyPressed.Pre event) {
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE && GuiSettings.isOpen() && isCurrent(event.getScreen())) {
            GuiSettings.close();
            event.setCanceled(true);
        }
    }
}
