package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The chance that one cycle of a specimen succeeds (Farms PRD 9), in basis points (1/100 of a percent). The curve is a
 * table of generation and percent points ({@code success.curve}, default {@code 1=25, 5=50, 10=75}), linear between
 * points and flat before the first and after the last; it is the curve of a class I mob. A higher class starts at its
 * own chance ({@code success.startII} to {@code startV}), which shifts the whole curve down by its distance to the
 * table's first point. The result is clamped to 0 and the cap ({@code success.maxPercent}, the vat tier maximum). Each
 * cycle pays its cost whether it succeeds or not. Immutable and pure; any thread.
 */
public final class SuccessCurve {
    /** Basis points in 100 %. */
    public static final int CERTAIN = 10_000;

    /** The table's generations, ascending, at least one. */
    private final int[] generations;
    /** The chance at each generation, in percent. */
    private final int[] percents;

    private SuccessCurve(int[] generations, int[] percents) {
        this.generations = generations;
        this.percents = percents;
    }

    /**
     * Parses a table such as {@code 1=25, 5=50, 10=75}: generation and percent pairs, generations 1 or more and each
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
            int generation;
            int percent;
            try {
                generation = Integer.parseInt(pair[0].trim());
                percent = Integer.parseInt(pair[1].trim());
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
            if (generation < 1 || percent < 0 || percent > 100 || points.put(generation, percent) != null) {
                return Optional.empty();
            }
        }
        int[] generations = new int[points.size()];
        int[] percents = new int[points.size()];
        int i = 0;
        for (var point : points.entrySet()) {
            generations[i] = point.getKey();
            percents[i] = point.getValue();
            i++;
        }
        return Optional.of(new SuccessCurve(generations, percents));
    }

    /** Whether {@code text} is a valid table; the config's validator. */
    public static boolean isValid(String text) {
        return parse(text).isPresent();
    }

    /** The class I chance at {@code generation} in basis points, before the cap. */
    public int basisPoints(int generation) {
        int last = generations.length - 1;
        if (generation <= generations[0]) {
            return percents[0] * 100;
        }
        if (generation >= generations[last]) {
            return percents[last] * 100;
        }
        int upper = 1;
        while (generations[upper] < generation) {
            upper++;
        }
        int g0 = generations[upper - 1];
        int g1 = generations[upper];
        int p0 = percents[upper - 1] * 100;
        int p1 = percents[upper] * 100;
        return p0 + (p1 - p0) * (generation - g0) / (g1 - g0);
    }

    /**
     * The chance of a {@code danger} specimen at {@code generation}, in basis points: the class I curve shifted by
     * {@code startPercent - } the first point, clamped to 0 and {@code maxPercent}. {@code startPercent} is ignored for
     * class I, whose start is the table's first point.
     */
    public int chance(int generation, DangerClass danger, int startPercent, int maxPercent) {
        int shift = danger == DangerClass.I ? 0 : (startPercent - percents[0]) * 100;
        int cap = Math.clamp(maxPercent, 0, 100) * 100;
        return Math.clamp(basisPoints(generation) + shift, 0, cap);
    }
}
