package dev.silencebound.maxtech.lib.api.client.hologram;

import org.jetbrains.annotations.ApiStatus;

/**
 * The columns of a 3D bar chart ({@link Holograms#drawChart}): up to {@link #MAX_BARS} shares from 0 to 1, each shown
 * eased towards its value, so columns grow in from nothing when the chart is new and glide to new values. The caller
 * sets the values when its data changes; easing happens as the chart is drawn. Render thread only; not thread-safe.
 */
@ApiStatus.Experimental
public final class HologramChart {
    /** Most columns one chart draws. */
    public static final int MAX_BARS = 16;
    /** Share of the remaining distance a column closes per tick. */
    private static final float EASE_PER_TICK = 0.15F;

    private final float[] target = new float[MAX_BARS];
    private final float[] shown = new float[MAX_BARS];
    private int count;
    private float lastTime = Float.NaN;

    /** Sets how many columns the chart has, 0 to {@link #MAX_BARS}; new columns start at 0. */
    public HologramChart count(int count) {
        int clamped = Math.clamp(count, 0, MAX_BARS);
        for (int i = this.count; i < clamped; i++) {
            shown[i] = 0F;
            target[i] = 0F;
        }
        this.count = clamped;
        return this;
    }

    /** Sets column {@code index}'s share, clamped to 0 to 1; indexes outside the count are ignored. */
    public HologramChart set(int index, float share) {
        if (index >= 0 && index < count) {
            target[index] = Float.isNaN(share) ? 0F : Math.clamp(share, 0F, 1F);
        }
        return this;
    }

    /** How many columns the chart has. */
    public int count() {
        return count;
    }

    /** Column {@code index}'s height as drawn now, 0 to 1. */
    public float shown(int index) {
        return index >= 0 && index < count ? shown[index] : 0F;
    }

    /** Column {@code index}'s value, 0 to 1. */
    public float target(int index) {
        return index >= 0 && index < count ? target[index] : 0F;
    }

    /** Moves every column towards its value by the ticks since the last call ({@code time} in ticks). */
    public void ease(float time) {
        float ticks = Float.isNaN(lastTime) ? 0F : Math.clamp(time - lastTime, 0F, 20F);
        lastTime = time;
        float step = 1F - (float) Math.pow(1F - EASE_PER_TICK, ticks);
        for (int i = 0; i < count; i++) {
            float gap = target[i] - shown[i];
            shown[i] = Math.abs(gap) < 0.001F ? target[i] : shown[i] + gap * step;
        }
    }
}
