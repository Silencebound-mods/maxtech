package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.SensorReading;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's sensor reading through Lib's logic api: a sensor facing any block of a vat (Storage's, when it is
 * installed) can read how far the vat's current cycle is. Farms needs no logic mod for this; without one the reading is
 * never asked for.
 */
public final class VatReadings {
    /** The name key of {@link #PROGRESS}. */
    public static final String PROGRESS_KEY = "gui.maxtech_farms.logic.reading.vat_progress";

    /**
     * The current cycle's progress in whole percent, 0 to 100: 0 without a specimen the lab rolls or before the first
     * cycle starts, 100 when the cycle is over and the roll waits (a full or paused lab). Worked out from the next
     * roll's time and the cycle time at the vat's current rate, so a rate or upgrade change mid-cycle can jump it.
     */
    public static final SensorReading PROGRESS = new SensorReading(MaxtechFarms.id("vat_progress"), PROGRESS_KEY,
            state -> state.is(FarmsContent.VAT_CAGE.get()), VatReadings::progress);

    private VatReadings() {
    }

    /** Registers the readings; during mod construction. */
    public static void init() {
        LogicRegistry.register(PROGRESS);
    }

    static long progress(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
        GelVat vat = VatCage.vatAt(level, pos).orElse(null);
        if (vat == null || vat.nextRoll() < 0) {
            return 0;
        }
        DangerClass danger = vat.dangerClass();
        if (danger == null) {
            return 0;
        }
        int cycle = CycleNumbers.cycleTicks(danger, vat.isBoosting(), vat.speedPercent(), vat.growth());
        return percent(vat.nextRoll() - level.getGameTime(), cycle);
    }

    /** Progress in percent of a {@code cycle}-tick cycle with {@code left} ticks to go, 0 to 100. */
    static long percent(long left, int cycle) {
        if (cycle <= 0 || left <= 0) {
            return 100;
        }
        return Math.clamp(100 - left * 100 / cycle, 0, 100);
    }
}
