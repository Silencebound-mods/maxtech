package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * What a gel vat's hologram panel shows (FM3 item 7b), sent to clients with the core block's look: the specimen's mob
 * and recorded size, the vat's status, danger class, generation, Growth, Gain and Strength, the success chance, the
 * cycle time and the kills an hour. The cycle's progress travels as its phase, the next roll's game time modulo the
 * cycle, so a vat that keeps its cadence sends nothing from one cycle to the next and the client works the bar out from
 * its own clock ({@link #progress}). The server keeps one per vat and changes it in place ({@link #update}); a client
 * reads a new one from each update ({@link #read}). Not thread-safe.
 */
public final class VatPanel {
    private static final String MOB = "mob";
    private static final String WIDTH = "w";
    private static final String HEIGHT = "h";
    private static final String STATUS = "status";
    private static final String DANGER = "danger";
    private static final String GENERATION = "gen";
    private static final String GROWTH = "growth";
    private static final String GAIN = "gain";
    private static final String STRENGTH = "strength";
    private static final String CHANCE = "chance";
    private static final String CYCLE = "cycle";
    private static final String KILLS = "kph";
    private static final String PHASE = "phase";
    private static final VatStatus[] STATUSES = VatStatus.values();

    private @Nullable ResourceLocation mob;
    private float width;
    private float height;
    private VatStatus status = VatStatus.EMPTY;
    private int danger;
    private int generation;
    private int growth;
    private int gain;
    private int strength;
    private int chancePercent;
    private int cycleTicks;
    private int killsPerHour;
    private long phase = -1;

    /** An empty vat's panel. */
    public VatPanel() {
    }

    /**
     * A panel with the given values; for tests and {@link #read}. {@code danger} is the class's level, 0 for none;
     * {@code phase} is -1 while no cycle runs.
     */
    public VatPanel(@Nullable ResourceLocation mob, float width, float height, VatStatus status, int danger,
            int generation, int growth, int gain, int strength, int chancePercent, int cycleTicks, int killsPerHour,
            long phase) {
        this.mob = mob;
        this.width = width;
        this.height = height;
        this.status = status;
        this.danger = danger;
        this.generation = generation;
        this.growth = growth;
        this.gain = gain;
        this.strength = strength;
        this.chancePercent = chancePercent;
        this.cycleTicks = cycleTicks;
        this.killsPerHour = killsPerHour;
        this.phase = phase;
    }

    /**
     * Sets the panel to what {@code vat} in {@code status} shows; whether anything changed. Allocates nothing. Server
     * thread.
     */
    boolean update(GelVat vat, VatStatus status) {
        Specimen data = SpecimenItem.data(vat.specimen());
        DangerClass dangerClass = status == VatStatus.EMPTY ? null : vat.dangerClass();
        if (data == null || data.kind() != SpecimenKind.MOB || dangerClass == null) {
            return set(null, 0, 0, VatStatus.EMPTY, 0, 0, 0, 0, 0, 0, 0, 0, -1);
        }
        int chance = CycleNumbers.chance(data.generation(), dangerClass);
        // Before the vat has a lab nothing has asked research yet, and asking now would start it waiting early: the
        // numbers then come from the slots' own totals, at the normal rate.
        boolean asked = status != VatStatus.NO_LAB && status != VatStatus.WRONG_SIZE
                && status != VatStatus.NEEDS_SHRINK;
        int speed = asked ? vat.speedPercent() : (int) vat.upgrades().total(VatUpgrades.SPEED);
        int batch = asked ? vat.kills() : (int) vat.upgrades().total(VatUpgrades.BATCH);
        int cycle = CycleNumbers.cycleTicks(dangerClass, asked && VatMenu.boosted(vat), speed, vat.growth());
        int kills = CycleNumbers.killsPerHour(batch, chance,
                CycleNumbers.yieldBasisPoints(FarmsServerConfig.limitsYieldMultiplier()), cycle);
        long next = vat.nextRoll();
        long cyclePhase = status == VatStatus.RUNNING && next >= 0 ? Math.floorMod(next, cycle) : -1;
        return set(data.target(), data.width(), data.height(), status, dangerClass.level(), data.generation(),
                data.growth(), data.gain(), data.strength(), VatMenu.chancePercent(vat), cycle, kills, cyclePhase);
    }

    private boolean set(@Nullable ResourceLocation mob, float width, float height, VatStatus status, int danger,
            int generation, int growth, int gain, int strength, int chancePercent, int cycleTicks, int killsPerHour,
            long phase) {
        if (Objects.equals(mob, this.mob) && width == this.width && height == this.height && status == this.status
                && danger == this.danger && generation == this.generation && growth == this.growth && gain == this.gain
                && strength == this.strength && chancePercent == this.chancePercent && cycleTicks == this.cycleTicks
                && killsPerHour == this.killsPerHour && phase == this.phase) {
            return false;
        }
        this.mob = mob;
        this.width = width;
        this.height = height;
        this.status = status;
        this.danger = danger;
        this.generation = generation;
        this.growth = growth;
        this.gain = gain;
        this.strength = strength;
        this.chancePercent = chancePercent;
        this.cycleTicks = cycleTicks;
        this.killsPerHour = killsPerHour;
        this.phase = phase;
        return true;
    }

    /** Writes the panel into {@code tag}. */
    public void write(CompoundTag tag) {
        ResourceLocation id = mob;
        if (id != null) {
            tag.putString(MOB, id.toString());
        }
        tag.putFloat(WIDTH, width);
        tag.putFloat(HEIGHT, height);
        tag.putString(STATUS, status.name());
        tag.putInt(DANGER, danger);
        tag.putInt(GENERATION, generation);
        tag.putInt(GROWTH, growth);
        tag.putInt(GAIN, gain);
        tag.putInt(STRENGTH, strength);
        tag.putInt(CHANCE, chancePercent);
        tag.putInt(CYCLE, cycleTicks);
        tag.putInt(KILLS, killsPerHour);
        tag.putLong(PHASE, phase);
    }

    /** The panel {@link #write} wrote into {@code tag}; unknown values read as an empty vat's. */
    public static VatPanel read(CompoundTag tag) {
        ResourceLocation id = tag.contains(MOB) ? ResourceLocation.tryParse(tag.getString(MOB)) : null;
        String statusName = tag.getString(STATUS);
        VatStatus read = VatStatus.EMPTY;
        for (VatStatus each : STATUSES) {
            if (each.name().equals(statusName)) {
                read = each;
            }
        }
        long phase = tag.contains(PHASE) ? tag.getLong(PHASE) : -1;
        return new VatPanel(id, tag.getFloat(WIDTH), tag.getFloat(HEIGHT), read, tag.getInt(DANGER),
                tag.getInt(GENERATION), tag.getInt(GROWTH), tag.getInt(GAIN), tag.getInt(STRENGTH), tag.getInt(CHANCE),
                tag.getInt(CYCLE), tag.getInt(KILLS), phase);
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

    /** The specimen's mob; null for an empty vat. */
    public @Nullable ResourceLocation mob() {
        return mob;
    }

    /** The hitbox width the sampler recorded, 0 for none. */
    public float width() {
        return width;
    }

    /** The hitbox height the sampler recorded, 0 for none. */
    public float height() {
        return height;
    }

    public VatStatus status() {
        return status;
    }

    /** The danger class's level, 1 to 5; 0 for an empty vat. */
    public int danger() {
        return danger;
    }

    public int generation() {
        return generation;
    }

    public int growth() {
        return growth;
    }

    public int gain() {
        return gain;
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

    public int killsPerHour() {
        return killsPerHour;
    }

    /** The next roll's game time modulo the cycle; -1 while no cycle runs. */
    public long phase() {
        return phase;
    }
}
