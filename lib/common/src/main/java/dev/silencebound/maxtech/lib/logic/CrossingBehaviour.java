package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;

/**
 * A value crossing a limit with a switch-back value (a host's count, sensor value or link load): fires when it turns
 * past the limit; memory slot 0 is the state ({@link Checks}). Its types' outputs are the event, the yes/no "past the
 * limit" and the value, in that order, and its one watch is the value. The settings are {@link NodeTypes#MODE} (when
 * the type has one), {@link NodeTypes#THRESHOLD} and {@link NodeTypes#SWITCH_BACK}.
 *
 * <p>
 * Crossings sit on the busiest watches (an item count changes with every insert), so the evaluator runs them and asks
 * whether a change matters without calling through {@link NodeContext} ({@link CompiledNode.Behaving#crossing}); the
 * methods here are the same rules for a run-time item (a For each's pass), which the evaluator cannot read ahead.
 */
public final class CrossingBehaviour implements NodeBehaviour {
    static final int CROSSED = 0;
    static final int PAST = 1;
    static final int VALUE_OUT = 2;

    private final boolean hasMode;

    /** {@code hasMode}: whether the type has the above/below choice; without one it crosses above. */
    public CrossingBehaviour(boolean hasMode) {
        this.hasMode = hasMode;
    }

    /** The node's mode, limit and switch-back value, worked out when the rule is compiled. */
    record Limits(int mode, long threshold, long switchBack) {
    }

    @Override
    public Object prepare(NodeSettingsView settings) {
        int mode = hasMode && "below".equals(settings.text(NodeTypes.MODE)) ? Checks.BELOW : Checks.ABOVE;
        long threshold = settings.number(NodeTypes.THRESHOLD);
        long switchBack = threshold;
        if (settings.isSet(NodeTypes.SWITCH_BACK)) {
            // The set switch-back value, at most the limit above it (at least the limit below).
            long wanted = settings.number(NodeTypes.SWITCH_BACK);
            switchBack = mode == Checks.ABOVE ? Math.min(wanted, threshold) : Math.max(wanted, threshold);
        }
        return new Limits(mode, threshold, switchBack);
    }

    @Override
    public void evaluate(NodeContext context) {
        Limits limits = (Limits) context.prepared();
        long current = context.watched(0);
        context.setNumber(VALUE_OUT, current);
        long was = context.memory(0);
        long state = Checks.state(limits.mode, current, limits.threshold, limits.switchBack, 0, was);
        // The yes/no follows the state on every run, so after a load it shows the remembered state.
        context.setYes(PAST, state == Checks.YES);
        if (state == was) {
            context.explain(LogicLang.WHY_STILL, current, state == Checks.YES ? limits.switchBack : limits.threshold);
            return;
        }
        context.setMemory(0, state);
        if (state == Checks.YES) {
            context.fire(CROSSED);
        }
    }

    /** A new value matters only when it crosses (or something reads the value itself). */
    @Override
    public boolean matters(NodeContext context, int watch, long current) {
        if (context.isUsed(VALUE_OUT)) {
            return true;
        }
        Limits limits = (Limits) context.prepared();
        long was = context.memory(0);
        return Checks.state(limits.mode, current, limits.threshold, limits.switchBack, 0, was) != was;
    }
}
