package dev.silencebound.maxtech.lib.api.client.hologram;

import org.jetbrains.annotations.ApiStatus;

/**
 * Where one floating panel is and how it looks, kept by its renderer and changed in place, so a frame allocates
 * nothing. The panel hangs from its anchor, the middle of its bottom edge: turned by {@link #yaw()} about the vertical
 * and tipped back by {@link #tilt()}, or turned to the viewer with {@link #facePlayer()}. Positions are relative to the
 * pose the renderer draws with (a block entity renderer's pose has the block's corner at the origin). Render thread
 * only; not thread-safe.
 */
@ApiStatus.Experimental
public final class HologramPanel {
    /** The teal of Lib's hologram look, RGB. */
    public static final int TEAL = 0x3CD6F0;

    private float anchorX;
    private float anchorY;
    private float anchorZ;
    private float width = 1;
    private float height = 1;
    private float yaw;
    private float tilt;
    private boolean facePlayer;
    private int colour = TEAL;
    private boolean scanlines = true;
    private boolean highlighted;
    private boolean on;
    private long changedAt = Long.MIN_VALUE;

    /** Places the anchor, the middle of the panel's bottom edge, in blocks relative to the renderer's pose. */
    public HologramPanel anchor(float x, float y, float z) {
        this.anchorX = x;
        this.anchorY = y;
        this.anchorZ = z;
        return this;
    }

    /** Sets the size in blocks; values below 1/16 count as 1/16. */
    public HologramPanel size(float width, float height) {
        this.width = Math.max(1F / 16F, width);
        this.height = Math.max(1F / 16F, height);
        return this;
    }

    /**
     * Sets the turn about the vertical in degrees, 0 facing south (+z), 90 east, and the tilt in degrees, positive
     * tipping the top away from the viewer.
     */
    public HologramPanel angles(float yaw, float tilt) {
        this.yaw = yaw;
        this.tilt = tilt;
        return this;
    }

    /** Whether the panel turns about the vertical to face the camera, ignoring {@link #yaw()}; tilt still applies. */
    public HologramPanel facePlayer(boolean facePlayer) {
        this.facePlayer = facePlayer;
        return this;
    }

    /** Sets the glow colour, RGB; the alpha byte is ignored. */
    public HologramPanel colour(int rgb) {
        this.colour = rgb & 0xFFFFFF;
        return this;
    }

    /** Whether the backdrop shows faint scanlines. */
    public HologramPanel scanlines(boolean scanlines) {
        this.scanlines = scanlines;
        return this;
    }

    /** Whether the panel shows brighter, as under the cursor; set it each frame. */
    public HologramPanel highlighted(boolean highlighted) {
        this.highlighted = highlighted;
        return this;
    }

    /**
     * Switches the panel on or off at game time {@code gameTime}. A change starts the short power-up flicker, or the
     * flicker off; setting the state it already has changes nothing, so call this every frame with the current state.
     */
    public HologramPanel power(boolean on, long gameTime) {
        if (on != this.on) {
            this.on = on;
            this.changedAt = gameTime;
        }
        return this;
    }

    /** The anchor's x, in blocks relative to the renderer's pose. */
    public float anchorX() {
        return anchorX;
    }

    /** The anchor's y: the panel's bottom edge. */
    public float anchorY() {
        return anchorY;
    }

    /** The anchor's z. */
    public float anchorZ() {
        return anchorZ;
    }

    /** Width in blocks. */
    public float width() {
        return width;
    }

    /** Height in blocks. */
    public float height() {
        return height;
    }

    /** Turn about the vertical in degrees, 0 facing south. */
    public float yaw() {
        return yaw;
    }

    /** Tilt in degrees, positive tipping the top away from the viewer. */
    public float tilt() {
        return tilt;
    }

    /** Whether the panel turns to face the camera. */
    public boolean facePlayer() {
        return facePlayer;
    }

    /** Glow colour, RGB. */
    public int colour() {
        return colour;
    }

    /** Whether the backdrop shows scanlines. */
    public boolean scanlines() {
        return scanlines;
    }

    /** Whether the panel shows brighter, as under the cursor. */
    public boolean highlighted() {
        return highlighted;
    }

    /** Whether the panel is switched on. */
    public boolean on() {
        return on;
    }

    /** Game time of the last switch on or off; {@link Long#MIN_VALUE} before the first. */
    public long changedAt() {
        return changedAt;
    }
}
