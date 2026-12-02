package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridge;
import java.util.function.IntSupplier;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentConfig;
import mekanism.common.tile.component.config.slot.ISlotInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.slf4j.Logger;

/**
 * The chemical bridge's face hint ({@link ResourceBridge#faces}): a Mekanism block's side configuration for chemicals,
 * which faces take chemicals in and which give them out, read from its {@code ISideConfiguration} (Mekanism's main jar,
 * not its api; compiled against, loaded only with Mekanism). A block without a side configuration (a pipe) answers
 * {@link ResourceBridge#UNKNOWN_FACES}, and so does any Mekanism whose internals changed: every touch of a main-jar
 * type is in {@link Reader}, called only inside {@link #guarded}. Reads the block entity of a loaded block; moves
 * nothing.
 */
final class MekanismSides {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean warned;

    private MekanismSides() {
    }

    static int faces(ServerLevel level, BlockPos pos, boolean insert) {
        if (!level.isLoaded(pos)) {
            return ResourceBridge.UNKNOWN_FACES;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        return entity == null ? ResourceBridge.UNKNOWN_FACES : guarded(() -> Reader.faces(entity, insert));
    }

    /**
     * {@code read}'s answer, or {@link ResourceBridge#UNKNOWN_FACES} when it fails to link (a Mekanism without the
     * classes or methods it calls), warned once.
     */
    static int guarded(IntSupplier read) {
        try {
            return read.getAsInt();
        } catch (LinkageError e) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Mekanism's side configuration could not be read; storage buses check sides by simulation",
                        e);
            }
            return ResourceBridge.UNKNOWN_FACES;
        }
    }

    /** The reads of Mekanism's main jar; loaded on first use, inside {@link #guarded}. */
    private static final class Reader {
        private static final Direction[] SIDES = Direction.values();

        private Reader() {
        }

        static int faces(BlockEntity entity, boolean insert) {
            if (!(entity instanceof ISideConfiguration configurable)) {
                return ResourceBridge.UNKNOWN_FACES;
            }
            TileComponentConfig config = configurable.getConfig();
            int mask = 0;
            for (Direction side : SIDES) {
                ISlotInfo slot = config.getSlotInfo(TransmissionType.CHEMICAL, side);
                if (slot != null && slot.isEnabled() && (insert ? slot.canInput() : slot.canOutput())) {
                    mask |= 1 << side.get3DDataValue();
                }
            }
            return mask;
        }
    }
}
