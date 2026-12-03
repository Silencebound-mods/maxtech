package dev.silencebound.maxtech.lib.api.client.gui;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Something drawn over a screen until the player is done with it: a dropdown's list, a status line's details. At most
 * one is open; Lib draws it after the screen (above its widgets, items and tooltips) and gives it the mouse and Escape
 * before the screen, so the widgets underneath never see a click meant for it. A click outside closes it without
 * reaching the screen; so do Escape, the wheel outside it, and the screen closing or laying itself out again. Positions
 * are screen coordinates. Client thread only.
 */
@ApiStatus.Experimental
public interface Popover {
    /** Whether the point is on the popover. */
    boolean contains(double x, double y);

    /** Draws the popover; called every frame while it is open. Must not allocate. */
    void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY);

    /** A click on the popover ({@code button} 0 is left); returns whether it stays open. */
    boolean click(double x, double y, int button);

    /** The wheel turned {@code scrollY} notches over the popover. */
    default void scroll(double x, double y, double scrollY) {
    }

    /** Called once when it closes, whatever closed it. */
    default void closed() {
    }

    /** Opens {@code popover} over the current screen, closing the one open before. */
    static void open(Popover popover) {
        Holder.open(popover, Minecraft.getInstance().screen);
    }

    /** Closes the open popover, if any. */
    static void close() {
        Holder.close();
    }

    /** Whether {@code popover} is the open one. */
    static boolean isOpen(Popover popover) {
        return Holder.same(Holder.current, popover);
    }

    /** Whether any popover is open. */
    static boolean anyOpen() {
        return Holder.current != null;
    }

    /**
     * The one open popover and the screen it belongs to, for Lib's client glue that draws it and routes input to it.
     * Not for mods: use {@link Popover#open} and {@link Popover#close}.
     */
    @ApiStatus.Internal
    final class Holder {
        private static @Nullable Popover current;
        private static @Nullable Screen owner;

        private Holder() {
        }

        static void open(Popover popover, @Nullable Screen screen) {
            close();
            current = popover;
            owner = screen;
        }

        /** Closes the open popover and tells it. */
        public static void close() {
            Popover was = current;
            current = null;
            owner = null;
            if (was != null) {
                was.closed();
            }
        }

        // The very popover instance is meant, not an equal one.
        @SuppressWarnings("ReferenceEquality")
        static boolean same(@Nullable Popover a, Popover b) {
            return a == b;
        }

        // The screen instance the popover was opened on is meant, not an equal one.
        @SuppressWarnings("ReferenceEquality")
        private static @Nullable Popover on(Screen screen) {
            return owner == screen ? current : null;
        }

        /** Draws the popover open on {@code screen}, if any. */
        public static void render(Screen screen, GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
            Popover popover = on(screen);
            if (popover != null) {
                popover.render(graphics, font, mouseX, mouseY);
            }
        }

        /** Gives a click to the popover open on {@code screen}; returns whether the screen must not see it. */
        public static boolean click(Screen screen, double x, double y, int button) {
            Popover popover = on(screen);
            if (popover == null) {
                return false;
            }
            if (!popover.contains(x, y) || !popover.click(x, y, button)) {
                // A popover that picked something closes; one clicked outside closes and swallows the click.
                if (same(current, popover)) {
                    close();
                }
            }
            return true;
        }

        /**
         * Gives the wheel to the popover open on {@code screen}; returns whether the screen must not see it (always,
         * while one is open: outside it the wheel only closes it).
         */
        public static boolean scroll(Screen screen, double x, double y, double scrollY) {
            Popover popover = on(screen);
            if (popover == null) {
                return false;
            }
            if (popover.contains(x, y)) {
                popover.scroll(x, y, scrollY);
                return true;
            }
            // Closes and swallows: a wheel meant to dismiss the list must not also step the widget under it.
            close();
            return true;
        }

        /** Escape closes the popover open on {@code screen}; returns whether it did. */
        public static boolean escape(Screen screen) {
            if (on(screen) == null) {
                return false;
            }
            close();
            return true;
        }
    }
}
