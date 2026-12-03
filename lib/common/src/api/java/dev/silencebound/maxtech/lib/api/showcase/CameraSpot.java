package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;

/**
 * A saved camera view of a station: where the eye stands, relative to the pad's north-west corner on top of the floor
 * ({@link StationPad#origin()}), and where it looks, in Minecraft's angles (yaw 0 looks south, 90 west, 180 north;
 * pitch is degrees below the horizon). Screenshot mode puts the player's eye there, so the same view frames the build
 * every time. Immutable; any thread.
 *
 * @param x
 *            east of the pad's west edge, in blocks
 * @param y
 *            above the pad's floor, in blocks
 * @param z
 *            south of the pad's north (front) edge, in blocks
 * @param yaw
 *            the view's yaw
 * @param pitch
 *            the view's pitch
 */
@ApiStatus.Experimental
public record CameraSpot(double x, double y, double z, float yaw, float pitch) {
    /**
     * A view from the front: the eye {@code back} blocks north of the pad's front edge and {@code height} above its
     * floor, looking south at the middle of the pad one block above the floor.
     */
    public static CameraSpot front(double back, double height) {
        double centre = PadTemplate.SIZE / 2.0;
        float pitch = (float) Math.toDegrees(Math.atan2(height - 1.0, centre + back));
        return new CameraSpot(centre, height, -back, 0, pitch);
    }
}
