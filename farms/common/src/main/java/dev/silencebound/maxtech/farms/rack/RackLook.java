package dev.silencebound.maxtech.farms.rack;

import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import net.minecraft.core.Direction;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import org.jspecify.annotations.Nullable;

/**
 * What a rack controller (soil rack or stall row) keeps for its hologram (FM5 item 3d): the display settings
 * ({@link MachineDisplay}), the front the panel's side counts from, the panel the server last sent and the one a client
 * last received. A rack's hologram is on from the start and always lit, unlike the vats': a rack is a big thing seen
 * from afar, and the settings tab (item 3d, part two) turns it off or to "when looked at". Not thread-safe.
 *
 * @param <P>
 *            the kind's panel
 */
public final class RackLook<P extends RackHologramPanel> {
    /** A new rack's settings: panels on, always lit, in front, inside view on. */
    public static final MachineDisplay DEFAULT_DISPLAY = new MachineDisplay(true, HologramMode.ALWAYS, PanelSide.FRONT,
            true);

    private static final String DISPLAY = "display";
    private static final String FRONT = "front";
    private static final String PANEL = "panel";

    private MachineDisplay display = DEFAULT_DISPLAY;
    private Direction front = Direction.NORTH;
    private final P empty;
    private final Function<CompoundTag, P> reader;
    private P sent;
    private P shown;
    private boolean pending;
    private int updatesSent;
    private int panelsBuilt;
    private @Nullable Object renderData;

    /** A look whose panels read with {@code reader}; {@code empty} is what a client has before the first update. */
    public RackLook(P empty, Function<CompoundTag, P> reader) {
        this.empty = empty;
        this.reader = reader;
        this.sent = empty;
        this.shown = empty;
    }

    /** The display settings. */
    public MachineDisplay display() {
        return display;
    }

    /** Takes {@code value} as the display settings; whether they changed. */
    public boolean setDisplay(MachineDisplay value) {
        if (value.equals(display)) {
            return false;
        }
        display = value;
        return true;
    }

    /** The side the panel's side counts from: the one that faced the player who placed the controller. */
    public Direction front() {
        return front;
    }

    /** Takes {@code facing} (horizontal) as the front; whether it changed. */
    public boolean setFront(Direction facing) {
        if (!facing.getAxis().isHorizontal() || facing == front) {
            return false;
        }
        front = facing;
        return true;
    }

    /** Whether a refresh is already scheduled. */
    public boolean pending() {
        return pending;
    }

    public void setPending(boolean value) {
        pending = value;
    }

    /** The panel the server last sent, or put in an update tag; for tests. */
    public P serverPanel() {
        return sent;
    }

    /** Remembers {@code panel} as sent; counts it as an update when {@code update}. */
    public void markSent(P panel, boolean update) {
        sent = panel;
        if (update) {
            updatesSent++;
        }
    }

    /** Counts a panel made by the scheduled refresh. */
    public void panelBuilt() {
        panelsBuilt++;
    }

    /** How many panels the controller made, sent or not; for tests. */
    public int panelsBuilt() {
        return panelsBuilt;
    }

    /** How many updates the controller sent for its panel; for tests. */
    public int updatesSent() {
        return updatesSent;
    }

    /** The panel a client draws, as last received. */
    public P shown() {
        return shown;
    }

    /** The client renderer's state; null until the renderer sets it. Client render thread. */
    public @Nullable Object renderData() {
        return renderData;
    }

    public void setRenderData(@Nullable Object data) {
        renderData = data;
    }

    /** Writes the settings, front and {@code panel} into a client update tag; defaults are left out. */
    public void write(CompoundTag tag, P panel) {
        CompoundTag shownDisplay = new CompoundTag();
        display.write(shownDisplay);
        if (!display.equals(DEFAULT_DISPLAY)) {
            tag.put(DISPLAY, shownDisplay);
        }
        if (front != Direction.NORTH) {
            tag.putByte(FRONT, (byte) front.get3DDataValue());
        }
        CompoundTag values = new CompoundTag();
        panel.write(values);
        tag.put(PANEL, values);
    }

    /** Reads what {@link #write} wrote, as a client. */
    public void read(CompoundTag tag) {
        display = tag.contains(DISPLAY) ? MachineDisplay.read(tag.getCompound(DISPLAY)) : DEFAULT_DISPLAY;
        Direction read = Direction.from3DDataValue(tag.getByte(FRONT));
        front = read.getAxis().isHorizontal() ? read : Direction.NORTH;
        shown = tag.contains(PANEL) ? reader.apply(tag.getCompound(PANEL)) : empty;
    }
}
