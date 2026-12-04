package dev.silencebound.maxtech.storage.crafting.book;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book's search text (finding design, item 5): words and tags like JEI's, every one of them must match.
 * {@code @x} names a mod or a machine, {@code #x} a tag of an output or input, {@code >x} an output and {@code <x} an
 * input; {@code machine:x}, {@code out:x} and {@code in:x} are the long forms of a machine, an output and an input.
 * {@code >#x} and {@code <#x} name a tag of an output or of an input only. A plain word matches an output's name or id
 * or the recipe's id. Double quotes keep spaces in one term ({@code >"iron ingot"}). Everything is compared without
 * case; a tag with nothing after it is left out. Pure; any thread.
 */
public final class BookSearch {
    /** What a term is matched against. */
    public enum Kind {
        /** An output's name or id, or the recipe's id. */
        TEXT,
        /** The mod of the recipe or an output, or the machine. */
        MOD_OR_MACHINE,
        /** The machine (worker) only. */
        MACHINE,
        /** A tag of an output, or an input that is a tag. */
        TAG,
        /** An output's name or id. */
        OUTPUT,
        /** An input's name or id, or its tag. */
        INPUT,
        /** A tag of an output. */
        OUTPUT_TAG,
        /** A tag of an input: the tag it takes or a tag of the key placed in it. */
        INPUT_TAG
    }

    /** One part of the search, lower case and never empty. */
    public record Term(Kind kind, String text) {
    }

    /** One recipe as the search sees it. */
    public interface Subject {
        /** Whether {@code text} (lower case) is found where {@code kind} looks. */
        boolean contains(Kind kind, String text);
    }

    private static final String[] ALIASES = {"machine:", "out:", "in:"};
    private static final Kind[] ALIAS_KINDS = {Kind.MACHINE, Kind.OUTPUT, Kind.INPUT};

    private BookSearch() {
    }

    /** The terms of {@code query}, in order. */
    public static List<Term> parse(String query) {
        List<Term> terms = new ArrayList<>();
        String text = query.toLowerCase(Locale.ROOT);
        int i = 0;
        while (i < text.length()) {
            if (Character.isWhitespace(text.charAt(i))) {
                i++;
                continue;
            }
            boolean quoted = false;
            StringBuilder word = new StringBuilder();
            while (i < text.length() && (quoted || !Character.isWhitespace(text.charAt(i)))) {
                char c = text.charAt(i);
                if (c == '"') {
                    quoted = !quoted;
                } else {
                    word.append(c);
                }
                i++;
            }
            Term term = term(word.toString());
            if (term != null) {
                terms.add(term);
            }
        }
        return terms;
    }

    private static @Nullable Term term(String word) {
        if (word.isEmpty()) {
            return null;
        }
        for (int i = 0; i < ALIASES.length; i++) {
            if (word.startsWith(ALIASES[i])) {
                return of(ALIAS_KINDS[i], word.substring(ALIASES[i].length()));
            }
        }
        return switch (word.charAt(0)) {
            case '@' -> of(Kind.MOD_OR_MACHINE, word.substring(1));
            case '#' -> of(Kind.TAG, word.substring(1));
            case '>' -> of(Kind.OUTPUT, word.substring(1));
            case '<' -> of(Kind.INPUT, word.substring(1));
            default -> of(Kind.TEXT, word);
        };
    }

    private static @Nullable Term of(Kind kind, String text) {
        String stripped = text.strip();
        if (stripped.startsWith("#") && (kind == Kind.OUTPUT || kind == Kind.INPUT)) {
            return of(kind == Kind.OUTPUT ? Kind.OUTPUT_TAG : Kind.INPUT_TAG, stripped.substring(1));
        }
        return stripped.isEmpty() ? null : new Term(kind, stripped);
    }

    /** Whether {@code subject} matches every term; true for no terms. */
    public static boolean matches(List<Term> terms, Subject subject) {
        for (int i = 0; i < terms.size(); i++) {
            Term term = terms.get(i);
            if (!subject.contains(term.kind(), term.text())) {
                return false;
            }
        }
        return true;
    }
}
