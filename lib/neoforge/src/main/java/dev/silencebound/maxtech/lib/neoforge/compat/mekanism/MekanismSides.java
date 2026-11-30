package dev.silencebound.maxtech.lib.neoforge.compat.mekanism;

import dev.silencebound.maxtech.lib.neoforge.api.transfer.KindBridge;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentConfig;
import mekanism.common.tile.component.config.slot.ISlotInfo;
import mekanism.common.tile.interfaces.ISideConfiguration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * The chemical bridge's face hint ({@link KindBridge#faces}): a Mekanism block's side configuration for chemicals,
 * which faces take chemicals in and which give them out, read from its {@code ISideConfiguration} (Mekanism's main jar,
 * not its api; compiled against, loaded only with Mekanism). A block without a side configuration (a pipe) answers
 * {@link KindBridge#UNKNOWN_FACES}. Reads the block entity of a loaded block; moves nothing.
 */
final class MekanismSides {
    private static final Direction[] SIDES = Direction.values();

    private MekanismSides() {
    }

    static int faces(ServerLevel level, BlockPos pos, boolean insert) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ISideConfiguration configurable)) {
            return KindBridge.UNKNOWN_FACES;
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
