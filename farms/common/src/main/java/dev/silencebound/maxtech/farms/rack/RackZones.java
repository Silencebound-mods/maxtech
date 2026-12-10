package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.vat.RateMode;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The zones of one soil rack (FM5 item 3c, owner 2026-12-09, mockup C1): named groups of plots that share a specimen
 * and a rate. A zone's specimen is one item kept here; every plot in the zone grows a copy of its plant, so one
 * specimen sets up a whole zone. A plot belongs to at most one zone; a plot in none grows only its tray's own specimen
 * at the rack's rate. Exceptions override the zone for one plot: the tray's own specimen (kept on the tray, see
 * {@link SoilTrayBlockEntity#specimen()}) wins over the zone's, and a rate set here for that plot wins over the zone's
 * rate.
 * <p>
 * Plots are keyed by their offset from the controller ({@code BlockPos.asLong} of the difference), so the zones stay
 * right when the controller is broken and placed back, and a plot keeps its zone while its tray is broken and placed
 * again. Zone ids are small numbers from 1 to {@link #MAX_ZONES}, kept for a zone's life and saved as they are; 0 is
 * {@link #NONE}. Every change bumps {@link #plotRevision()}, and one of the zone list {@link #revision()}, and tells
 * the {@link Listener} which plots it touched, so the controller updates only those trays and an open screen resends
 * only what changed.
 * <p>
 * The methods change nothing and return false (or the stack handed in) for an unknown zone or a value that is already
 * set; they never check research or the plot's membership, which the controller does
 * ({@link SoilRackControllerBlockEntity#assignZone}). Server thread only.
 */
public final class RackZones {
    /** No zone: the plot's own specimen and the rack's rate. */
    public static final int NONE = 0;
    /** The most zones any rack can hold, whatever the config says: ids run from 1 to this and pack into 5 bits. */
    public static final int MAX_ZONES = 31;
    /** Longest zone name, in characters. */
    public static final int MAX_NAME = 32;

    private static final String ZONES = "zones";
    private static final String ID = "id";
    private static final String NAME = "name";
    private static final String RATE = "rate";
    private static final String SPECIMEN = "specimen";
    private static final String PLOTS = "plots";
    private static final String PLOT_ZONES = "plot_zones";
    private static final String OVERRIDES = "rate_plots";
    private static final String OVERRIDE_RATES = "rate_values";

    /** What a change touched, for the controller. */
    public interface Listener {
        /** The plot at {@code offset} may grow something else or at another rate now. */
        void plotChanged(long offset);

        /**
         * Every plot of zone {@code zone} may grow something else or at another rate now; every plot of the rack for
         * {@link #NONE}.
         */
        void zoneChanged(int zone);
    }

    /** One zone: its id, name, specimen and rate. Changed through {@link RackZones} only. */
    public static final class Zone {
        private final int id;
        private String name;
        private ItemStack specimen = ItemStack.EMPTY;
        private RateMode rate = RateMode.NORMAL;

        private Zone(int id, String name) {
            this.id = id;
            this.name = name;
        }

        /** The zone's id, 1 to {@link #MAX_ZONES}. */
        public int id() {
            return id;
        }

        /** The player's name for the zone; never empty. */
        public String name() {
            return name;
        }

        /** The specimen every plot of the zone grows a copy of, possibly empty; read only. */
        public ItemStack specimen() {
            return specimen;
        }

        /** The rate of the zone's plots, before research and a pack's locked rate. */
        public RateMode rate() {
            return rate;
        }
    }

    private final Listener listener;
    private final Predicate<ItemStack> accepts;
    private final ObjectArrayList<Zone> zones = new ObjectArrayList<>();
    private final Long2IntOpenHashMap assigned = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<RateMode> rates = new Long2ObjectOpenHashMap<>();
    private int revision;
    private int plotRevision;

    /** Zones of a soil rack, whose specimens are crops and saplings ({@link SoilTrayBlockEntity#accepts}). */
    public RackZones(Listener listener) {
        this(listener, SoilTrayBlockEntity::accepts);
    }

    /** Zones whose saved specimens load when {@code accepts} takes them (a stall row's animals). */
    public RackZones(Listener listener, Predicate<ItemStack> accepts) {
        this.listener = listener;
        this.accepts = accepts;
        assigned.defaultReturnValue(NONE);
    }

    /**
     * Bumped when the zone list changes (create, remove, rename, rate, specimen); an open screen resends the zones,
     * with their specimens, when it moved. Plot assignments and own rates do not move it.
     */
    public int revision() {
        return revision;
    }

    /** Bumped by every change, plots' included; an open screen looks at every plot's state when it moved. */
    public int plotRevision() {
        return plotRevision;
    }

    private void listChanged() {
        revision++;
        plotRevision++;
    }

    /** The zones in the order they were made; read only. */
    public List<Zone> zones() {
        return Collections.unmodifiableList(zones);
    }

    /** The zone {@code id}, or null for none. */
    public @Nullable Zone zone(int id) {
        for (int i = 0; i < zones.size(); i++) {
            Zone zone = zones.get(i);
            if (zone.id == id) {
                return zone;
            }
        }
        return null;
    }

    /** Whether nothing is set: no zones, no plot in a zone and no plot with its own rate. */
    public boolean isEmpty() {
        return zones.isEmpty() && assigned.isEmpty() && rates.isEmpty();
    }

    /**
     * Makes a zone named {@code name} (trimmed and cut to {@link #MAX_NAME}; {@code fallback} with the id when blank)
     * with the lowest free id; returns the id, or {@link #NONE} when the rack has {@code limit} zones already (the
     * config's, at most {@link #MAX_ZONES}).
     */
    public int create(String name, String fallback, int limit) {
        if (zones.size() >= Math.min(limit, MAX_ZONES)) {
            return NONE;
        }
        int id = 1;
        while (id <= MAX_ZONES && zone(id) != null) {
            id++;
        }
        if (id > MAX_ZONES) {
            return NONE;
        }
        String clean = clean(name);
        zones.add(new Zone(id, clean.isEmpty() ? fallback + " " + id : clean));
        listChanged();
        return id;
    }

    /**
     * Removes zone {@code id}: its plots leave it and grow their own specimens again. Returns the zone's specimen for
     * the caller to give back (empty for none or an unknown zone).
     */
    public ItemStack remove(int id) {
        Zone zone = zone(id);
        if (zone == null) {
            return ItemStack.EMPTY;
        }
        zones.remove(zone);
        assigned.values().removeIf(value -> value == id);
        listChanged();
        // The plots that left are no longer found by the zone's id: every plot looks again.
        listener.zoneChanged(NONE);
        return zone.specimen;
    }

    /** Renames zone {@code id}; a blank name is refused. */
    public boolean rename(int id, String name) {
        Zone zone = zone(id);
        String clean = clean(name);
        if (zone == null || clean.isEmpty() || clean.equals(zone.name)) {
            return false;
        }
        zone.name = clean;
        listChanged();
        return true;
    }

    /** Sets zone {@code id}'s rate. */
    public boolean setRate(int id, RateMode rate) {
        Zone zone = zone(id);
        if (zone == null || zone.rate == rate) {
            return false;
        }
        zone.rate = rate;
        listChanged();
        listener.zoneChanged(id);
        return true;
    }

    /**
     * Puts one of {@code stack} (or nothing, for an empty stack) in as zone {@code id}'s specimen and returns the one
     * it held; for an unknown zone, returns {@code stack} unchanged. Does not check what the stack is: the caller does
     * ({@link SoilTrayBlockEntity#accepts}).
     */
    public ItemStack swapSpecimen(int id, ItemStack stack) {
        Zone zone = zone(id);
        if (zone == null) {
            return stack;
        }
        ItemStack old = zone.specimen;
        zone.specimen = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        listChanged();
        listener.zoneChanged(id);
        return old;
    }

    /** The zone of the plot at {@code offset}, or {@link #NONE}. */
    public int zoneOf(long offset) {
        return assigned.get(offset);
    }

    /** How many plots are in zone {@code id}, broken trays that keep their place included. */
    public int plotCount(int id) {
        int count = 0;
        for (Long2IntMap.Entry entry : assigned.long2IntEntrySet()) {
            if (entry.getIntValue() == id) {
                count++;
            }
        }
        return count;
    }

    /** Puts the plot at {@code offset} into zone {@code id}, or out of any for {@link #NONE}. */
    public boolean assign(long offset, int id) {
        if (id == NONE) {
            return unassign(offset);
        }
        if (zone(id) == null || assigned.get(offset) == id) {
            return false;
        }
        assigned.put(offset, id);
        plotRevision++;
        listener.plotChanged(offset);
        return true;
    }

    /** Takes the plot at {@code offset} out of its zone. */
    public boolean unassign(long offset) {
        if (!assigned.containsKey(offset)) {
            return false;
        }
        assigned.remove(offset);
        plotRevision++;
        listener.plotChanged(offset);
        return true;
    }

    /** The plot's own rate, which wins over its zone's and the rack's; null for none. */
    public @Nullable RateMode rateOverride(long offset) {
        return rates.get(offset);
    }

    /** Sets the plot's own rate, or clears it ({@code null}). */
    public boolean setRateOverride(long offset, @Nullable RateMode rate) {
        RateMode old = rates.get(offset);
        if (old == rate) {
            return false;
        }
        if (rate == null) {
            rates.remove(offset);
        } else {
            rates.put(offset, rate);
        }
        plotRevision++;
        listener.plotChanged(offset);
        return true;
    }

    /** Whether any zone or plot is set to {@code rate}; for waiting on that rate's research. */
    public boolean uses(RateMode rate) {
        for (int i = 0; i < zones.size(); i++) {
            if (zones.get(i).rate == rate) {
                return true;
            }
        }
        return rates.containsValue(rate);
    }

    /**
     * Forgets plots that are not in {@code keep}, once more plots are remembered than {@code limit}; a broken tray
     * keeps its zone until then. Changes nothing a formed rack's plots read.
     */
    public void prune(LongSet keep, int limit) {
        if (assigned.size() <= limit && rates.size() <= limit) {
            return;
        }
        boolean changed = assigned.keySet().removeIf(offset -> !keep.contains(offset));
        changed |= rates.keySet().removeIf(offset -> !keep.contains(offset));
        if (changed) {
            plotRevision++;
        }
    }

    // ---- saving

    /** Writes the zones and the plots' zones and rates to {@code tag}; nothing while {@link #isEmpty()}. */
    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (isEmpty()) {
            return;
        }
        ListTag list = new ListTag();
        for (int i = 0; i < zones.size(); i++) {
            Zone zone = zones.get(i);
            CompoundTag entry = new CompoundTag();
            entry.putInt(ID, zone.id);
            entry.putString(NAME, zone.name);
            if (zone.rate != RateMode.NORMAL) {
                entry.putString(RATE, zone.rate.name().toLowerCase(Locale.ROOT));
            }
            if (!zone.specimen.isEmpty()) {
                entry.put(SPECIMEN, zone.specimen.save(registries));
            }
            list.add(entry);
        }
        tag.put(ZONES, list);
        long[] offsets = new long[assigned.size()];
        int[] ids = new int[assigned.size()];
        int n = 0;
        for (Long2IntMap.Entry entry : assigned.long2IntEntrySet()) {
            offsets[n] = entry.getLongKey();
            ids[n++] = entry.getIntValue();
        }
        tag.putLongArray(PLOTS, offsets);
        tag.putIntArray(PLOT_ZONES, ids);
        long[] rated = new long[rates.size()];
        ListTag rateNames = new ListTag();
        n = 0;
        for (Long2ObjectMap.Entry<RateMode> entry : rates.long2ObjectEntrySet()) {
            rated[n++] = entry.getLongKey();
            rateNames.add(StringTag.valueOf(entry.getValue().name().toLowerCase(Locale.ROOT)));
        }
        tag.putLongArray(OVERRIDES, rated);
        tag.put(OVERRIDE_RATES, rateNames);
    }

    /** Replaces everything with what {@link #save} wrote to {@code tag}; an entry it cannot read is left out. */
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        zones.clear();
        assigned.clear();
        rates.clear();
        ListTag list = tag.getList(ZONES, Tag.TAG_COMPOUND);
        LongOpenHashSet seen = new LongOpenHashSet();
        for (int i = 0; i < list.size() && zones.size() < MAX_ZONES; i++) {
            CompoundTag entry = list.getCompound(i);
            int id = entry.getInt(ID);
            String name = clean(entry.getString(NAME));
            if (id < 1 || id > MAX_ZONES || !seen.add(id) || name.isEmpty()) {
                continue;
            }
            Zone zone = new Zone(id, name);
            zone.rate = parseRate(entry.getString(RATE));
            if (entry.contains(SPECIMEN)) {
                ItemStack specimen = ItemStack.parseOptional(registries, entry.getCompound(SPECIMEN));
                zone.specimen = accepts.test(specimen) ? specimen.copyWithCount(1) : ItemStack.EMPTY;
            }
            zones.add(zone);
        }
        long[] offsets = tag.getLongArray(PLOTS);
        int[] ids = tag.getIntArray(PLOT_ZONES);
        for (int i = 0; i < Math.min(offsets.length, ids.length); i++) {
            if (zone(ids[i]) != null) {
                assigned.put(offsets[i], ids[i]);
            }
        }
        long[] rated = tag.getLongArray(OVERRIDES);
        ListTag rateNames = tag.getList(OVERRIDE_RATES, Tag.TAG_STRING);
        for (int i = 0; i < Math.min(rated.length, rateNames.size()); i++) {
            rates.put(rated[i], parseRate(rateNames.getString(i)));
        }
        listChanged();
        listener.zoneChanged(NONE);
    }

    /** The rate saved as {@code name}; Normal for anything else. */
    static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }

    private static String clean(String name) {
        String trimmed = name.strip();
        StringBuilder out = new StringBuilder(Math.min(trimmed.length(), MAX_NAME));
        for (int i = 0; i < trimmed.length() && out.length() < MAX_NAME; i++) {
            char c = trimmed.charAt(i);
            if (c >= ' ' && c != 0x7f && c != '§') {
                out.append(c);
            }
        }
        return out.toString().strip();
    }
}
