package dev.silencebound.maxtech.lib.api.multiblock;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.ApiStatus;

/**
 * Where a member keeps which of its sides join a member of the same formed multiblock, for Lib's connected-texture
 * model ({@code "loader": "maxtech_lib:connected"}): six bits by {@link ConnectedFaces#connection(Direction)}. A type
 * built with {@link MultiblockType.Builder#connectedTextures()} has Lib write them on the server after each change.
 *
 * <ul>
 * <li>A member without a block entity keeps them in its block state: add {@link #properties()} (vanilla's {@code down}
 * to {@code east}) to its state definition, and optionally {@link #formed()}. States save with the chunk, sync by
 * themselves and re-mesh the sections around a change.</li>
 * <li>A member with a block entity may instead implement {@link Holder}: Lib calls {@link Holder#setConnections}, marks
 * the block entity changed and sends its update packet. The block entity puts the bits into its update tag, hands them
 * to its model from {@code getModelData()} (on NeoForge as {@code MultiblockModelData.CONNECTIONS} of Lib's NeoForge
 * api), and on the client, after reading them, calls {@code requestModelDataUpdate()} and
 * {@code level.sendBlockUpdated(pos, state, state, 8)} so the sections around it re-mesh.</li>
 * </ul>
 *
 * A side towards an unloaded block keeps its bit, so a multiblock across a chunk border keeps its look while one side
 * is unloaded. The static methods are pure; any thread.
 */
@ApiStatus.Experimental
public final class MultiblockConnections {
    private MultiblockConnections() {
    }

    /** The properties, in a holder of their own so the mask maths loads without vanilla's block state classes. */
    private static final class Properties {
        /** By {@link Direction#get3DDataValue()}: down, up, north, south, west, east. */
        static final BooleanProperty[] ALL = {BlockStateProperties.DOWN, BlockStateProperties.UP,
                BlockStateProperties.NORTH, BlockStateProperties.SOUTH, BlockStateProperties.WEST,
                BlockStateProperties.EAST};
        static final BooleanProperty FORMED = BooleanProperty.create("formed");

        private Properties() {
        }
    }

    /** The six connection properties, for {@code createBlockStateDefinition}; a new array each call. */
    public static BooleanProperty[] properties() {
        return Properties.ALL.clone();
    }

    /**
     * The optional {@code formed} property: true while the block is a member of a formed multiblock. The model draws
     * the block's {@code unformed} texture while it is false, when the model names one.
     */
    public static BooleanProperty formed() {
        return Properties.FORMED;
    }

    /** Whether {@code state} keeps connections in its properties. */
    public static boolean hasProperties(BlockState state) {
        return state.hasProperty(Properties.ALL[0]);
    }

    /** The connection mask in {@code state}'s properties; 0 for a block without them. */
    public static int mask(BlockState state) {
        if (!hasProperties(state)) {
            return 0;
        }
        int mask = 0;
        for (int i = 0; i < Properties.ALL.length; i++) {
            if (state.getValue(Properties.ALL[i])) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /** {@code state} with the connections of {@code mask}; {@code state} itself when it has no such properties. */
    public static BlockState withMask(BlockState state, int mask) {
        if (!hasProperties(state)) {
            return state;
        }
        BlockState result = state;
        for (int i = 0; i < Properties.ALL.length; i++) {
            result = result.setValue(Properties.ALL[i], (mask & (1 << i)) != 0);
        }
        return result;
    }

    /** Whether {@code state} counts as formed: its {@link #formed()} value, or true for a block without it. */
    public static boolean isFormed(BlockState state) {
        return !state.hasProperty(Properties.FORMED) || state.getValue(Properties.FORMED);
    }

    /**
     * A member block entity that keeps its connections itself, for members whose block states should not multiply.
     * Called on the server thread.
     */
    @ApiStatus.Experimental
    public interface Holder {
        /** The connections last set, by {@link ConnectedFaces#connection(Direction)}; 0 at first. */
        int connections();

        /** Keeps {@code mask}; Lib then marks the block entity changed and sends its update packet. */
        void setConnections(int mask);
    }
}
