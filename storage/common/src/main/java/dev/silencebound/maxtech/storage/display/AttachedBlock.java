package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.lib.api.machine.MachineStatus;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import dev.silencebound.maxtech.storage.sensor.MachineReader;
import dev.silencebound.maxtech.storage.sensor.SensorRef;
import it.unimi.dsi.fastutil.objects.Reference2LongMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What an attached screen reads of the block behind it, through the screen's {@link MachineReader} (cached lookups, the
 * sensor claim check and the team budget): a block with a lit state is a machine and shows what it does
 * ({@link DisplaySourceKind#ATTACHED_STATUS}), an inventory lists its items ({@link DisplaySourceKind#ATTACHED_ITEMS}),
 * a tank and an energy store show how full they are in percent ({@link DisplaySourceKind#ATTACHED}). Pure apart from
 * the reader.
 */
public final class AttachedBlock {
    /** The scale of the percentage the {@link DisplaySourceKind#ATTACHED} screen sends. */
    public static final long PERCENT = 100;

    /** What the block behind shows as. */
    public enum Kind {
        /** Nothing a screen can show (air, a cable, a block without handlers or a lit state). */
        NONE,
        /** A machine: what it does. */
        STATUS,
        /** An inventory: its items, and its slots' fill. */
        ITEMS,
        /** A tank: its fluid against its capacity. */
        FLUIDS,
        /** An energy store: its charge. */
        ENERGY
    }

    private AttachedBlock() {
    }

    /** What the block with state {@code target} is, from the reader's last reading. */
    public static Kind kind(MachineReader reader, BlockState target) {
        if (target.hasProperty(BlockStateProperties.LIT)) {
            return Kind.STATUS;
        }
        if (reader.value(SensorRef.ITEMS_SLOTS_USED) + reader.value(SensorRef.ITEMS_SLOTS_FREE) > 0) {
            return Kind.ITEMS;
        }
        if (reader.value(SensorRef.FLUIDS_CAPACITY) > 0) {
            return Kind.FLUIDS;
        }
        if (reader.value(SensorRef.ENERGY_CAPACITY) > 0) {
            return Kind.ENERGY;
        }
        return Kind.NONE;
    }

    /**
     * What a machine does, as far as a block shows it: working while lit; else without charge when it holds energy and
     * none is stored; else idle.
     */
    public static MachineStatus status(MachineReader reader, BlockState target) {
        if (target.hasProperty(BlockStateProperties.LIT) && target.getValue(BlockStateProperties.LIT)) {
            return MachineStatus.RUNNING;
        }
        if (reader.value(SensorRef.ENERGY_CAPACITY) > 0 && reader.value(SensorRef.ENERGY_STORED) <= 0) {
            return MachineStatus.NO_ENERGY;
        }
        return MachineStatus.IDLE;
    }

    /** The number a status travels as: its place among {@link MachineStatus#values()}. */
    public static long statusId(MachineStatus status) {
        return List.of(MachineStatus.values()).indexOf(status);
    }

    /** The lang key of the status with ordinal {@code ordinal}; an unknown one reads as idle. */
    public static String statusKey(long ordinal) {
        MachineStatus[] all = MachineStatus.values();
        return all[(int) Mth.clamp(ordinal, 0, all.length - 1)].translationKey();
    }

    /** The percentage the block with {@code kind} reads at the reader's last reading; 0 for a machine or nothing. */
    public static long percent(MachineReader reader, Kind kind) {
        return switch (kind) {
            case NONE, STATUS -> 0;
            case ITEMS -> reader.itemFill() * PERCENT / MachineReader.FILL_SCALE;
            case FLUIDS -> share(reader.value(SensorRef.FLUIDS_TOTAL), reader.value(SensorRef.FLUIDS_CAPACITY));
            case ENERGY -> share(reader.value(SensorRef.ENERGY_STORED), reader.value(SensorRef.ENERGY_CAPACITY));
        };
    }

    /** {@code part} of {@code whole} in percent, clamped to 0 to {@link #PERCENT}; 0 for no whole. */
    public static long share(long part, long whole) {
        if (whole <= 0 || part <= 0) {
            return 0;
        }
        return Math.min(PERCENT, (long) ((double) part * PERCENT / whole));
    }

    /**
     * The items of the reader's last item reading, most first, at most {@link TopItems#MAX}; ties keep no fixed order
     * but the list is the same for the same contents, so an unchanged chest sends nothing.
     */
    public static TopItems topItems(MachineReader reader) {
        Reference2LongMap<Item> amounts = reader.itemAmounts();
        List<TopItems.Entry> best = new ArrayList<>(TopItems.MAX + 1);
        for (Reference2LongMap.Entry<Item> each : amounts.reference2LongEntrySet()) {
            int at = best.size();
            while (at > 0 && better(each.getKey(), each.getLongValue(), best.get(at - 1))) {
                at--;
            }
            if (at < TopItems.MAX) {
                best.add(at, new TopItems.Entry(each.getKey(), each.getLongValue(), 0));
                if (best.size() > TopItems.MAX) {
                    best.removeLast();
                }
            }
        }
        return new TopItems(best);
    }

    private static boolean better(Item item, long count, TopItems.Entry other) {
        return count > other.count()
                || (count == other.count() && item.toString().compareTo(other.item().toString()) < 0);
    }

    /** The settings a fresh display gets on a block of {@code kind}: its source and face fit the kind. */
    public static DisplaySettings settingsFor(Kind kind) {
        return switch (kind) {
            case STATUS -> DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_STATUS);
            case ITEMS ->
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED_ITEMS).withMode(DisplayMode.GRID);
            default -> DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED).withMode(DisplayMode.RING);
        };
    }
}
