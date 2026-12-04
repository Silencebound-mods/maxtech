package dev.silencebound.maxtech.storage.crafting.book;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book's list grouped by output (finding design, item 2): one group per main output, in the order the
 * outputs first come in the sorted list, with one variant per way to make it. Recipes that are the same (same worker,
 * inputs and outputs) and come from different mods collapse into one variant that names every source mod; the variant
 * shown is the one the book holds, else the first. Variants are ordered by the network's preferred machines, then as
 * they came. Generic over the row type, so the rules are tested without a game. Pure; any thread.
 */
public final class BookGroups {
    private BookGroups() {
    }

    /**
     * One way to make a group's output.
     *
     * @param row
     *            the row shown for it
     * @param sources
     *            the mods its recipe comes from, sorted; several when identical recipes collapsed, empty for a recipe
     *            without a game recipe
     * @param rank
     *            its place in the preferred machines, {@link BookPreferences#UNRANKED} when none
     */
    public record Variant<T>(T row, List<String> sources, int rank) {
        public Variant {
            sources = List.copyOf(sources);
        }
    }

    /** One output and its variants, best first; never empty. */
    public record Group<T>(List<Variant<T>> variants) {
        public Group {
            variants = List.copyOf(variants);
        }
    }

    /** How the rows are read. */
    public interface Reader<T> {
        /** The main output the row is grouped by. */
        Object output(T row);

        /** What makes two rows the same recipe: worker, mode, inputs and outputs. */
        Object signature(T row);

        /** The mod the row's game recipe comes from, or null. */
        @Nullable
        String source(T row);

        /** Its place in the preferred machines. */
        int rank(T row);

        /** Whether the row is the one to show when identical ones collapse (the book holds it). */
        boolean held(T row);
    }

    /** {@code rows}, as sorted, grouped by output with identical recipes collapsed. */
    public static <T> List<Group<T>> group(List<T> rows, Reader<T> reader) {
        Map<Object, Map<Object, List<T>>> byOutput = new LinkedHashMap<>();
        for (T row : rows) {
            byOutput.computeIfAbsent(reader.output(row), key -> new LinkedHashMap<>())
                    .computeIfAbsent(reader.signature(row), key -> new ArrayList<>(1)).add(row);
        }
        List<Group<T>> groups = new ArrayList<>(byOutput.size());
        for (Map<Object, List<T>> same : byOutput.values()) {
            List<Variant<T>> variants = new ArrayList<>(same.size());
            for (List<T> identical : same.values()) {
                variants.add(collapse(identical, reader));
            }
            // Stable: equal ranks keep the order of the sorted list.
            variants.sort(Comparator.comparingInt(Variant::rank));
            groups.add(new Group<>(variants));
        }
        return groups;
    }

    private static <T> Variant<T> collapse(List<T> identical, Reader<T> reader) {
        T shown = identical.getFirst();
        for (T row : identical) {
            if (reader.held(row)) {
                shown = row;
                break;
            }
        }
        TreeSet<String> sources = new TreeSet<>();
        int rank = BookPreferences.UNRANKED;
        for (T row : identical) {
            String source = reader.source(row);
            if (source != null) {
                sources.add(source);
            }
            rank = Math.min(rank, reader.rank(row));
        }
        return new Variant<>(shown, new ArrayList<>(sources), rank);
    }

    /**
     * How many of each group's {@code variants} a page sends with {@code budget} entries: each group one, then the
     * first groups as many as they have, up to {@code most}, while the budget lasts.
     */
    public static int[] sent(int[] variants, int budget, int most) {
        int[] sent = new int[variants.length];
        int left = budget;
        for (int g = 0; g < variants.length; g++) {
            int after = variants.length - g - 1;
            sent[g] = Math.max(1, Math.min(Math.min(variants[g], most), left - after));
            left -= sent[g];
        }
        return sent;
    }

    /** Reads with functions; for tests and simple callers. */
    public static <T> Reader<T> reader(Function<T, Object> output, Function<T, Object> signature,
            Function<T, @Nullable String> source, ToIntFunction<T> rank, Predicate<T> held) {
        return new Reader<>() {
            @Override
            public Object output(T row) {
                return output.apply(row);
            }

            @Override
            public Object signature(T row) {
                return signature.apply(row);
            }

            @Override
            public @Nullable String source(T row) {
                return source.apply(row);
            }

            @Override
            public int rank(T row) {
                return rank.applyAsInt(row);
            }

            @Override
            public boolean held(T row) {
                return held.test(row);
            }
        };
    }
}
