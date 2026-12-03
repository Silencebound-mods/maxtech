package dev.silencebound.maxtech.lib.api.client.gui;

import java.util.function.Supplier;
import net.minecraft.Util;
import org.jetbrains.annotations.ApiStatus;

/**
 * The toolkit's animation timing: durations, an ease-out curve and two small state holders a widget keeps as fields
 * ({@link Fade} for hovers, {@link Tween} for positions, bars and counts). Animations run on the client's frame time
 * ({@link #now()}), never on ticks, snap to whole pixels and never delay input: a click acts at once and the animation
 * follows. The player's {@link GuiMotion} level sets durations to zero instead of taking another code path. Nothing
 * here allocates per frame. Client thread only, except the pure math.
 */
@ApiStatus.Experimental
public final class Motion {
    /** How long a hover highlight takes to fade in. */
    public static final int HOVER_IN_MS = 90;
    /** How long a hover highlight takes to fade out. */
    public static final int HOVER_OUT_MS = 140;
    /** How long a pressed button stays down. */
    public static final int PRESS_MS = 80;
    /** How long a tab indicator takes to slide to the new tab. */
    public static final int SLIDE_MS = 140;
    /** How long a bar takes to ease up to a new value; about one or two server updates. */
    public static final int BAR_MS = 120;
    /** How long a count takes to tick up, however far it jumps. */
    public static final int COUNT_MS = 300;
    /** The longest frame gap a fade advances by, so a stalled frame does not skip an animation. */
    static final int MAX_STEP_MS = 50;

    private static volatile Supplier<String> level = GuiMotion.FULL::configName;

    private Motion() {
    }

    /**
     * Sets where the motion level is read from; Lib calls it once at client init with its client config. Until then it
     * is {@link GuiMotion#FULL}.
     *
     * @param source
     *            read on every draw on the client thread; must not throw
     */
    @ApiStatus.Internal
    public static void setLevelSource(Supplier<String> source) {
        level = source;
    }

    /** The player's motion level now. */
    public static GuiMotion level() {
        return GuiMotion.fromConfig(level.get());
    }

    /** The client's frame clock in milliseconds. */
    public static long now() {
        return Util.getMillis();
    }

    /** How far an animation {@code elapsedMs} into {@code durationMs} is, from 0 to 1; 1 for a zero duration. */
    public static float progress(long elapsedMs, int durationMs) {
        if (durationMs <= 0) {
            return 1.0F;
        }
        return Math.clamp((float) elapsedMs / durationMs, 0.0F, 1.0F);
    }

    /** Whether a button pressed at {@code pressedAt} still shows pressed down at {@code now}. */
    public static boolean held(long pressedAt, long now, GuiMotion motion) {
        return motion.hovers() && now >= pressedAt && now - pressedAt < PRESS_MS;
    }

    /** The ease-out curve (cubic): fast at the start, slowing into the end; {@code t} is clamped to 0 to 1. */
    public static float easeOut(float t) {
        float u = 1.0F - Math.clamp(t, 0.0F, 1.0F);
        return 1.0F - u * u * u;
    }

    /** The value {@code t} of the way from {@code from} to {@code to}, rounded to a whole number (whole pixels). */
    public static long lerp(long from, long to, float t) {
        return from + Math.round((to - from) * (double) Math.clamp(t, 0.0F, 1.0F));
    }

    /**
     * A highlight that fades in and out: 0 is off, 1 fully on. Keep one per widget and call {@link #update} once per
     * frame. Mutable; client thread.
     */
    public static final class Fade {
        private float value;
        private long last = Long.MIN_VALUE;

        /** Moves toward on or off by the time since the last update and returns the new value (0 to 1). */
        public float update(boolean on, long now, GuiMotion motion) {
            float target = on ? 1.0F : 0.0F;
            if (!motion.hovers() || last == Long.MIN_VALUE) {
                value = target;
            } else {
                long step = Math.clamp(now - last, 0, MAX_STEP_MS);
                float delta = (float) step / (on ? HOVER_IN_MS : HOVER_OUT_MS);
                value = on ? Math.min(target, value + delta) : Math.max(target, value - delta);
            }
            last = now;
            return value;
        }

        /** The value the last update returned. */
        public float value() {
            return value;
        }
    }

    /**
     * A whole number that eases to its target: a tab indicator's position, a bar's filled pixels, a count. Keep one per
     * animated value and read {@link #value} each frame. Mutable; client thread.
     */
    public static final class Tween {
        private long from;
        private long to;
        private long start;
        private boolean set;

        /** Jumps to {@code value} with no animation. */
        public void snap(long value) {
            from = value;
            to = value;
            set = true;
        }

        /**
         * Starts easing from where it is now to {@code target} over {@code durationMs}, unless that is already the
         * target. The first call, or a zero duration, jumps. Returns the value now.
         */
        public long to(long target, long now, int durationMs) {
            if (!set || durationMs <= 0) {
                snap(target);
                return target;
            }
            if (target != to) {
                from = value(now, durationMs);
                to = target;
                start = now;
            }
            return value(now, durationMs);
        }

        /**
         * Like {@link #to}, but a target below the shown value jumps at once, so the shown value is never more than the
         * real one (bars and progress).
         */
        public long upTo(long target, long now, int durationMs) {
            if (set && target < value(now, durationMs)) {
                snap(target);
                return target;
            }
            return to(target, now, durationMs);
        }

        /** The value at {@code now} for an animation of {@code durationMs}. */
        public long value(long now, int durationMs) {
            return lerp(from, to, easeOut(progress(now - start, durationMs)));
        }

        /** The value it is easing to. */
        public long target() {
            return to;
        }
    }
}
