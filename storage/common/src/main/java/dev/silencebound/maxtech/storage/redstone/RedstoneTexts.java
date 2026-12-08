package dev.silencebound.maxtech.storage.redstone;

import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The redstone mode's player-facing texts (B09 item 9): the modes' and pulse overflows' names and hints, the menus' and
 * Jade's lines. Storage keeps its own wording ("works", "operation") over Lib's machine texts ("runs").
 */
public final class RedstoneTexts {
    private static final String PREFIX = "gui." + MaxtechStorage.MOD_ID + ".redstone.";
    /** "Redstone: %s", the item tooltip and the menu's caption. */
    public static final String LINE_KEY = PREFIX + "line";
    /** "Redstone", the caption above the mode's button. */
    public static final String CAPTION_KEY = PREFIX + "caption";
    /** "Extra pulses", the caption above the pulse overflow's button. */
    public static final String OVERFLOW_CAPTION_KEY = PREFIX + "overflow";
    /** Jade and the status: inactive, waiting for a signal. */
    public static final String WAITS_FOR_SIGNAL_KEY = PREFIX + "waits_for_signal";
    /** Jade and the status: inactive while it has a signal. */
    public static final String HAS_SIGNAL_KEY = PREFIX + "has_signal";
    /** The status of a device in pulse mode. */
    public static final String WAITS_FOR_PULSE_KEY = PREFIX + "waits_for_pulse";

    static {
        ModContent.CONTENT.translation(key(RedstoneMode.IGNORE), "Ignore");
        ModContent.CONTENT.translation(key(RedstoneMode.WITH_SIGNAL), "With signal");
        ModContent.CONTENT.translation(key(RedstoneMode.WITHOUT_SIGNAL), "Without signal");
        ModContent.CONTENT.translation(key(RedstoneMode.PULSE), "Pulse");
        ModContent.CONTENT.translation(hintKey(RedstoneMode.IGNORE), "Works whatever the signal");
        ModContent.CONTENT.translation(hintKey(RedstoneMode.WITH_SIGNAL), "Works only while it gets a signal");
        ModContent.CONTENT.translation(hintKey(RedstoneMode.WITHOUT_SIGNAL), "Works only while it gets no signal");
        ModContent.CONTENT.translation(hintKey(RedstoneMode.PULSE), "One operation per redstone pulse");
        ModContent.CONTENT.translation(key(PulseOverflow.DROP), "Drop");
        ModContent.CONTENT.translation(key(PulseOverflow.QUEUE), "Queue");
        ModContent.CONTENT.translation(hintKey(PulseOverflow.DROP), "A pulse while another waits is ignored");
        ModContent.CONTENT.translation(hintKey(PulseOverflow.QUEUE),
                "Each pulse adds an operation, up to " + RedstoneControl.MAX_QUEUED + " waiting");
        ModContent.CONTENT.translation(LINE_KEY, "Redstone: %s");
        ModContent.CONTENT.translation(CAPTION_KEY, "Redstone");
        ModContent.CONTENT.translation(OVERFLOW_CAPTION_KEY, "Extra pulses");
        ModContent.CONTENT.translation(WAITS_FOR_SIGNAL_KEY, "Inactive: waits for a redstone signal");
        ModContent.CONTENT.translation(HAS_SIGNAL_KEY, "Inactive: has a redstone signal");
        ModContent.CONTENT.translation(WAITS_FOR_PULSE_KEY, "Waits for a redstone pulse");
    }

    private RedstoneTexts() {
    }

    /** Loads the class during mod construction so the texts above are declared. */
    public static void init() {
    }

    /** The lang key of {@code mode}'s short name in Storage's menus and tooltips. */
    public static String key(RedstoneMode mode) {
        return PREFIX + mode.serializedName();
    }

    /** The lang key of the line that says what {@code mode} does. */
    public static String hintKey(RedstoneMode mode) {
        return key(mode) + ".hint";
    }

    /** The lang key of {@code overflow}'s short name. */
    public static String key(PulseOverflow overflow) {
        return PREFIX + "overflow." + overflow.serializedName();
    }

    /** The lang key of the line that says what {@code overflow} does. */
    public static String hintKey(PulseOverflow overflow) {
        return key(overflow) + ".hint";
    }

    /** "Redstone: With signal". */
    public static Component line(RedstoneMode mode) {
        return Component.translatable(LINE_KEY, Component.translatable(key(mode)));
    }

    /** Why {@code redstone}'s device does not work now: waits for a signal or has one; null while it is active. */
    public static @Nullable Component inactiveReason(DeviceRedstone redstone) {
        if (!redstone.inactive()) {
            return null;
        }
        return Component.translatable(redstone.powered() ? HAS_SIGNAL_KEY : WAITS_FOR_SIGNAL_KEY);
    }
}
