package dev.silencebound.maxtech.storage.crafting.client;

/**
 * The debounce of the craft request screen: a plan is made again some ticks after the last change to the amount, never
 * while another plan is in flight (the server runs one at a time and answers a second with a busy notice). It stays
 * armed until the answer is in, then fires once, so the latest amount is the one planned. Client thread.
 */
final class ReplanTimer {
    private final int delay;
    /** Ticks until due, or -1 when disarmed. */
    private int left = -1;

    ReplanTimer(int delay) {
        this.delay = delay;
    }

    /** A change happened: wait the full delay again. */
    void arm() {
        left = delay;
    }

    void cancel() {
        left = -1;
    }

    /** Whether a plan is due or waiting for the one in flight. */
    boolean armed() {
        return left >= 0;
    }

    /**
     * One tick; true when a plan is to be sent now (and the timer is disarmed).
     *
     * @param planning
     *            whether a plan request is still unanswered
     */
    boolean tick(boolean planning) {
        if (left < 0) {
            return false;
        }
        if (left > 0) {
            left--;
            return false;
        }
        if (planning) {
            return false;
        }
        left = -1;
        return true;
    }
}
