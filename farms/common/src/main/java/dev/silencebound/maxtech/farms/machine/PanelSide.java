package dev.silencebound.maxtech.farms.machine;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import java.util.Locale;
import net.minecraft.core.Direction;

/**
 * Which side of a machine its hologram panel stands over and faces, relative to the machine's front (owner 2026-12-08).
 * Left and right are as a player standing in front of the machine and facing it sees them. The panel never turns to the
 * player. Saves use the lower-case name, menus the ordinal. Immutable; any thread.
 */
public enum PanelSide implements MenuChoice {
    /** The front, the default. */
    FRONT,
    /** The player's left when facing the front. */
    LEFT,
    /** The player's right when facing the front. */
    RIGHT,
    /** The back. */
    BACK;

    private final String key = "gui.maxtech_farms.machine.hologram.side." + name().toLowerCase(Locale.ROOT);

    /**
     * The horizontal direction the panel faces for a machine whose front faces {@code front} (a horizontal direction).
     * A player facing the front looks the opposite way, so their left is the front turned clockwise.
     */
    public Direction facing(Direction front) {
        return switch (this) {
            case FRONT -> front;
            case LEFT -> front.getClockWise();
            case RIGHT -> front.getCounterClockWise();
            case BACK -> front.getOpposite();
        };
    }

    /**
     * The turn of a hologram panel facing {@code facing} (horizontal), in degrees as {@code HologramPanel#angles} takes
     * it: 0 facing south, 90 east, 180 north, 270 west.
     */
    public static float yaw(Direction facing) {
        return switch (facing) {
            case EAST -> 90F;
            case NORTH -> 180F;
            case WEST -> 270F;
            default -> 0F;
        };
    }

    /** The saved name. */
    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The side saved as {@code name}; {@link #FRONT} for an unknown name. */
    public static PanelSide byName(String name) {
        for (PanelSide side : values()) {
            if (side.serializedName().equals(name)) {
                return side;
            }
        }
        return FRONT;
    }

    @Override
    public String translationKey() {
        return key;
    }
}
