package dev.silencebound.maxtech.lib.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * A Text format node's template, read once when the rule compiles: literal text with {@code {name}} placeholders, each
 * naming one of the node's inputs by the name the node gives it, and {@code {name:short}} for a number in short form
 * ("1.2k"). A placeholder naming no input, an empty one and a lone brace stay as written. {@link #format} fills it in
 * without allocating. Immutable but for the builder it formats into; server thread only.
 */
public final class TextFormat {
    /** What a placeholder takes: the number inputs' index, or this for the text input. */
    public static final int TEXT_INPUT = -1;
    private static final String SHORT = ":short";
    private static final char[] UNITS = {'k', 'M', 'G', 'T', 'P', 'E'};

    /** The literal before each placeholder, then the one after the last. */
    private final String[] literals;
    /** Per placeholder, the number input's index, or {@link #TEXT_INPUT}. */
    private final int[] inputs;
    /** Per placeholder, whether it asked for the short form. */
    private final boolean[] shortForm;
    private final StringBuilder out = new StringBuilder(64);

    private TextFormat(String[] literals, int[] inputs, boolean[] shortForm) {
        this.literals = literals;
        this.inputs = inputs;
        this.shortForm = shortForm;
    }

    /**
     * Reads {@code template}: a placeholder {@code {n}} takes number input {@code i} where {@code numberNames[i]} is
     * {@code n}, or the text input when {@code textName} is {@code n}; names are compared as typed, without spaces
     * around them.
     */
    public static TextFormat parse(String template, String[] numberNames, String textName) {
        List<String> literals = new ArrayList<>();
        List<Integer> inputs = new ArrayList<>();
        List<Boolean> shorts = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int at = 0;
        while (at < template.length()) {
            char c = template.charAt(at);
            int close = c == '{' ? template.indexOf('}', at + 1) : -1;
            if (close < 0) {
                literal.append(c);
                at++;
                continue;
            }
            String inside = template.substring(at + 1, close).strip();
            boolean asShort = inside.endsWith(SHORT);
            String name = asShort ? inside.substring(0, inside.length() - SHORT.length()).strip() : inside;
            int input = input(name, numberNames, textName);
            if (input == Integer.MIN_VALUE) {
                // Not one of the node's inputs: kept as typed, so the player sees the name that did not match.
                literal.append(template, at, close + 1);
            } else {
                literals.add(literal.toString());
                literal.setLength(0);
                inputs.add(input);
                shorts.add(asShort);
            }
            at = close + 1;
        }
        literals.add(literal.toString());
        int[] inputArray = new int[inputs.size()];
        boolean[] shortArray = new boolean[shorts.size()];
        for (int i = 0; i < inputArray.length; i++) {
            inputArray[i] = inputs.get(i);
            shortArray[i] = shorts.get(i);
        }
        return new TextFormat(literals.toArray(new String[0]), inputArray, shortArray);
    }

    private static int input(String name, String[] numberNames, String textName) {
        if (name.isEmpty()) {
            return Integer.MIN_VALUE;
        }
        for (int i = 0; i < numberNames.length; i++) {
            if (numberNames[i].equals(name)) {
                return i;
            }
        }
        return textName.equals(name) ? TEXT_INPUT : Integer.MIN_VALUE;
    }

    /** How many placeholders the template has. */
    public int placeholders() {
        return inputs.length;
    }

    /** Whether some placeholder takes number input {@code input} (or the text, {@link #TEXT_INPUT}). */
    public boolean uses(int input) {
        for (int taken : inputs) {
            if (taken == input) {
                return true;
            }
        }
        return false;
    }

    /**
     * The template filled in with {@code numbers} and {@code text}, in a builder this format reuses: valid until the
     * next call. Allocates nothing.
     */
    public CharSequence format(long[] numbers, CharSequence text) {
        StringBuilder builder = out;
        builder.setLength(0);
        for (int i = 0; i < inputs.length; i++) {
            builder.append(literals[i]);
            int input = inputs[i];
            if (input == TEXT_INPUT) {
                builder.append(text);
            } else if (shortForm[i]) {
                appendShort(builder, numbers[input]);
            } else {
                builder.append(numbers[input]);
            }
        }
        builder.append(literals[inputs.length]);
        return builder;
    }

    /**
     * Appends {@code value} in short form: as it is below 1000, else with one decimal and a unit while that fits in
     * three digits ("1.2k", "12.3k", "123k", "4.5M"), rounded down so it never shows the next unit's 1000.
     */
    public static void appendShort(StringBuilder builder, long value) {
        if (value < 0) {
            builder.append('-');
            // Within the logic number range, so negating never overflows.
            value = -value;
        }
        if (value < 1000) {
            builder.append(value);
            return;
        }
        int unit = -1;
        long scaled = value;
        long tenths = 0;
        while (scaled >= 1000 && unit < UNITS.length - 1) {
            tenths = scaled % 1000 / 100;
            scaled /= 1000;
            unit++;
        }
        builder.append(scaled);
        if (scaled < 100 && tenths > 0) {
            builder.append('.').append(tenths);
        }
        builder.append(UNITS[unit]);
    }
}
