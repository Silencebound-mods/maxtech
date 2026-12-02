package dev.silencebound.maxtech.lib.client.gui;

import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;

/**
 * Draws over items. {@code renderItem} draws at z +150 plus the model's depth, so in 1.21.1 counts, marks and badges
 * drawn at z 0 after an item hide behind block models (26.1 draws in call order). Between {@link #push} and
 * {@link #pop} everything is lifted to vanilla's count z of +200. Client thread only.
 */
public final class OverItems {
    private static final float Z = 200.0F;

    private OverItems() {
    }

    /** Starts drawing over items; pair with {@link #pop}. */
    public static void push(GuiGraphicsExtractor graphics) {
        graphics.graphics().pose().pushPose();
        graphics.graphics().pose().translate(0.0F, 0.0F, Z);
    }

    /** Ends {@link #push}. */
    public static void pop(GuiGraphicsExtractor graphics) {
        graphics.graphics().pose().popPose();
    }
}
