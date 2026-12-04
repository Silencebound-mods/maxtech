package dev.silencebound.maxtech.lib.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;

/**
 * A sub-rule: part of a rule made into a node of its own (canvas batch 2). Its body is a graph whose "Sub-rule input"
 * and "Sub-rule output" nodes are the ports of the sub-rule nodes that run it ({@link SubRules}). A rule keeps a copy
 * of each sub-rule it uses ({@link LogicGraph#subRules}); the host shares them between the rules of one network. When a
 * rule compiles, each sub-rule node is replaced by the body's nodes, so a sub-rule costs what its nodes cost inline.
 * Immutable.
 *
 * <p>
 * Saved inside the rule as {@code {"id": 123, "name": "...", "nodes": [...], "wires": [...]}} (plus {@code "groups"}
 * when the body has frames and {@code "rev"} once it was changed); the codec caps the body at {@link #HARD_MAX_NODES}
 * nodes and {@link #HARD_MAX_WIRES} wires.
 *
 * @param <K>
 *            what item settings hold
 * @param id
 *            the sub-rule's id, never 0; sub-rule nodes name it, and it stays the same when the body changes
 * @param name
 *            the name shown on its nodes and in the palette, 1 to {@link #MAX_NAME} characters
 * @param body
 *            the nodes inside; its own sub-rules are always empty (nested sub-rules sit beside it in the rule)
 * @param rev
 *            how often it was changed and saved, 0 or more; where two rules hold different versions of one id, the
 *            higher one is the newer ({@link SubRules#reconcile})
 */
public record SubRule<K>(long id, String name, LogicGraph<K> body, long rev) {
    /** Most sub-rules one rule carries. */
    public static final int HARD_MAX = 16;
    /** The longest name kept. */
    public static final int MAX_NAME = 24;
    /** Most nodes the codec reads in one body. */
    public static final int HARD_MAX_NODES = 256;
    /** Most wires the codec reads in one body. */
    public static final int HARD_MAX_WIRES = 1024;

    public SubRule {
        if (!body.subRules().isEmpty()) {
            body = body.withSubRules(List.of());
        }
        rev = Math.max(0, rev);
    }

    /** A sub-rule never changed since it was made. */
    public SubRule(long id, String name, LogicGraph<K> body) {
        this(id, name, body, 0);
    }

    /** A copy with {@code value} as its body. */
    public SubRule<K> withBody(LogicGraph<K> value) {
        return new SubRule<>(id, name, value, rev);
    }

    /** A copy with {@code value} as its id. */
    public SubRule<K> withId(long value) {
        return new SubRule<>(value, name, body, rev);
    }

    /** A copy with {@code value} as its revision. */
    public SubRule<K> withRev(long value) {
        return new SubRule<>(id, name, body, value);
    }

    /** Whether {@code other} has the same name and body, whatever its id and revision. */
    public boolean sameContent(SubRule<K> other) {
        return name.equals(other.name) && body.equals(other.body);
    }

    static <K> Codec<SubRule<K>> codec(Codec<LogicNode<K>> node) {
        Codec<Long> id = Codec.LONG
                .validate(value -> value != 0 ? DataResult.success(value) : DataResult.error(() -> "Sub-rule id 0"));
        return RecordCodecBuilder.create(instance -> instance.group(id.fieldOf("id").forGetter(SubRule::id),
                Codec.string(1, MAX_NAME).fieldOf("name").forGetter(SubRule::name),
                node.listOf(0, HARD_MAX_NODES).optionalFieldOf("nodes", List.of())
                        .forGetter(rule -> rule.body().nodes()),
                Wire.CODEC.listOf(0, HARD_MAX_WIRES).optionalFieldOf("wires", List.of())
                        .forGetter(rule -> rule.body().wires()),
                NodeGroup.CODEC.listOf(0, NodeGroup.HARD_MAX).optionalFieldOf("groups", List.of())
                        .forGetter(rule -> rule.body().groups()),
                Codec.LONG
                        .validate(value -> value >= 0
                                ? DataResult.success(value)
                                : DataResult.error(() -> "Sub-rule rev below 0"))
                        .optionalFieldOf("rev", 0L).forGetter(SubRule::rev),
                CanvasLayout.MAP_CODEC.forGetter(rule -> rule.body().layout()))
                .apply(instance,
                        (ruleId, name, nodes, wires, groups, rev, layout) -> new SubRule<>(ruleId, name,
                                new LogicGraph<>(nodes, wires, NodeGroup.pruned(groups, nodes), List.of(),
                                        layout.pruned(wires)),
                                rev)));
    }
}
