package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * What a soil rack's hologram shows (FM5 item 3d, mockup B5), sent to clients with the controller's update tag: the
 * rack's result, and for each plot its position, status, plant, cycle length and cycle phase. The summary panel, the
 * Full and Idle markers and the panel of the plot under the crosshair are all drawn from it. As on the vats' panels,
 * the cycle's progress travels as its phase (the next roll's game time modulo the cycle), so a plot that keeps its
 * cadence changes nothing from one cycle to the next and the client works the bar out from its own clock. Immutable
 * once made: the server makes a new one when something may have changed and sends it only if it differs
 * ({@link #equals}); a client reads one per update. Any thread.
 */
public final class RackPanel implements RackHologramPanel {
    /** A rack with no plots; what a client has before the first update. */
    public static final RackPanel EMPTY = new RackPanel(RackScan.Result.NO_TRAYS, RackPlots.NONE, new byte[0],
            new int[0], new String[0]);

    private static final String RESULT = "result";
    private static final String STATUS = "status";
    private static final String PLANT = "plant";
    private static final String PLANTS = "plants";
    private static final RackScan.Result[] RESULTS = RackScan.Result.values();
    private static final PlotStatus[] STATUSES = PlotStatus.values();

    /** What a plot's marker over it says; plots that run or hold nothing get none. */
    public enum Marker {
        NONE, FULL, IDLE
    }

    private final RackScan.Result result;
    private final RackPlots plots;
    private final byte[] status;
    private final int[] plant;
    private final String[] plants;
    private final int running;
    private final int idle;
    private final int full;
    private final int empty;

    private RackPanel(RackScan.Result result, RackPlots plots, byte[] status, int[] plant, String[] plants) {
        this.result = result;
        this.plots = plots;
        this.status = status;
        this.plant = plant;
        this.plants = plants;
        int run = 0;
        int rest = 0;
        int pause = 0;
        int none = 0;
        for (byte each : status) {
            PlotStatus state = STATUSES[each];
            switch (marker(state)) {
                case FULL -> pause++;
                case IDLE -> rest++;
                default -> {
                    if (state == PlotStatus.RUNNING) {
                        run++;
                    } else {
                        none++;
                    }
                }
            }
        }
        this.running = run;
        this.idle = rest;
        this.full = pause;
        this.empty = none;
    }

    /** The marker a plot in {@code status} gets: Full when the hub's output is full, Idle for any other stop. */
    public static Marker marker(PlotStatus status) {
        return switch (status) {
            case EMPTY, RUNNING, NO_RACK -> Marker.NONE;
            case PAUSED -> Marker.FULL;
            default -> Marker.IDLE;
        };
    }

    /** The panel of {@code rack} as it is now; walks the rack if it is stale. Server thread. */
    // The status travels as its index: server and client run the same build of the enum.
    @SuppressWarnings("EnumOrdinal")
    public static RackPanel of(SoilRackControllerBlockEntity rack) {
        RackScan.Result result = rack.result();
        ObjectArrayList<SoilTrayBlockEntity> trays = rack.plots();
        int count = trays.size();
        long[] pos = new long[count];
        byte[] status = new byte[count];
        int[] plant = new int[count];
        long[] phase = new long[count];
        int[] cycle = new int[count];
        ObjectArrayList<String> palette = new ObjectArrayList<>();
        int floor = FarmsServerConfig.limitsMinCycleTicks();
        for (int i = 0; i < count; i++) {
            SoilTrayBlockEntity tray = trays.get(i);
            PlotStatus state = PlotStatus.of(tray);
            pos[i] = tray.getBlockPos().asLong();
            status[i] = (byte) state.ordinal();
            plant[i] = -1;
            phase[i] = -1;
            if (tray.hasPlant()) {
                String id = BuiltInRegistries.BLOCK.getKey(tray.plant()).toString();
                int at = palette.indexOf(id);
                if (at < 0) {
                    at = palette.size();
                    palette.add(id);
                }
                plant[i] = at;
                cycle[i] = tray.cycleTicks(tray.isBoosting(), floor);
                long next = tray.nextRoll();
                if (state == PlotStatus.RUNNING && next >= 0 && cycle[i] > 0) {
                    phase[i] = Math.floorMod(next, (long) cycle[i]);
                }
            }
        }
        return new RackPanel(result, new RackPlots(pos, phase, cycle), status, plant, palette.toArray(new String[0]));
    }

    /** Writes the panel into {@code tag}. */
    @Override
    public void write(CompoundTag tag) {
        tag.putString(RESULT, result.name());
        plots.write(tag);
        tag.putByteArray(STATUS, status);
        tag.putIntArray(PLANT, plant);
        ListTag list = new ListTag();
        for (String id : plants) {
            list.add(StringTag.valueOf(id));
        }
        tag.put(PLANTS, list);
    }

    /** The panel {@link #write} wrote into {@code tag}; arrays that do not fit read as an empty rack. */
    public static RackPanel read(CompoundTag tag) {
        byte[] status = tag.getByteArray(STATUS);
        int[] plant = tag.getIntArray(PLANT);
        ListTag list = tag.getList(PLANTS, Tag.TAG_STRING);
        String[] plants = new String[list.size()];
        for (int i = 0; i < plants.length; i++) {
            plants[i] = list.getString(i);
        }
        int count = RackPlots.countIn(tag);
        RackPlots plots = RackPlots.read(tag, count);
        if (plots == null || status.length != count || plant.length != count) {
            return EMPTY;
        }
        for (int i = 0; i < count; i++) {
            if (status[i] < 0 || status[i] >= STATUSES.length || plant[i] >= plants.length) {
                return EMPTY;
            }
        }
        RackScan.Result read = RackScan.Result.NO_TRAYS;
        String name = tag.getString(RESULT);
        for (RackScan.Result each : RESULTS) {
            if (each.name().equals(name)) {
                read = each;
            }
        }
        return new RackPanel(read, plots, status, plant, plants);
    }

    /** Whether the rack formed. */
    @Override
    public boolean formed() {
        return result == RackScan.Result.FORMED;
    }

    @Override
    public RackPlots plots() {
        return plots;
    }

    /** The rack's result, for the line a rack that did not form shows. */
    public RackScan.Result result() {
        return result;
    }

    /** How many plots there are; 0 unless formed. */
    public int plotCount() {
        return plots.count();
    }

    /** The tray layers, counted from the plots' heights; 0 for no plots. */
    public int layers() {
        return plots.layers();
    }

    /** The position of plot {@code index}, as {@link BlockPos#asLong}. */
    public long pos(int index) {
        return plots.pos(index);
    }

    /** The status of plot {@code index}. */
    public PlotStatus status(int index) {
        return STATUSES[status[index]];
    }

    /** The marker of plot {@code index}. */
    @Override
    public Marker marker(int index) {
        return marker(status(index));
    }

    /** The id of the block plot {@code index} grows, or null for an empty tray. */
    public @Nullable ResourceLocation plant(int index) {
        int at = plant[index];
        return at < 0 ? null : ResourceLocation.tryParse(plants[at]);
    }

    /** The plot at {@code position} ({@link BlockPos#asLong}), or -1. */
    public int indexOf(long position) {
        return plots.indexOf(position);
    }

    /** Plots that run. */
    public int running() {
        return running;
    }

    /** Plots that hold a plant and stand still for any reason but a full output. */
    public int idle() {
        return idle;
    }

    /** Plots stopped by the hub's full output. */
    public int full() {
        return full;
    }

    /** Plots holding nothing. */
    public int empty() {
        return empty;
    }

    /** See {@link RackPlots#progress}. */
    public float progress(int index, long gameTime, float partialTick) {
        return plots.progress(index, gameTime, partialTick);
    }

    /** See {@link RackPlots#nextHarvestTicks}. */
    public int nextHarvestTicks(long gameTime) {
        return plots.nextHarvestTicks(gameTime);
    }

    /** See {@link RackPlots#minCorner}. */
    public long minCorner() {
        return plots.minCorner();
    }

    /** See {@link RackPlots#maxCorner}. */
    public long maxCorner() {
        return plots.maxCorner();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RackPanel that && result == that.result && plots.equals(that.plots)
                && Arrays.equals(status, that.status) && Arrays.equals(plant, that.plant)
                && Arrays.equals(plants, that.plants);
    }

    @Override
    public int hashCode() {
        return plots.hashCode() * 31 + Arrays.hashCode(status);
    }
}
