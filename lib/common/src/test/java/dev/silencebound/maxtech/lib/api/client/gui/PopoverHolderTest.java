package dev.silencebound.maxtech.lib.api.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How the open popover takes the mouse, the wheel and Escape before the screen under it. */
class PopoverHolderTest {
    /** A 10 x 10 popover at the origin that counts what it was given. */
    private static final class Probe implements Popover {
        boolean stayOpen = true;
        int clicks;
        double scrolled;
        int closed;

        @Override
        public boolean contains(double x, double y) {
            return x >= 0 && y >= 0 && x < 10 && y < 10;
        }

        @Override
        public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        }

        @Override
        public boolean click(double x, double y, int button) {
            clicks++;
            return stayOpen;
        }

        @Override
        public void scroll(double x, double y, double scrollY) {
            scrolled += scrollY;
        }

        @Override
        public void closed() {
            closed++;
        }
    }

    private final Screen screen = new Screen(Component.empty()) {
    };
    private final Probe probe = new Probe();

    @BeforeEach
    void open() {
        Popover.Holder.open(probe, screen);
    }

    @AfterEach
    void closeAll() {
        Popover.close();
    }

    @Test
    void aClickInsideGoesToThePopoverAndNotToTheScreen() {
        assertTrue(Popover.Holder.click(screen, 5, 5, 0), "the screen must not see it");
        assertEquals(1, probe.clicks);
        assertTrue(Popover.isOpen(probe));
    }

    @Test
    void aClickThatPicksClosesIt() {
        probe.stayOpen = false;
        assertTrue(Popover.Holder.click(screen, 5, 5, 0));
        assertFalse(Popover.anyOpen());
        assertEquals(1, probe.closed);
    }

    @Test
    void aClickOutsideClosesItAndIsNotPassedOn() {
        assertTrue(Popover.Holder.click(screen, 50, 50, 0), "swallowed, so the widget beneath does not act");
        assertEquals(0, probe.clicks);
        assertFalse(Popover.anyOpen());
        assertEquals(1, probe.closed);
        assertFalse(Popover.Holder.click(screen, 50, 50, 0), "nothing open: the screen gets it");
    }

    @Test
    void escapeClosesItOnceAndOnlyWhenOpen() {
        assertTrue(Popover.Holder.escape(screen));
        assertFalse(Popover.anyOpen());
        assertFalse(Popover.Holder.escape(screen), "nothing open: Escape is the screen's");
    }

    @Test
    void theWheelInsideScrollsThePopover() {
        assertTrue(Popover.Holder.scroll(screen, 5, 5, -1.0));
        assertEquals(-1.0, probe.scrolled);
        assertTrue(Popover.isOpen(probe));
    }

    @Test
    void theWheelOutsideOnlyClosesIt() {
        assertTrue(Popover.Holder.scroll(screen, 50, 50, -1.0), "swallowed: the widget under it must not step");
        assertEquals(0.0, probe.scrolled);
        assertFalse(Popover.anyOpen());
    }

    @Test
    void aPopoverOnAnotherScreenIsLeftAlone() {
        Screen other = new Screen(Component.empty()) {
        };
        assertFalse(Popover.Holder.click(other, 5, 5, 0));
        assertFalse(Popover.Holder.scroll(other, 5, 5, 1.0));
        assertFalse(Popover.Holder.escape(other));
        assertTrue(Popover.isOpen(probe));
    }
}
