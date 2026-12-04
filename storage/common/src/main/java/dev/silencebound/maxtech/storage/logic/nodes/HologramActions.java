package dev.silencebound.maxtech.storage.logic.nodes;

import static dev.silencebound.maxtech.lib.logic.NodeTypes.ANY_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.DEVICE_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_ITEM;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.LABEL_NAME;
import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.logic.LogicServices;
import dev.silencebound.maxtech.lib.api.logic.NodeAction;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.api.logic.PortShape;
import dev.silencebound.maxtech.lib.logic.LogicLang;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeHints;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SettingSpec;
import dev.silencebound.maxtech.storage.hologram.ProjectorPages;
import dev.silencebound.maxtech.storage.hologram.ProjectorRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Logic actions on hologram projectors (owner 2026-12-04, {@code holograms-logic.html}): show or hide the panel, pick
 * its page, set its tone, write its text, highlight an item and give its chart values. They change only what the panel
 * shows, never its size or place, and only on projectors of the controller's own network: their label may not name
 * another network (the compiler says so, and the controller refuses one that arrives by wire). Like Storage's other
 * actions they are registered under bare ids through Lib's logic api and carried out by the Logic Controller's
 * {@link ActionHost#setHologram}, which checks the rule owner's access to each projector; the projector applies at most
 * {@code holograms.logicUpdatesPerSecond} changes a second ({@link ProjectorRules}).
 */
public final class HologramActions {
    public static final String SHOW = "show";
    public static final String PAGE = "page";
    public static final String TONE = "tone";
    public static final String TEXT = "text";
    public static final String VALUE = "value";
    public static final String VALUES = "values";
    public static final String BARS = "bars";
    /** Number inputs the chart node shows at most: its ports are "when", "values" and these (16 a node). */
    public static final int MAX_NUMBER_INPUTS = 14;
    /** In a hologram text: the node's value. */
    public static final String VALUE_PLACEHOLDER = "{value}";
    /** The label named another network. */
    public static final String WHY_OTHER_NETWORK = LogicLang.add("why.hologram_other_network",
            "Holograms take rules from their own network only");
    /** An item action got a tag or a fluid. */
    public static final String WHY_NOT_AN_ITEM = LogicLang.add("why.hologram_not_an_item",
            "Only a single item can be highlighted, not a tag or a fluid");

    private static final String DO = "do";
    private static final Port IN_DO = Port.optional(DO, EVENT, "When");
    private static final SettingSpec TONE_SPEC = SettingSpec.choice(TONE, "Tone", "own_colour", "Own colour", "teal",
            "Teal", "amber", "Amber", "red", "Red");
    private static final long SHOWN = 1;
    private static final long HIDDEN = 2;

    /** Shows the labelled projectors' panels while "show" is yes, hides them (flicker off) while no. */
    public static final NodeType SHOW_HIDE = register("hologram_show", "Show/Hide hologram",
            List.of(Port.required(SHOW, YES_NO, "Show"), IN_LABEL), List.of(DEVICE_LABEL), 1, context -> {
                long state = context.yes(SHOW) ? SHOWN : HIDDEN;
                if (state != context.memory(0)) {
                    context.setMemory(0, state);
                    StorageActions.ask(context, null, state == SHOWN ? 1 : 0, 0,
                            (c, item) -> new HologramChange(null, c.label(LABEL_NAME), ActionHost.HOLO_SHOW));
                }
            }, NodeHints.NONE.keepingNoMemory());
    /** Shows page "page" (1 to 8) of the labelled projectors when "when" fires, or whenever the page changes. */
    public static final NodeType SET_PAGE = register("hologram_page", "Set page",
            List.of(IN_DO, Port.optional(PAGE, NUMBER, "Page"), IN_LABEL),
            List.of(DEVICE_LABEL, SettingSpec.number(PAGE, 1, ProjectorPages.MAX_PAGES, 1, "Page")), 0, context -> {
                if (!context.isWired(DO) || context.fired(DO)) {
                    StorageActions.ask(context, null, Math.clamp(context.number(PAGE), 1, ProjectorPages.MAX_PAGES) - 1,
                            0, (c, item) -> new HologramChange(null, c.label(LABEL_NAME), ActionHost.HOLO_PAGE));
                }
            }, NodeHints.NONE);
    /** Sets the labelled panels' tone: their own colour, teal, amber or red. */
    public static final NodeType SET_TONE = register("hologram_tone", "Set tone", List.of(IN_DO, IN_LABEL),
            List.of(DEVICE_LABEL, TONE_SPEC), 0, new NodeBehaviour() {
                @Override
                public Object prepare(NodeSettingsView settings) {
                    return Math.max(0, TONE_SPEC.choiceIndex(settings.text(TONE)));
                }

                @Override
                public void evaluate(NodeContext context) {
                    if (!context.isWired(DO) || context.fired(DO)) {
                        StorageActions.ask(context, null, (Integer) context.prepared(), 0,
                                (c, item) -> new HologramChange(null, c.label(LABEL_NAME), ActionHost.HOLO_TONE));
                    }
                }
            }, NodeHints.NONE);
    /**
     * Shows a text on the labelled panels' shown page, as its text source; {@code {value}} in it shows "value", and a
     * text wired into "text" replaces the setting's.
     */
    public static final NodeType SET_TEXT = register("hologram_text", "Set text/value",
            List.of(IN_DO, Port.optional(TEXT, PortType.TEXT, "Text"), Port.optional(VALUE, NUMBER, "Value"), IN_LABEL),
            List.of(DEVICE_LABEL, SettingSpec.text(TEXT, false, "Message"),
                    SettingSpec.number(VALUE, -SettingSpec.MAX_NUMBER, SettingSpec.MAX_NUMBER, 0, "Value")),
            0, context -> {
                if (!context.isWired(DO) || context.fired(DO)) {
                    StorageActions.StorageAction action = StorageActions.ask(context, null, context.number(VALUE), 0,
                            (c, item) -> new HologramChange(null, c.label(LABEL_NAME), ActionHost.HOLO_TEXT));
                    if (action instanceof HologramChange change) {
                        change.text = context.text(TEXT);
                    }
                }
            }, NodeHints.NONE);
    /** Highlights an item in the labelled projectors' spinning item; no item shows what the screen shows again. */
    public static final NodeType SET_ITEM = register("hologram_item", "Set highlighted item",
            List.of(IN_DO, IN_ITEM, IN_LABEL), List.of(DEVICE_LABEL, ANY_ITEM), 0, context -> {
                if (!context.isWired(DO) || context.fired(DO)) {
                    StorageActions.ask(context, StorageActions.item(context), 0, 0,
                            (c, item) -> new HologramChange(item, c.label(LABEL_NAME), ActionHost.HOLO_ITEM));
                }
            }, NodeHints.NONE.takingRuntimeItem());
    /**
     * Gives the labelled projectors' 3D chart its columns: the amounts of a wired list (its first 16 entries), else the
     * first "bars" number inputs; neither shows the screen's own columns again.
     */
    public static final NodeType SET_CHART = register("hologram_chart", "Set chart values", chartInputs(),
            List.of(DEVICE_LABEL, SettingSpec.number(BARS, 0, MAX_NUMBER_INPUTS, 4, "Number inputs")), 0,
            HologramActions::chart, NodeHints.NONE, PortShape.leading(BARS, n -> 2 + n, n -> 0));

    static {
        describe(SHOW_HIDE, "Shows or hides labelled hologram panels, with the power-up flicker.",
                "show {label} while {show}");
        describe(SET_PAGE, "Picks which page labelled hologram projectors show.", "show page {page} on {label}");
        describe(SET_TONE, "Sets the colour of labelled hologram panels: their own, teal, amber or red.",
                "set the tone of {label} to {tone}");
        describe(SET_TEXT, "Shows a text on labelled hologram panels; {value} in it shows the value.",
                "show \"{text}\" on {label}");
        describe(SET_ITEM, "Chooses the item labelled hologram projectors show spinning.",
                "highlight {item} on {label}");
        describe(SET_CHART, "Gives the 3D chart of labelled hologram projectors its column values.",
                "chart the values on {label}");
    }

    private HologramActions() {
    }

    /** Loads the class, which registers the node types; during mod construction, with {@link StorageActions#init}. */
    public static void init() {
    }

    private static NodeType register(String id, String english, List<Port> inputs, List<SettingSpec> settings,
            int memory, NodeBehaviour behaviour, NodeHints hints) {
        return register(id, english, inputs, settings, memory, behaviour, hints, PortShape.ALL);
    }

    private static NodeType register(String id, String english, List<Port> inputs, List<SettingSpec> settings,
            int memory, NodeBehaviour behaviour, NodeHints hints, PortShape shape) {
        return NodeTypes.registerHosted(id, english, NodeCategory.ACT, inputs, List.of(), settings, 2, 1, memory, false,
                List.of(), behaviour, hints, shape);
    }

    private static void describe(NodeType type, String description, String sentence) {
        NodeTypes.describeHosted(type, description, sentence);
    }

    /** {@code text} with every {@link #VALUE_PLACEHOLDER} replaced by {@code value}; the value alone for no text. */
    public static String fillValue(String text, long value) {
        if (text.isEmpty()) {
            return Long.toString(value);
        }
        return text.contains(VALUE_PLACEHOLDER) ? text.replace(VALUE_PLACEHOLDER, Long.toString(value)) : text;
    }

    private static List<Port> chartInputs() {
        List<Port> inputs = new ArrayList<>();
        inputs.add(IN_DO);
        inputs.add(Port.optional(VALUES, PortType.LIST, "Values"));
        for (int i = 1; i <= MAX_NUMBER_INPUTS; i++) {
            inputs.add(Port.optional(number(i), NUMBER, Integer.toString(i)));
        }
        return List.copyOf(inputs);
    }

    /** The name of number input {@code i} (1-based) of the chart node. */
    public static String number(int i) {
        return "n" + i;
    }

    private static final String[] NUMBERS = new String[MAX_NUMBER_INPUTS];

    static {
        for (int i = 0; i < MAX_NUMBER_INPUTS; i++) {
            NUMBERS[i] = number(i + 1);
        }
    }

    private static void chart(NodeContext context) {
        if (context.isWired(DO) && !context.fired(DO)) {
            return;
        }
        StorageActions.StorageAction action = StorageActions.ask(context, null, 0, 0,
                (c, item) -> new HologramChange(null, c.label(LABEL_NAME), ActionHost.HOLO_CHART));
        if (!(action instanceof HologramChange change)) {
            return;
        }
        int count = 0;
        if (context.isWired(VALUES)) {
            LogicList list = context.list(VALUES);
            count = Math.min(list.size(), ProjectorRules.MAX_BARS);
            for (int i = 0; i < count; i++) {
                change.bars[i] = list.amount(i);
            }
        } else {
            count = (int) Math.clamp(context.number(BARS), 0, MAX_NUMBER_INPUTS);
            for (int i = 0; i < count; i++) {
                change.bars[i] = context.number(NUMBERS[i]);
            }
        }
        change.count = count;
    }

    /**
     * A change to what labelled projectors show: a setting, so a later one of a run for the same label and kind
     * replaces it. {@link #value} holds whether to show, the page (0-based), the tone or the text's value.
     */
    static final class HologramChange extends StorageActions.StorageAction {
        private final String label;
        private final int what;
        /** The text of a text change, as the node read it. */
        String text = "";
        /** The chart's values; the first {@link #count} count. */
        final long[] bars = new long[ProjectorRules.MAX_BARS];
        int count;

        HologramChange(@Nullable Object item, String label, int what) {
            super(item);
            this.label = label;
            this.what = what;
        }

        @Override
        public void perform(LogicServices services) {
            ActionHost<Object> host = host(services);
            if (host != null) {
                host.setHologram(label, what, value, item, text, bars, count);
            }
        }

        @Override
        public boolean replaces() {
            return true;
        }

        @Override
        public boolean sameTarget(NodeAction other) {
            return other instanceof HologramChange that && label.equals(that.label) && what == that.what;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof HologramChange that && label.equals(that.label) && what == that.what
                    && Objects.equals(item, that.item);
        }

        @Override
        public int hashCode() {
            return label.hashCode() * 31 + what;
        }
    }
}
