package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;

/**
 * The zones of the pad template ({@link PadTemplate}). A build script places blocks by zone and a position inside it
 * ({@link StationPad#place}), never by raw offsets, so every station keeps the same plan. Zone-relative coordinates
 * count from the zone's north-west bottom corner: {@code dx} east, {@code dy} up, {@code dz} south. Immutable; any
 * thread.
 */
@ApiStatus.Experimental
public enum PadZone {
    /** Front centre, right where the player stands: terminals, screens, levers. */
    CONTROLS(5, 0, 2, 5, 3, 2),
    /** The player's right (west side): where results come out. */
    OUTPUTS(1, 0, 2, 4, 4, 6),
    /** The player's left (east side): where things go in. */
    INPUTS(10, 0, 2, 4, 4, 6),
    /** The back: on top of a one-block platform Lib lays in the area's border colour. */
    MACHINERY(2, 1, 9, 11, 6, 5),
    /**
     * The machinery platform itself (pad y 0, under {@link #MACHINERY}): a station swaps platform blocks for cables
     * here, so the machinery joins the cables in the floor below. Since Lib 0.38.0.
     */
    PLATFORM(2, 0, 9, 11, 1, 5),
    /** The floor layer itself (pad y -1), inside the border: cables run here. */
    FLOOR(1, -1, 1, 13, 1, 13);

    private final int x;
    private final int y;
    private final int z;
    private final int width;
    private final int height;
    private final int depth;

    PadZone(int x, int y, int z, int width, int height, int depth) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.width = width;
        this.height = height;
        this.depth = depth;
    }

    /** Pad-local x of the zone's west edge. */
    public int x() {
        return x;
    }

    /** Pad-local y of the zone's bottom layer. */
    public int y() {
        return y;
    }

    /** Pad-local z of the zone's north edge. */
    public int z() {
        return z;
    }

    /** Size along x. */
    public int width() {
        return width;
    }

    /** Size along y. */
    public int height() {
        return height;
    }

    /** Size along z. */
    public int depth() {
        return depth;
    }

    /** Whether the zone-relative position lies inside the zone. */
    public boolean contains(int dx, int dy, int dz) {
        return dx >= 0 && dx < width && dy >= 0 && dy < height && dz >= 0 && dz < depth;
    }
}
