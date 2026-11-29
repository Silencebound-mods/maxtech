package dev.silencebound.maxtech.storage.display;

import it.unimi.dsi.fastutil.longs.LongList;
import java.util.Arrays;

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

    /** Longest time the ETA face names (a hundred days, in ticks); further out it reads as steady. */
    public static final long ETA_MAX_TICKS = 100L * 24 * 3600 * 20;
    /** Ticks in an hour, the width of one bar of the hourly histogram. */
    public static final long HOUR_TICKS = 72_000;
    /** The duration units of {@link #unit}. */
    public static final int SECONDS = 0;
    public static final int MINUTES = 1;
    public static final int HOURS = 2;
    public static final int DAYS = 3;

    /**
     * Ticks until the value gets where it is heading at the pace it showed from {@code first} to {@code last} over
     * {@code spanTicks}: positive until it reaches {@code reference} (rising), negative until it reaches 0 (falling), 0
     * when it is steady, the window is too short, there is nothing to reach, or it is further off than
     * {@link #ETA_MAX_TICKS}. A value already at the reference counts as nothing left to fill (0).
     */
    public static long eta(long first, long last, long spanTicks, long value, long reference) {
        long change = last - first;
        if (spanTicks <= 0 || trend(first, last) == 0) {
            return 0;
        }
        long left = change > 0 ? reference - value : value;
        if ((change > 0 && reference <= 0) || left <= 0) {
            return 0;
        }
        double ticks = (double) left * spanTicks / Math.abs(change);
        if (ticks > ETA_MAX_TICKS) {
            return 0;
        }
        long whole = Math.max(1, (long) ticks);
        return change > 0 ? whole : -whole;
    }

    /**
     * The unit {@code ticks} is named in: seconds below a minute, minutes below an hour, hours below a day, else days.
     */
    public static int unit(long ticks) {
        long seconds = Math.abs(ticks) / 20;
        return seconds < 60 ? SECONDS : seconds < 3600 ? MINUTES : seconds < 86_400 ? HOURS : DAYS;
    }

    /** {@code ticks} counted in {@code unit} ({@link #unit}), at least 1, rounded up. */
    public static long amount(long ticks, int unit) {
        long per = switch (unit) {
            case SECONDS -> 20L;
            case MINUTES -> 1200L;
            case HOURS -> HOUR_TICKS;
            default -> 24 * HOUR_TICKS;
        };
        return Math.max(1, (Math.abs(ticks) + per - 1) / per);
    }

    /**
     * Averages the points of a chart ({@code ticksPerPoint} apart, oldest first, the newest now) into one bar per hour:
     * {@code sums.length} bars, the newest last, each the mean of the points in its hour, or -1 when it has none.
     * {@code counts} is scratch of the same length.
     */
    public static void hourly(LongList points, int ticksPerPoint, long[] sums, int[] counts) {
        int bars = sums.length;
        Arrays.fill(sums, 0);
        Arrays.fill(counts, 0);
        for (int i = 0; i < points.size(); i++) {
            if (points.getLong(i) == Long.MIN_VALUE) {
                // A gap the recorder left open.
                continue;
            }
            long age = (long) (points.size() - 1 - i) * ticksPerPoint;
            long back = age / HOUR_TICKS;
            if (back >= bars) {
                continue;
            }
            int bar = (int) (bars - 1 - back);
            sums[bar] += points.getLong(i);
            counts[bar]++;
        }
        for (int bar = 0; bar < bars; bar++) {
            sums[bar] = counts[bar] == 0 ? -1 : sums[bar] / counts[bar];
        }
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
