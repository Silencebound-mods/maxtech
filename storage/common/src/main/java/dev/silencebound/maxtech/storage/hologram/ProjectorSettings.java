package dev.silencebound.maxtech.storage.hologram;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import net.minecraft.util.Mth;

/**
 * Where a projector's panel floats and how it turns (owner 2026-12-03: set in the projector's screen only, as values).
 * Only a group's lead projector's settings count. Sizes are in blocks; offsets in tenths of a block from the top middle
 * of the group, along the panel's right ({@code offsetX}), up ({@code offsetY}) and out of its front
 * ({@code distance}); angles in degrees. Every constructor clamps to the absolute ranges; {@link #fitted} clamps the
 * size to what a group can project. {@code style} says whether the projection is a panel, a spinning item or a chart
 * ({@link ProjectionStyle}); {@code nearRange} is how near a player must come for logic's Player near projector, in
 * blocks; {@code pressLevel} is the access a player needs on the network to press a button panel (at least VIEW;
 * default CRAFT, because a press starts rules that act with the owner's authority). Logic rules never change these
 * (owner 2026-12-04: setup stays in the screen). Immutable.
 */
public record ProjectorSettings(int width, int height, int offsetX, int offsetY, int distance, int yaw, int tilt,
        boolean facePlayer, boolean scanlines, boolean standalone, ProjectionStyle style, int nearRange,
        AccessLevel pressLevel) {
    /** The largest panel side any group projects: eight advanced projectors in a row. */
    public static final int MAX_SIZE = 64;
    public static final int MAX_OFFSET = 80;
    public static final int MIN_OFFSET_Y = -20;
    public static final int MAX_ANGLE = 180;
    public static final int MAX_TILT = 90;
    /** The range of logic's Player near projector, in blocks (owner 2026-12-04: 2 to 16 per projector). */
    public static final int MIN_NEAR = 2;
    public static final int MAX_NEAR = 16;
    public static final int DEFAULT_NEAR = 8;
    public static final ProjectorSettings DEFAULT = new ProjectorSettings(2, 1, 0, 5, 0, 0, 0, false, true, false,
            ProjectionStyle.PANEL, DEFAULT_NEAR, AccessLevel.CRAFT);

    /** The settings the screen steps through, by {@link #id}; the menu's button ids are built on them. */
    public enum Field {
        WIDTH(0, 1, 1), HEIGHT(1, 1, 1), OFFSET_X(2, 1, 5), OFFSET_Y(3, 1, 5), DISTANCE(4, 1, 5), YAW(5, 5, 15), TILT(6,
                5, 15), NEAR_RANGE(7, 1, 4);

        private final int id;
        private final int small;
        private final int large;

        Field(int id, int small, int large) {
            this.id = id;
            this.small = small;
            this.large = large;
        }

        /** The field's fixed id, which the menu's button ids and data slots are built on. */
        public int id() {
            return id;
        }

        /** The step of a plain click, or of a sneaking one ({@code large}). */
        public int step(boolean large) {
            return large ? this.large : small;
        }
    }

    public static final Codec<ProjectorSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.INT.optionalFieldOf("width", DEFAULT.width()).forGetter(ProjectorSettings::width),
                    Codec.INT.optionalFieldOf("height", DEFAULT.height()).forGetter(ProjectorSettings::height),
                    Codec.INT.optionalFieldOf("offset_x", 0).forGetter(ProjectorSettings::offsetX),
                    Codec.INT.optionalFieldOf("offset_y", DEFAULT.offsetY()).forGetter(ProjectorSettings::offsetY),
                    Codec.INT.optionalFieldOf("distance", 0).forGetter(ProjectorSettings::distance),
                    Codec.INT.optionalFieldOf("yaw", 0).forGetter(ProjectorSettings::yaw),
                    Codec.INT.optionalFieldOf("tilt", 0).forGetter(ProjectorSettings::tilt),
                    Codec.BOOL.optionalFieldOf("face_player", false).forGetter(ProjectorSettings::facePlayer),
                    Codec.BOOL.optionalFieldOf("scanlines", true).forGetter(ProjectorSettings::scanlines),
                    Codec.BOOL.optionalFieldOf("standalone", false).forGetter(ProjectorSettings::standalone),
                    ProjectionStyle.CODEC.optionalFieldOf("style", ProjectionStyle.PANEL)
                            .forGetter(ProjectorSettings::style),
                    Codec.INT.optionalFieldOf("near_range", DEFAULT_NEAR).forGetter(ProjectorSettings::nearRange),
                    AccessLevel.CODEC.optionalFieldOf("press_level", AccessLevel.CRAFT)
                            .forGetter(ProjectorSettings::pressLevel))
            .apply(instance, ProjectorSettings::new));

    public ProjectorSettings {
        width = Mth.clamp(width, 1, MAX_SIZE);
        height = Mth.clamp(height, 1, MAX_SIZE);
        offsetX = Mth.clamp(offsetX, -MAX_OFFSET, MAX_OFFSET);
        offsetY = Mth.clamp(offsetY, MIN_OFFSET_Y, MAX_OFFSET);
        distance = Mth.clamp(distance, -MAX_OFFSET, MAX_OFFSET);
        yaw = Mth.clamp(yaw, -MAX_ANGLE, MAX_ANGLE);
        tilt = Mth.clamp(tilt, -MAX_TILT, MAX_TILT);
        nearRange = Mth.clamp(nearRange, MIN_NEAR, MAX_NEAR);
        pressLevel = pressLevel == AccessLevel.NONE ? AccessLevel.VIEW : pressLevel;
    }

    /** These settings with the size at most {@code maxWidth} x {@code maxHeight} (each at least 1). */
    public ProjectorSettings fitted(int maxWidth, int maxHeight) {
        int w = Math.min(width, Math.max(1, maxWidth));
        int h = Math.min(height, Math.max(1, maxHeight));
        return w == width && h == height
                ? this
                : new ProjectorSettings(w, h, offsetX, offsetY, distance, yaw, tilt, facePlayer, scanlines, standalone,
                        style, nearRange, pressLevel);
    }

    /** The value of {@code field}. */
    public int get(Field field) {
        return switch (field) {
            case WIDTH -> width;
            case HEIGHT -> height;
            case OFFSET_X -> offsetX;
            case OFFSET_Y -> offsetY;
            case DISTANCE -> distance;
            case YAW -> yaw;
            case TILT -> tilt;
            case NEAR_RANGE -> nearRange;
        };
    }

    /** These settings with {@code field} set to {@code value}, clamped to its range. */
    public ProjectorSettings with(Field field, int value) {
        return new ProjectorSettings(field == Field.WIDTH ? value : width, field == Field.HEIGHT ? value : height,
                field == Field.OFFSET_X ? value : offsetX, field == Field.OFFSET_Y ? value : offsetY,
                field == Field.DISTANCE ? value : distance, field == Field.YAW ? value : yaw,
                field == Field.TILT ? value : tilt, facePlayer, scanlines, standalone, style,
                field == Field.NEAR_RANGE ? value : nearRange, pressLevel);
    }

    /**
     * These settings with {@code field} one step up ({@code up}) or down, large while sneaking, within its range and
     * the group's size ({@code maxWidth} x {@code maxHeight}).
     */
    public ProjectorSettings step(Field field, boolean up, boolean large, int maxWidth, int maxHeight) {
        int step = field.step(large);
        return with(field, get(field) + (up ? step : -step)).fitted(maxWidth, maxHeight);
    }

    public ProjectorSettings withFacePlayer(boolean value) {
        return new ProjectorSettings(width, height, offsetX, offsetY, distance, yaw, tilt, value, scanlines, standalone,
                style, nearRange, pressLevel);
    }

    public ProjectorSettings withScanlines(boolean value) {
        return new ProjectorSettings(width, height, offsetX, offsetY, distance, yaw, tilt, facePlayer, value,
                standalone, style, nearRange, pressLevel);
    }

    public ProjectorSettings withStandalone(boolean value) {
        return new ProjectorSettings(width, height, offsetX, offsetY, distance, yaw, tilt, facePlayer, scanlines, value,
                style, nearRange, pressLevel);
    }

    public ProjectorSettings withStyle(ProjectionStyle value) {
        return new ProjectorSettings(width, height, offsetX, offsetY, distance, yaw, tilt, facePlayer, scanlines,
                standalone, value, nearRange, pressLevel);
    }

    public ProjectorSettings withPressLevel(AccessLevel value) {
        return new ProjectorSettings(width, height, offsetX, offsetY, distance, yaw, tilt, facePlayer, scanlines,
                standalone, style, nearRange, value);
    }

    /** The next press level, VIEW up to FULL and back to VIEW. */
    public AccessLevel nextPressLevel() {
        AccessLevel next = pressLevel.next();
        return next == AccessLevel.NONE ? AccessLevel.VIEW : next;
    }

    /** The panel's area in blocks, which its energy draw scales with. */
    public int area() {
        return width * height;
    }
}
