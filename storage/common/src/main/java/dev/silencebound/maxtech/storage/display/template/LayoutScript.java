package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Operand;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Problem;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Slot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * A custom display's layout script, the advanced form of {@link DisplayTemplate}: lines that place widgets, with the
 * same placeholders, limits and problem reporting. Pure Java and the same on both sides, like the template; a script
 * with a problem is never saved. It is stored in the settings' template text, told apart by its first line
 * {@link #MARKER}, so the saved data and the server's reading of the placeholders are the template's.
 *
 * <p>
 * Syntax, one widget per line, blank lines ignored:
 * <ul>
 * <li>A line with a widget alone: {@code gauge {power stored}}, full width.</li>
 * <li>{@code row: <widget> | <widget> ...}: widgets side by side, separated by {@code |} (at most
 * {@link #MAX_ROW}).</li>
 * <li>{@code columns N} (1 to {@link #MAX_COLUMNS}) followed by lines indented by the same spaces or tabs, one widget
 * each: they fill N columns left to right, then the next row of columns. A line that is not indented ends the
 * block.</li>
 * <li>Widgets: {@code text <line>} and {@code ticker <line>} (a template line, with placeholders and tags),
 * {@code big v}, {@code eta v}, {@code sparkline v}, {@code progress v max}, {@code bar v max},
 * {@code light v warn bad}, {@code gauge v [max]}, {@code ring v [max]} (max 100 without one), {@code histogram v...},
 * {@code stacked v...}, {@code icon item}, {@code blockers [item]} and {@code steps [item]} (the stuck steps, or all
 * steps, of the crafting job for that item, else the newest running job; at most one of the two per script),
 * {@code grid x...} and {@code table x...} (each x an item id or a placeholder such as {@code {top 1}}; an item id
 * shows its count). Values are amounts ({@code 500}, {@code 1.5k}) or placeholders in braces, as in
 * {@link DisplayTemplate}.</li>
 * </ul>
 * The line limit counts every non-blank line after the marker; the placeholder limit counts placeholders and widgets.
 */
public final class LayoutScript {
    /** The first line of a script. */
    public static final String MARKER = "#script";
    /** Most widgets in a row, columns in a block, and values or items in a widget. */
    public static final int MAX_ROW = 6;
    public static final int MAX_COLUMNS = 4;
    public static final int MAX_LIST = 16;

    /** A line indented without a {@code columns} line above, or indented differently from its block. */
    public static final String BAD_INDENT = "bad_indent";
    public static final String UNKNOWN_WIDGET = "unknown_widget";
    public static final String BAD_COLUMNS = "bad_columns";
    public static final String EMPTY_COLUMNS = "empty_columns";
    public static final String EMPTY_PART = "empty_part";
    public static final String TOO_WIDE = "too_wide";
    /** A {@code row:} or {@code columns} inside a columns block. */
    public static final String NOT_HERE = "not_here";
    /** A text widget with a widget of the template syntax inside. */
    public static final String NO_INLINE = "no_inline";
    public static final String NO_MARKER = "no_marker";
    /** A second {@code blockers} or {@code steps} widget; a screen follows one job. */
    public static final String ONE_JOB = "one_job";
    /** The problem codes of scripts, for the lang entries. */
    public static final List<String> PROBLEMS = List.of(BAD_INDENT, UNKNOWN_WIDGET, BAD_COLUMNS, EMPTY_COLUMNS,
            EMPTY_PART, TOO_WIDE, NOT_HERE, NO_INLINE, NO_MARKER, ONE_JOB);

    /** What a widget shows; {@link #word()} is its keyword. */
    public enum Kind {
        TEXT, TICKER, BIG, PROGRESS, LIGHT, GAUGE, RING, SPARKLINE, ICON, GRID, TABLE, STACKED, ETA, HISTOGRAM, BAR, BLOCKERS, STEPS;

        /** The keyword, lower case. */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether the widget shows the rows of a crafting job (blockers, steps). */
        public boolean job() {
            return this == BLOCKERS || this == STEPS;
        }

        /** Whether the widget is a fixed small square in a row rather than sharing the width. */
        public boolean fixedWidth() {
            return this == ICON;
        }
    }

    /** The widget keywords, in the order autocomplete offers them. */
    public static final List<String> WIDGETS = List.of("text", "big", "progress", "light", "gauge", "ring", "sparkline",
            "icon", "grid", "table", "stacked", "eta", "histogram", "ticker", "bar", "blockers", "steps");

    /**
     * One widget: its {@code args} (values; for a grid or table the counts of its items), the {@code item} id of an
     * icon, the {@code text} line of a text or ticker widget (empty line for the others).
     */
    public record Element(Kind kind, List<Operand> args, String item, DisplayTemplate.Line text) {
        public Element {
            args = List.copyOf(args);
        }
    }

    /** A block of the script. */
    public sealed interface Block permits Row, Columns {
        List<Element> elements();
    }

    /** Widgets side by side, a lone widget being a row of one. */
    public record Row(List<Element> elements) implements Block {
        public Row {
            elements = List.copyOf(elements);
        }
    }

    /** Widgets in {@code count} columns, filled left to right. */
    public record Columns(int count, List<Element> elements) implements Block {
        public Columns {
            elements = List.copyOf(elements);
        }
    }

    private static final DisplayTemplate.Line NO_TEXT = new DisplayTemplate.Line(List.of(), List.of());

    private final List<Block> blocks;
    private final List<Slot> slots;
    private final List<Problem> problems;
    private final int widgets;
    private final int lines;

    private LayoutScript(List<Block> blocks, List<Slot> slots, List<Problem> problems, int widgets, int lines) {
        this.blocks = List.copyOf(blocks);
        this.slots = List.copyOf(slots);
        this.problems = List.copyOf(problems);
        this.widgets = widgets;
        this.lines = lines;
    }

    public List<Block> blocks() {
        return blocks;
    }

    /** The placeholders in reading order; the widgets' operands index this list. */
    public List<Slot> slots() {
        return slots;
    }

    /** What is wrong, in reading order; empty for a script that may be saved. */
    public List<Problem> problems() {
        return problems;
    }

    /** The script's {@code blockers} or {@code steps} widget, null for none. */
    public @Nullable Element jobWidget() {
        for (Block block : blocks) {
            for (Element element : block.elements()) {
                if (element.kind().job()) {
                    return element;
                }
            }
        }
        return null;
    }

    public boolean ok() {
        return problems.isEmpty();
    }

    /** The placeholders and widgets, against the placeholder limit. */
    public int used() {
        return slots.size() + widgets;
    }

    /** The non-blank lines after the marker, against the line limit. */
    public int lines() {
        return lines;
    }

    /** Whether {@code text} is a layout script: its first line is {@link #MARKER}. */
    public static boolean isScript(String text) {
        int end = text.indexOf('\n');
        return (end < 0 ? text : text.substring(0, end)).strip().equalsIgnoreCase(MARKER);
    }

    /**
     * Parses {@code source}; limits and {@code ids} as for {@link DisplayTemplate#parse}. Never throws: what does not
     * parse becomes a problem and is left out.
     */
    public static LayoutScript parse(String source, int maxLines, int maxSlots, DisplayTemplate.Ids ids) {
        return new Reader(Math.clamp(maxLines, 1, DisplayTemplate.MAX_LINES),
                Math.clamp(maxSlots, 0, DisplayTemplate.MAX_SLOTS), ids).run(source);
    }

    /**
     * A script that shows what template {@code template} shows, as near as it gets: each line becomes a text widget; a
     * {@code {bar}}, {@code {light}} or {@code {icon}} in it becomes its own widget, in a row with the text around it.
     * Formatting tags that span a widget do not carry over. Blank lines are left out.
     */
    public static String fromTemplate(String template) {
        StringBuilder out = new StringBuilder(MARKER);
        for (String line : template.split("\r?\n", -1)) {
            List<String> parts = new ArrayList<>(3);
            StringBuilder text = new StringBuilder();
            int i = 0;
            while (i < line.length()) {
                char c = line.charAt(i);
                if (c == '\\' && i + 1 < line.length()) {
                    text.append(c).append(line.charAt(i + 1));
                    i += 2;
                    continue;
                }
                int end = c == '{' ? DisplayTemplate.close(line, i) : -1;
                String[] words = end < 0 ? new String[0] : DisplayTemplate.words(line.substring(i + 1, end).trim());
                if (end >= 0 && words.length > 0
                        && DisplayTemplate.WIDGETS.contains(words[0].toLowerCase(Locale.ROOT))) {
                    if (!text.toString().isBlank()) {
                        parts.add("text " + text);
                    }
                    text.setLength(0);
                    parts.add(line.substring(i + 1, end).trim());
                    i = end + 1;
                    continue;
                }
                text.append(c);
                i++;
            }
            if (!text.toString().isBlank()) {
                parts.add("text " + text);
            }
            if (parts.isEmpty()) {
                continue;
            }
            out.append('\n');
            out.append(parts.size() == 1 ? parts.getFirst() : "row: " + String.join(" | ", parts));
        }
        return out.toString();
    }

    private static final class Reader {
        private final DisplayTemplate.Parser parser;
        private final int maxLines;
        private final List<Block> blocks = new ArrayList<>();
        private int lines;
        /** The elements of the columns block being read, null outside one. */
        private @Nullable List<Element> open;
        private int openCount = 1;
        private boolean jobWidget;

        Reader(int maxLines, int maxSlots, DisplayTemplate.Ids ids) {
            this.maxLines = maxLines;
            this.parser = new DisplayTemplate.Parser(maxLines, maxSlots, ids);
        }

        private void problem(int line, int column, String code, String detail) {
            parser.problems.add(new Problem(line, column, code, detail));
        }

        LayoutScript run(String source) {
            if (source.isBlank()) {
                problem(1, 1, DisplayTemplate.EMPTY, "");
                return finish();
            }
            if (source.length() > DisplayTemplate.MAX_LENGTH) {
                problem(1, 1, DisplayTemplate.TOO_LONG, Integer.toString(DisplayTemplate.MAX_LENGTH));
                source = source.substring(0, DisplayTemplate.MAX_LENGTH);
            }
            String[] split = source.split("\r?\n", -1);
            if (!isScript(source)) {
                problem(1, 1, NO_MARKER, MARKER);
                return finish();
            }
            String indent = "";
            for (int l = 1; l < split.length; l++) {
                String raw = split[l];
                if (raw.isBlank()) {
                    continue;
                }
                if (lines == maxLines) {
                    problem(l + 1, 1, DisplayTemplate.TOO_MANY_LINES, Integer.toString(maxLines));
                    break;
                }
                lines++;
                parser.line = l + 1;
                int lead = 0;
                while (lead < raw.length() && (raw.charAt(lead) == ' ' || raw.charAt(lead) == '\t')) {
                    lead++;
                }
                String body = raw.substring(lead).stripTrailing();
                if (lead > 0) {
                    String mine = raw.substring(0, lead);
                    if (open == null || !(indent.isEmpty() || indent.equals(mine))) {
                        problem(l + 1, 1, BAD_INDENT, "");
                        continue;
                    }
                    indent = mine;
                    if (isBlockStart(body)) {
                        problem(l + 1, lead + 1, NOT_HERE, body.startsWith("row") ? "row:" : "columns");
                        continue;
                    }
                    @Nullable
                    Element element = element(body, lead + 1);
                    if (element != null) {
                        open.add(element);
                    }
                    continue;
                }
                closeColumns(l);
                indent = "";
                String lower = body.toLowerCase(Locale.ROOT);
                if (lower.equals("columns") || lower.startsWith("columns ") || lower.startsWith("columns\t")) {
                    int count = columns(body);
                    open = new ArrayList<>();
                    openCount = count > 0 ? count : 1;
                } else if (lower.startsWith("row:")) {
                    row(body.substring(4), 4);
                } else {
                    @Nullable
                    Element element = element(body, 1);
                    if (element != null) {
                        blocks.add(new Row(List.of(element)));
                    }
                }
            }
            closeColumns(split.length);
            return finish();
        }

        /** Ends the columns block being read, if any. */
        private void closeColumns(int line) {
            List<Element> done = open;
            if (done == null) {
                return;
            }
            open = null;
            if (done.isEmpty()) {
                problem(line, 1, EMPTY_COLUMNS, "");
            } else {
                blocks.add(new Columns(openCount, done));
            }
        }

        private static boolean isBlockStart(String body) {
            String lower = body.toLowerCase(Locale.ROOT);
            return lower.startsWith("row:") || lower.equals("columns") || lower.startsWith("columns ");
        }

        private LayoutScript finish() {
            return new LayoutScript(blocks, parser.slots, parser.problems, parser.widgets, lines);
        }

        /** The N of a {@code columns N} line; 0 after the problem. */
        private int columns(String body) {
            String[] words = DisplayTemplate.words(body);
            int n = 0;
            if (words.length == 2 && words[1].length() == 1) {
                n = words[1].charAt(0) - '0';
            }
            if (n < 1 || n > MAX_COLUMNS) {
                problem(parser.line, 1, BAD_COLUMNS, Integer.toString(MAX_COLUMNS));
                return 0;
            }
            return n;
        }

        private void row(String rest, int offset) {
            List<Element> elements = new ArrayList<>(MAX_ROW);
            int start = 0;
            int depth = 0;
            for (int i = 0; i <= rest.length(); i++) {
                char c = i < rest.length() ? rest.charAt(i) : '|';
                if (c == '{') {
                    depth++;
                } else if (c == '}' && depth > 0) {
                    depth--;
                } else if (c == '|' && depth == 0) {
                    String part = rest.substring(start, i);
                    String trimmed = part.strip();
                    int column = offset + start + (part.length() - part.stripLeading().length()) + 1;
                    if (trimmed.isEmpty()) {
                        problem(parser.line, column, EMPTY_PART, "");
                    } else if (elements.size() >= MAX_ROW) {
                        problem(parser.line, column, TOO_WIDE, Integer.toString(MAX_ROW));
                        break;
                    } else {
                        @Nullable
                        Element element = element(trimmed, column);
                        if (element != null) {
                            elements.add(element);
                        }
                    }
                    start = i + 1;
                }
            }
            if (!elements.isEmpty()) {
                blocks.add(new Row(elements));
            }
        }

        /** The widget written in {@code body}, which starts at {@code column}; null after adding the problem. */
        private @Nullable Element element(String body, int column) {
            String[] words = DisplayTemplate.words(body);
            String name = words[0].toLowerCase(Locale.ROOT);
            @Nullable
            Kind kind = null;
            for (Kind candidate : Kind.values()) {
                if (candidate.word().equals(name)) {
                    kind = candidate;
                }
            }
            if (kind == null) {
                problem(parser.line, column, UNKNOWN_WIDGET, words[0]);
                return null;
            }
            int mark = parser.slots.size();
            int problems = parser.problems.size();
            @Nullable
            Element element = build(kind, body, words, column);
            if (element == null || !parser.room(column)) {
                while (parser.slots.size() > mark) {
                    parser.slots.removeLast();
                }
                if (element != null) {
                    // room() added its own problem.
                    return null;
                }
                if (parser.problems.size() == problems) {
                    problem(parser.line, column, DisplayTemplate.USAGE, "script." + name);
                }
                return null;
            }
            if (kind.job()) {
                if (jobWidget) {
                    problem(parser.line, column, ONE_JOB, "");
                    return null;
                }
                jobWidget = true;
            }
            parser.widgets++;
            return element;
        }

        private @Nullable Element build(Kind kind, String body, String[] words, int column) {
            int args = words.length - 1;
            return switch (kind) {
                case TEXT, TICKER -> text(kind, body, column);
                case ICON -> args == 1 ? icon(Kind.ICON, words[1], column) : null;
                case BLOCKERS,
                        STEPS ->
                    args == 0
                            ? new Element(kind, List.of(), "", NO_TEXT)
                            : args == 1 ? icon(kind, words[1], column) : null;
                case BIG, ETA, SPARKLINE -> args == 1 ? values(kind, words, 1, column, false) : null;
                case PROGRESS, BAR -> args == 2 ? values(kind, words, 1, column, false) : null;
                case LIGHT -> args == 3 ? values(kind, words, 1, column, false) : null;
                case GAUGE, RING -> args == 1 || args == 2 ? withMax(kind, words, column) : null;
                case HISTOGRAM, STACKED -> args >= 1 && args <= MAX_LIST ? values(kind, words, 1, column, false) : null;
                case GRID, TABLE -> args >= 1 && args <= MAX_LIST ? values(kind, words, 1, column, true) : null;
            };
        }

        private @Nullable Element icon(Kind kind, String word, int column) {
            DisplayTemplate.@Nullable Widget icon = parser.icon(word, column);
            return icon instanceof DisplayTemplate.Icon found
                    ? new Element(kind, List.of(), found.item(), NO_TEXT)
                    : null;
        }

        private @Nullable Element withMax(Kind kind, String[] words, int column) {
            @Nullable
            Element value = values(kind, words, 1, column, false);
            if (value == null || words.length == 3) {
                return value;
            }
            List<Operand> args = new ArrayList<>(value.args());
            args.add(Operand.of(100));
            return new Element(kind, args, "", NO_TEXT);
        }

        /** The operands of {@code words} from {@code from}; items as counts when {@code items}. */
        private @Nullable Element values(Kind kind, String[] words, int from, int column, boolean items) {
            List<Operand> out = new ArrayList<>(words.length);
            for (int i = from; i < words.length; i++) {
                String word = words[i];
                if (items && !word.startsWith("{")) {
                    word = "{count " + word + "}";
                }
                @Nullable
                Operand operand = parser.operand(word, column);
                if (operand == null) {
                    return null;
                }
                out.add(operand);
            }
            return new Element(kind, out, "", NO_TEXT);
        }

        /** A text or ticker widget: the rest of the line as one template line. */
        private @Nullable Element text(Kind kind, String body, int column) {
            int at = kind.word().length();
            String rest = body.substring(at).stripLeading();
            if (rest.isEmpty()) {
                return null;
            }
            int offset = column - 1 + body.length() - rest.length();
            int problems = parser.problems.size();
            int lines = parser.lines.size();
            parser.line(rest);
            for (int i = problems; i < parser.problems.size(); i++) {
                Problem found = parser.problems.get(i);
                parser.problems.set(i,
                        new Problem(found.line(), found.column() + offset, found.code(), found.detail()));
            }
            if (parser.lines.size() == lines) {
                return null;
            }
            DisplayTemplate.Line line = parser.lines.removeLast();
            for (DisplayTemplate.Run run : line.left()) {
                if (run instanceof DisplayTemplate.Widget) {
                    problem(parser.line, column, NO_INLINE, "");
                    return null;
                }
            }
            for (DisplayTemplate.Run run : line.right()) {
                if (run instanceof DisplayTemplate.Widget) {
                    problem(parser.line, column, NO_INLINE, "");
                    return null;
                }
            }
            return new Element(kind, List.of(), "", line);
        }
    }
}
