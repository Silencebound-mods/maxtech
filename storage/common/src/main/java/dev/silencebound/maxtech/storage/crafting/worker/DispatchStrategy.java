package dev.silencebound.maxtech.storage.crafting.worker;

/**
 * How a batch is shared out over several targets ({@link DispatchSplit}): Recipe Book workers level by finish time
 * ({@link #FASTEST}), logic's machine pools (M7L2) split the other two ways through {@code ShareSplit}. Every strategy
 * splits a batch across the targets that accept it; they differ in what they balance.
 */
public enum DispatchStrategy {
    /** Earliest estimated finish: crafts in flight times the duration of a craft at each target. */
    FASTEST,
    /** Even shares, starting with the first target. */
    ROUND_ROBIN,
    /** Fewest crafts in flight, whatever they take. */
    LOWEST_LOAD
}
