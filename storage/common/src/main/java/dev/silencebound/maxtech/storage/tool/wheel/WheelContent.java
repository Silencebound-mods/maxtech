package dev.silencebound.maxtech.storage.tool.wheel;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;

/** The quick-request wheel's texts and key name. */
public final class WheelContent {
    private static final String PREFIX = MaxtechStorage.MOD_ID + ".";
    /** The key that opens the wheel. */
    public static final String KEY_NAME = "key." + PREFIX + "request_wheel";
    public static final String NONE_KEY = "message." + PREFIX + "wheel.none";
    public static final String UNBOUND_KEY = "message." + PREFIX + "wheel.unbound";
    public static final String NO_ACCESS_KEY = "message." + PREFIX + "wheel.no_access";
    public static final String NO_ROOM_KEY = "message." + PREFIX + "wheel.no_room";
    public static final String EMPTY_KEY = "message." + PREFIX + "wheel.empty";
    public static final String TITLE_KEY = "gui." + PREFIX + "wheel.title";
    public static final String EDIT_KEY = "gui." + PREFIX + "wheel.edit";
    public static final String DONE_KEY = "gui." + PREFIX + "wheel.done";
    public static final String HINT_KEY = "gui." + PREFIX + "wheel.hint";
    public static final String EMPTY_TIP_KEY = "gui." + PREFIX + "wheel.empty_tip";
    public static final String HINT_EDIT_KEY = "gui." + PREFIX + "wheel.hint_edit";
    /** The terminal entry menu's row. */
    public static final String ADD_ENTRY_KEY = "gui." + PREFIX + "wheel.add_entry";
    public static final String ADDED_KEY = "message." + PREFIX + "wheel.added";
    public static final String ALREADY_KEY = "message." + PREFIX + "wheel.already";
    public static final String FULL_KEY = "message." + PREFIX + "wheel.full";

    static {
        ModContent.CONTENT.translation(KEY_NAME, "Open the request wheel");
        ModContent.CONTENT.translation(NONE_KEY, "You carry no pocket uplink");
        ModContent.CONTENT.translation(UNBOUND_KEY, "Your pocket uplink is not bound to a network");
        ModContent.CONTENT.translation(NO_ACCESS_KEY, "The network is out of reach or closed to you");
        ModContent.CONTENT.translation(NO_ROOM_KEY, "Your inventory is full");
        ModContent.CONTENT.translation(EMPTY_KEY, "The network has none of that");
        ModContent.CONTENT.translation(TITLE_KEY, "Request wheel");
        ModContent.CONTENT.translation(EDIT_KEY, "Edit");
        ModContent.CONTENT.translation(DONE_KEY, "Done");
        ModContent.CONTENT.translation(EMPTY_TIP_KEY, "Empty: press Edit to pin an item here");
        ModContent.CONTENT.translation(HINT_KEY, "Click: a stack. Shift: one. Ctrl: fill the inventory");
        ModContent.CONTENT.translation(HINT_EDIT_KEY, "Drop an item on a slot to pin it; right-click clears");
        ModContent.CONTENT.translation(ADD_ENTRY_KEY, "Add to request wheel");
        ModContent.CONTENT.translation(ADDED_KEY, "Added to the request wheel in slot %s");
        ModContent.CONTENT.translation(ALREADY_KEY, "Already on the request wheel in slot %s");
        ModContent.CONTENT.translation(FULL_KEY, "The request wheel is full");
    }

    private WheelContent() {
    }

    /** Loads the class during mod construction so the texts are queued, and registers the payloads. */
    public static void init() {
        RequestWheel.register();
    }
}
