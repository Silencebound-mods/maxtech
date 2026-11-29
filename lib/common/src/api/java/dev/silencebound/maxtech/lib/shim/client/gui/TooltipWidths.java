package dev.silencebound.maxtech.lib.shim.client.gui;

/**
 * Port only: the width of the tooltip being drawn. 26.1 hands it to every {@code ClientTooltipComponent.extractImage};
 * 1.21.1's {@code renderImage} gets no width, so Lib's {@code TooltipClient} sets it from NeoForge's
 * {@code RenderTooltipEvent.Color} (fired with the tooltip's components right before they draw) and a component reads
 * it here. Render thread only.
 */
public final class TooltipWidths {
    private static int current;

    private TooltipWidths() {
    }

    /** Sets the width of the tooltip about to draw. */
    public static void set(int width) {
        current = width;
    }

    /** {@return the width of the tooltip being drawn, at least {@code own}} */
    public static int atLeast(int own) {
        return Math.max(own, current);
    }
}
