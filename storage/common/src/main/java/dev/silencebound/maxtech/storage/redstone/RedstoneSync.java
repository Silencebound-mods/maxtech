package dev.silencebound.maxtech.storage.redstone;

import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import net.minecraft.world.inventory.DataSlot;
import org.jspecify.annotations.Nullable;

/**
 * How a device menu carries the redstone mode to its screen: one data slot with the mode's Storage id
 * ({@link DeviceRedstone#modeId}) in the low four bits, and whether the device offers pulse, gets a signal, is inactive
 * and queues extra pulses in the bits above (data slots sync shorts, which is plenty). The screen's mode tab reads it;
 * its buttons step the mode and the overflow through the menu's button ids ({@link #step}, {@link #toggleOverflow}).
 */
public final class RedstoneSync {
    private static final int MODE_MASK = 0xF;
    private static final int PULSES = 1 << 4;
    private static final int POWERED = 1 << 5;
    private static final int INACTIVE = 1 << 6;
    private static final int QUEUE = 1 << 7;

    private RedstoneSync() {
    }

    /**
     * What the screen knows: the mode, whether pulse is offered, the signal, whether the device is inactive and what
     * pulse mode does with extra pulses.
     */
    public record State(RedstoneMode mode, boolean pulses, boolean powered, boolean inactive, PulseOverflow overflow) {
    }

    /** The data slot: live from {@code device} on the server, plain on the client (null device). */
    public static DataSlot slot(@Nullable RedstoneControlled device) {
        if (device == null) {
            return DataSlot.standalone();
        }
        return new DataSlot() {
            @Override
            public int get() {
                return pack(device.redstone());
            }

            @Override
            public void set(int value) {
                // Server side the device is the truth; the menu buttons change it.
            }
        };
    }

    /** {@code redstone} packed into one data slot value. */
    static int pack(DeviceRedstone redstone) {
        return DeviceRedstone.modeId(redstone.mode()) | (redstone.pulses() ? PULSES : 0)
                | (redstone.powered() ? POWERED : 0) | (redstone.inactive() ? INACTIVE : 0)
                | (redstone.overflow() == PulseOverflow.QUEUE ? QUEUE : 0);
    }

    /** The state in {@code slot}. */
    public static State read(DataSlot slot) {
        return unpack(slot.get());
    }

    /** The state packed in {@code value}. */
    static State unpack(int value) {
        return new State(DeviceRedstone.modeById(value & MODE_MASK), (value & PULSES) != 0, (value & POWERED) != 0,
                (value & INACTIVE) != 0, (value & QUEUE) != 0 ? PulseOverflow.QUEUE : PulseOverflow.DROP);
    }

    /** The mode after {@code mode} in the button's cycle; pulse only for devices that {@code pulses}. */
    public static RedstoneMode next(RedstoneMode mode, boolean pulses) {
        return switch (mode) {
            case IGNORE -> RedstoneMode.WITH_SIGNAL;
            case WITH_SIGNAL -> RedstoneMode.WITHOUT_SIGNAL;
            case WITHOUT_SIGNAL -> pulses ? RedstoneMode.PULSE : RedstoneMode.IGNORE;
            case PULSE -> RedstoneMode.IGNORE;
        };
    }

    /** The mode before {@code mode} in the button's cycle; pulse only for devices that {@code pulses}. */
    public static RedstoneMode previous(RedstoneMode mode, boolean pulses) {
        return switch (mode) {
            case IGNORE -> pulses ? RedstoneMode.PULSE : RedstoneMode.WITHOUT_SIGNAL;
            case WITH_SIGNAL -> RedstoneMode.IGNORE;
            case WITHOUT_SIGNAL -> RedstoneMode.WITH_SIGNAL;
            case PULSE -> RedstoneMode.WITHOUT_SIGNAL;
        };
    }

    /** Steps {@code redstone}'s mode forward or back in its cycle; server side, after the menu checked access. */
    public static void step(DeviceRedstone redstone, boolean forward) {
        RedstoneMode mode = redstone.mode();
        redstone.setMode(forward ? next(mode, redstone.pulses()) : previous(mode, redstone.pulses()));
    }

    /**
     * Switches {@code redstone}'s overflow between Drop and Queue; only in pulse mode, as the screen offers it. Server
     * side, after the menu checked access.
     */
    public static void toggleOverflow(DeviceRedstone redstone) {
        if (redstone.mode() != RedstoneMode.PULSE) {
            return;
        }
        redstone.setOverflow(redstone.overflow() == PulseOverflow.DROP ? PulseOverflow.QUEUE : PulseOverflow.DROP);
    }
}
