package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.storage.display.top.TopItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * A custom display's template: the face written as text, one screen line per line, with placeholders the server fills
 * in and a few formatting tags. Pure Java and the same on both sides: the server checks a template a player saves and
 * reads its {@link #slots()} in order, the client draws its {@link #lines()} with the values the server sent for those
 * slots. Immutable once parsed.
 *
 * <p>
 * Syntax, everything between braces is a token and its words are split at spaces:
 * <ul>
 * <li>Placeholders: {@code {count <item>}}, {@code {count #<tag>}}, {@code {rate <item or #tag> [window]}} (net change
 * of the stored amount per minute over a window such as {@code 30s}, {@code 5m} or {@code 1h}; 1m without one),
 * {@code {top <N>}} (the N-th most stored item and its count), {@code {bytes used|free|percent}},
 * {@code {power stored|in|out}}, {@code {eta full|empty}} (time until the cells are full or empty at the recent pace),
 * {@code {jobs running}}, {@code {job <item> progress}} (percent done of the newest job for the item) and
 * {@code {alarms count}}. An item or tag id without a namespace means {@code minecraft}.</li>
 * <li>Formatting: the colours {@link Colour} ({@code {cyan}}, {@code {amber}}, ...) and {@code {bold}} open a tag,
 * {@code {/}} closes the newest open one; tags nest, and tags still open at the end of a line close there.
 * {@code {right}} right-aligns the rest of its line, once per line.</li>
 * <li>A backslash before a brace or another backslash shows that character as text.</li>
 * </ul>
 * Anything that does not parse is a {@link Problem} with its line and column; a template with a problem is never saved.
 */
public final class DisplayTemplate {
    /** Longest template, in characters. */
    public static final int MAX_LENGTH = 2048;
    /** Highest line limit the config can set. */
    public static final int MAX_LINES = 64;
    /** Highest placeholder limit the config can set. */
    public static final int MAX_SLOTS = 64;
    /** Longest token between braces. */
    private static final int MAX_TOKEN = 128;
    /** The rate window without one, and its bounds, in ticks. */
    public static final int DEFAULT_WINDOW = 1200;
    public static final int MIN_WINDOW = 200;
    public static final int MAX_WINDOW = 72_000;

    /** Lang key prefix of the problems; each code below is appended. */
    public static final String PROBLEM_KEY = "gui.maxtech_storage.display.template.problem.";

    /** Which items a template may name; the game checks the item registry, tests a fixed set. */
    @FunctionalInterface
    public interface Ids {
        /** Whether {@code id} ({@code namespace:path}) is an item. */
        boolean isItem(String id);
    }

    /** The formatting colours, from Lib's Accent palette; the client maps them to RGB. */
    public enum Colour {
        CYAN, AMBER, GREEN, RED, GOLD, DIM, BRIGHT;

        /** The tag's name, lower case. */
        public String tag() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a placeholder reads. */
    public enum Kind {
        COUNT, RATE, TOP, BYTES_USED, BYTES_FREE, BYTES_PERCENT, POWER_STORED, POWER_IN, POWER_OUT, ETA_FULL, ETA_EMPTY, JOBS_RUNNING, JOB_PROGRESS, ALARMS;

        /** Whether the server must read it on the display's cadence; counts are pushed by their listeners instead. */
        public boolean sampled() {
            return this != COUNT;
        }
    }

    /**
     * One placeholder the server reads.
     *
     * @param target
     *            an item id ({@code namespace:path}), a tag as {@code #namespace:path}, or empty
     * @param number
     *            the rank of {@link Kind#TOP} (from 1), the window of {@link Kind#RATE} in ticks, else 0
     */
    public record Slot(Kind kind, String target, int number) {
        /** Whether the target is a tag. */
        public boolean isTag() {
            return target.startsWith("#");
        }
    }

    /** How a run looks: its colour, null for the screen's accent, and bold. */
    public record Style(@Nullable Colour colour, boolean bold) {
        public static final Style PLAIN = new Style(null, false);
    }

    /** A piece of a line. */
    public sealed interface Run permits Text, Value {
        Style style();
    }

    /** Text as typed; never empty. */
    public record Text(String text, Style style) implements Run {
    }

    /** The value of slot {@code slot}. */
    public record Value(int slot, Style style) implements Run {
    }

    /** One line: the runs before {@code {right}} and those after it (right-aligned); {@code right} empty without. */
    public record Line(List<Run> left, List<Run> right) {
        public Line {
            left = List.copyOf(left);
            right = List.copyOf(right);
        }
    }

    /**
     * Why a template is refused, at line and column {@code line}, {@code column} (from 1).
     *
     * @param code
     *            appended to {@link #PROBLEM_KEY}
     * @param detail
     *            the offending part or limit, the lang entry's {@code %s}
     */
    public record Problem(int line, int column, String code, String detail) {
        public String translationKey() {
            return PROBLEM_KEY + code;
        }
    }

    public static final String EMPTY = "empty";
    public static final String TOO_LONG = "too_long";
    public static final String TOO_MANY_LINES = "too_many_lines";
    public static final String TOO_MANY_SLOTS = "too_many_slots";
    public static final String UNCLOSED = "unclosed";
    public static final String UNKNOWN = "unknown";
    public static final String NOTHING_TO_CLOSE = "nothing_to_close";
    public static final String RIGHT_TWICE = "right_twice";
    public static final String NO_SUCH_ITEM = "no_such_item";
    public static final String BAD_TAG = "bad_tag";
    public static final String BAD_WINDOW = "bad_window";
    /** A placeholder with the wrong words; the detail is the placeholder's name, the lang entry shows its usage. */
    public static final String USAGE = "usage";
    /** Every problem code, for the lang entries. */
    public static final List<String> PROBLEMS = List.of(EMPTY, TOO_LONG, TOO_MANY_LINES, TOO_MANY_SLOTS, UNCLOSED,
            UNKNOWN, NOTHING_TO_CLOSE, RIGHT_TWICE, NO_SUCH_ITEM, BAD_TAG, BAD_WINDOW, USAGE);
    /** The placeholder names, for the usage lines and autocomplete. */
    public static final List<String> NAMES = List.of("count", "rate", "top", "bytes", "power", "eta", "jobs", "job",
            "alarms");

    private final List<Line> lines;
    private final List<Slot> slots;
    private final List<Problem> problems;

    private DisplayTemplate(List<Line> lines, List<Slot> slots, List<Problem> problems) {
        this.lines = List.copyOf(lines);
        this.slots = List.copyOf(slots);
        this.problems = List.copyOf(problems);
    }

    /** The lines, at most the line limit. */
    public List<Line> lines() {
        return lines;
    }

    /** The placeholders in reading order; a {@link Value}'s {@code slot} indexes this list. */
    public List<Slot> slots() {
        return slots;
    }

    /** What is wrong, in reading order; empty for a template that may be saved. */
    public List<Problem> problems() {
        return problems;
    }

    public boolean ok() {
        return problems.isEmpty();
    }

    /**
     * Parses {@code source} with at most {@code maxLines} lines and {@code maxSlots} placeholders (both clamped to the
     * hard caps); {@code ids} says which item ids exist. Never throws: what does not parse becomes a problem and is
     * left out of the lines.
     */
    public static DisplayTemplate parse(String source, int maxLines, int maxSlots, Ids ids) {
        return new Parser(Math.clamp(maxLines, 1, MAX_LINES), Math.clamp(maxSlots, 0, MAX_SLOTS), ids).run(source);
    }

    /** {@code text} with braces and backslashes escaped, so it shows as typed. */
    public static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 4);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' || c == '{' || c == '}') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }

    /** {@code id} with the {@code minecraft} namespace when it has none, lower case. */
    public static String withNamespace(String id) {
        String lower = id.toLowerCase(Locale.ROOT);
        return lower.indexOf(':') < 0 ? "minecraft:" + lower : lower;
    }

    /** Whether {@code id} ({@code namespace:path}) is a well-formed resource id. */
    static boolean validId(String id) {
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1 || id.indexOf(':', colon + 1) >= 0) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.'
                    || (c == '/' && i > colon) || i == colon;
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** Ticks of a window such as {@code 30s}, {@code 5m} or {@code 1h}; -1 when malformed or out of bounds. */
    static int window(String text) {
        if (text.length() < 2 || text.length() > 6) {
            return -1;
        }
        char unit = Character.toLowerCase(text.charAt(text.length() - 1));
        long per = switch (unit) {
            case 's' -> 20;
            case 'm' -> 1200;
            case 'h' -> 72_000;
            default -> -1;
        };
        long amount = 0;
        for (int i = 0; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            amount = amount * 10 + (c - '0');
        }
        long ticks = amount * per;
        return per < 0 || ticks < MIN_WINDOW || ticks > MAX_WINDOW ? -1 : (int) ticks;
    }

    /** An open formatting tag: a colour, or bold when null. */
    private record OpenTag(@Nullable Colour colour) {
    }

    private static final class Parser {
        private final int maxLines;
        private final int maxSlots;
        private final Ids ids;
        private final List<Line> lines = new ArrayList<>();
        private final List<Slot> slots = new ArrayList<>();
        private final List<Problem> problems = new ArrayList<>();
        /** The open tags of the line, the newest last. */
        private final List<OpenTag> open = new ArrayList<>();
        private List<Run> left = new ArrayList<>();
        private List<Run> right = new ArrayList<>();
        private boolean inRight;
        private final StringBuilder text = new StringBuilder();
        private int line;

        Parser(int maxLines, int maxSlots, Ids ids) {
            this.maxLines = maxLines;
            this.maxSlots = maxSlots;
            this.ids = ids;
        }

        DisplayTemplate run(String source) {
            if (source.isBlank()) {
                problems.add(new Problem(1, 1, EMPTY, ""));
                return new DisplayTemplate(List.of(), List.of(), problems);
            }
            if (source.length() > MAX_LENGTH) {
                problems.add(new Problem(1, 1, TOO_LONG, Integer.toString(MAX_LENGTH)));
                source = source.substring(0, MAX_LENGTH);
            }
            String[] split = source.split("\r?\n", -1);
            for (int l = 0; l < split.length; l++) {
                if (l == maxLines) {
                    problems.add(new Problem(l + 1, 1, TOO_MANY_LINES, Integer.toString(maxLines)));
                    break;
                }
                line = l + 1;
                line(split[l]);
            }
            return new DisplayTemplate(lines, slots, problems);
        }

        private void line(String source) {
            open.clear();
            left = new ArrayList<>();
            right = new ArrayList<>();
            inRight = false;
            int i = 0;
            while (i < source.length()) {
                char c = source.charAt(i);
                if (c == '\\' && i + 1 < source.length() && "\\{}".indexOf(source.charAt(i + 1)) >= 0) {
                    text.append(source.charAt(i + 1));
                    i += 2;
                } else if (c == '{') {
                    int end = source.indexOf('}', i + 1);
                    if (end < 0 || end - i - 1 > MAX_TOKEN) {
                        problems.add(new Problem(line, i + 1, UNCLOSED, ""));
                        text.append(source, i, source.length());
                        break;
                    }
                    token(source.substring(i + 1, end).trim(), i + 1);
                    i = end + 1;
                } else if (c >= ' ' && c != '§') {
                    text.append(c);
                    i++;
                } else {
                    // Control characters and the section sign (legacy formatting) are dropped.
                    i++;
                }
            }
            flush();
            lines.add(new Line(left, right));
        }

        private Style style() {
            Colour colour = null;
            boolean bold = false;
            for (OpenTag tag : open) {
                if (tag.colour() == null) {
                    bold = true;
                } else {
                    colour = tag.colour();
                }
            }
            return new Style(colour, bold);
        }

        private void flush() {
            if (!text.isEmpty()) {
                (inRight ? right : left).add(new Text(text.toString(), style()));
                text.setLength(0);
            }
        }

        private void token(String token, int column) {
            String[] words = token.isEmpty() ? new String[]{""} : token.split("\\s+");
            String name = words[0].toLowerCase(Locale.ROOT);
            if (name.equals("/")) {
                flush();
                if (open.isEmpty()) {
                    problems.add(new Problem(line, column, NOTHING_TO_CLOSE, ""));
                } else {
                    open.removeLast();
                }
                return;
            }
            if (words.length == 1) {
                if (name.equals("bold")) {
                    flush();
                    open.add(new OpenTag(null));
                    return;
                }
                if (name.equals("right")) {
                    flush();
                    if (inRight) {
                        problems.add(new Problem(line, column, RIGHT_TWICE, ""));
                    }
                    inRight = true;
                    return;
                }
                for (Colour colour : Colour.values()) {
                    if (colour.tag().equals(name)) {
                        flush();
                        open.add(new OpenTag(colour));
                        return;
                    }
                }
            }
            if (!NAMES.contains(name)) {
                problems.add(new Problem(line, column, UNKNOWN, words[0]));
                return;
            }
            @Nullable
            Slot slot = slot(name, words, column);
            if (slot == null) {
                return;
            }
            if (slots.size() >= maxSlots) {
                problems.add(new Problem(line, column, TOO_MANY_SLOTS, Integer.toString(maxSlots)));
                return;
            }
            flush();
            (inRight ? right : left).add(new Value(slots.size(), style()));
            slots.add(slot);
        }

        /** The slot of placeholder {@code name}; null after adding the problem when its words are wrong. */
        private @Nullable Slot slot(String name, String[] words, int column) {
            String option = words.length == 2 ? words[1].toLowerCase(Locale.ROOT) : "";
            @Nullable
            Slot slot = switch (name) {
                case "count" -> words.length == 2 ? target(Kind.COUNT, words[1], 0, column) : null;
                case "rate" -> words.length == 2 || words.length == 3 ? rate(words, column) : null;
                case "top" -> words.length == 2 ? top(words[1]) : null;
                case "bytes" -> switch (option) {
                    case "used" -> new Slot(Kind.BYTES_USED, "", 0);
                    case "free" -> new Slot(Kind.BYTES_FREE, "", 0);
                    case "percent" -> new Slot(Kind.BYTES_PERCENT, "", 0);
                    default -> null;
                };
                case "power" -> switch (option) {
                    case "stored" -> new Slot(Kind.POWER_STORED, "", 0);
                    case "in" -> new Slot(Kind.POWER_IN, "", 0);
                    case "out" -> new Slot(Kind.POWER_OUT, "", 0);
                    default -> null;
                };
                case "eta" -> switch (option) {
                    case "full" -> new Slot(Kind.ETA_FULL, "", 0);
                    case "empty" -> new Slot(Kind.ETA_EMPTY, "", 0);
                    default -> null;
                };
                case "jobs" -> option.equals("running") ? new Slot(Kind.JOBS_RUNNING, "", 0) : null;
                case "job" -> words.length == 3 && words[2].equalsIgnoreCase("progress") && !words[1].startsWith("#")
                        ? target(Kind.JOB_PROGRESS, words[1], 0, column)
                        : null;
                case "alarms" -> option.equals("count") ? new Slot(Kind.ALARMS, "", 0) : null;
                default -> null;
            };
            if (slot == null && !lastProblemAt(column)) {
                problems.add(new Problem(line, column, USAGE, name));
            }
            return slot;
        }

        private boolean lastProblemAt(int column) {
            return !problems.isEmpty() && problems.getLast().line() == line && problems.getLast().column() == column;
        }

        private @Nullable Slot rate(String[] words, int column) {
            int window = DEFAULT_WINDOW;
            if (words.length == 3) {
                window = window(words[2]);
                if (window < 0) {
                    problems.add(new Problem(line, column, BAD_WINDOW, words[2]));
                    return null;
                }
            }
            return target(Kind.RATE, words[1], window, column);
        }

        private static @Nullable Slot top(String word) {
            int rank;
            try {
                rank = Integer.parseInt(word);
            } catch (NumberFormatException e) {
                return null;
            }
            return rank >= 1 && rank <= TopItems.MAX ? new Slot(Kind.TOP, "", rank) : null;
        }

        /** A slot reading item or tag {@code word}; null after adding the problem when it names nothing. */
        private @Nullable Slot target(Kind kind, String word, int number, int column) {
            if (word.startsWith("#")) {
                String tag = withNamespace(word.substring(1));
                if (!validId(tag)) {
                    problems.add(new Problem(line, column, BAD_TAG, word));
                    return null;
                }
                return new Slot(kind, "#" + tag, number);
            }
            String item = withNamespace(word);
            if (!validId(item) || !ids.isItem(item)) {
                problems.add(new Problem(line, column, NO_SUCH_ITEM, word));
                return null;
            }
            return new Slot(kind, item, number);
        }
    }
}
