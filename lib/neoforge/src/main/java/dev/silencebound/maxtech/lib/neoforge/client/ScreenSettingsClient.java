package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.tab.ScreenSettings;
import dev.silencebound.maxtech.lib.api.client.gui.tab.SideTabs;
import dev.silencebound.maxtech.lib.api.client.gui.tab.TabbedScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Gives every MaxTech screen that is no {@link TabbedScreen} (those carry the tab in their own column) a tab column
 * holding only the {@link ScreenSettings} tab, so each MaxTech screen has the Screen settings tab. The column goes
 * beside the screen's panel (a container screen's GUI box, else the box around its widgets); it is laid out again each
 * time the screen lays itself out, drawn after the screen (above its items and tooltips), and given clicks and Escape
 * before the screen. Its tab and flyout widgets are not the screen's widgets, so screens never see them.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class ScreenSettingsClient {
    private static final String PACKAGE = "dev.silencebound.maxtech.";
    /** The showcase capture screen, which must stay clean for screenshots. */
    private static final String SCREENSHOT = "ScreenshotScreen";
    /** Above items (up to about 250) and tooltips (400) drawn by the screen. */
    private static final float Z = 500.0F;
    /** Room around a screen's widgets that its panel is taken to have, when the screen has no GUI box of its own. */
    private static final int PANEL_MARGIN = 8;
    /** The name layout checks give the tab column. */
    private static final String NAME = "screen settings tab";

    /** The screen the column is on; null when the current screen has none. */
    private static @Nullable Screen current;
    private static @Nullable SideTabs tabs;
    private static final List<AbstractWidget> WIDGETS = new ArrayList<>();

    private ScreenSettingsClient() {
    }

    // The instance that was laid out is meant, not an equal one.
    @SuppressWarnings("ReferenceEquality")
    private static boolean isCurrent(Screen screen) {
        return screen == current && tabs != null;
    }

    private static boolean decorated(Screen screen) {
        return screen.getClass().getName().startsWith(PACKAGE) && !SCREENSHOT.equals(screen.getClass().getSimpleName())
                && !(screen instanceof TabbedScreen<?>);
    }

    // The instance that was laid out is meant, not an equal one.
    @SuppressWarnings("ReferenceEquality")
    private static void leave(@Nullable Screen screen) {
        SideTabs old = tabs;
        if (old != null && (screen == null || screen == current)) {
            old.close();
        }
        if (screen == null || screen == current) {
            current = null;
            tabs = null;
            WIDGETS.clear();
        }
    }

    /** Before the layout check (lowest priority) so it sees the column. */
    @SubscribeEvent
    @SuppressWarnings("ReferenceEquality")
    static void laidOut(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!decorated(screen)) {
            leave(null);
            return;
        }
        SideTabs layout = tabs;
        if (screen != current || layout == null) {
            leave(null);
            layout = new SideTabs(List.of(ScreenSettings.tab()));
            tabs = layout;
            current = screen;
        }
        WIDGETS.clear();
        SideTabs.Rect panel = panel(screen);
        layout.layout(panel.x(), panel.y(), panel.width(), panel.height(), screen.width, screen.height,
                SideTabs.host(WIDGETS::add, WIDGETS::remove));
    }

    private static SideTabs.Rect panel(Screen screen) {
        if (screen instanceof AbstractContainerScreen<?> container) {
            return new SideTabs.Rect(container.getGuiLeft(), container.getGuiTop(), container.getXSize(),
                    container.getYSize());
        }
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.getWidth() > 0) {
                left = Math.min(left, widget.getX());
                top = Math.min(top, widget.getY());
                right = Math.max(right, widget.getRight());
                bottom = Math.max(bottom, widget.getBottom());
            }
        }
        if (left > right) {
            return new SideTabs.Rect(0, 0, screen.width, screen.height);
        }
        int x = Math.max(0, left - PANEL_MARGIN);
        int y = Math.max(0, top - PANEL_MARGIN);
        return new SideTabs.Rect(x, y, Math.min(screen.width, right + PANEL_MARGIN) - x,
                Math.min(screen.height, bottom + PANEL_MARGIN) - y);
    }

    @SubscribeEvent
    static void closing(ScreenEvent.Closing event) {
        leave(event.getScreen());
    }

    @SubscribeEvent
    static void drawn(ScreenEvent.Render.Post event) {
        SideTabs layout = tabs;
        if (layout == null || !isCurrent(event.getScreen())) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, Z);
        Minecraft minecraft = Minecraft.getInstance();
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        layout.extractFlyout(GuiGraphicsExtractor.of(graphics), minecraft.font, mouseX, mouseY);
        for (int i = 0; i < WIDGETS.size(); i++) {
            WIDGETS.get(i).render(graphics, mouseX, mouseY, event.getPartialTick());
        }
        if (layout.columnRect().contains(mouseX, mouseY) && layout.openIndex() < 0) {
            graphics.renderTooltip(minecraft.font, ScreenSettings.title(), mouseX, mouseY);
        }
        pose.popPose();
    }

    @SubscribeEvent
    static void clicked(ScreenEvent.MouseButtonPressed.Pre event) {
        SideTabs layout = tabs;
        if (layout == null || !isCurrent(event.getScreen())) {
            return;
        }
        double x = event.getMouseX();
        double y = event.getMouseY();
        int button = event.getButton();
        for (int i = 0; i < WIDGETS.size(); i++) {
            AbstractWidget widget = WIDGETS.get(i);
            if (widget.isMouseOver(x, y)) {
                widget.mouseClicked(x, y, button);
                event.setCanceled(true);
                return;
            }
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && layout.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void key(ScreenEvent.KeyPressed.Pre event) {
        SideTabs layout = tabs;
        if (layout != null && isCurrent(event.getScreen())
                && layout.keyPressed(new KeyEvent(event.getKeyCode(), event.getScanCode(), event.getModifiers()))) {
            event.setCanceled(true);
        }
    }

    /** The tab column and open flyout of {@code screen}'s Screen settings tab, for recipe viewers to keep clear of. */
    public static List<Rect2i> areas(Screen screen) {
        SideTabs layout = tabs;
        if (layout == null || !isCurrent(screen)) {
            return List.of();
        }
        List<SideTabs.Rect> rects = layout.areas();
        List<Rect2i> out = new ArrayList<>(rects.size());
        for (SideTabs.Rect rect : rects) {
            out.add(new Rect2i(rect.x(), rect.y(), rect.width(), rect.height()));
        }
        return out;
    }

    /** {@link TabbedScreen#areasOf} or, for another MaxTech screen, the area of its Screen settings tab. */
    public static List<Rect2i> tabAreasOf(Screen screen) {
        List<Rect2i> own = TabbedScreen.areasOf(screen);
        return own.isEmpty() ? areas(screen) : own;
    }

    /** The column as a layout-check box, null when {@code screen} has none. */
    static LayoutCheck.@Nullable Box box(Screen screen) {
        SideTabs layout = tabs;
        if (layout == null || !isCurrent(screen)) {
            return null;
        }
        SideTabs.Rect rect = layout.columnRect();
        return new LayoutCheck.Box(NAME, rect.x(), rect.y(), rect.width(), rect.height());
    }
}
