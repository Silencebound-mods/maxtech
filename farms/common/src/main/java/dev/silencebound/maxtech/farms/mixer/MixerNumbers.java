package dev.silencebound.maxtech.farms.mixer;

/**
 * The mixer's balance numbers, from Farms' server config: what one run uses and makes, how long it takes and what it
 * costs. The recipe says what is mixed; these say how much. Immutable.
 *
 * @param items
 *            the first item input's count (bone meal, magma cream or nether wart, chorus fruit)
 * @param waterMb
 *            the first tank input's amount in mB
 * @param mediumMb
 *            the first tank output's amount in mB
 * @param durationTicks
 *            ticks per run, at least 1
 * @param muPerTick
 *            MU drawn each tick of a run
 */
public record MixerNumbers(int items, int waterMb, int mediumMb, int durationTicks, int muPerTick) {
}
