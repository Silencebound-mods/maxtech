package dev.silencebound.maxtech.storage.display.client;

import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;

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
    /** The title row's icon relative to the row's text height. */
    static final float LABEL_RATIO = 1.3F;
    /** The gap to the text, relative to the icon's size. */
    static final float GAP_RATIO = 0.25F;

    /** Where a mode draws the icon. */
    enum Place {
        /** Left of the value, on the faces that show a number. */
        VALUE,
        /** In the title row, left of the source name, on the faces that draw a chart, dial or sentence. */
        LABEL,
        /** Not drawn. */
        NONE
    }

    private IconLayout() {
    }

    /**
     * Where the screen draws the icon for {@code mode} with {@code source}, as {@link ScreenPainter#submit} lays it
     * out.
     */
    static Place place(DisplayMode mode, DisplaySourceKind source) {
        DisplayMode drawn = mode.drawnFor(source) ? mode : DisplayMode.VALUE;
        return switch (drawn) {
            case VALUE, BIG, PROGRESS, LIGHT -> Place.VALUE;
            case TICKER -> Place.NONE;
            default -> Place.LABEL;
        };
    }

    /** The icon's size in the title row, whose text is {@code label} tall, on a screen {@code areaWidth} wide. */
    static float labelSize(float label, float areaWidth) {
        return size(label * LABEL_RATIO, areaWidth, label * 2);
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
