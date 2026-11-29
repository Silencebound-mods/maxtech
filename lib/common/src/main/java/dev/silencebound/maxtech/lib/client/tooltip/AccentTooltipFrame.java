package dev.silencebound.maxtech.lib.client.tooltip;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.List;
import net.minecraft.client.gui.Font;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The accent frame of a themed tooltip: a graphite fill with a one-pixel ring, bright on the top and left and dim on
 * the bottom and right, where vanilla draws its purple frame. Drawn with fills when the tooltip's texture is chosen,
 * before the background sprites, which for {@link #STYLE} are transparent; so it takes any theme's colours without a
 * texture per theme. The tooltip asks for it with an empty {@link RichTooltips.FrameTooltip} element ({@link Marker}).
 */
public final class AccentTooltipFrame {
    /** The tooltip style whose background and frame sprites are transparent. */
    public static final ResourceLocation STYLE = ResourceLocation.fromNamespaceAndPath(MaxtechLib.MOD_ID, "accent");
    /** The fill, as the Accent mockup's graphite. */
    static final int BACKGROUND = 0xF214181C;

    private AccentTooltipFrame() {
    }

    /** The theme of the first frame marker in {@code components}; null for a tooltip without one. */
    public static @Nullable AccentTheme themeOf(List<ClientTooltipComponent> components) {
        for (ClientTooltipComponent component : components) {
            if (component instanceof Marker marker) {
                return marker.theme;
            }
        }
        return null;
    }

    /**
     * Draws the frame around content at ({@code x}, {@code y}) sized as vanilla sizes it: the widest component and the
     * sum of the heights (2 less for a single line).
     */
    public static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y,
            List<ClientTooltipComponent> components, AccentTheme theme) {
        int w = 0;
        int h = components.size() == 1 ? -2 : 0;
        for (ClientTooltipComponent component : components) {
            w = Math.max(w, component.getWidth(font));
            h += component.getHeight();
        }
        // Vanilla's background spans x-4..x+w+3 with the corners cut; its frame ring lies one pixel inside.
        graphics.fill(x - 3, y - 4, x + w + 3, y + h + 4, BACKGROUND);
        graphics.fill(x - 4, y - 3, x - 3, y + h + 3, BACKGROUND);
        graphics.fill(x + w + 3, y - 3, x + w + 4, y + h + 3, BACKGROUND);
        graphics.fill(x - 2, y - 3, x + w + 2, y - 2, theme.barTop());
        graphics.fill(x - 3, y - 2, x - 2, y + h + 2, theme.barTop());
        graphics.fill(x - 2, y + h + 2, x + w + 2, y + h + 3, theme.accentDim());
        graphics.fill(x + w + 2, y - 2, x + w + 3, y + h + 2, theme.accentDim());
    }

    /** The empty element that asks for the frame; it draws nothing and takes no room. */
    public static final class Marker implements ClientTooltipComponent {
        private final AccentTheme theme;

        public Marker(RichTooltips.FrameTooltip tooltip) {
            this.theme = tooltip.theme();
        }

        @Override
        public int getHeight() {
            return 0;
        }

        @Override
        public int getWidth(Font font) {
            return 0;
        }
    }
}
