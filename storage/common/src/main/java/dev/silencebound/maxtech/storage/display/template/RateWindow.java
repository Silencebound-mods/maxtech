package dev.silencebound.maxtech.storage.display.template;

/**
 * A few samples of an amount over a time window, for a template's rates and time-left values: at most one sample per
 * sixteenth of the window, older ones dropped, so a rate is the change from the oldest sample still inside the window
 * to now. Fixed size, no allocation after construction. Fed only while someone sees the display; its reader
 * {@link #clear}s it after a gap without reads, so a rate never spans the time nobody looked. Server thread.
 */
public final class RateWindow {
    private static final int SIZE = 17;

    private final long window;
    private final long step;
    private final long[] amounts = new long[SIZE];
    private final long[] times = new long[SIZE];
    private int head;
    private int size;

    /** A window {@code windowTicks} long (at least one tick). */
    public RateWindow(long windowTicks) {
        this.window = Math.max(1, windowTicks);
        this.step = Math.max(1, window / (SIZE - 1));
    }

    /** Records {@code amount} at {@code now} if a step passed since the newest sample; time going back starts over. */
    public void sample(long amount, long now) {
        if (size > 0) {
            long newest = times[(head + size - 1) % SIZE];
            if (now < newest) {
                size = 0;
            } else if (now - newest < step) {
                return;
            }
        }
        if (size == SIZE) {
            head = (head + 1) % SIZE;
            size--;
        }
        amounts[(head + size) % SIZE] = amount;
        times[(head + size) % SIZE] = now;
        size++;
        // Drop samples that left the window, but keep the newest two so there is always a span.
        while (size > 2 && now - times[(head + 1) % SIZE] >= window) {
            head = (head + 1) % SIZE;
            size--;
        }
    }

    /** The oldest kept amount; 0 without samples. */
    public long oldest() {
        return size == 0 ? 0 : amounts[head];
    }

    /** Ticks from the oldest kept sample to {@code now}; 0 without samples. */
    public long span(long now) {
        return size == 0 ? 0 : Math.max(0, now - times[head]);
    }

    /** Whether there is a span to measure a rate over at {@code now}: a sample from before it. */
    public boolean ready(long now) {
        return span(now) > 0;
    }

    /** The change from the oldest kept sample to {@code amount} now, per minute; 0 before there is a span. */
    public long perMinute(long amount, long now) {
        long span = span(now);
        return span <= 0 ? 0 : (long) ((double) (amount - oldest()) * 1200 / span);
    }

    /** Forgets every sample. */
    public void clear() {
        size = 0;
    }
}
