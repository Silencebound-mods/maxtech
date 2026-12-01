package dev.silencebound.maxtech.lib.api.conduit.layer;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jetbrains.annotations.ApiStatus;

/**
 * Where mods hook into Lib's conduit layer: {@link LayerSource}s that a layer can be linked to and {@link LayerCost}s
 * that price its runs. Register during mod construction or common setup; the lists only grow. Any thread.
 */
@ApiStatus.Experimental
public final class ConduitLayers {
    private static final List<LayerSource> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<LayerCost> COSTS = new CopyOnWriteArrayList<>();

    private ConduitLayers() {
    }

    /** Adds a source; sources are asked in the order they were added. */
    public static void registerSource(LayerSource source) {
        SOURCES.add(Objects.requireNonNull(source, "source"));
    }

    /** Adds a cost; every run pays all of them. */
    public static void registerCost(LayerCost cost) {
        COSTS.add(Objects.requireNonNull(cost, "cost"));
    }

    /** The registered sources, in order; a live, unmodifiable view. */
    public static List<LayerSource> sources() {
        return Collections.unmodifiableList(SOURCES);
    }

    /** The registered costs, in order; a live, unmodifiable view. */
    public static List<LayerCost> costs() {
        return Collections.unmodifiableList(COSTS);
    }
}
