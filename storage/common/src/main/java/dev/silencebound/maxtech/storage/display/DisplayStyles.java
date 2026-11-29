package dev.silencebound.maxtech.storage.display;

/**
 * The arithmetic of the styled faces ({@link DisplayMode#styled()}), apart from drawing so it can be tested. Pure,
 * allocation-free except parsing, any thread.
 */
public final class DisplayStyles {
    /** A change of less than this share of the larger value counts as steady (per mille). */
    private static final int STEADY_PER_MILLE = 20;
    private static final String SUFFIXES = "kMGTP";

    private DisplayStyles() {
    }

    /** What counts as full: the target, else the source's maximum, else the window's peak; 0 when none is known. */
    public static long reference(long target, long max, long peak) {
        return target > 0 ? target : max > 0 ? max : Math.max(0, peak);
    }

    /** {@code value} as a share of {@code reference} from 0 to 1; 0 without a reference. */
    public static double fraction(long value, long reference) {
        return reference <= 0 ? 0 : Math.clamp((double) value / reference, 0, 1);
    }

    /** Where the value is heading from {@code first} to {@code last}: 1 up, -1 down, 0 steady (within 2 percent). */
    public static int trend(long first, long last) {
        long span = Math.max(Math.abs(first), Math.abs(last));
        long change = last - first;
        return Math.abs(change) * 1000 <= span * STEADY_PER_MILLE ? 0 : change > 0 ? 1 : -1;
    }

    /**
     * The light's tone ({@link ScreenRows#GOOD}, {@link ScreenRows#WARN} or {@link ScreenRows#BAD}) for {@code percent}
     * full under {@code style}'s thresholds.
     */
    public static int tone(double percent, StyleSettings style) {
        if (style.lowBad()) {
            return percent <= style.bad()
                    ? ScreenRows.BAD
                    : percent <= style.warn() ? ScreenRows.WARN : ScreenRows.GOOD;
        }
        return percent >= style.bad() ? ScreenRows.BAD : percent >= style.warn() ? ScreenRows.WARN : ScreenRows.GOOD;
    }

    /**
     * Reads a typed amount: digits with optional thousands commas, a decimal part of up to three digits and a k, M, G,
     * T or P suffix ({@code 2000}, {@code 2,000}, {@code 1.5k}). Blank is 0 (no target). Returns -1 for anything else
     * or an amount above {@link StyleSettings#MAX_TARGET}.
     */
    public static long parseAmount(String text) {
        String s = text.strip().replace(",", "");
        if (s.isEmpty()) {
            return 0;
        }
        long unit = 1;
        int at = SUFFIXES.indexOf(s.charAt(s.length() - 1));
        if (at < 0 && s.charAt(s.length() - 1) == 'K') {
            at = 0;
        }
        if (at >= 0) {
            for (int i = 0; i <= at; i++) {
                unit *= 1000;
            }
            s = s.substring(0, s.length() - 1);
        }
        int dot = s.indexOf('.');
        String whole = dot < 0 ? s : s.substring(0, dot);
        String fraction = dot < 0 ? "" : s.substring(dot + 1);
        if ((whole.isEmpty() && fraction.isEmpty()) || !digits(whole) || !digits(fraction) || fraction.length() > 3) {
            return -1;
        }
        try {
            long amount = whole.isEmpty() ? 0 : Math.multiplyExact(Long.parseLong(whole), unit);
            if (!fraction.isEmpty()) {
                long scale = fraction.length() == 1 ? 10 : fraction.length() == 2 ? 100 : 1000;
                amount = Math.addExact(amount, Long.parseLong(fraction) * unit / scale);
            }
            return amount > StyleSettings.MAX_TARGET ? -1 : amount;
        } catch (ArithmeticException | NumberFormatException e) {
            return -1;
        }
    }

    private static boolean digits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }
}
