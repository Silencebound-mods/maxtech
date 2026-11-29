package dev.silencebound.maxtech.storage.shim;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Port only: 26.1 saves a furnace's fuel total as {@code lit_total_time}; 1.21.1 keeps it in memory
 * ({@code litDuration}, public through Storage's access transformer) and does not save it. The sensor reads saved
 * data, so this adds it under 26.1's name to the tag the sensor reads (not to the block entity's real save).
 */
public final class FurnaceData {
    /** 26.1's name of the saved fuel total; the built-in furnace reader's {@code burn_total} path. */
    public static final String LIT_TOTAL_TIME = "lit_total_time";

    private FurnaceData() {
    }

    /** {@code data} with a furnace's fuel total added; server thread, the block entity's own level. */
    public static CompoundTag withUnsaved(BlockEntity entity, CompoundTag data) {
        if (entity instanceof AbstractFurnaceBlockEntity furnace) {
            data.putInt(LIT_TOTAL_TIME, furnace.litDuration);
        }
        return data;
    }
}
