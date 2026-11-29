package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.storage.display.DisplayStyles;
import dev.silencebound.maxtech.storage.display.ScreenRows;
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
 * <li>Widgets drawn inside the line: {@code {bar <value> <max>}} (a bar filled to value over max),
 * {@code {icon <item>}} (the item's icon) and {@code {light <value> <warn> <bad>}} (green, amber from warn, red from
 * bad; with bad below warn, lower is worse). Values, maxima and thresholds are amounts ({@code 500}, {@code 1.5k}) or a
 * placeholder in braces ({@code {bar {count iron_ingot} 10k}}). A widget counts toward the placeholder limit, and so
 * does each placeholder inside it.</li>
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
    public sealed interface Run permits Text, Value, Widget {
        Style style();
    }

    /** A run drawn as a widget rather than text. */
    public sealed interface Widget extends Run permits Bar, Light, Icon {
    }

    /** A widget's number: the value of slot {@code slot}, or {@code number} when {@code slot} is {@link #CONSTANT}. */
    public record Operand(int slot, long number) {
        public static final int CONSTANT = -1;

        public static Operand of(long number) {
            return new Operand(CONSTANT, number);
        }

        public static Operand slot(int slot) {
            return new Operand(slot, 0);
        }

        public boolean constant() {
            return slot == CONSTANT;
        }
    }

    /** A bar filled to {@code value} over {@code max}, in the run's colour. */
    public record Bar(Operand value, Operand max, Style style) implements Widget {
    }

    /** A status light: green below {@code warn}, amber from it, red from {@code bad}; reversed when bad is lower. */
    public record Light(Operand value, Operand warn, Operand bad, Style style) implements Widget {
    }

    /** The icon of the item with id {@code item} ({@code namespace:path}). */
    public record Icon(String item, Style style) implements Widget {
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
    /** A widget's number that is neither an amount nor a placeholder; the detail is the word. */
    public static final String BAD_NUMBER = "bad_number";
    /** Braces inside a placeholder; only a widget takes one. The detail is the placeholder's name. */
    public static final String NESTED = "nested";
    /** Every problem code, for the lang entries. */
    public static final List<String> PROBLEMS = List.of(EMPTY, TOO_LONG, TOO_MANY_LINES, TOO_MANY_SLOTS, UNCLOSED,
            UNKNOWN, NOTHING_TO_CLOSE, RIGHT_TWICE, NO_SUCH_ITEM, BAD_TAG, BAD_WINDOW, USAGE, BAD_NUMBER, NESTED);
    /** The placeholder names, for the usage lines and autocomplete. */
    public static final List<String> NAMES = List.of("count", "rate", "top", "bytes", "power", "eta", "jobs", "job",
            "alarms");
    /** The widget names, for the usage lines and autocomplete. */
    public static final List<String> WIDGETS = List.of("bar", "icon", "light");
    /** The formatting tags besides the colours, for autocomplete. */
    public static final List<String> TAGS = List.of("bold", "right", "/");

    private final List<Line> lines;
    private final List<Slot> slots;
    private final List<Problem> problems;
    private final int widgets;

    private DisplayTemplate(List<Line> lines, List<Slot> slots, List<Problem> problems, int widgets) {
        this.lines = List.copyOf(lines);
        this.slots = List.copyOf(slots);
        this.problems = List.copyOf(problems);
        this.widgets = widgets;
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

    /** How much of the placeholder limit the template uses: its placeholders and its widgets. */
    public int used() {
        return slots.size() + widgets;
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

    /** How full a bar of {@code value} over {@code max} is, from 0 to 1; 0 for a maximum of 0 or less. */
    public static float fill(long value, long max) {
        return max <= 0 ? 0 : (float) Math.clamp((double) value / max, 0, 1);
    }

    /**
     * The tone of a light ({@link ScreenRows#GOOD}, {@link ScreenRows#WARN} or {@link ScreenRows#BAD}): amber from
     * {@code warn}, red from {@code bad}; when {@code bad} is below {@code warn}, lower is worse, so amber at or below
     * warn and red at or below bad.
     */
    public static int tone(long value, long warn, long bad) {
        if (bad < warn) {
            return value <= bad ? ScreenRows.BAD : value <= warn ? ScreenRows.WARN : ScreenRows.GOOD;
        }
        return value >= bad ? ScreenRows.BAD : value >= warn ? ScreenRows.WARN : ScreenRows.GOOD;
    }

    /** The index of the brace that closes the one at {@code open}, braces inside counted; -1 without one. */
    static int close(String source, int open) {
        int depth = 0;
        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A token's words, split at spaces outside braces, so a placeholder in braces is one word; one empty word for none.
     */
    static String[] words(String token) {
        List<String> out = new ArrayList<>(4);
        int depth = 0;
        int start = -1;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (depth == 0 && Character.isWhitespace(c)) {
                if (start >= 0) {
                    out.add(token.substring(start, i));
                    start = -1;
                }
                continue;
            }
            if (start < 0) {
                start = i;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}' && depth > 0) {
                depth--;
            }
        }
        if (start >= 0) {
            out.add(token.substring(start));
        }
        return out.isEmpty() ? new String[]{""} : out.toArray(new String[0]);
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
        private int widgets;

        Parser(int maxLines, int maxSlots, Ids ids) {
            this.maxLines = maxLines;
            this.maxSlots = maxSlots;
            this.ids = ids;
        }

        DisplayTemplate run(String source) {
            if (source.isBlank()) {
                problems.add(new Problem(1, 1, EMPTY, ""));
                return new DisplayTemplate(List.of(), List.of(), problems, 0);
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
            return new DisplayTemplate(lines, slots, problems, widgets);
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
                    int end = close(source, i);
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
            String[] words = words(token);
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
            if (WIDGETS.contains(name)) {
                widget(name, words, column);
                return;
            }
            if (!NAMES.contains(name)) {
                problems.add(new Problem(line, column, UNKNOWN, words[0]));
                return;
            }
            if (token.indexOf('{') >= 0) {
                problems.add(new Problem(line, column, NESTED, name));
                return;
            }
            @Nullable
            Slot slot = slot(name, words, column);
            if (slot == null || !room(column)) {
                return;
            }
            flush();
            (inRight ? right : left).add(new Value(slots.size(), style()));
            slots.add(slot);
        }

        /** Whether one more placeholder or widget fits the limit; adds the problem when not. */
        private boolean room(int column) {
            if (slots.size() + widgets < maxSlots) {
                return true;
            }
            if (!lastProblemAt(column)) {
                problems.add(new Problem(line, column, TOO_MANY_SLOTS, Integer.toString(maxSlots)));
            }
            return false;
        }

        /** Widget {@code name} with its words; only the problem when they are wrong. */
        private void widget(String name, String[] words, int column) {
            int mark = slots.size();
            @Nullable
            Widget widget = switch (name) {
                case "bar" -> words.length == 3 ? bar(words, column) : null;
                case "light" -> words.length == 4 ? light(words, column) : null;
                default -> words.length == 2 ? icon(words[1], column) : null;
            };
            if (widget == null) {
                dropSlotsFrom(mark);
                if (!lastProblemAt(column)) {
                    problems.add(new Problem(line, column, USAGE, name));
                }
                return;
            }
            if (!room(column)) {
                dropSlotsFrom(mark);
                return;
            }
            flush();
            (inRight ? right : left).add(widget);
            widgets++;
        }

        /** Removes the slots a rejected widget's placeholders took, so none is left orphaned. */
        private void dropSlotsFrom(int mark) {
            while (slots.size() > mark) {
                slots.removeLast();
            }
        }

        private @Nullable Widget bar(String[] words, int column) {
            @Nullable
            Operand value = operand(words[1], column);
            @Nullable
            Operand max = value == null ? null : operand(words[2], column);
            return value == null || max == null ? null : new Bar(value, max, style());
        }

        private @Nullable Widget light(String[] words, int column) {
            @Nullable
            Operand value = operand(words[1], column);
            @Nullable
            Operand warn = value == null ? null : operand(words[2], column);
            @Nullable
            Operand bad = warn == null ? null : operand(words[3], column);
            return value == null || warn == null || bad == null ? null : new Light(value, warn, bad, style());
        }

        private @Nullable Widget icon(String word, int column) {
            if (word.startsWith("#") || word.indexOf('{') >= 0) {
                return null;
            }
            String item = withNamespace(word);
            if (!validId(item) || !ids.isItem(item)) {
                problems.add(new Problem(line, column, NO_SUCH_ITEM, word));
                return null;
            }
            return new Icon(item, style());
        }

        /** A widget's number: an amount, or a placeholder in braces (which takes a slot); null after the problem. */
        private @Nullable Operand operand(String word, int column) {
            if (word.length() >= 2 && word.startsWith("{") && word.endsWith("}")) {
                String inner = word.substring(1, word.length() - 1).trim();
                String[] words = inner.indexOf('{') >= 0 ? new String[]{""} : words(inner);
                String name = words[0].toLowerCase(Locale.ROOT);
                if (!NAMES.contains(name)) {
                    problems.add(new Problem(line, column, BAD_NUMBER, word));
                    return null;
                }
                @Nullable
                Slot slot = slot(name, words, column);
                if (slot == null || !room(column)) {
                    return null;
                }
                slots.add(slot);
                return Operand.slot(slots.size() - 1);
            }
            long amount = word.indexOf('{') >= 0 || word.indexOf('}') >= 0 ? -1 : DisplayStyles.parseAmount(word);
            if (amount < 0) {
                problems.add(new Problem(line, column, BAD_NUMBER, word));
                return null;
            }
            return Operand.of(amount);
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
