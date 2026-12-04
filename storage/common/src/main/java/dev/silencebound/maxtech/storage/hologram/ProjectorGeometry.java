package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.storage.display.DisplayWalls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Where a group's panel floats in the world, the same on both sides: the anchor (the middle of its bottom edge) above
 * the group's top middle at the lead's offsets, turned by the facing plus the settings' rotation (or towards the viewer
 * with face-player) and tipped by the tilt, as Lib's hologram renderer turns it. The client draws with it and finds the
 * panel under the cursor; the server checks clicks with it, from the player's own eye and look, so a client sends no
 * coordinates. Mutable and reused; not thread-safe.
 */
public final class ProjectorGeometry {
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private float width;
    private float height;
    private float yawDegrees;
    private float tilt;
    private boolean facePlayer;

    /**
     * Places the panel of the group led from {@code lead} (block corner coordinates), facing {@code facing}, with
     * {@code columns} x {@code rows} projectors and {@code settings}.
     */
    public ProjectorGeometry set(BlockPos lead, Direction facing, int columns, int rows, ProjectorSettings settings) {
        Direction right = DisplayWalls.right(facing);
        double across = (columns - 1) / 2.0 + settings.offsetX() / 10.0;
        double out = settings.distance() / 10.0;
        anchorX = lead.getX() + 0.5 + right.getStepX() * across + facing.getStepX() * out;
        anchorZ = lead.getZ() + 0.5 + right.getStepZ() * across + facing.getStepZ() * out;
        anchorY = lead.getY() + rows + settings.offsetY() / 10.0;
        width = settings.width();
        height = settings.height();
        yawDegrees = -facing.toYRot() + settings.yaw();
        tilt = settings.tilt();
        facePlayer = settings.facePlayer();
        return this;
    }

    public double anchorX() {
        return anchorX;
    }

    public double anchorY() {
        return anchorY;
    }

    public double anchorZ() {
        return anchorZ;
    }

    /** The turn about the vertical in degrees, 0 facing south; without face-player only. */
    public float yaw() {
        return yawDegrees;
    }

    /**
     * Where the ray from the eye along the look direction (need not be normalised) meets the panel's front: the
     * distance along the ray in look lengths, with {@code out} set to {x, y} in blocks from the panel's bottom-left
     * corner; -1 when it misses, hits the back, or lies behind the eye.
     */
    public double hit(double eyeX, double eyeY, double eyeZ, double lookX, double lookY, double lookZ, float[] out) {
        double yaw = facePlayer ? Math.atan2(eyeX - anchorX, eyeZ - anchorZ) : Math.toRadians(yawDegrees);
        double tip = Math.toRadians(tilt);
        double sinYaw = Math.sin(yaw);
        double cosYaw = Math.cos(yaw);
        double sinTip = Math.sin(tip);
        double cosTip = Math.cos(tip);
        // The renderer's rotationYXZ(yaw, -tilt, 0) applied to x, y and z.
        double rightX = cosYaw;
        double rightZ = -sinYaw;
        double upX = -sinTip * sinYaw;
        double upY = cosTip;
        double upZ = -sinTip * cosYaw;
        double normalX = cosTip * sinYaw;
        double normalY = sinTip;
        double normalZ = cosTip * cosYaw;
        double towards = lookX * normalX + lookY * normalY + lookZ * normalZ;
        if (towards >= -1.0E-6) {
            return -1;
        }
        double cornerX = anchorX - rightX * width / 2;
        double cornerY = anchorY;
        double cornerZ = anchorZ - rightZ * width / 2;
        double t = ((cornerX - eyeX) * normalX + (cornerY - eyeY) * normalY + (cornerZ - eyeZ) * normalZ) / towards;
        if (t <= 0) {
            return -1;
        }
        double px = eyeX + lookX * t - cornerX;
        double py = eyeY + lookY * t - cornerY;
        double pz = eyeZ + lookZ * t - cornerZ;
        float x = (float) (px * rightX + pz * rightZ);
        float y = (float) (px * upX + py * upY + pz * upZ);
        if (x < 0 || y < 0 || x > width || y > height) {
            return -1;
        }
        out[0] = x;
        out[1] = y;
        return t;
    }
}
