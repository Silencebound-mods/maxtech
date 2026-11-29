package dev.silencebound.maxtech.storage.display.client;

/**
 * Where an item count screen's icon goes: it sits left of the value, as tall as the value's text, and is capped by the
 * area so it scales from a single panel up to a big wall without crowding the number. Pure math, in blocks.
 */
final class IconLayout {
    /** The icon's size relative to the text's height. */
    static final float TEXT_RATIO = 1.0F;
    /** At most this share of the area's height. */
    static final float MAX_HEIGHT_SHARE = 0.5F;
    /** At most this share of the area's width. */
    static final float MAX_WIDTH_SHARE = 0.25F;
    /** The gap to the text, relative to the icon's size. */
    static final float GAP_RATIO = 0.25F;

    private IconLayout() {
    }

    /** The icon's size for a value drawn {@code textHeight} tall in an area {@code areaWidth} by {@code areaHeight}. */
    static float size(float textHeight, float areaWidth, float areaHeight) {
        return Math.max(0, Math.min(textHeight * TEXT_RATIO,
                Math.min(areaHeight * MAX_HEIGHT_SHARE, areaWidth * MAX_WIDTH_SHARE)));
    }

    /** The width the icon takes with its gap; 0 for no icon (size 0). */
    static float reserve(float size) {
        return size * (1 + GAP_RATIO);
    }

    /** The bottom of an icon of {@code size} centred on text whose bottom is {@code base} and height {@code height}. */
    static float y(float base, float height, float size) {
        return base + height / 2 - size / 2;
    }
}
