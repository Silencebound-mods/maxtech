package dev.silencebound.maxtech.farms.rack;

import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The client's copy of an open rack screen's plots and zones, kept by the {@link RackSync}s the server sends: each
 * plot's offset from the controller, layer, state ({@link PlotState}) and plant, and the zone list. The screen reads it
 * every frame and draws again when {@link #version()} moved. Plots are in the controller's order (lowest layer first,
 * then by x and z); layers count from 0 at the lowest tray. Before the first sync it holds no plots. Client thread (the
 * GameTests read one on the server thread).
 */
public final class RackView {
    private int version;
    private int shapeRevision = -1;
    private int focus = -1;
    private int[] offsets = new int[0];
    private int[] layers = new int[0];
    private int layerCount;
    private int[] states = new int[0];
    private int[] plants = new int[0];
    private List<RackSync.ZoneLine> zones = List.of();
    private final RackStatus[] statuses;

    /** A view of a soil rack's plots. */
    public RackView() {
        this(PlotStatus.values());
    }

    /** A view whose plots' states carry the ordinals of {@code statuses}, the values of the kind's status enum. */
    public RackView(RackStatus[] statuses) {
        this.statuses = statuses.clone();
    }

    /** Every status the kind's plots can have, in ordinal order. */
    public RackStatus[] statuses() {
        return statuses.clone();
    }

    /** Takes in what the server sent; a change list for a shape the view does not have yet is ignored. */
    public void apply(RackSync sync) {
        RackSync.Shape shape = sync.shape();
        if (shape != null) {
            shapeRevision = shape.revision();
            focus = shape.focus();
            offsets = shape.offsets().clone();
            int size = shape.size();
            layers = new int[size];
            int lowest = Integer.MAX_VALUE;
            for (int i = 0; i < size; i++) {
                lowest = Math.min(lowest, offsets[i * 3 + 1]);
            }
            layerCount = 0;
            for (int i = 0; i < size; i++) {
                layers[i] = (offsets[i * 3 + 1] - lowest) / 2;
                layerCount = Math.max(layerCount, layers[i] + 1);
            }
            states = sync.states().clone();
            plants = sync.plants().clone();
        } else if (shapeRevision >= 0) {
            int[] indices = sync.indices();
            for (int i = 0; i < indices.length; i++) {
                int at = indices[i];
                if (at >= 0 && at < states.length) {
                    states[at] = sync.states()[i];
                    plants[at] = sync.plants()[i];
                }
            }
        }
        List<RackSync.ZoneLine> sent = sync.zones();
        if (sent != null) {
            zones = List.copyOf(sent);
        }
        version++;
    }

    /** Moves on with every sync taken in. */
    public int version() {
        return version;
    }

    /** The server's shape revision this view has, -1 before the first sync; edits send it. */
    public int shapeRevision() {
        return shapeRevision;
    }

    /** The plot the screen opened on (A4), or -1 for the overview. */
    public int focus() {
        return focus;
    }

    /** How many plots the rack has; 0 while it is not formed. */
    public int size() {
        return states.length;
    }

    /** How many tray layers the rack has. */
    public int layers() {
        return layerCount;
    }

    /** Plot {@code i}'s layer, from 0 at the bottom. */
    public int layer(int i) {
        return layers[i];
    }

    /** Plot {@code i}'s x offset from the controller. */
    public int x(int i) {
        return offsets[i * 3];
    }

    /** Plot {@code i}'s y offset from the controller. */
    public int y(int i) {
        return offsets[i * 3 + 1];
    }

    /** Plot {@code i}'s z offset from the controller. */
    public int z(int i) {
        return offsets[i * 3 + 2];
    }

    /** Plot {@code i}'s packed {@link PlotState}. */
    public int state(int i) {
        return states[i];
    }

    /** Plot {@code i}'s status; the kind's first for a value out of range. */
    public RackStatus status(int i) {
        int index = PlotState.statusIndex(states[i]);
        return statuses[index < statuses.length ? index : 0];
    }

    /** What plot {@code i} grows, as an item to draw; air for nothing. */
    public Item plant(int i) {
        Item item = Item.byId(plants[i]);
        return item == null ? Items.AIR : item;
    }

    /** The plant's item id as sent; 0 for nothing. */
    public int plantId(int i) {
        return plants[i];
    }

    /** The zones in the order they were made. */
    public List<RackSync.ZoneLine> zones() {
        return zones;
    }

    /** The zone {@code id}, or null. */
    public RackSync.@Nullable ZoneLine zone(int id) {
        for (RackSync.ZoneLine zone : zones) {
            if (zone.id() == id) {
                return zone;
            }
        }
        return null;
    }

    /** How many plots have {@code status}. */
    public int count(RackStatus status) {
        int count = 0;
        for (int state : states) {
            if (PlotState.statusIndex(state) == status.ordinal()) {
                count++;
            }
        }
        return count;
    }

    /** How many plots are on layer {@code layer}. */
    public int plotsOn(int layer) {
        int count = 0;
        for (int i = 0; i < layers.length; i++) {
            if (layers[i] == layer) {
                count++;
            }
        }
        return count;
    }

    /** How many plots on layer {@code layer} are running. */
    public int runningOn(int layer) {
        int count = 0;
        for (int i = 0; i < layers.length; i++) {
            if (layers[i] == layer && status(i).isRunning()) {
                count++;
            }
        }
        return count;
    }

    /** How many plots are in zone {@code zone} ({@link RackZones#NONE}: in none). */
    public int plotsIn(int zone) {
        int count = 0;
        for (int state : states) {
            if (PlotState.zone(state) == zone) {
                count++;
            }
        }
        return count;
    }

    /** Whether plot {@code i} needs the player: it holds a plant and is not running. */
    public boolean needsAttention(int i) {
        RackStatus status = status(i);
        return !status.isRunning() && (!status.isEmpty() || PlotState.zone(states[i]) != 0);
    }

    /** The plot at offset ({@code x}, {@code y}, {@code z}) from the controller, or -1. */
    public int indexAt(int x, int y, int z) {
        for (int i = 0; i < states.length; i++) {
            if (offsets[i * 3] == x && offsets[i * 3 + 1] == y && offsets[i * 3 + 2] == z) {
                return i;
            }
        }
        return -1;
    }
}
