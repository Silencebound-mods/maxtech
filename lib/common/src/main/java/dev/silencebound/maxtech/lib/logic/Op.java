package dev.silencebound.maxtech.lib.logic;

/**
 * What a node does when it runs; {@link LogicEvaluator} switches on it. Every node type has one. A new behaviour adds a
 * constant here and a case in the evaluator; node types that only differ in ports or settings share one. Other mods'
 * node types (Storage's network nodes and actions among them) run through their
 * {@link dev.silencebound.maxtech.lib.api.logic.NodeBehaviour}: {@link #BEHAVIOUR}. Public for Storage's engine tests
 * only.
 */
public enum Op {
    REDSTONE_CHANGES, CONSTANT, COMPARE, AND, OR, NOT, IF, LATCH, COUNTER, HOLD, REDSTONE_OUT, DELAY, TIMER, GRAPH_START, DAYTIME_CHANGES, WEATHER_CHANGES, DAYTIME, WEATHER, MATH, BETWEEN, SELECT, XOR, TOGGLE, EDGE, STATS, CHANGE_RATE, COOLDOWN, PULSE_REDSTONE, PLAYERS_NEAR, VARIABLE, SET_VARIABLE, RUN_RULE, RULE_CALLED, WAIT_UNTIL, REDSTONE_STRENGTH, SCRIPT, SEQUENCE, STEP_IS, FOR_EACH, PARAMETER, BEHAVIOUR, SUBRULE, SUBRULE_INPUT, SUBRULE_OUTPUT;

    /** The watch kind a source node of this op reads, or null for nodes that read only their wires. */
    @org.jspecify.annotations.Nullable
    public WatchKind watch() {
        return switch (this) {
            case REDSTONE_CHANGES, REDSTONE_STRENGTH -> WatchKind.REDSTONE;
            case DAYTIME_CHANGES, DAYTIME -> WatchKind.DAYTIME;
            case WEATHER_CHANGES, WEATHER -> WatchKind.WEATHER;
            case PLAYERS_NEAR -> WatchKind.PLAYERS_NEAR;
            case VARIABLE -> WatchKind.VARIABLE;
            case RULE_CALLED -> WatchKind.RULE_CALLED;
            default -> null;
        };
    }

    /** Whether the op emits an action. */
    public boolean acts() {
        return switch (this) {
            case REDSTONE_OUT, PULSE_REDSTONE, SET_VARIABLE, RUN_RULE -> true;
            default -> false;
        };
    }

    /**
     * Action points one action of this op costs against the team's action budget
     * ({@code logic.teamActionPointsPerSecond}, M7L2 chunk 5): about 1 point per microsecond of server time the action
     * took on a real level, from the higher median of the two measurements in
     * {@code docs/milestones/M7L2/cost-benchmark.md}, rounded, at least 1. Measured weights like the nodes' check
     * costs, so constants rather than config; the budget is config. 0 for ops that do not act.
     */
    int actionPoints() {
        return switch (this) {
            case SET_VARIABLE, RUN_RULE -> 1;
            // A pulse is a redstone write like redstone out (its end is a second action, charged again).
            case REDSTONE_OUT, PULSE_REDSTONE -> 2;
            default -> 0;
        };
    }

    /**
     * For acting ops, whether a second emission of the same action within one run replaces the first (settings such as
     * on/off) rather than being dropped as a duplicate (one-shot work such as a craft request).
     */
    boolean replaces() {
        return this == REDSTONE_OUT || this == PULSE_REDSTONE || this == SET_VARIABLE;
    }

    /**
     * Whether a node of this op saves its memory. Actions do not, so after a load they set their devices once more; a
     * pulse does, since its memory is when it switches off again. Behaviour types follow their hints
     * ({@link NodeType#savesMemory()}).
     */
    boolean savesMemory() {
        return !acts() || this == PULSE_REDSTONE;
    }
}
