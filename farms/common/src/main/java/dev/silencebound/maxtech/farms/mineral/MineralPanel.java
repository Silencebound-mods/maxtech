package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.VatUpgrades;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * What a mineral vat's hologram panel shows (FM4 item 8c), sent to clients with the block's update tag: what grows, the
 * vat's status, stability, Growth and Strength, the success chance, the cycle time and the rolls an hour. As on the gel
 * vat's {@code VatPanel}, the cycle's progress travels as its phase (the next roll's game time modulo the cycle), so a
 * vat that keeps its cadence sends nothing from one cycle to the next and the client works the bar out from its own
 * clock. The server keeps one per vat and changes it in place ({@link #update}); a client reads a new one from each
 * update ({@link #read}). Not thread-safe.
 */
public final class MineralPanel {
    private static final String MINERAL = "mineral";
    private static final String STATUS = "status";
    private static final String STABILITY = "gen";
    private static final String GROWTH = "growth";
    private static final String STRENGTH = "strength";
    private static final String CHANCE = "chance";
    private static final String CYCLE = "cycle";
    private static final String RATE = "rph";
    private static final String PHASE = "phase";
    private static final MineralVatStatus[] STATUSES = MineralVatStatus.values();

    private @Nullable ResourceLocation mineral;
    private MineralVatStatus status = MineralVatStatus.EMPTY;
    private int stability;
    private int growth;
    private int strength;
    private int chancePercent;
    private int cycleTicks;
    private int rollsPerHour;
    private long phase = -1;

    /** An empty vat's panel. */
    public MineralPanel() {
    }

    /** A panel with the given values; for tests and {@link #read}. {@code phase} is -1 while no cycle runs. */
    public MineralPanel(@Nullable ResourceLocation mineral, MineralVatStatus status, int stability, int growth,
            int strength, int chancePercent, int cycleTicks, int rollsPerHour, long phase) {
        this.mineral = mineral;
        this.status = status;
        this.stability = stability;
        this.growth = growth;
        this.strength = strength;
        this.chancePercent = chancePercent;
        this.cycleTicks = cycleTicks;
        this.rollsPerHour = rollsPerHour;
        this.phase = phase;
    }

    /** Sets the panel to what {@code vat} in {@code status} shows; whether anything changed. Server thread. */
    boolean update(MineralVatBlockEntity vat, MineralVatStatus status) {
        ResourceLocation id = vat.grows().orElse(null);
        if (id == null || !vat.hasCulture()) {
            return set(id, status, 0, 0, 0, 0, 0, 0, -1);
        }
        // Before the vat has a lab nothing has asked research yet, and asking now would start it waiting early: the
        // numbers then come from the slots' own totals, at the normal rate.
        boolean asked = status != MineralVatStatus.NO_LAB;
        int speed = asked ? vat.speedPercent() : (int) vat.upgrades().total(VatUpgrades.SPEED);
        int batch = asked ? vat.kills() : (int) vat.upgrades().total(VatUpgrades.BATCH);
        int chance = vat.isSeed()
                ? MineralVatBlockEntity.seedChance()
                : CycleNumbers.chance(vat.stability(), DangerClass.I);
        int cycle = Math.max(FarmsServerConfig.limitsMinCycleTicks(),
                CycleNumbers.cycleTicks(FarmsServerConfig.mineralsCycleTicks(),
                        asked && vat.showsBoosted() ? FarmsServerConfig.ratesBoostSpeedPercent() : 100, speed,
                        CycleNumbers.traitPercent(vat.growth(), FarmsServerConfig.traitsGrowthPercentAt10())));
        int rolls = CycleNumbers.killsPerHour(batch, chance,
                CycleNumbers.yieldBasisPoints(FarmsServerConfig.limitsYieldMultiplier()), cycle);
        long next = vat.nextRoll();
        long cyclePhase = status == MineralVatStatus.RUNNING && next >= 0 ? Math.floorMod(next, cycle) : -1;
        return set(id, status, vat.stability(), vat.growth(), vat.strength(), MineralVatMenu.chancePercent(vat), cycle,
                rolls, cyclePhase);
    }

    private boolean set(@Nullable ResourceLocation mineral, MineralVatStatus status, int stability, int growth,
            int strength, int chancePercent, int cycleTicks, int rollsPerHour, long phase) {
        if (Objects.equals(mineral, this.mineral) && status == this.status && stability == this.stability
                && growth == this.growth && strength == this.strength && chancePercent == this.chancePercent
                && cycleTicks == this.cycleTicks && rollsPerHour == this.rollsPerHour && phase == this.phase) {
            return false;
        }
        this.mineral = mineral;
        this.status = status;
        this.stability = stability;
        this.growth = growth;
        this.strength = strength;
        this.chancePercent = chancePercent;
        this.cycleTicks = cycleTicks;
        this.rollsPerHour = rollsPerHour;
        this.phase = phase;
        return true;
    }

    /** Writes the panel into {@code tag}. */
    public void write(CompoundTag tag) {
        ResourceLocation id = mineral;
        if (id != null) {
            tag.putString(MINERAL, id.toString());
        }
        tag.putString(STATUS, status.name());
        tag.putInt(STABILITY, stability);
        tag.putInt(GROWTH, growth);
        tag.putInt(STRENGTH, strength);
        tag.putInt(CHANCE, chancePercent);
        tag.putInt(CYCLE, cycleTicks);
        tag.putInt(RATE, rollsPerHour);
        tag.putLong(PHASE, phase);
    }

    /** The panel {@link #write} wrote into {@code tag}; unknown values read as an empty vat's. */
    public static MineralPanel read(CompoundTag tag) {
        ResourceLocation id = tag.contains(MINERAL) ? ResourceLocation.tryParse(tag.getString(MINERAL)) : null;
        String statusName = tag.getString(STATUS);
        MineralVatStatus read = MineralVatStatus.EMPTY;
        for (MineralVatStatus each : STATUSES) {
            if (each.name().equals(statusName)) {
                read = each;
            }
        }
        long phase = tag.contains(PHASE) ? tag.getLong(PHASE) : -1;
        return new MineralPanel(id, read, tag.getInt(STABILITY), tag.getInt(GROWTH), tag.getInt(STRENGTH),
                tag.getInt(CHANCE), tag.getInt(CYCLE), tag.getInt(RATE), phase);
    }

    /**
     * How far the running cycle is at {@code gameTime} plus {@code partialTick}, 0 to 1; 0 while no cycle runs. The
     * cycle ends where the game time meets the phase modulo the cycle.
     */
    public float progress(long gameTime, float partialTick) {
        int cycle = cycleTicks;
        if (phase < 0 || cycle <= 0) {
            return 0F;
        }
        long left = Math.floorMod(phase - gameTime - 1, (long) cycle) + 1;
        return Math.clamp((cycle - left + partialTick) / cycle, 0F, 1F);
    }

    /**
     * What grows: the specimen's mineral (its living specimen block's id), or for a crystal seed the crystal's item id
     * (the seed's while it grows none); null for an empty vat.
     */
    public @Nullable ResourceLocation mineral() {
        return mineral;
    }

    public MineralVatStatus status() {
        return status;
    }

    public int stability() {
        return stability;
    }

    public int growth() {
        return growth;
    }

    public int strength() {
        return strength;
    }

    public int chancePercent() {
        return chancePercent;
    }

    public int cycleTicks() {
        return cycleTicks;
    }

    /** Successful rolls an hour: the batch cards' rolls per cycle at the success chance, as the gel vat's kills. */
    public int rollsPerHour() {
        return rollsPerHour;
    }

    /** The next roll's game time modulo the cycle; -1 while no cycle runs. */
    public long phase() {
        return phase;
    }
}
