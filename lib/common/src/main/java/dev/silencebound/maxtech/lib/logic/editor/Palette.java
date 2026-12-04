package dev.silencebound.maxtech.lib.logic.editor;

import com.google.common.base.Splitter;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * The editor's node palette (M7L area F): node types grouped by category, and, while a wire is dragged from a port,
 * which of them could take the other end. From an output, a node fits when it has an input of the wire's type; from an
 * input, when it has an output of that type. A constant fits any value type from an input, by setting its kind. Pure.
 */
public final class Palette {
    /** The setting that picks a constant's output type; its choice ids are the port types' ids. */
    private static final String KIND = "kind";

    private Palette() {
    }

    /**
     * A palette row: a category heading ({@code type} empty) or a node type. A sub-rule row (canvas batch 2) has the
     * sub-rule node type, the sub-rule's id and its {@code name}; a heading with a {@code name} shows that lang key
     * instead of the category's.
     */
    public record Row(NodeCategory category, Optional<NodeType> type, long subRule, String name) {
        public Row(NodeCategory category, Optional<NodeType> type) {
            this(category, type, 0, "");
        }
    }

    /**
     * The rows the palette adds for sub-rules: inside a sub-rule ({@code inside}) its input and output nodes under
     * "This sub-rule", then the known sub-rules {@code rules} under "Sub-rules", leaving out the ones {@code entered}
     * (a sub-rule cannot run itself). Empty when there is nothing to add.
     */
    public static List<Row> subRuleRows(boolean inside, List<? extends SubRule<?>> rules, Collection<Long> entered) {
        List<Row> out = new ArrayList<>();
        if (inside) {
            out.add(new Row(NodeCategory.CHECK, Optional.empty(), 0, EditorLang.SUBRULE_PORTS));
            out.add(new Row(NodeCategory.READ, Optional.of(NodeTypes.SUBRULE_INPUT)));
            out.add(new Row(NodeCategory.ACT, Optional.of(NodeTypes.SUBRULE_OUTPUT)));
        }
        int heading = out.size();
        for (SubRule<?> rule : rules) {
            if (entered.contains(rule.id())) {
                continue;
            }
            if (out.size() == heading) {
                out.add(new Row(NodeCategory.CHECK, Optional.empty(), 0, EditorLang.SUBRULES));
            }
            out.add(new Row(NodeCategory.CHECK, Optional.of(NodeTypes.SUBRULE), rule.id(), rule.name()));
        }
        return out;
    }

    /** Every category with its node types under it, in registration order. */
    public static List<Row> rows() {
        return rows(true);
    }

    /**
     * The palette's rows: with {@code all}, every category with its node types under it in registration order;
     * otherwise only the common types ({@link NodeType#common()}), and only the categories that have one.
     */
    public static List<Row> rows(boolean all) {
        List<Row> rows = new ArrayList<>();
        List<NodeType> types = NodeTypes.all();
        for (NodeCategory category : NodeCategory.values()) {
            int heading = rows.size();
            for (NodeType type : types) {
                // Sub-rule nodes come from making or picking a sub-rule, not from the type list.
                if (type.category() == category && (all || type.common()) && !SubRules.subRuleType(type)) {
                    if (rows.size() == heading) {
                        rows.add(new Row(category, Optional.empty()));
                    }
                    rows.add(new Row(category, Optional.of(type)));
                }
            }
        }
        return rows;
    }

    /** Every node type in the palette's order, for a search with no wire. */
    public static List<NodeType> allTypes() {
        List<NodeType> types = new ArrayList<>();
        for (Row row : rows(true)) {
            row.type().ifPresent(types::add);
        }
        return types;
    }

    /**
     * The node types that could take the end of a wire dragged from a port of {@code type}: those with a port to join
     * ({@link #joinPort}), in the palette's order. Quick-add lists these and no others.
     */
    public static List<NodeType> compatible(PortType type, boolean fromOutput) {
        List<NodeType> types = new ArrayList<>();
        for (NodeType candidate : allTypes()) {
            if (joinPort(candidate, type, fromOutput).isPresent()) {
                types.add(candidate);
            }
        }
        return types;
    }

    /**
     * The {@code types} whose title ({@code title}) contains every word of {@code query}, case-insensitively; titles
     * that start with the first word come first, otherwise the order is kept. An empty query keeps everything.
     */
    public static List<NodeType> search(List<NodeType> types, String query, Function<NodeType, String> title) {
        List<String> words = Splitter.on(' ').omitEmptyStrings().trimResults()
                .splitToList(query.toLowerCase(Locale.ROOT));
        List<NodeType> first = new ArrayList<>();
        List<NodeType> rest = new ArrayList<>();
        for (NodeType type : types) {
            String name = title.apply(type).toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String word : words) {
                all &= name.contains(word);
            }
            if (all) {
                (words.isEmpty() || name.startsWith(words.get(0)) ? first : rest).add(type);
            }
        }
        first.addAll(rest);
        return first;
    }

    /**
     * The port of a new {@code node} that the end of a wire dragged from a port of {@code type} would join: an input
     * when the wire comes from an output ({@code fromOutput}), else an output. A required port is preferred. Empty when
     * the node has none of that type.
     */
    public static Optional<String> joinPort(NodeType node, PortType type, boolean fromOutput) {
        return joinPort(node, NodeSettings.empty(), type, fromOutput);
    }

    /**
     * {@link #joinPort(NodeType, PortType, boolean)} for a new {@code node} with {@code settings}, whose ports depend
     * on them (a sub-rule node: {@link SubRules#callSettings}).
     */
    public static <K> Optional<String> joinPort(NodeType node, NodeSettings<K> settings, PortType type,
            boolean fromOutput) {
        if (fromOutput) {
            Optional<String> optional = Optional.empty();
            for (Port port : node.inputs(settings)) {
                if (port.type() == type) {
                    if (port.required()) {
                        return Optional.of(port.name());
                    }
                    if (optional.isEmpty()) {
                        optional = Optional.of(port.name());
                    }
                }
            }
            return optional;
        }
        for (Port port : node.outputs(settingsFor(node, type, settings))) {
            if (port.type() == type) {
                return Optional.of(port.name());
            }
        }
        return Optional.empty();
    }

    /**
     * Settings for a new {@code node} that will feed a port of {@code type}: a constant or parameter gets the kind that
     * gives that type; other nodes keep {@code settings}.
     */
    public static <K> NodeSettings<K> settingsFor(NodeType node, PortType type, NodeSettings<K> settings) {
        if (node != NodeTypes.CONSTANT && node != NodeTypes.PARAMETER) {
            return settings;
        }
        return node.setting(KIND).filter(spec -> spec.choices().contains(type.id()))
                .map(spec -> settings.withText(KIND, type.id())).orElse(settings);
    }
}
