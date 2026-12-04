package dev.silencebound.maxtech.lib.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.client.gui.accent.GuiSettings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Runs {@link LayoutCheck} on every MaxTech screen in the first frame after it lays itself out (opening, resizing,
 * rebuilding its widgets), in dev runs only, and logs each problem once: a container screen's panel, a widget or a run
 * of text that leaves the window, and widgets and runs of text that overlap or lie less than
 * {@link LayoutCheck#MIN_GAP} apart. The runs of text are the ones {@code TextScale} draws in that frame. It only reads
 * the screen, so it cannot change what players see; FML reports production for every game started from a built jar, so
 * players never run it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class LayoutCheckClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACKAGE = "dev.silencebound.maxtech.";
    /** Problems already logged, so a screen that rebuilds every frame does not flood the log. */
    private static final Set<String> REPORTED = new HashSet<>();
    /** The screen laid out since its last check; null when none waits. */
    private static @Nullable Screen pending;

    private LayoutCheckClient() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void laidOut(ScreenEvent.Init.Post event) {
        if (FMLEnvironment.production) {
            return;
        }
        Screen screen = event.getScreen();
        pending = screen.getClass().getName().startsWith(PACKAGE) ? screen : null;
    }

    // The instance that was laid out is meant, not an equal one.
    @SuppressWarnings("ReferenceEquality")
    private static boolean isPending(Screen screen) {
        return screen == pending;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void drawing(ScreenEvent.Render.Pre event) {
        if (isPending(event.getScreen())) {
            LayoutCheck.recordTexts();
        } else {
            // A frame that never reached Render.Post must not leave recording on.
            LayoutCheck.stopTexts();
        }
    }

    // Before the settings button and popovers draw, so their text is not taken for the screen's.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void drawn(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!isPending(screen)) {
            return;
        }
        pending = null;
        check(screen, LayoutCheck.stopTexts());
    }

    /**
     * The screen's own and vanilla's widgets. Other mods add widgets to every screen (FTB Library's sidebar buttons,
     * the recipe viewers' buttons) where the player or their config put them, so a clash with one is not a layout
     * fault.
     */
    private static List<GuiEventListener> ownChildren(Screen screen) {
        List<GuiEventListener> own = new ArrayList<>();
        for (GuiEventListener child : screen.children()) {
            String name = child.getClass().getName();
            if (name.startsWith(PACKAGE) || name.startsWith("net.minecraft.")) {
                own.add(child);
            }
        }
        return own;
    }

    private static void check(Screen screen, List<LayoutCheck.Box> texts) {
        List<LayoutCheck.Box> panels = screen instanceof AbstractContainerScreen<?> container
                ? List.of(new LayoutCheck.Box("panel", container.getGuiLeft(), container.getGuiTop(),
                        container.getXSize(), container.getYSize()))
                : List.of();
        List<LayoutCheck.Box> widgets = new ArrayList<>(LayoutCheck.widgets(ownChildren(screen)));
        LayoutCheck.Box settings = GuiSettings.button();
        if (settings != null) {
            widgets.add(settings);
        }
        List<String> problems = new ArrayList<>(
                LayoutCheck.problems(screen.width, screen.height, panels, widgets, texts));
        if (settings == null && !screen.getClass().getSimpleName().equals("ScreenshotScreen")) {
            problems.add(GuiSettings.NAME + " has no free spot");
        }
        for (String problem : problems) {
            String line = screen.getClass().getSimpleName() + " at " + screen.width + "x" + screen.height + ": "
                    + problem;
            if (REPORTED.add(line)) {
                LOGGER.warn("Layout check: {}", line);
            }
        }
    }
}
