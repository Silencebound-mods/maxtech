package dev.silencebound.maxtech.storage.tool.wheel;

/**
 * Where the wheel's slots lie: slot 0 at the top, then clockwise in {@link WheelPins#SLOTS} equal sectors, so a pointer
 * position maps to the sector it is in. Pure; any thread.
 */
public final class WheelLayout {
    /** Pointer distance from the centre under which no slot is chosen. */
    public static final double DEAD_ZONE = 14;
    /** Distance of a slot's centre from the wheel's centre. */
    public static final int RADIUS = 46;

    private WheelLayout() {
    }

    /** The slot at {@code dx}, {@code dy} from the centre (y grows downwards); -1 inside the dead zone. */
    public static int slotAt(double dx, double dy) {
        if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
            return -1;
        }
        double sector = 2 * Math.PI / WheelPins.SLOTS;
        double angle = Math.atan2(dx, -dy);
        int slot = (int) Math.floor((angle + sector / 2) / sector);
        return Math.floorMod(slot, WheelPins.SLOTS);
    }

    /** The x offset of slot {@code slot}'s centre from the wheel's centre. */
    public static int offsetX(int slot) {
        return (int) Math.round(RADIUS * Math.sin(slot * 2 * Math.PI / WheelPins.SLOTS));
    }

    /** The y offset of slot {@code slot}'s centre from the wheel's centre. */
    public static int offsetY(int slot) {
        return (int) Math.round(-RADIUS * Math.cos(slot * 2 * Math.PI / WheelPins.SLOTS));
    }
}
