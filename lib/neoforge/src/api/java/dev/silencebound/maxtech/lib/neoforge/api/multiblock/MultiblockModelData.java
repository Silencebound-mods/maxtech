package dev.silencebound.maxtech.lib.neoforge.api.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.ApiStatus;

/**
 * The model data Lib's connected-texture model reads from a member's block entity. A
 * {@link MultiblockConnections.Holder} hands its connections to the model by returning
 * {@code ModelData.of(MultiblockModelData.CONNECTIONS, connections())} from {@code getModelData()}. Immutable; any
 * thread.
 */
@ApiStatus.Experimental
public final class MultiblockModelData {
    /** A member block entity's connections; absent (no connections) when it sets none. */
    public static final ModelProperty<Integer> CONNECTIONS = new ModelProperty<>();

    private MultiblockModelData() {
    }
}
