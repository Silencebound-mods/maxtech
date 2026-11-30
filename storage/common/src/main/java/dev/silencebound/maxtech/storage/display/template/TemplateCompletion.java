package dev.silencebound.maxtech.storage.display.template;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Autocomplete for the template editor, apart from the screen so it can be tested: what the word at the cursor is
 * ({@link #at}), the candidates ranked against what is typed ({@link #rank}) and the text an accepted one inserts
 * ({@link #insertion}). The editor supplies the item and tag ids from the client's registries. Pure; runs per
 * keystroke, never per frame.
 */
public final class TemplateCompletion {
    /** Most suggestions shown at once. */
    public static final int LIMIT = 8;
    /** Windows offered after a rate's item. */
    private static final List<String> WINDOWS = List.of("30s", "1m", "5m", "1h");

    /** What the word at the cursor completes. */
    public enum Need {
        /** Nothing: outside braces, a number, or a word with no choices. */
        NONE,
        /** A placeholder, widget or formatting tag name. */
        NAME,
        /** A placeholder name inside a widget's braces. */
        INNER_NAME,
        /** An item id. */
        ITEM,
        /** An item id, or a tag id after {@code #}. */
        ITEM_OR_TAG,
        /** One of {@link Context#choices()}. */
        WORD,
        /** A layout script's widget keyword (or {@code row:}, {@code columns}) at a line's or part's start. */
        KEYWORD
    }

    /**
     * The word at the cursor: what it completes, the part typed so far and where it starts in the text, the fixed
     * choices of a {@link Need#WORD}, and whether an accepted candidate closes the token ({@code }}) or leaves room for
     * another word.
     */
    public record Context(Need need, String prefix, int start, List<String> choices, boolean closes) {
        public static final Context NONE = new Context(Need.NONE, "", 0, List.of(), false);

        public Context {
            choices = List.copyOf(choices);
        }
    }

    private TemplateCompletion() {
    }

    /** What the word before {@code cursor} in {@code text} completes. */
    public static Context at(String text, int cursor) {
        int end = Math.clamp(cursor, 0, text.length());
        int open = openBrace(text, end - 1);
        if (open < 0) {
            return Context.NONE;
        }
        boolean inner = openBrace(text, open - 1) >= 0;
        int wordStart = end;
        while (wordStart > open + 1 && !Character.isWhitespace(text.charAt(wordStart - 1))) {
            wordStart--;
        }
        String prefix = text.substring(wordStart, end);
        String before = text.substring(open + 1, wordStart).trim();
        String[] words = before.isEmpty() ? new String[0] : DisplayTemplate.words(before);
        if (words.length == 0) {
            return new Context(inner ? Need.INNER_NAME : Need.NAME, prefix, wordStart, List.of(), false);
        }
        String name = words[0].toLowerCase(Locale.ROOT);
        int index = words.length;
        return switch (name) {
            case "count" ->
                index == 1 ? new Context(Need.ITEM_OR_TAG, prefix, wordStart, List.of(), true) : Context.NONE;
            case "rate" -> index == 1
                    ? new Context(Need.ITEM_OR_TAG, prefix, wordStart, List.of(), false)
                    : index == 2 ? word(prefix, wordStart, WINDOWS) : Context.NONE;
            case "job" -> index == 1
                    ? new Context(Need.ITEM, prefix, wordStart, List.of(), false)
                    : index == 2 ? word(prefix, wordStart, List.of("progress")) : Context.NONE;
            case "icon" -> index == 1 ? new Context(Need.ITEM, prefix, wordStart, List.of(), true) : Context.NONE;
            case "bytes" -> index == 1 ? word(prefix, wordStart, List.of("used", "free", "percent")) : Context.NONE;
            case "power" -> index == 1 ? word(prefix, wordStart, List.of("stored", "in", "out")) : Context.NONE;
            case "eta" -> index == 1 ? word(prefix, wordStart, List.of("full", "empty")) : Context.NONE;
            case "jobs" -> index == 1 ? word(prefix, wordStart, List.of("running")) : Context.NONE;
            case "alarms" -> index == 1 ? word(prefix, wordStart, List.of("count")) : Context.NONE;
            default -> Context.NONE;
        };
    }

    /**
     * What the word before {@code cursor} in the layout script {@code text} completes: inside braces the placeholders
     * (a text or ticker widget's braces also take the tags), else a widget keyword where one starts (the line's start,
     * after {@code row:} or {@code |}), an item id after {@code icon}, {@code grid} or {@code table}, a count after
     * {@code columns}.
     */
    public static Context atScript(String text, int cursor) {
        int end = Math.clamp(cursor, 0, text.length());
        int lineStart = text.lastIndexOf('\n', end - 1) + 1;
        String before = text.substring(lineStart, end);
        Context inBraces = at(text, end);
        String stripped = before.stripLeading();
        int indent = before.length() - stripped.length();
        boolean row = stripped.regionMatches(true, 0, "row:", 0, 4);
        int partStart = row ? 4 : 0;
        int bar = stripped.lastIndexOf('|');
        if (bar >= 0 && row) {
            partStart = bar + 1;
        }
        String part = stripped.substring(Math.min(partStart, stripped.length()));
        String body = part.stripLeading();
        boolean freeText = body.regionMatches(true, 0, "text ", 0, 5) || body.regionMatches(true, 0, "ticker ", 0, 7);
        if (inBraces.need() != Need.NONE) {
            return inBraces.need() == Need.NAME && !freeText
                    ? new Context(Need.INNER_NAME, inBraces.prefix(), inBraces.start(), List.of(), false)
                    : inBraces;
        }
        int bodyAt = lineStart + indent + partStart + (part.length() - body.length());
        int space = body.indexOf(' ');
        if (space < 0) {
            List<String> words = new ArrayList<>(LayoutScript.WIDGETS);
            if (!row && indent == 0) {
                words.add("row:");
                words.add("columns");
            }
            return new Context(Need.KEYWORD, body, bodyAt, words, false);
        }
        String name = body.substring(0, space).toLowerCase(Locale.ROOT);
        int wordStart = end;
        while (wordStart > lineStart && !Character.isWhitespace(text.charAt(wordStart - 1))) {
            wordStart--;
        }
        String prefix = text.substring(wordStart, end);
        boolean second = body.indexOf(' ', space + 1) < 0;
        return switch (name) {
            case "icon", "blockers", "steps" ->
                second ? new Context(Need.ITEM, prefix, wordStart, List.of(), false) : Context.NONE;
            case "grid", "table" ->
                prefix.startsWith("{") ? Context.NONE : new Context(Need.ITEM, prefix, wordStart, List.of(), false);
            case "columns" -> word(prefix, wordStart, List.of("1", "2", "3", "4"));
            default -> Context.NONE;
        };
    }

    private static Context word(String prefix, int start, List<String> choices) {
        return new Context(Need.WORD, prefix, start, choices, true);
    }

    /**
     * The brace still open at or before {@code from} on its line (an unescaped {@code {} with no {@code }} closing it
     * before {@code from}); -1 without one.
     */
    private static int openBrace(String text, int from) {
        int closed = 0;
        for (int i = from; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '\n') {
                return -1;
            }
            if ((c != '{' && c != '}') || escaped(text, i)) {
                continue;
            }
            if (c == '}') {
                closed++;
            } else if (closed > 0) {
                closed--;
            } else {
                return i;
            }
        }
        return -1;
    }

    /** Whether the character at {@code at} follows an odd number of backslashes. */
    private static boolean escaped(String text, int at) {
        int slashes = 0;
        for (int i = at - 1; i >= 0 && text.charAt(i) == '\\'; i--) {
            slashes++;
        }
        return slashes % 2 == 1;
    }

    /** The names a {@link Need#NAME} offers: placeholders, widgets, colours and the other tags. */
    public static List<String> names() {
        List<String> out = new ArrayList<>(DisplayTemplate.NAMES);
        out.addAll(DisplayTemplate.WIDGETS);
        for (DisplayTemplate.Colour colour : DisplayTemplate.Colour.values()) {
            out.add(colour.tag());
        }
        out.addAll(DisplayTemplate.TAGS);
        return out;
    }

    /**
     * At most {@code limit} of {@code candidates} that match {@code prefix} (ignoring case), best first: those that
     * start with it, then those whose path (after the namespace) starts with it, then those with a word of the path
     * (after {@code _} or {@code /}) starting with it, then any that contain it; shorter first within each, then
     * alphabetical. An empty prefix matches everything.
     */
    public static List<String> rank(String prefix, List<String> candidates, int limit) {
        String typed = prefix.toLowerCase(Locale.ROOT);
        List<String> best = new ArrayList<>(limit + 1);
        int[] scores = new int[limit + 1];
        for (int i = 0; i < candidates.size(); i++) {
            String candidate = candidates.get(i);
            int score = score(typed, candidate);
            if (score < 0) {
                continue;
            }
            int at = best.size();
            while (at > 0 && better(score, candidate, scores[at - 1], best.get(at - 1))) {
                at--;
            }
            if (at >= limit) {
                continue;
            }
            best.add(at, candidate);
            System.arraycopy(scores, at, scores, at + 1, best.size() - 1 - at);
            scores[at] = score;
            if (best.size() > limit) {
                best.removeLast();
            }
        }
        return best;
    }

    private static boolean better(int score, String candidate, int otherScore, String other) {
        if (score != otherScore) {
            return score < otherScore;
        }
        if (candidate.length() != other.length()) {
            return candidate.length() < other.length();
        }
        return candidate.compareTo(other) < 0;
    }

    /** How well {@code candidate} matches: 0 best to 3, -1 for no match. */
    static int score(String typed, String candidate) {
        String lower = candidate.toLowerCase(Locale.ROOT);
        if (lower.startsWith(typed)) {
            return 0;
        }
        String bare = typed.startsWith("#") ? typed.substring(1) : typed;
        int colon = lower.indexOf(':');
        if (colon >= 0 && lower.startsWith(bare, colon + 1)) {
            return 1;
        }
        for (int i = Math.max(0, colon + 1); i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c == '_' || c == '/') && lower.startsWith(bare, i + 1)) {
                return 2;
            }
        }
        return lower.contains(bare) ? 3 : -1;
    }

    /**
     * The text accepting {@code candidate} puts in place of the typed prefix: the candidate, then {@code }} when it
     * closes the token or a space for the next word, unless {@code next} (the character after the cursor, 0 at the end)
     * is that already.
     */
    public static String insertion(Context context, String candidate, char next) {
        boolean closes = switch (context.need()) {
            case NAME -> !DisplayTemplate.NAMES.contains(candidate) && !DisplayTemplate.WIDGETS.contains(candidate);
            case INNER_NAME, NONE -> false;
            default -> context.closes();
        };
        char after = closes ? '}' : ' ';
        return next == after ? candidate : candidate + after;
    }
}
