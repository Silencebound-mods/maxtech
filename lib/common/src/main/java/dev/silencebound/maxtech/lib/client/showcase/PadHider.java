package dev.silencebound.maxtech.lib.client.showcase;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * What {@link HiddenSigns} does, over a {@link View} of the client's level so tests can drive it without a client: it
 * hides a few blocks and every marker in a box, keeps them hidden while the server sends the blocks again (a block
 * update) or markers come into view later (a chunk loading), and puts back what it hid. Not thread-safe; the client
 * thread uses it.
 *
 * @param <S>
 *            a block state
 * @param <D>
 *            a block's saved data
 * @param <M>
 *            a marker
 */
final class PadHider<S, D, M> {
    /** The level the hider works on. */
    interface View<S, D, M> {
        S block(BlockPos pos);

        boolean isAir(S state);

        /** The block entity's data at {@code pos}, or null for none. */
        @Nullable
        D data(BlockPos pos);

        /** Sets the block at {@code pos} to air, here only. */
        void clear(BlockPos pos);

        /** Puts {@code state} back at {@code pos} with its block entity's {@code data} (null for none), here only. */
        void put(BlockPos pos, S state, @Nullable D data);

        /** The markers inside the hidden box. */
        List<M> markers();

        /** Hides {@code marker} here and returns what puts it back. */
        D hideMarker(M marker);

        void showMarker(M marker, D saved);

        /** Whether {@code marker} left the level. */
        boolean gone(M marker);
    }

    private static final class Hidden<S, D> {
        final BlockPos pos;
        S state;
        @Nullable
        D data;

        Hidden(BlockPos pos, S state, @Nullable D data) {
            this.pos = pos;
            this.state = state;
            this.data = data;
        }
    }

    private final View<S, D, M> view;
    private final List<Hidden<S, D>> blocks = new ArrayList<>();
    private final IdentityHashMap<M, D> markers = new IdentityHashMap<>();

    PadHider(View<S, D, M> view) {
        this.view = view;
    }

    /** Hides the blocks at {@code positions} and every marker in the box. */
    void hide(List<BlockPos> positions) {
        for (BlockPos pos : positions) {
            S state = view.block(pos);
            if (view.isAir(state)) {
                continue;
            }
            blocks.add(new Hidden<>(pos.immutable(), state, view.data(pos)));
            view.clear(pos);
        }
        hideNewMarkers();
    }

    /**
     * Keeps everything hidden: a hidden block the server sent again is hidden anew (and that is what comes back on
     * {@link #restore}), a marker that came into the box is hidden too, and markers that left are forgotten.
     */
    void tick() {
        for (Hidden<S, D> block : blocks) {
            S state = view.block(block.pos);
            if (!view.isAir(state)) {
                block.state = state;
                block.data = view.data(block.pos);
                view.clear(block.pos);
            }
        }
        Iterator<M> known = markers.keySet().iterator();
        while (known.hasNext()) {
            if (view.gone(known.next())) {
                known.remove();
            }
        }
        hideNewMarkers();
    }

    private void hideNewMarkers() {
        for (M marker : view.markers()) {
            if (!markers.containsKey(marker)) {
                markers.put(marker, view.hideMarker(marker));
            }
        }
    }

    /** Puts back the hidden blocks where nothing else stands now, and the markers still in the level. */
    void restore() {
        for (Hidden<S, D> block : blocks) {
            if (view.isAir(view.block(block.pos))) {
                view.put(block.pos, block.state, block.data);
            }
        }
        for (Map.Entry<M, D> marker : markers.entrySet()) {
            if (!view.gone(marker.getKey())) {
                view.showMarker(marker.getKey(), marker.getValue());
            }
        }
        blocks.clear();
        markers.clear();
    }

    /** How many blocks and markers are hidden; for tests. */
    int hiddenBlocks() {
        return blocks.size();
    }

    int hiddenMarkers() {
        return markers.size();
    }
}
