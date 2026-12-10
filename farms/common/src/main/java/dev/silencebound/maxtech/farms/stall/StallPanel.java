package dev.silencebound.maxtech.farms.stall;

import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
import dev.silencebound.maxtech.farms.rack.RackHologramPanel;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackPlots;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What a stall row's hologram shows (FM6 item 3d, mockup H2), sent to clients with the controller's update tag: the
 * row's result, and for each stall its position, status, animal, cycle length and phase, and the products a cycle makes
 * now ({@link AnimalYield#preview}: each product's item and whether it is made or skipped, and why). The summary, the
 * Full and Idle markers and the panel of the stall under the crosshair are drawn from it. As on the soil rack's panel
 * the cycle's progress travels as its phase, so a stall that keeps its cadence changes nothing from one cycle to the
 * next. Immutable once made: the server makes a new one when something may have changed and sends it only if it differs
 * ({@link #equals}); a client reads one per update. Any thread.
 */
public final class StallPanel implements RackHologramPanel {
    /** A row with no stalls; what a client has before the first update. */
    public static final StallPanel EMPTY = new StallPanel(RackScan.Result.NO_TRAYS, RackPlots.NONE, new byte[0],
            new int[0], new String[0], new int[]{0}, new int[0], new String[0]);

    private static final String RESULT = "result";
    private static final String STATUS = "status";
    private static final String ANIMAL = "animal";
    private static final String ANIMALS = "animals";
    private static final String FIRST = "first";
    private static final String PRODUCTS = "products";
    private static final String ITEMS = "items";
    private static final int OUTCOME_BITS = 3;
    private static final int OUTCOME_MASK = (1 << OUTCOME_BITS) - 1;
    private static final RackScan.Result[] RESULTS = RackScan.Result.values();
    private static final StallStatus[] STATUSES = StallStatus.values();
    private static final AnimalYield.Outcome[] OUTCOMES = AnimalYield.Outcome.values();

    private final RackScan.Result result;
    private final RackPlots plots;
    private final byte[] status;
    private final int[] animal;
    private final String[] animals;
    /** Stall {@code i}'s products are {@code products[first[i]]} up to, not including, {@code products[first[i+1]]}. */
    private final int[] first;
    /** Each product as {@code itemIndex << 3 | outcome}. */
    private final int[] products;
    private final String[] items;
    private final int running;
    private final int idle;
    private final int full;
    private final int empty;

    private StallPanel(RackScan.Result result, RackPlots plots, byte[] status, int[] animal, String[] animals,
            int[] first, int[] products, String[] items) {
        this.result = result;
        this.plots = plots;
        this.status = status;
        this.animal = animal;
        this.animals = animals;
        this.first = first;
        this.products = products;
        this.items = items;
        int run = 0;
        int rest = 0;
        int pause = 0;
        int none = 0;
        for (byte each : status) {
            StallStatus state = STATUSES[each];
            switch (marker(state)) {
                case FULL -> pause++;
                case IDLE -> rest++;
                default -> {
                    if (state == StallStatus.RUNNING) {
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

    /** The marker a stall in {@code status} gets: Full for a full output or tank, Idle for any other stop. */
    public static RackPanel.Marker marker(StallStatus status) {
        if (status == StallStatus.EMPTY || status == StallStatus.RUNNING || status == StallStatus.NO_ROW) {
            return RackPanel.Marker.NONE;
        }
        return status.lamp() == PlotLamp.FULL ? RackPanel.Marker.FULL : RackPanel.Marker.IDLE;
    }

    /** The panel of {@code row} as it is now; walks the row if it is stale. Server thread. */
    // The status and outcome travel as their indexes: server and client run the same build of the enums.
    @SuppressWarnings("EnumOrdinal")
    public static StallPanel of(StallRowControllerBlockEntity row) {
        RackScan.Result result = row.result();
        ObjectArrayList<StallBlockEntity> stalls = row.plots();
        int count = stalls.size();
        long[] pos = new long[count];
        byte[] status = new byte[count];
        int[] animal = new int[count];
        long[] phase = new long[count];
        int[] cycle = new int[count];
        int[] first = new int[count + 1];
        IntArrayList products = new IntArrayList();
        ObjectArrayList<String> animalPalette = new ObjectArrayList<>();
        ObjectArrayList<String> itemPalette = new ObjectArrayList<>();
        int floor = FarmsServerConfig.limitsMinCycleTicks();
        for (int i = 0; i < count; i++) {
            StallBlockEntity stall = stalls.get(i);
            StallStatus state = StallStatus.of(stall);
            pos[i] = stall.getBlockPos().asLong();
            status[i] = (byte) state.ordinal();
            animal[i] = -1;
            phase[i] = -1;
            first[i] = products.size();
            Specimen data = SpecimenItem.data(stall.plantSpecimen());
            if (data != null && stall.hasPlant()) {
                animal[i] = indexOf(animalPalette, data.target().toString());
                cycle[i] = stall.cycleTicks(stall.isBoosting(), floor);
                long next = stall.nextRoll();
                if (state == StallStatus.RUNNING && next >= 0 && cycle[i] > 0) {
                    phase[i] = Math.floorMod(next, (long) cycle[i]);
                }
                Entity roll = stall.getLevel() instanceof ServerLevel server ? stall.rollEntity(server) : null;
                if (roll != null) {
                    List<AnimalYield.Preview> previews = AnimalYield.preview(roll, row.cards(), row::available);
                    for (AnimalYield.Preview preview : previews) {
                        String id = BuiltInRegistries.ITEM.getKey(preview.icon().getItem()).toString();
                        products.add(indexOf(itemPalette, id) << OUTCOME_BITS | preview.outcome().ordinal());
                    }
                }
            }
        }
        first[count] = products.size();
        return new StallPanel(result, new RackPlots(pos, phase, cycle), status, animal,
                animalPalette.toArray(new String[0]), first, products.toIntArray(), itemPalette.toArray(new String[0]));
    }

    private static int indexOf(ObjectArrayList<String> palette, String id) {
        int at = palette.indexOf(id);
        if (at < 0) {
            at = palette.size();
            palette.add(id);
        }
        return at;
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putString(RESULT, result.name());
        plots.write(tag);
        tag.putByteArray(STATUS, status);
        tag.putIntArray(ANIMAL, animal);
        tag.put(ANIMALS, strings(animals));
        tag.putIntArray(FIRST, first);
        tag.putIntArray(PRODUCTS, products);
        tag.put(ITEMS, strings(items));
    }

    private static ListTag strings(String[] values) {
        ListTag list = new ListTag();
        for (String value : values) {
            list.add(StringTag.valueOf(value));
        }
        return list;
    }

    private static String[] strings(CompoundTag tag, String key) {
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        String[] out = new String[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.getString(i);
        }
        return out;
    }

    /** The panel {@link #write} wrote into {@code tag}; arrays that do not fit read as an empty row. */
    public static StallPanel read(CompoundTag tag) {
        byte[] status = tag.getByteArray(STATUS);
        int[] animal = tag.getIntArray(ANIMAL);
        int[] first = tag.getIntArray(FIRST);
        int[] products = tag.getIntArray(PRODUCTS);
        String[] animals = strings(tag, ANIMALS);
        String[] items = strings(tag, ITEMS);
        int count = RackPlots.countIn(tag);
        RackPlots plots = RackPlots.read(tag, count);
        if (plots == null || status.length != count || animal.length != count || first.length != count + 1) {
            return EMPTY;
        }
        for (int i = 0; i < count; i++) {
            if (status[i] < 0 || status[i] >= STATUSES.length || animal[i] >= animals.length || first[i] < 0
                    || first[i + 1] < first[i] || first[i + 1] > products.length) {
                return EMPTY;
            }
        }
        for (int code : products) {
            if (code < 0 || (code >> OUTCOME_BITS) >= items.length || (code & OUTCOME_MASK) >= OUTCOMES.length) {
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
        return new StallPanel(read, plots, status, animal, animals, first, products, items);
    }

    @Override
    public boolean formed() {
        return result == RackScan.Result.FORMED;
    }

    @Override
    public RackPlots plots() {
        return plots;
    }

    /** The row's result, for the line a row that did not form shows. */
    public RackScan.Result result() {
        return result;
    }

    /** The status of stall {@code index}. */
    public StallStatus status(int index) {
        return STATUSES[status[index]];
    }

    @Override
    public RackPanel.Marker marker(int index) {
        return marker(status(index));
    }

    /** The id of the animal in stall {@code index}, or null for an empty stall. */
    public @Nullable ResourceLocation animal(int index) {
        int at = animal[index];
        return at < 0 ? null : ResourceLocation.tryParse(animals[at]);
    }

    /** How many products stall {@code index}'s animal has, made or skipped. */
    public int productCount(int index) {
        if (index < 0 || index + 1 >= first.length) {
            return 0;
        }
        return first[index + 1] - first[index];
    }

    /** The item id of product {@code product} of stall {@code index}. */
    public ResourceLocation productItem(int index, int product) {
        ResourceLocation id = ResourceLocation.tryParse(items[products[first[index] + product] >> OUTCOME_BITS]);
        return id == null ? BuiltInRegistries.ITEM.getKey(Items.AIR) : id;
    }

    /** How product {@code product} of stall {@code index} comes out, or why it is skipped. */
    public AnimalYield.Outcome productOutcome(int index, int product) {
        return OUTCOMES[products[first[index] + product] & OUTCOME_MASK];
    }

    /** Stalls that run. */
    public int running() {
        return running;
    }

    /** Stalls that hold an animal and stand still for any reason but a full output. */
    public int idle() {
        return idle;
    }

    /** Stalls stopped by the hub's or the row's full output. */
    public int full() {
        return full;
    }

    /** Stalls holding nothing. */
    public int empty() {
        return empty;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StallPanel that && result == that.result && plots.equals(that.plots)
                && Arrays.equals(status, that.status) && Arrays.equals(animal, that.animal)
                && Arrays.equals(animals, that.animals) && Arrays.equals(first, that.first)
                && Arrays.equals(products, that.products) && Arrays.equals(items, that.items);
    }

    @Override
    public int hashCode() {
        return plots.hashCode() * 31 + Arrays.hashCode(status);
    }
}
