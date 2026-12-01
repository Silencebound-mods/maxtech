package dev.silencebound.maxtech.lib.tool.layer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The loader's part of the conduit layer taking blocks out: the block break event that claim and protection mods
 * cancel, posted as if the player broke the block. Lib's NeoForge entrypoint installs it during construction; an
 * internal seam rather than a {@code Platform} method because only the layer needs it. Server thread.
 */
public interface LayerWorld {
    /** Whether {@code player} may break {@code state} at {@code pos}: the loader's break event was not cancelled. */
    boolean mayBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player);

    /** Installs the loader's implementation; called once during mod construction. */
    static void install(LayerWorld world) {
        Holder.installed = world;
    }

    /** The installed implementation; throws when none is (outside the game). */
    static LayerWorld get() {
        LayerWorld world = Holder.installed;
        if (world == null) {
            throw new IllegalStateException("No conduit layer world installed");
        }
        return world;
    }

    /** Where the implementation is kept. */
    final class Holder {
        private static volatile @Nullable LayerWorld installed;

        private Holder() {
        }
    }
}
