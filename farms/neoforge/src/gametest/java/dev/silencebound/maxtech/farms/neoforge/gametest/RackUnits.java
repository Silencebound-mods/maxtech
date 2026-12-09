package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Places soil tray shelf units in GameTests as a player's placing does: the tray, then its frame on the block above.
 */
final class RackUnits {
    private RackUnits() {
    }

    /** A unit with its tray at {@code pos}, relative to the test. */
    static void place(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, SoilRackContent.SOIL_TRAY.get());
        BlockPos at = helper.absolutePos(pos);
        SoilTrayBlock.placeFrame(helper.getLevel(), at, helper.getLevel().getBlockState(at));
    }
}
