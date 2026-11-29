package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.sensor.MachineReader;
import dev.silencebound.maxtech.storage.sensor.SensorRef;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What a {@link DisplaySourceKind#ATTACHED} screen reads of the block behind it, through the screen's
 * {@link MachineReader} (cached lookups, the sensor claim check and the team budget): a block with a lit state is a
 * machine and shows whether it works, else its items, fluids or energy show how full it is. The value is a percentage
 * out of 100, so every kind fits one unit and the bar, gauge, ring and light faces. Pure apart from the reader.
 */
public final class AttachedBlock {
    /** The scale of the value the screen sends. */
    public static final long PERCENT = 100;

    /** What the block behind shows as. */
    public enum Kind {
        /** Nothing a screen can show (air, a cable, a block without handlers or a lit state). */
        NONE,
        /** A machine: {@link #PERCENT} while it is lit, else 0. */
        STATUS,
        /** An inventory: its slots' fill. */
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

    /** The percentage {@code kind} reads at the reader's last reading. */
    public static long percent(MachineReader reader, BlockState target, Kind kind) {
        return switch (kind) {
            case NONE -> 0;
            case STATUS -> target.getValue(BlockStateProperties.LIT) ? PERCENT : 0;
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

    /** The settings a fresh display gets on a block of {@code kind}: its face fits the kind. */
    public static DisplaySettings settingsFor(Kind kind) {
        return DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ATTACHED)
                .withMode(kind == Kind.STATUS ? DisplayMode.LIGHT : DisplayMode.RING);
    }
}
