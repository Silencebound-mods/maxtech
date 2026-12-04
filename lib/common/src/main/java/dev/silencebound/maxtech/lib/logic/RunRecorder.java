package dev.silencebound.maxtech.lib.logic;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * The last few runs of one rule, for the editor's replay: per run its id, game time, cost, the value in every slot
 * after it, which nodes it evaluated and its why trace. A ring of at most {@link #capacity()} runs, oldest dropped
 * first. The controller keeps one only while somebody has the rule open in the editor and drops it after, so a rule
 * nobody watches records nothing; it is never saved. A new evaluator (a save, a revert) starts the ring afresh, since
 * slots and positions belong to one compiled graph. After its arrays are made, {@link #record} allocates nothing.
 * Server thread only.
 */
public final class RunRecorder {
    /** The most runs any recorder keeps, whatever the config says. */
    public static final int HARD_MAX = 32;

    private final int capacity;
    private @Nullable LogicEvaluator<?> evaluator;
    private final long[] run;
    private final long[] time;
    private final int[] cost;
    private long[][] values = new long[0][];
    private long[][] evaluated = new long[0][];
    private final int[][] whyNode;
    private final String[][] whyKey;
    private final long[][] whyValues;
    private final String[][] whyText;
    private final int[] whySize;
    /** Where the next run goes. */
    private int head;
    private int size;

    /** A recorder of the last {@code capacity} runs (1 to {@link #HARD_MAX}). */
    public RunRecorder(int capacity) {
        this.capacity = Math.clamp(capacity, 1, HARD_MAX);
        run = new long[this.capacity];
        time = new long[this.capacity];
        cost = new int[this.capacity];
        whyNode = new int[this.capacity][RunTrace.CAPACITY];
        whyKey = new String[this.capacity][RunTrace.CAPACITY];
        whyValues = new long[this.capacity][RunTrace.CAPACITY * 2];
        whyText = new String[this.capacity][RunTrace.CAPACITY];
        whySize = new int[this.capacity];
    }

    /** The most runs kept. */
    public int capacity() {
        return capacity;
    }

    /** Runs kept now. */
    public int size() {
        return size;
    }

    /** Whether the runs kept are {@code evaluator}'s, so their slots and positions are its own. */
    @SuppressWarnings("ReferenceEquality") // one recorder follows one evaluator object
    public boolean follows(LogicEvaluator<?> evaluator) {
        return evaluator == this.evaluator;
    }

    /** Forgets every run. */
    public void clear() {
        size = 0;
        head = 0;
    }

    /**
     * Keeps the run {@code evaluator} just made at {@code gameTime} with its cost {@code checks}. The evaluator should
     * track evaluated nodes ({@link LogicEvaluator#trackEvaluated}); without it no node counts as evaluated.
     */
    @SuppressWarnings("ReferenceEquality") // one recorder follows one evaluator object
    public void record(LogicEvaluator<?> evaluator, long gameTime, int checks) {
        if (evaluator != this.evaluator) {
            this.evaluator = evaluator;
            int slots = evaluator.slotCount();
            int words = (evaluator.graph().nodes.length + 63) >>> 6;
            values = new long[capacity][slots];
            evaluated = new long[capacity][words];
            clear();
        }
        int at = head;
        run[at] = evaluator.runs();
        time[at] = gameTime;
        cost[at] = checks;
        long[] into = values[at];
        for (int slot = 0; slot < into.length; slot++) {
            into[slot] = evaluator.value(slot);
        }
        long[] bits = evaluated[at];
        Arrays.fill(bits, 0);
        int positions = evaluator.graph().nodes.length;
        for (int pos = 0; pos < positions; pos++) {
            if (evaluator.evaluatedInLastRun(pos)) {
                bits[pos >>> 6] |= 1L << pos;
            }
        }
        RunTrace trace = evaluator.trace();
        int entries = trace.size();
        for (int i = 0; i < entries; i++) {
            whyNode[at][i] = trace.node(i);
            whyKey[at][i] = trace.reason(i);
            whyValues[at][i * 2] = trace.first(i);
            whyValues[at][i * 2 + 1] = trace.second(i);
            whyText[at][i] = trace.text(i);
        }
        whySize[at] = entries;
        head = (head + 1) % capacity;
        size = Math.min(size + 1, capacity);
    }

    /** The ring index of the {@code i}-th kept run, oldest first. */
    private int at(int i) {
        return Math.floorMod(head - size + i, capacity);
    }

    /** The id ({@link LogicEvaluator#runs}) of the {@code i}-th kept run, oldest first. */
    public long run(int i) {
        return run[at(i)];
    }

    /** Which kept run (oldest first) has id {@code id}, or -1. */
    public int find(long id) {
        for (int i = 0; i < size; i++) {
            if (run[at(i)] == id) {
                return i;
            }
        }
        return -1;
    }

    /** The game time of the {@code i}-th kept run. */
    public long gameTime(int i) {
        return time[at(i)];
    }

    /** The checks the {@code i}-th kept run cost. */
    public int cost(int i) {
        return cost[at(i)];
    }

    /** The value slot {@code slot} held after the {@code i}-th kept run. */
    public long value(int i, int slot) {
        return values[at(i)][slot];
    }

    /** Whether the {@code i}-th kept run evaluated the node at {@code position}. */
    public boolean evaluated(int i, int position) {
        return (evaluated[at(i)][position >>> 6] & (1L << position)) != 0;
    }

    /** The why entries of the {@code i}-th kept run (at most {@link RunTrace#CAPACITY}). */
    public int whySize(int i) {
        return whySize[at(i)];
    }

    /** The node of why entry {@code e} of the {@code i}-th kept run. */
    public int whyNode(int i, int e) {
        return whyNode[at(i)][e];
    }

    /** The reason key of why entry {@code e} of the {@code i}-th kept run. */
    public String whyKey(int i, int e) {
        return whyKey[at(i)][e];
    }

    /** The first value of why entry {@code e} of the {@code i}-th kept run. */
    public long whyFirst(int i, int e) {
        return whyValues[at(i)][e * 2];
    }

    /** The second value of why entry {@code e} of the {@code i}-th kept run. */
    public long whySecond(int i, int e) {
        return whyValues[at(i)][e * 2 + 1];
    }

    /** The text of why entry {@code e} of the {@code i}-th kept run. */
    public String whyText(int i, int e) {
        return whyText[at(i)][e];
    }
}
