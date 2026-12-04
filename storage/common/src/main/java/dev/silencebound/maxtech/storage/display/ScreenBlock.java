package dev.silencebound.maxtech.storage.display;

/**
 * A block entity other than a display panel that shows a screen of its own (side -1 in screen payloads), such as a
 * hologram projector: the screen payloads land in its {@link #view} and the settings screen's client reads its
 * {@link #settings}.
 */
public interface ScreenBlock {
    /** What the client knows of the screen; client side. */
    DisplayView view();

    /** The settings the screen shows. */
    DisplaySettings settings();
}
