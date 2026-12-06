package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The chance that one cycle of a specimen succeeds (Farms PRD 9), in basis points (1/100 of a percent). The curve is a
 * table of stability and percent points ({@code success.curve}, default {@code 1=25, 5=50, 10=75}), linear between
 * points and flat before the first and after the last; it is the curve of a class I mob. A higher class starts at its
 * own chance ({@code success.startII} to {@code startV}), which shifts the whole curve down by its distance to the
 * table's first point. The result is clamped to 0 and the cap ({@code success.maxPercent}, the vat tier maximum). Each
 * cycle pays its cost whether it succeeds or not. Immutable and pure; any thread.
 */
public final class SuccessCurve {
    /** Basis points in 100 %. */
    public static final int CERTAIN = 10_000;

    /** The table's stabilities, ascending, at least one. */
    private final int[] stabilities;
    /** The chance at each stability, in percent. */
    private final int[] percents;

    private SuccessCurve(int[] stabilities, int[] percents) {
        this.stabilities = stabilities;
        this.percents = percents;
    }

    /**
     * Parses a table such as {@code 1=25, 5=50, 10=75}: stability and percent pairs, stabilities 1 or more and each
     * named once, percents 0 to 100, in any order. Empty when the text is not such a table.
     */
    public static Optional<SuccessCurve> parse(String text) {
        if (text.isBlank()) {
            return Optional.empty();
        }
        TreeMap<Integer, Integer> points = new TreeMap<>();
        for (String part : text.split(",", -1)) {
            String[] pair = part.split("=", -1);
            if (pair.length != 2) {
                return Optional.empty();
            }
            int stability;
            int percent;
            try {
                stability = Integer.parseInt(pair[0].trim());
                percent = Integer.parseInt(pair[1].trim());
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
            if (stability < 1 || percent < 0 || percent > 100 || points.put(stability, percent) != null) {
                return Optional.empty();
            }
        }
        int[] stabilities = new int[points.size()];
        int[] percents = new int[points.size()];
        int i = 0;
        for (var point : points.entrySet()) {
            stabilities[i] = point.getKey();
            percents[i] = point.getValue();
            i++;
        }
        return Optional.of(new SuccessCurve(stabilities, percents));
    }

    /** Whether {@code text} is a valid table; the config's validator. */
    public static boolean isValid(String text) {
        return parse(text).isPresent();
    }

    /** The class I chance at {@code stability} in basis points, before the cap. */
    public int basisPoints(int stability) {
        int last = stabilities.length - 1;
        if (stability <= stabilities[0]) {
            return percents[0] * 100;
        }
        if (stability >= stabilities[last]) {
            return percents[last] * 100;
        }
        int upper = 1;
        while (stabilities[upper] < stability) {
            upper++;
        }
        int g0 = stabilities[upper - 1];
        int g1 = stabilities[upper];
        int p0 = percents[upper - 1] * 100;
        int p1 = percents[upper] * 100;
        return p0 + (p1 - p0) * (stability - g0) / (g1 - g0);
    }

    /**
     * The chance of a {@code danger} specimen at {@code stability}, in basis points: the class I curve shifted by
     * {@code startPercent - } the first point, clamped to 0 and {@code maxPercent}. {@code startPercent} is ignored for
     * class I, whose start is the table's first point.
     */
    public int chance(int stability, DangerClass danger, int startPercent, int maxPercent) {
        int shift = danger == DangerClass.I ? 0 : (startPercent - percents[0]) * 100;
        int cap = Math.clamp(maxPercent, 0, 100) * 100;
        return Math.clamp(basisPoints(stability) + shift, 0, cap);
    }
}
