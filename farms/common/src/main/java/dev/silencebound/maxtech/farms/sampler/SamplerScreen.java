package dev.silencebound.maxtech.farms.sampler;

import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * What the sampler's screen shows, as pure logic for the client renderer: the screen is clear glass unless the player
 * targets something scannable. Also the screen's layout canvas. Stateless; any thread.
 */
public final class SamplerScreen {
    /** Canvas width in layout units; the glass is 9.4 by 5.9 model pixels, so 320 by 200 keeps units square. */
    public static final int WIDTH = 320;
    /** Canvas height in layout units. */
    public static final int HEIGHT = 200;
    /** Seconds the screen takes to fade in or out. */
    public static final float FADE_SECONDS = 0.45F;
    /** How long a finished sample stays on the screen while the player keeps targeting the mob. */
    public static final long DONE_MILLIS = 4000;
    /** How far past the interaction range the screen still finds a target, to say it is out of range. */
    public static final double SEARCH_FACTOR = 2.0;

    private SamplerScreen() {
    }

    /** The screen's states; {@link #EMPTY} is clear glass. */
    public enum State {
        EMPTY, TARGETING, SCANNING, DONE, ERROR
    }

    /** Why the targeted mob can't be sampled right now, shown in {@link State#ERROR}. */
    public enum Problem {
        NONE, NOT_SAMPLABLE, BOSS, OUT_OF_RANGE, NO_CHARGE, NO_VIAL
    }

    /**
     * The problem with a target the sampler refuses with {@code refusal} (null for none) at the given range; null when
     * the target is not scannable at all (anything that is not a mob, or a dead one), so the glass stays clear.
     * Players, babies and bosses are scannable but not samplable (a boss has its own problem); a target out of range
     * comes before a missing charge, and a missing charge before a missing vial.
     */
    public static @Nullable Problem problem(SamplerItem.@Nullable Refusal refusal, boolean inRange) {
        if (refusal == SamplerItem.Refusal.NOT_A_MOB) {
            return null;
        }
        if (refusal == SamplerItem.Refusal.BOSS) {
            return Problem.BOSS;
        }
        if (refusal == SamplerItem.Refusal.PLAYER || refusal == SamplerItem.Refusal.BABY) {
            return Problem.NOT_SAMPLABLE;
        }
        if (!inRange) {
            return Problem.OUT_OF_RANGE;
        }
        if (refusal == SamplerItem.Refusal.NO_CHARGE) {
            return Problem.NO_CHARGE;
        }
        return refusal == SamplerItem.Refusal.NO_VIAL ? Problem.NO_VIAL : Problem.NONE;
    }

    /**
     * Whether a mob of class level {@code danger} (1 to 5, {@link SamplerScan#NO_CLASS} for none) is above the highest
     * class {@code highestMedium} (a level) that any medium tier allows, so no lab could culture its specimen. A
     * warning on the screen only; the sampler still samples it.
     */
    public static boolean aboveEveryMedium(int danger, int highestMedium) {
        return danger != SamplerScan.NO_CLASS && danger > highestMedium;
    }

    /** The charge as a whole percent of {@code capacity}, 0 to 100. */
    public static int chargePercent(long charge, long capacity) {
        return capacity <= 0 ? 0 : (int) Math.max(0, Math.min(100, charge * 100 / capacity));
    }

    /** A key identifying the stock line's content, so it is rebuilt only when it changes. */
    public static int stockKey(int percent, int vials) {
        return percent * 100_000 + Math.min(vials, 99_999);
    }

    /**
     * The state to show: scanning while the player samples, else nothing without a scannable target ({@code problem}
     * null), else the finished sample while it is recent and still targeted, else an error or the target.
     */
    public static State select(boolean sampling, @Nullable Problem problem, boolean doneShowing) {
        if (sampling) {
            return State.SCANNING;
        }
        if (problem == null) {
            return State.EMPTY;
        }
        if (doneShowing) {
            return State.DONE;
        }
        return problem == Problem.NONE ? State.TARGETING : State.ERROR;
    }

    /** Whether a sample finished at {@code doneAt} (ms, 0 for none) still shows at {@code now}. */
    public static boolean doneShowing(long doneAt, long now) {
        return doneAt != 0 && now - doneAt < DONE_MILLIS;
    }

    /** The screen's opacity {@code seconds} after {@code alpha}, moving to 1 while {@code shown} and to 0 otherwise. */
    public static float fade(float alpha, boolean shown, float seconds) {
        float step = seconds / FADE_SECONDS;
        return Mth.clamp(shown ? alpha + step : alpha - step, 0, 1);
    }

    /** How many of {@code segments} ring segments are lit at {@code progress} (0 to 1). */
    public static int litSegments(float progress, int segments) {
        return Mth.clamp((int) (progress * segments), 0, segments);
    }

    /** {@code value} in tenths, rounded, for distances shown with one decimal. */
    public static int tenths(double value) {
        return (int) Math.round(value * 10);
    }
}
