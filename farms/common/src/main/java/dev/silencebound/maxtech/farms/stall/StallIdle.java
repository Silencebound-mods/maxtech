package dev.silencebound.maxtech.farms.stall;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * The idle moves of a stall's animal (FM6 item 3e, mockup A1), a pure function of the client's game time and a
 * per-stall seed: now and then a head turn to one side or a head lowered (grazing, pecking), calm in between. The
 * stalls of a row are out of step because every seed has its own period and offset. The renderer applies the angles to
 * the copy's head through the vanilla model's own head yaw and pitch, so any animal's model follows. Nothing is stored
 * or allocated. Any thread.
 */
public final class StallIdle {
    /** A move lasts this many ticks; a stall rests 4 to 9 seconds between moves. */
    public static final float MOVE_TICKS = 40F;
    /** The head turns this far to either side at most; the body never turns. */
    public static final float TURN_DEGREES = 30F;
    public static final float DOWN_DEGREES = 42F;
    private static final int REST_MIN = 80;
    private static final int REST_SPREAD = 100;
    private static final int TURN_LEFT = 0;
    private static final int TURN_RIGHT = 1;

    private StallIdle() {
    }

    /**
     * Sets the idle move on the client copy {@code animal} for {@code time} ticks: the head's turn and pitch, through
     * the fields the vanilla model reads. The body always faces straight ahead (yaw 0, the way the renderer turns it to
     * the aisle); only the head moves, within {@link #TURN_DEGREES}.
     */
    public static void apply(Entity animal, float time, int seed, boolean pecking) {
        float pitch = headPitch(time, seed, pecking);
        animal.setXRot(pitch);
        animal.xRotO = pitch;
        animal.setYRot(0F);
        animal.yRotO = 0F;
        if (animal instanceof LivingEntity living) {
            float yaw = Math.max(-TURN_DEGREES, Math.min(TURN_DEGREES, headYaw(time, seed)));
            living.yBodyRot = 0F;
            living.yBodyRotO = 0F;
            living.yHeadRot = yaw;
            living.yHeadRotO = yaw;
        }
    }

    private static int hash(int value) {
        int h = value * 0x9E3779B1;
        return h ^ (h >>> 15);
    }

    /** The ticks of one period (a move and its rest) for {@code seed}. */
    public static int period(int seed) {
        return (int) MOVE_TICKS + REST_MIN + Math.floorMod(hash(seed), REST_SPREAD);
    }

    /** Ticks into the current period at {@code time}, with the fraction of the tick. */
    private static float local(float time, int seed, int period) {
        long whole = (long) Math.floor(time);
        return Math.floorMod(whole + hash(seed + 1), (long) period) + (time - whole);
    }

    private static long cycle(float time, int seed, int period) {
        return Math.floorDiv((long) Math.floor(time) + hash(seed + 1), (long) period);
    }

    /** Which move runs in the period {@code cycle} of {@code seed}: 0 left, 1 right, 2 head down. */
    static int move(int seed, long cycle) {
        return Math.floorMod(hash(seed ^ hash((int) cycle)), 3);
    }

    /** A smooth 0 to 1 and back over a move, 0 while resting. */
    static float envelope(float time, int seed) {
        float local = local(time, seed, period(seed));
        return local >= MOVE_TICKS ? 0F : (float) Math.sin(Math.PI * local / MOVE_TICKS);
    }

    /** The head's turn to the side at {@code time} ticks, in degrees (0 when facing the aisle). */
    public static float headYaw(float time, int seed) {
        int move = move(seed, cycle(time, seed, period(seed)));
        if (move == TURN_LEFT) {
            return TURN_DEGREES * envelope(time, seed);
        }
        return move == TURN_RIGHT ? -TURN_DEGREES * envelope(time, seed) : 0F;
    }

    /**
     * The head's pitch at {@code time} ticks, in degrees, positive looking down: lowered to graze, or for a
     * {@code pecking} animal tapping down quickly three times.
     */
    public static float headPitch(float time, int seed, boolean pecking) {
        int period = period(seed);
        if (move(seed, cycle(time, seed, period)) < 2) {
            return 0F;
        }
        float local = local(time, seed, period);
        if (local >= MOVE_TICKS) {
            return 0F;
        }
        if (pecking) {
            return DOWN_DEGREES * (float) Math.abs(Math.sin(3 * Math.PI * local / MOVE_TICKS));
        }
        return DOWN_DEGREES * envelope(time, seed);
    }
}
