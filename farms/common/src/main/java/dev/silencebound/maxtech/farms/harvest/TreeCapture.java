package dev.silencebound.maxtech.farms.harvest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.jspecify.annotations.Nullable;

/**
 * Finds the tree a sapling grows without growing it: {@link TreeGrowth} asks the sapling to grow at a position outside
 * the level's build height, and the loader's listener for NeoForge's {@code BlockGrowFeatureEvent} hands each feature
 * the sapling's tree grower picks to {@link #offer}, which keeps it and tells the listener to clear it (the first) or
 * cancel the growth (the second). Vanilla's {@code TreeGrower.growTree} fires the event before it changes a block, for
 * the 2x2 tree first and then the single one, and changes nothing when the feature is cleared or the event cancelled;
 * reads outside the build height load no chunk. Server thread only, one capture at a time.
 */
public final class TreeCapture {
    /** What the listener does with the event. */
    public enum Action {
        /** Not a capture: leave the event alone. */
        PASS,
        /** Set the event's feature to none, so the grower goes on to its single tree. */
        CLEAR,
        /** Cancel the event: the grower stops. */
        CANCEL
    }

    private static @Nullable TreeCapture active;

    private final LevelAccessor level;
    private final BlockPos pos;
    private @Nullable Holder<ConfiguredFeature<?, ?>> first;
    private @Nullable Holder<ConfiguredFeature<?, ?>> second;
    private int seen;

    private TreeCapture(LevelAccessor level, BlockPos pos) {
        this.level = level;
        this.pos = pos.immutable();
    }

    static TreeCapture begin(LevelAccessor level, BlockPos pos) {
        TreeCapture capture = new TreeCapture(level, pos);
        active = capture;
        return capture;
    }

    void end() {
        if (active == this) {
            active = null;
        }
    }

    /**
     * The loader's listener for a grow-feature event in {@code level} at {@code pos} that would place {@code feature}:
     * what to do with the event. Only a capture in progress at that position acts.
     */
    @SuppressWarnings("ReferenceEquality") // the capture's own level, by identity
    public static Action offer(LevelAccessor level, BlockPos pos, @Nullable Holder<ConfiguredFeature<?, ?>> feature) {
        TreeCapture capture = active;
        if (capture == null || capture.level != level || !capture.pos.equals(pos)) {
            return Action.PASS;
        }
        capture.seen++;
        if (capture.seen == 1) {
            capture.first = feature;
            return Action.CLEAR;
        }
        capture.second = feature;
        return Action.CANCEL;
    }

    /** Whether a capture is in progress, for the loader's listener to skip quickly. */
    public static boolean active() {
        return active != null;
    }

    /**
     * The tree to grow from one sapling: the single tree when the grower has one (it came second, after the 2x2 tree,
     * or first when there is no 2x2 tree), else the 2x2 tree (dark oak); null when the event never fired.
     */
    @Nullable
    Holder<ConfiguredFeature<?, ?>> single() {
        if (seen >= 2 && second != null) {
            return second;
        }
        return first;
    }
}
