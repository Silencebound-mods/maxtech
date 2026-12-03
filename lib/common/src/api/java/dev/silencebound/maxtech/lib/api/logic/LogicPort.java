package dev.silencebound.maxtech.lib.api.logic;

import java.util.regex.Pattern;
import org.jetbrains.annotations.ApiStatus;

/**
 * One input or output of a node type. An input takes at most one wire; an output may feed any number of inputs. An
 * input with a setting of the same name uses that setting while no wire goes into it. Immutable.
 *
 * @param name
 *            the port's name: lower-case letters, digits and {@code _}, at most {@link #MAX_NAME} characters; stable
 *            across versions, since saved wires name it
 * @param type
 *            what the port carries
 * @param required
 *            whether the rule is incomplete without a wire (or a same-named setting) here
 * @param fallback
 *            for a number or yes/no input without a wire or setting, the value it reads (1 is yes)
 * @param nameKey
 *            the lang key of the port's player-facing name
 */
@ApiStatus.Experimental
public record LogicPort(String name, LogicPortType type, boolean required, long fallback, String nameKey) {
    /** Most characters of a port or setting name; saved wires and settings allow no more. */
    public static final int MAX_NAME = 32;
    static final Pattern NAME = Pattern.compile("[a-z0-9_]+");

    /** Throws {@link IllegalArgumentException} for a name that breaks the rules above or an empty lang key. */
    public LogicPort {
        checkName(name, "Port");
        if (nameKey.isEmpty()) {
            throw new IllegalArgumentException("Port " + name + " has no lang key");
        }
    }

    static void checkName(String name, String what) {
        if (name.length() > MAX_NAME || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException(what + " name " + name
                    + " must be lower-case letters, digits and _ (at most " + MAX_NAME + " characters)");
        }
    }
}
