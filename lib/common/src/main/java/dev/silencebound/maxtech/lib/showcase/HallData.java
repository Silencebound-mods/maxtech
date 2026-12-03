package dev.silencebound.maxtech.lib.showcase;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;

/**
 * The hall's state, saved in the showroom's own data folder, so deleting the dimension resets it: which pad each
 * station has (assigned once, so pads never move), which rows are laid, which station versions are built with their
 * floor markers, the last smoke test's results and which stations' signs screenshot mode has hidden. Server thread.
 */
public final class HallData extends CodecSavedData {
    private static final ResourceLocation ID = MaxtechLib.id("showroom");
    private static final SaveFormat FORMAT = SaveFormat.builder("maxtech_lib:showroom").build();

    /** A row of pads of one area. */
    record Row(int side, int index, ResourceLocation area, int used, boolean laid) {
        static final Codec<Row> CODEC = RecordCodecBuilder.create(i -> i
                .group(Codec.INT.fieldOf("side").forGetter(Row::side), Codec.INT.fieldOf("index").forGetter(Row::index),
                        ResourceLocation.CODEC.fieldOf("area").forGetter(Row::area),
                        Codec.INT.fieldOf("used").forGetter(Row::used),
                        Codec.BOOL.optionalFieldOf("laid", false).forGetter(Row::laid))
                .apply(i, Row::new));
    }

    /** A station's pad: its row's side and index and its column. */
    record Slot(int side, int row, int column) {
        static final Codec<Slot> CODEC = RecordCodecBuilder.create(i -> i
                .group(Codec.INT.fieldOf("side").forGetter(Slot::side), Codec.INT.fieldOf("row").forGetter(Slot::row),
                        Codec.INT.fieldOf("column").forGetter(Slot::column))
                .apply(i, Slot::new));
    }

    /** A numbered floor marker a station's build placed, at a pad-local position. */
    public record Marker(BlockPos pos, int step) {
        static final Codec<Marker> CODEC = RecordCodecBuilder
                .create(i -> i.group(BlockPos.CODEC.fieldOf("pos").forGetter(Marker::pos),
                        Codec.INT.fieldOf("step").forGetter(Marker::step)).apply(i, Marker::new));
    }

    /** What the last smoke test found for a station. */
    public record Result(int status, int step, Component message, long time) {
        public static final int PASS = 1;
        public static final int FAIL = 2;
        public static final int NOT_RUN = 3;
        static final Codec<Result> CODEC = RecordCodecBuilder.create(i -> i
                .group(Codec.INT.fieldOf("status").forGetter(Result::status),
                        Codec.INT.optionalFieldOf("step", 0).forGetter(Result::step),
                        ComponentSerialization.CODEC.optionalFieldOf("message", Component.empty()).forGetter(
                                Result::message),
                        Codec.LONG.optionalFieldOf("time", 0L).forGetter(Result::time))
                .apply(i, Result::new));
    }

    /** A station built at a version, with its markers. */
    record Built(int version, List<Marker> markers) {
        static final Codec<Built> CODEC = RecordCodecBuilder.create(i -> i
                .group(Codec.INT.fieldOf("version").forGetter(Built::version),
                        Marker.CODEC.listOf().optionalFieldOf("markers", List.of()).forGetter(Built::markers))
                .apply(i, Built::new));
    }

    private static final Codec<HallData> CODEC = RecordCodecBuilder.create(i -> i
            .group(Codec.BOOL.optionalFieldOf("hub", false).forGetter(data -> data.hub),
                    Row.CODEC.listOf().optionalFieldOf("rows", List.of()).forGetter(data -> List.copyOf(data.rows)),
                    Codec.unboundedMap(ResourceLocation.CODEC, Slot.CODEC).optionalFieldOf("slots", Map.of())
                            .forGetter(data -> data.slots),
                    Codec.unboundedMap(ResourceLocation.CODEC, Built.CODEC).optionalFieldOf("built", Map.of())
                            .forGetter(data -> data.built),
                    Codec.unboundedMap(ResourceLocation.CODEC, Result.CODEC).optionalFieldOf("results", Map.of())
                            .forGetter(data -> data.results),
                    Codec.LONG.optionalFieldOf("last_run", -1L).forGetter(data -> data.lastRun), ResourceLocation.CODEC
                            .listOf().optionalFieldOf("hidden", List.of()).forGetter(data -> List.copyOf(data.hidden)))
            .apply(i, HallData::new));

    static final SavedDataType<HallData> TYPE = new SavedDataType<>(ID, HallData::new, FORMAT.codec(ID, CODEC));

    private boolean hub;
    private final List<Row> rows;
    private final Map<ResourceLocation, Slot> slots;
    private final Map<ResourceLocation, Built> built;
    private final Map<ResourceLocation, Result> results;
    private long lastRun;
    private final Set<ResourceLocation> hidden;

    HallData() {
        this(false, List.of(), Map.of(), Map.of(), Map.of(), -1L, List.of());
    }

    private HallData(boolean hub, List<Row> rows, Map<ResourceLocation, Slot> slots, Map<ResourceLocation, Built> built,
            Map<ResourceLocation, Result> results, long lastRun, List<ResourceLocation> hidden) {
        this.hub = hub;
        this.rows = new ArrayList<>(rows);
        this.slots = new LinkedHashMap<>(slots);
        this.built = new LinkedHashMap<>(built);
        this.results = new LinkedHashMap<>(results);
        this.lastRun = lastRun;
        this.hidden = new HashSet<>(hidden);
    }

    boolean hub() {
        return hub;
    }

    void hubLaid() {
        hub = true;
        setDirty();
    }

    /**
     * Gives every registered station without a pad one: in a row of its area with room, else in a new row on its mod's
     * side (the side of the mod's first row; a mod without rows takes north or south by turns). Stations keep their
     * pads for good, so registering more stations never moves the others. Returns whether anything changed
     */
    boolean assign(List<ShowcaseStation> stations) {
        boolean changed = false;
        for (ShowcaseStation station : stations) {
            if (slots.containsKey(station.id())) {
                continue;
            }
            int rowIndex = -1;
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.area().equals(station.area()) && row.used() < HallLayout.COLUMNS) {
                    rowIndex = i;
                    break;
                }
            }
            if (rowIndex < 0) {
                int side = sideOf(station.mod());
                int next = 0;
                for (Row row : rows) {
                    if (row.side() == side) {
                        next = Math.max(next, row.index() + 1);
                    }
                }
                rows.add(new Row(side, next, station.area(), 0, false));
                rowIndex = rows.size() - 1;
            }
            Row row = rows.get(rowIndex);
            slots.put(station.id(), new Slot(row.side(), row.index(), row.used()));
            // Laid again on the next visit, which lays the new station's pad.
            rows.set(rowIndex, new Row(row.side(), row.index(), row.area(), row.used() + 1, false));
            changed = true;
        }
        if (changed) {
            setDirty();
        }
        return changed;
    }

    private int sideOf(String mod) {
        Set<String> mods = new HashSet<>();
        for (Row row : rows) {
            String rowMod = row.area().getNamespace();
            if (rowMod.equals(mod)) {
                return row.side();
            }
            mods.add(rowMod);
        }
        return mods.size() % 2 == 0 ? HallLayout.NORTH : HallLayout.SOUTH;
    }

    List<Row> rows() {
        return rows;
    }

    void rowLaid(Row row) {
        int index = rows.indexOf(row);
        if (index >= 0) {
            rows.set(index, new Row(row.side(), row.index(), row.area(), row.used(), true));
            setDirty();
        }
    }

    Optional<Slot> slot(ResourceLocation station) {
        return Optional.ofNullable(slots.get(station));
    }

    /** Every assigned station and its slot. */
    Map<ResourceLocation, Slot> slots() {
        return slots;
    }

    /** The version the station is built at, or 0 if it is not built. */
    public int builtVersion(ResourceLocation station) {
        Built entry = built.get(station);
        return entry == null ? 0 : entry.version();
    }

    public List<Marker> markers(ResourceLocation station) {
        Built entry = built.get(station);
        return entry == null ? List.of() : entry.markers();
    }

    void built(ResourceLocation station, int version, List<Marker> markers) {
        built.put(station, new Built(version, List.copyOf(markers)));
        setDirty();
    }

    void cleared(ResourceLocation station) {
        if (built.remove(station) != null) {
            setDirty();
        }
    }

    /** Sets a built station's version, so the next visit sees it as outdated; for tests. */
    public void forceBuiltVersion(ResourceLocation station, int version) {
        Built entry = built.get(station);
        built.put(station, new Built(version, entry == null ? List.of() : entry.markers()));
        setDirty();
    }

    public Optional<Result> result(ResourceLocation station) {
        return Optional.ofNullable(results.get(station));
    }

    void result(ResourceLocation station, Result result) {
        results.put(station, result);
        setDirty();
    }

    long lastRun() {
        return lastRun;
    }

    void lastRun(long time) {
        lastRun = time;
        setDirty();
    }

    boolean hidden(ResourceLocation station) {
        return hidden.contains(station);
    }

    void hidden(ResourceLocation station, boolean hide) {
        if (hide ? hidden.add(station) : hidden.remove(station)) {
            setDirty();
        }
    }

    /** The area of a row, if it is still registered. */
    static Optional<ShowcaseArea> area(Row row) {
        return Showcases.area(row.area());
    }
}
