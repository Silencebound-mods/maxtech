package dev.silencebound.maxtech.lib.api.client.gui.input;

/**
 * What pressed a button: a mouse click or a key (enter or space on a focused button), with the modifier keys held at
 * the time. Buttons such as {@code AccentButton.dynamic} pass one to their action, so an action can take larger steps
 * with shift held. A plain value, made by Lib from the game's input event; client thread, like the widgets.
 *
 * @param input
 *            the mouse button (0 left, 1 right, 2 middle) when {@code mouse}, else the GLFW key code
 * @param modifiers
 *            the GLFW modifier bits: 1 shift, 2 control, 4 alt, 8 super
 * @param mouse
 *            whether a mouse click pressed the button
 */
public record ButtonPress(int input, int modifiers, boolean mouse) {
    private static final int SHIFT = 1;
    private static final int CONTROL = 2;
    private static final int ALT = 4;

    /** Whether shift was held. */
    public boolean hasShiftDown() {
        return (modifiers & SHIFT) != 0;
    }

    /** Whether control was held. */
    public boolean hasControlDown() {
        return (modifiers & CONTROL) != 0;
    }

    /** Whether alt was held. */
    public boolean hasAltDown() {
        return (modifiers & ALT) != 0;
    }
}
