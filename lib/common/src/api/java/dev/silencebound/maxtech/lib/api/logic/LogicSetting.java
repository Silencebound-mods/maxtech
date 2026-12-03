package dev.silencebound.maxtech.lib.api.logic;

import java.util.HashSet;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * One setting a node type offers. A setting with the same name as an input port is what that input reads while no wire
 * goes into it. Immutable.
 *
 * @param name
 *            the setting's name, by the rules of {@link LogicPort#name()}; stable across versions, since saved rules
 *            name it
 * @param kind
 *            what it holds
 * @param min
 *            for numbers, the smallest value; a saved value outside the bounds is clamped. 0 for flags and choices
 * @param max
 *            for numbers, the largest value; 1 for flags, the last choice's index for choices
 * @param defaultValue
 *            for numbers and flags (1 is yes), the value of an unset setting; for choices, the default's index
 * @param choices
 *            for choices, the choice ids in order (their lang keys are the host's); empty for every other kind
 * @param required
 *            whether the rule is incomplete while the setting is unset (or empty text)
 * @param nameKey
 *            the lang key of the setting's player-facing name
 */
@ApiStatus.Experimental
public record LogicSetting(String name, LogicSettingKind kind, long min, long max, long defaultValue,
        List<String> choices, boolean required, String nameKey) {
    /** Most characters of a text setting. */
    public static final int MAX_TEXT = 128;
    /** Most characters of a label. */
    public static final int MAX_LABEL = 32;
    /** Counts and thresholds stay well inside a long so sums and steps never overflow. */
    public static final long MAX_NUMBER = Long.MAX_VALUE / 16;

    /**
     * Throws {@link IllegalArgumentException} for a bad name or empty lang key, {@code min > max}, a default outside
     * the bounds (numbers, flags, choices), flag bounds other than 0 to 1, choices on a kind other than
     * {@link LogicSettingKind#CHOICE}, or a choice setting whose bounds do not span its distinct choices.
     */
    public LogicSetting {
        choices = List.copyOf(choices);
        LogicPort.checkName(name, "Setting");
        if (nameKey.isEmpty()) {
            throw new IllegalArgumentException("Setting " + name + " has no lang key");
        }
        if (min > max) {
            throw new IllegalArgumentException("Setting " + name + " has min " + min + " above max " + max);
        }
        boolean bounded = kind == LogicSettingKind.NUMBER || kind == LogicSettingKind.FLAG
                || kind == LogicSettingKind.CHOICE;
        if (bounded && (defaultValue < min || defaultValue > max)) {
            throw new IllegalArgumentException(
                    "Setting " + name + " has default " + defaultValue + " outside " + min + " to " + max);
        }
        if (kind == LogicSettingKind.FLAG && (min != 0 || max != 1)) {
            throw new IllegalArgumentException("Flag setting " + name + " must range from 0 to 1");
        }
        if (kind == LogicSettingKind.CHOICE) {
            if (choices.isEmpty() || min != 0 || max != choices.size() - 1
                    || new HashSet<>(choices).size() != choices.size()) {
                throw new IllegalArgumentException(
                        "Choice setting " + name + " needs distinct choices and bounds 0 to their count - 1");
            }
        } else if (!choices.isEmpty()) {
            throw new IllegalArgumentException("Only a choice setting has choices, not " + name);
        }
    }

    /** A number setting from {@code min} to {@code max}. */
    public static LogicSetting number(String name, long min, long max, long defaultValue, String nameKey) {
        return new LogicSetting(name, LogicSettingKind.NUMBER, min, max, defaultValue, List.of(), false, nameKey);
    }

    /** A yes/no setting. */
    public static LogicSetting flag(String name, boolean defaultValue, String nameKey) {
        return new LogicSetting(name, LogicSettingKind.FLAG, 0, 1, defaultValue ? 1 : 0, List.of(), false, nameKey);
    }

    /** A choice among {@code choices}, the first one by default. */
    public static LogicSetting choice(String name, List<String> choices, String nameKey) {
        return new LogicSetting(name, LogicSettingKind.CHOICE, 0, choices.size() - 1, 0, choices, false, nameKey);
    }

    /** A text setting. */
    public static LogicSetting text(String name, boolean required, String nameKey) {
        return new LogicSetting(name, LogicSettingKind.TEXT, 0, 0, 0, List.of(), required, nameKey);
    }
}
