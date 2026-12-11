package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import org.jspecify.annotations.Nullable;

/**
 * What a specimen block remembers for its specimen's traits (Farms PRD 7.1), saved with the block: Frugal's count of
 * paid cycles, so every {@code traits.frugalEvery}-th one uses no nutrient whatever happens in between, and the medium
 * tier the block last ran on, at which a Hardy specimen keeps running while the hub's tank cannot pay its nutrient (a
 * block that never ran has none and waits; owner 2026-12-11). Server thread only.
 */
public final class TraitRuns {
    private static final String FRUGAL_COUNT = "frugal_count";
    private static final String LAST_MEDIUM = "last_medium";

    private final Runnable onChange;
    private int frugalCount;
    private @Nullable MediumTier lastMedium;

    /** Empty runs; {@code onChange} marks the block changed when they change. */
    public TraitRuns(Runnable onChange) {
        this.onChange = onChange;
    }

    /** Frugal cycles paid since the last free one. */
    public int frugalCount() {
        return frugalCount;
    }

    /** Whether the next cycle of a Frugal specimen is free, one in {@code every}. */
    public boolean frugalFree(int every) {
        return every > 0 && frugalCount % every == every - 1;
    }

    /** The medium tier the block last ran on with nutrient, or null when it never did. */
    public @Nullable MediumTier lastMedium() {
        return lastMedium;
    }

    /**
     * A cycle was paid: on {@code medium} (null for a Hardy cycle run dry, which keeps the last tier), and counted for
     * Frugal when {@code frugal}, one in {@code every} free.
     */
    public void paid(@Nullable MediumTier medium, boolean frugal, int every) {
        boolean changed = false;
        if (medium != null && medium != lastMedium) {
            lastMedium = medium;
            changed = true;
        }
        if (frugal && every > 0) {
            frugalCount = (frugalCount % every + 1) % every;
            changed = true;
        }
        if (changed) {
            onChange.run();
        }
    }

    /** Forgets the count and the tier: another specimen is in the block. */
    public void reset() {
        if (frugalCount != 0 || lastMedium != null) {
            frugalCount = 0;
            lastMedium = null;
            onChange.run();
        }
    }

    /** Writes the runs into {@code tag}, nothing for empty ones. */
    public void save(CompoundTag tag) {
        if (frugalCount != 0) {
            tag.putInt(FRUGAL_COUNT, frugalCount);
        }
        MediumTier medium = lastMedium;
        if (medium != null) {
            tag.putString(LAST_MEDIUM, medium.name().toLowerCase(Locale.ROOT));
        }
    }

    /** Reads the runs from {@code tag}; missing or unknown values are empty. */
    public void load(CompoundTag tag) {
        frugalCount = Math.max(0, tag.getInt(FRUGAL_COUNT));
        lastMedium = null;
        String name = tag.getString(LAST_MEDIUM);
        for (MediumTier tier : MediumTier.values()) {
            if (tier.name().equalsIgnoreCase(name)) {
                lastMedium = tier;
            }
        }
    }
}
