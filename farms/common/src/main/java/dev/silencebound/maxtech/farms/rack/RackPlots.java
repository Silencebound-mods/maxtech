package dev.silencebound.maxtech.farms.rack;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jspecify.annotations.Nullable;

/**
 * The plots a rack hologram's panel stands over, shared by the soil rack's and the stall row's panels: each plot's
 * position, cycle length and cycle phase. As on the vats' panels a cycle's progress travels as its phase (the next
 * roll's game time modulo the cycle), so a plot that keeps its cadence changes nothing from one cycle to the next and
 * the client works the bar out from its own clock. Immutable; any thread.
 */
public final class RackPlots {
    /** No plots. */
    public static final RackPlots NONE = new RackPlots(new long[0], new long[0], new int[0]);

    private static final String POS = "pos";
    private static final String PHASE = "phase";
    private static final String CYCLE = "cycle";

    private final long[] pos;
    private final long[] phase;
    private final int[] cycle;
    private final int layers;

    /**
     * Plots at {@code pos} (as {@link BlockPos#asLong}); plot {@code i} runs a cycle of {@code cycle[i]} ticks whose
     * phase is {@code phase[i]}, or -1 while it does not run. The arrays are kept, not copied; all one length.
     */
    public RackPlots(long[] pos, long[] phase, int[] cycle) {
        this.pos = pos;
        this.phase = phase;
        this.cycle = cycle;
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (long each : pos) {
            int y = BlockPos.getY(each);
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        // Layers are two blocks apart.
        this.layers = pos.length == 0 ? 0 : (high - low) / 2 + 1;
    }

    /** How many plots {@code tag} holds positions for. */
    public static int countIn(CompoundTag tag) {
        return tag.getLongArray(POS).length;
    }

    /** The plots {@link #write} wrote into {@code tag}, or null when the arrays do not fit {@code expected} plots. */
    public static @Nullable RackPlots read(CompoundTag tag, int expected) {
        long[] pos = tag.getLongArray(POS);
        long[] phase = tag.getLongArray(PHASE);
        int[] cycle = tag.getIntArray(CYCLE);
        if (pos.length != expected || phase.length != expected || cycle.length != expected) {
            return null;
        }
        return new RackPlots(pos, phase, cycle);
    }

    /** Writes the plots into {@code tag}. */
    public void write(CompoundTag tag) {
        tag.putLongArray(POS, pos);
        tag.putLongArray(PHASE, phase);
        tag.putIntArray(CYCLE, cycle);
    }

    /** How many plots there are. */
    public int count() {
        return pos.length;
    }

    /** The tray layers, counted from the plots' heights; 0 for no plots. */
    public int layers() {
        return layers;
    }

    /** The position of plot {@code index}, as {@link BlockPos#asLong}. */
    public long pos(int index) {
        return pos[index];
    }

    /** The plot at {@code position} ({@link BlockPos#asLong}), or -1. */
    public int indexOf(long position) {
        for (int i = 0; i < pos.length; i++) {
            if (pos[i] == position) {
                return i;
            }
        }
        return -1;
    }

    /**
     * How far plot {@code index}'s cycle is at {@code gameTime} plus {@code partialTick}, 0 to 1; 0 while it does not
     * run. The cycle ends where the game time meets the phase modulo the cycle.
     */
    public float progress(int index, long gameTime, float partialTick) {
        long at = phase[index];
        int length = cycle[index];
        if (at < 0 || length <= 0) {
            return 0F;
        }
        long left = Math.floorMod(at - gameTime - 1, (long) length) + 1;
        return Math.clamp((length - left + partialTick) / length, 0F, 1F);
    }

    /** Ticks until the first running plot's cycle ends at {@code gameTime}; -1 while none runs. */
    public int nextHarvestTicks(long gameTime) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < phase.length; i++) {
            if (phase[i] >= 0 && cycle[i] > 0) {
                best = Math.min(best, Math.floorMod(phase[i] - gameTime - 1, (long) cycle[i]) + 1);
            }
        }
        return best == Long.MAX_VALUE ? -1 : (int) best;
    }

    /** The lowest corner of the plots' bounding box, as {@link BlockPos#asLong}; 0 for no plots. */
    public long minCorner() {
        return corner(true);
    }

    /** The highest corner of the plots' bounding box, as {@link BlockPos#asLong}; 0 for no plots. */
    public long maxCorner() {
        return corner(false);
    }

    private long corner(boolean low) {
        if (pos.length == 0) {
            return 0L;
        }
        int x = low ? Integer.MAX_VALUE : Integer.MIN_VALUE;
        int y = x;
        int z = x;
        for (long each : pos) {
            x = low ? Math.min(x, BlockPos.getX(each)) : Math.max(x, BlockPos.getX(each));
            y = low ? Math.min(y, BlockPos.getY(each)) : Math.max(y, BlockPos.getY(each));
            z = low ? Math.min(z, BlockPos.getZ(each)) : Math.max(z, BlockPos.getZ(each));
        }
        return BlockPos.asLong(x, y, z);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RackPlots that && Arrays.equals(pos, that.pos) && Arrays.equals(phase, that.phase)
                && Arrays.equals(cycle, that.cycle);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(pos);
    }
}
