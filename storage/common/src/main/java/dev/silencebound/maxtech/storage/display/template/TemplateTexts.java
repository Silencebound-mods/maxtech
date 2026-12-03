package dev.silencebound.maxtech.storage.display.template;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.network.chat.Component;

/** The template editor's and custom displays' lang keys and their English. */
public final class TemplateTexts {
    private static final String KEY = "gui." + MaxtechStorage.MOD_ID + ".display.template.";

    public static final String TITLE = KEY + "title";
    public static final String EDIT_AS_TEXT = KEY + "edit_as_text";
    public static final String EDIT_AS_TEXT_TIP = KEY + "edit_as_text_tip";
    public static final String EDIT = KEY + "edit";
    public static final String CUSTOM = KEY + "custom";
    public static final String CUSTOM_HINT = KEY + "custom_hint";
    public static final String BACK_TO_PRESET = KEY + "back_to_preset";
    public static final String CONFIRM = KEY + "confirm";
    public static final String BACK_TIP = KEY + "back_tip";
    /** The button that turns a template into a layout script, and its tooltip. */
    public static final String ADVANCED = KEY + "advanced";
    public static final String ADVANCED_TIP = KEY + "advanced_tip";
    public static final String SAVE = KEY + "save";
    public static final String CANCEL = KEY + "cancel";
    public static final String PREVIEW = KEY + "preview";
    public static final String HELP = KEY + "help";
    /** The "?" button's tooltip, and the help panel's heading above the placeholder names. */
    public static final String HELP_BUTTON = KEY + "help_button";
    public static final String HELP_NAMES = KEY + "help_names";
    /** The first problem and how many more there are. */
    public static final String MORE_PROBLEMS = KEY + "more_problems";
    public static final String OK = KEY + "ok";
    /** A problem with its place: line, column, the problem. */
    public static final String AT = KEY + "at";
    /** A value with nothing to show. */
    public static final String NONE = KEY + "none";
    /** A placeholder whose value the server has not sent yet (a new one in the editor). */
    public static final String UNKNOWN_VALUE = KEY + "unknown_value";
    /** A top item: its name and count. */
    public static final String TOP = KEY + "top";
    /** While the server has not answered a save. */
    public static final String SAVING = KEY + "saving";
    /** The server refused a save: the problem it found. */
    public static final String REFUSED_PROBLEM = KEY + "refused.problem";
    /** The server refused a save it parses fine (a stale editor). */
    public static final String REFUSED = KEY + "refused.invalid";
    public static final String REFUSED_ACCESS = KEY + "refused.access";
    public static final String REFUSED_TOO_SOON = KEY + "refused.too_soon";

    /** Words of the generated templates. */
    public static final String STORED = KEY + "word.stored";
    public static final String IN = KEY + "word.in";
    public static final String OUT = KEY + "word.out";
    public static final String USED = KEY + "word.used";
    public static final String FREE = KEY + "word.free";
    public static final String FULL = KEY + "word.full";
    public static final String RUNNING = KEY + "word.running";

    private TemplateTexts() {
    }

    /** The lang key of the usage line of placeholder or widget {@code name} ({@link DisplayTemplate#NAMES}). */
    public static String usage(String name) {
        return KEY + "usage." + name;
    }

    /** {@code problem} with its place, as the editor's error line shows it. */
    public static Component problem(DisplayTemplate.Problem problem) {
        Component what = problem.code().equals(DisplayTemplate.USAGE)
                ? Component.translatable(usage(problem.detail()))
                : Component.translatable(problem.translationKey(), problem.detail());
        return Component.translatable(AT, problem.line(), problem.column(), what);
    }

    /** Queues the English texts; during mod construction. */
    public static void init() {
        add(TITLE, "Edit as text");
        add(EDIT_AS_TEXT, "As text");
        add(HELP_BUTTON, "Show the placeholders and the syntax");
        add(HELP_NAMES, "Placeholder names: %s");
        add(MORE_PROBLEMS, "%s (+%s more)");
        add(EDIT_AS_TEXT_TIP, "Edit this display as text with placeholders; saving makes it a custom display.");
        add(EDIT, "Edit text");
        add(CUSTOM, "Custom display");
        add(CUSTOM_HINT, "Shows its own template. Back to preset shows the preset again.");
        add(BACK_TO_PRESET, "Back to preset");
        add(CONFIRM, "Click again to reset");
        add(BACK_TIP, "Drops the template and shows what the preset showed before.");
        add(ADVANCED, "Layout script");
        add(ADVANCED_TIP, "Turns this text into a layout script: lines that place widgets such as gauges, rings and "
                + "sparklines in rows and columns. Cancel keeps the template.");
        add(SAVE, "Save");
        add(CANCEL, "Cancel");
        add(PREVIEW, "Preview");
        add(HELP, "Placeholders: {count item}, {rate item 5m}, {top 1}, {bytes used}, {power stored}, {eta full}, "
                + "{jobs running}, {job item progress}, {alarms count}. Widgets: {bar value max}, {icon item}, "
                + "{light value warn bad}; a value can be a placeholder: {bar {count item} 10k}. Tags: {cyan} {amber} "
                + "{green} {red} {gold} {dim} {bright} {bold} ... {/}, {right}. Typing in braces suggests; Tab takes one.");
        add(OK, "%s of %s lines, %s of %s placeholders");
        add(AT, "Line %s, column %s: %s");
        add(NONE, "-");
        add(UNKNOWN_VALUE, "?");
        add(TOP, "%s %s");
        add(SAVING, "Saving...");
        add(REFUSED_PROBLEM, "The server refused it: %s");
        add(REFUSED, "The server refused it; check the template again");
        add(REFUSED_ACCESS, "The server refused it: you may not change this display");
        add(REFUSED_TOO_SOON, "The server refused it: saved too fast, save again");
        add(STORED, "Stored");
        add(IN, "In");
        add(OUT, "Out");
        add(USED, "Used");
        add(FREE, "Free");
        add(FULL, "Full");
        add(RUNNING, "Running");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.EMPTY, "the template is empty");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.TOO_LONG, "longer than %s characters");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.TOO_MANY_LINES, "more than %s lines");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.TOO_MANY_SLOTS, "more than %s placeholders");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.UNCLOSED, "{ without a closing }");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.UNKNOWN, "unknown placeholder \"%s\"");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.NOTHING_TO_CLOSE, "{/} with no open tag");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.RIGHT_TWICE, "{right} twice in one line");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.NO_SUCH_ITEM, "no item \"%s\"");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.BAD_TAG, "\"%s\" is no tag id");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.BAD_WINDOW, "window \"%s\": write 10s to 1h, such as 5m");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.USAGE, "%s");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.BAD_NUMBER,
                "\"%s\" is no amount or placeholder, such as 500, 1.5k or {count item}");
        add(DisplayTemplate.PROBLEM_KEY + DisplayTemplate.NESTED,
                "{%s} takes no braces inside; only {bar} and {light} take a placeholder");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.BAD_INDENT,
                "indented without a columns line above, or not like the lines of its block");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.UNKNOWN_WIDGET, "unknown widget \"%s\"");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.BAD_COLUMNS, "write columns 1 to %s");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.EMPTY_COLUMNS, "columns needs indented widget lines below it");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.EMPTY_PART, "nothing between the | signs");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.TOO_WIDE, "more than %s widgets in a row");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.NOT_HERE, "%s does not go inside columns");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.NO_INLINE, "text and ticker take no {bar}, {light} or {icon}");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.ONE_JOB, "one blockers or steps widget per script");
        add(usage("script.blockers"), "write blockers or blockers item, such as blockers iron_ingot");
        add(usage("script.steps"), "write steps or steps item, such as steps iron_ingot");
        add(DisplayTemplate.PROBLEM_KEY + LayoutScript.NO_MARKER, "a layout script starts with the line %s");
        add(usage("script.text"), "write text followed by a line such as {cyan}Iron{/} {count iron_ingot}");
        add(usage("script.ticker"), "write ticker followed by a line, which scrolls when it is too long");
        add(usage("script.big"), "write big value, such as big {count iron_ingot}");
        add(usage("script.eta"), "write eta value, such as eta {eta full}");
        add(usage("script.sparkline"), "write sparkline value, such as sparkline {rate iron_ingot 5m}");
        add(usage("script.progress"), "write progress value max, such as progress {count iron_ingot} 10k");
        add(usage("script.light"), "write light value warn bad, such as light {alarms count} 1 3");
        add(usage("script.gauge"), "write gauge value [max], such as gauge {power stored}; max is 100 without one");
        add(usage("script.ring"), "write ring value [max], such as ring {bytes percent}; max is 100 without one");
        add(usage("script.histogram"), "write histogram with one to 16 values, such as histogram {count a} {count b}");
        add(usage("script.stacked"), "write stacked with one to 16 values, such as stacked {bytes used} {bytes free}");
        add(usage("script.icon"), "write icon item, such as icon diamond");
        add(usage("script.grid"), "write grid with one to 16 items or placeholders, such as grid diamond {top 1}");
        add(usage("script.table"), "write table with one to 16 items or placeholders, such as table diamond {top 1}");
        add(usage("script.bar"), "write bar value max, such as bar {count iron_ingot} 10k");
        add(usage("bar"), "write {bar value max}, such as {bar {count item} 10k}");
        add(usage("icon"), "write {icon item}");
        add(usage("light"), "write {light value warn bad}, such as {light {alarms count} 1 3}");
        add(usage("count"), "write {count item} or {count #tag}");
        add(usage("rate"), "write {rate item 5m} or {rate #tag 5m}");
        add(usage("top"), "write {top 1} to {top 16}");
        add(usage("bytes"), "write {bytes used}, {bytes free} or {bytes percent}");
        add(usage("power"), "write {power stored}, {power in} or {power out}");
        add(usage("eta"), "write {eta full} or {eta empty}");
        add(usage("jobs"), "write {jobs running}");
        add(usage("job"), "write {job item progress}");
        add(usage("alarms"), "write {alarms count}");
    }

    private static void add(String key, String english) {
        ModContent.CONTENT.translation(key, english);
    }
}
