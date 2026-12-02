package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.display.RowFeed;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.network.NetworkState;
import org.jspecify.annotations.Nullable;

/**
 * The feed of a blockers or steps view ({@link CraftingDetail}), for a screen of that source or a layout script's
 * widget: job changes arrive through the same one listener as {@link CraftingFeed}'s; progress between them has no
 * event, so while someone sees the screen the rows are read again every {@link CraftingFeed#REFRESH_TICKS} ticks. A
 * click on a row is not handled. Server thread.
 */
public final class CraftingDetailFeed implements RowFeed {
    private final RowFeed.Screen screen;
    private final CraftingDetail.View view;
    private final @Nullable StoredKey<?> wanted;
    private final Runnable changed = this::changed;
    private @Nullable NetworkState bound;

    /** A feed of {@code view} for the job making {@code wanted}, or without one the newest running job. */
    public CraftingDetailFeed(RowFeed.Screen screen, CraftingDetail.View view, @Nullable StoredKey<?> wanted) {
        this.screen = screen;
        this.view = view;
        this.wanted = wanted;
    }

    @Override
    public void bind(@Nullable NetworkState network) {
        unbind();
        bound = network;
        if (network != null) {
            CraftingWatch.listen(network.level(), changed);
            screen.rowsChanged();
        }
    }

    @Override
    public void unbind() {
        NetworkState network = bound;
        if (network != null) {
            CraftingWatch.unlisten(network.level(), changed);
        }
        bound = null;
    }

    private void changed() {
        screen.rowsChanged();
    }

    @Override
    public int refreshTicks() {
        return CraftingFeed.REFRESH_TICKS;
    }

    @Override
    public ScreenRows rows(NetworkState network, long gameTime) {
        return CraftingDetail.rows(network, view, wanted);
    }
}
