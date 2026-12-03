package dev.silencebound.maxtech.lib.logic;

import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.TEXT;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import java.util.List;

/**
 * MaxTech's built-in node types that run as behaviours (the first batch after the engine moved into Lib, owner
 * 2026-12-03): Band and Text format here, the list nodes in {@link ListNodes}. Bare ids like the others in
 * {@link NodeTypes}, saved in graphs and never changed. Loaded by {@link NodeTypes}; generic, so every host runs them.
 */
public final class CoreNodes {
    private static final long MAX = SettingSpec.MAX_NUMBER;

    // Band.
    static final String ON_BELOW = "on_below";
    static final String OFF_ABOVE = "off_above";
    private static final int BAND_ON = 0;
    private static final int BAND_TURNED_ON = 1;
    private static final int BAND_TURNED_OFF = 2;

    /**
     * Hysteresis in one node: turns on when the value goes below "on below" and off when it goes above "off above", and
     * keeps its state in between (a furnace stack topped up from 100 to 1000). It starts off; swapped bounds are put
     * right. Its state is saved with the rule.
     */
    public static final NodeType BAND = NodeTypes.registerHosted("band", "Band", NodeCategory.CHECK,
            List.of(Port.required(NodeTypes.VALUE, NUMBER, "Value"), Port.optional(ON_BELOW, NUMBER, "On below"),
                    Port.optional(OFF_ABOVE, NUMBER, "Off above")),
            List.of(Port.output("on", YES_NO, "On"), Port.output("turned_on", EVENT, "Turned on"),
                    Port.output("turned_off", EVENT, "Turned off")),
            List.of(SettingSpec.number(ON_BELOW, -MAX, MAX, 100, "On below"),
                    SettingSpec.number(OFF_ABOVE, -MAX, MAX, 1000, "Off above")),
            1, 1, false, List.of(), new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    band(context);
                }
            }, NodeHints.NONE);

    // Text format.
    /** The number inputs, in order; a placeholder names one by the name its name setting gives (else this). */
    static final String[] NUMBER_INPUTS = {"a", "b", "c", "d"};
    static final String[] NUMBER_NAMES = {"name_a", "name_b", "name_c", "name_d"};
    static final String TEXT_INPUT = "text";
    static final String TEXT_NAME = "name_text";
    static final String TEMPLATE = "template";

    /**
     * Fills a template with its inputs: {@code {a}} shows number input A, {@code {a:short}} shows it short ("1.2k"),
     * {@code {text}} the text input. Each input's placeholder name is a setting, so a template can read "Iron: {iron}
     * ({rate:short}/min)". A placeholder naming no input stays as typed. Runs when an input changes; the text goes on
     * when it changed.
     */
    public static final NodeType TEXT_FORMAT = NodeTypes.registerHosted("text_format", "Text format",
            NodeCategory.CHECK,
            List.of(Port.optional("a", NUMBER, "A"), Port.optional("b", NUMBER, "B"), Port.optional("c", NUMBER, "C"),
                    Port.optional("d", NUMBER, "D"), Port.optional(TEXT_INPUT, TEXT, "Text")),
            List.of(Port.output(TEXT_INPUT, TEXT, "Text")),
            List.of(SettingSpec.text(TEMPLATE, true, "Template"), SettingSpec.text("name_a", false, "Name of A"),
                    SettingSpec.text("name_b", false, "Name of B"), SettingSpec.text("name_c", false, "Name of C"),
                    SettingSpec.text("name_d", false, "Name of D"),
                    SettingSpec.text(TEXT_NAME, false, "Name of the text")),
            1, 0, false, List.of(), new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return textFormat(settings);
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (context.prepared() instanceof Formatting formatting) {
                        formatting.run(context);
                    }
                }
            }, NodeHints.NONE.fittingBranches());

    static {
        NodeTypes.describeHosted(BAND, "Turns on below one value and off above another, and stays as it is between.",
                "on below {on_below} and off above {off_above} for {value}");
        NodeTypes.describeHosted(TEXT_FORMAT,
                "Makes a text from a template: {a} shows input A, {a:short} shows it short (1.2k), {text} the text input.",
                "the text {template}");
        ListNodes.init();
    }

    private CoreNodes() {
    }

    /** Loads the class, which registers the types; {@link NodeTypes} calls it. */
    static void init() {
    }

    private static void band(NodeContext context) {
        long value = context.number(NodeTypes.VALUE);
        long low = context.number(ON_BELOW);
        long high = context.number(OFF_ABOVE);
        if (high < low) {
            long swap = low;
            low = high;
            high = swap;
        }
        boolean was = context.memory(0) != 0;
        boolean on = was ? value <= high : value < low;
        context.setYes(BAND_ON, on);
        if (on == was) {
            context.explain(LogicLang.WHY_STILL, value, was ? high : low);
            return;
        }
        context.setMemory(0, on ? 1 : 0);
        context.fire(on ? BAND_TURNED_ON : BAND_TURNED_OFF);
    }

    private static Formatting textFormat(NodeSettingsView settings) {
        String[] names = new String[NUMBER_INPUTS.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = nameOr(settings.text(NUMBER_NAMES[i]), NUMBER_INPUTS[i]);
        }
        TextFormat format = TextFormat.parse(settings.text(TEMPLATE), names,
                nameOr(settings.text(TEXT_NAME), TEXT_INPUT));
        return new Formatting(format);
    }

    private static String nameOr(String name, String fallback) {
        String stripped = name.strip();
        return stripped.isEmpty() ? fallback : stripped;
    }

    /** A Text format node's template and the numbers it reads, reused every run (server thread only). */
    private static final class Formatting {
        private final TextFormat format;
        private final long[] numbers = new long[NUMBER_INPUTS.length];
        private final boolean readsText;

        Formatting(TextFormat format) {
            this.format = format;
            this.readsText = format.uses(TextFormat.TEXT_INPUT);
        }

        void run(NodeContext context) {
            for (int i = 0; i < numbers.length; i++) {
                numbers[i] = format.uses(i) ? context.number(NUMBER_INPUTS[i]) : 0;
            }
            CharSequence text = readsText ? context.text(TEXT_INPUT) : "";
            context.setText(0, format.format(numbers, text));
        }
    }
}
