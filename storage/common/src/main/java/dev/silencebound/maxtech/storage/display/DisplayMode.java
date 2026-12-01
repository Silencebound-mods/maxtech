package dev.silencebound.maxtech.storage.display;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** How a wall screen shows its value (PRD 7.2, Devices: holographic 2D line and bar graphs). */
public enum DisplayMode implements StringRepresentable {
    /** The current value as a number. */
    VALUE("value", 0),
    /** The value over the time window as a line. */
    LINE("line", 1),
    /** The value over the time window as bars. */
    BAR("bar", 2),
    /** The value as a big number with an arrow for where it is heading (the sampled window decides). */
    BIG("big", 3),
    /** The value against a target amount, with a bar. */
    PROGRESS("progress", 4),
    /** A status light: green, amber or red by the share of the target or maximum, with a glyph. */
    LIGHT("light", 5),
    /** A half-circle gauge with a needle. */
    GAUGE("gauge", 6),
    /** A ring filled to the share of the target or maximum, the percentage in the middle. */
    RING("ring", 7),
    /** The value with a small line of the window beside it. */
    SPARK("spark", 8),
    /** The items stored most as icons with their counts; for {@link DisplaySourceKind#TOP_ITEMS}. */
    GRID("grid", 9),
    /** The items stored most as a table with a count and a rate column; for {@link DisplaySourceKind#TOP_ITEMS}. */
    TABLE("table", 10),
    /** Used bytes as one bar split into items, fluids and other; for {@link DisplaySourceKind#STORAGE_KINDS}. */
    STACK("stack", 11),
    /** How long until the value reaches the target or maximum, or runs out, at the rate the window shows. */
    ETA("eta", 12),
    /** A recorded chart as one bar per hour; for {@link DisplaySourceKind#HISTORY}. */
    HIST("hist", 13),
    /** One line that scrolls: the text, the newest notices, or the value. */
    TICKER("ticker", 14),
    /**
     * One row per crafting CPU: item, bar, crafts done of total, time left; for
     * {@link DisplaySourceKind#CRAFTING_CPUS}.
     */
    CPU_LINE("cpu_line", 15),
    /**
     * The steps with crafts in machines now across the CPUs, most first; for {@link DisplaySourceKind#CRAFTING_CPUS}.
     */
    CPU_LIST("cpu_list", 16);

    private static final DisplayMode[] VALUES = values();
    public static final Codec<DisplayMode> CODEC = StringRepresentable.fromEnum(DisplayMode::values);
    public static final StreamCodec<ByteBuf, DisplayMode> STREAM_CODEC = ByteBufCodecs.idMapper(DisplayMode::byId,
            DisplayMode::id);

    private final String name;
    private final int id;

    DisplayMode(String name, int id) {
        this.name = name;
        this.id = id;
    }

    /** The network id; an unknown id reads as {@link #VALUE}. */
    public int id() {
        return id;
    }

    public static DisplayMode byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : VALUE;
    }

    /** The mode after this one, for the settings GUI's button. */
    public DisplayMode next() {
        return byId((id + 1) % VALUES.length);
    }

    /** Whether the mode draws a graph, which research gates ({@link DisplayContent#HOLO_GRAPHS}). */
    public boolean isGraph() {
        return this == LINE || this == BAR;
    }

    /** Whether the mode is one of the styled faces (everything except value, line and bar). */
    public boolean styled() {
        return (id >= BIG.id && id <= SPARK.id) || this == ETA;
    }

    /** Whether the mode compares the value with a target amount, which the settings GUI then asks for. */
    public boolean usesTarget() {
        return this == PROGRESS || this == LIGHT || this == GAUGE || this == RING || this == ETA;
    }

    /**
     * Whether the screen draws this mode for {@code source}. The text, history, notices and list sources draw
     * themselves and ignore the older modes; the newer modes each belong to the sources that feed them (a mode drawn
     * for no source falls back to the plain value).
     */
    public boolean drawnFor(DisplaySourceKind source) {
        if (source == DisplaySourceKind.ATTACHED_STATUS) {
            return false;
        }
        return switch (this) {
            case GRID, TABLE -> source.listsTop();
            case CPU_LINE, CPU_LIST -> source == DisplaySourceKind.CRAFTING_CPUS;
            case STACK -> source == DisplaySourceKind.STORAGE_KINDS;
            case HIST -> source == DisplaySourceKind.HISTORY;
            case TICKER -> !source.rows() && source != DisplaySourceKind.HISTORY && !source.listsTop();
            default -> !source.rows() && source != DisplaySourceKind.TEXT && source != DisplaySourceKind.HISTORY
                    && source != DisplaySourceKind.LOGIC_NOTICES && !source.listsTop();
        };
    }

    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".display.mode." + name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
