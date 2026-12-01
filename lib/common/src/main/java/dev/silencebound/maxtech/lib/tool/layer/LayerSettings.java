package dev.silencebound.maxtech.lib.tool.layer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import net.minecraft.util.StringRepresentable;

/**
 * What the conduit layer does with its two clicks and how it routes a run, set in its menu. Saved by name, so the
 * constants' order may change. Immutable; any thread.
 *
 * @param action
 *            lay a new run or pick up a laid one
 * @param path
 *            how the run finds its way
 * @param route
 *            on the surface, at a depth below it or just under it
 * @param depth
 *            how far below the lower end a deep run goes
 */
public record LayerSettings(Action action, PathMode path, Route route, Depth depth) {
    public static final LayerSettings DEFAULT = new LayerSettings(Action.LAY, PathMode.SHORTEST, Route.SURFACE,
            Depth.THREE);
    private static final String KEY = "maxtech_lib.gui.conduit_layer.";

    public static final Codec<LayerSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Action.CODEC.optionalFieldOf("action", Action.LAY).forGetter(LayerSettings::action),
                    PathMode.CODEC.optionalFieldOf("path", PathMode.SHORTEST).forGetter(LayerSettings::path),
                    Route.CODEC.optionalFieldOf("route", Route.SURFACE).forGetter(LayerSettings::route),
                    Depth.CODEC.optionalFieldOf("depth", Depth.THREE).forGetter(LayerSettings::depth))
            .apply(instance, LayerSettings::new));

    public LayerSettings withAction(Action value) {
        return new LayerSettings(value, path, route, depth);
    }

    public LayerSettings withPath(PathMode value) {
        return new LayerSettings(action, value, route, depth);
    }

    public LayerSettings withRoute(Route value) {
        return new LayerSettings(action, path, value, depth);
    }

    public LayerSettings withDepth(Depth value) {
        return new LayerSettings(action, path, route, value);
    }

    /** Lay a new run, or pick up a run of connected conduits between the two clicked ones. */
    public enum Action implements MenuChoice, StringRepresentable {
        LAY("lay"), PICK_UP("pick_up");

        public static final Codec<Action> CODEC = StringRepresentable.fromEnum(Action::values);
        public static final String BUTTON_KEY = KEY + "action";
        private final String name;

        Action(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String translationKey() {
            return BUTTON_KEY + "." + name;
        }
    }

    /** How a run finds its way between its ends. */
    public enum PathMode implements MenuChoice, StringRepresentable {
        /** The fewest blocks, around whatever is in the way. */
        SHORTEST("shortest"),
        /** Straight lines: along X, then Z, then up or down, so a run on one level is an L. */
        STRAIGHT("straight"),
        /** Along floors and walls where it can, rather than through open air; underground the same as shortest. */
        FOLLOW_WALL("follow_wall");

        public static final Codec<PathMode> CODEC = StringRepresentable.fromEnum(PathMode::values);
        public static final String BUTTON_KEY = KEY + "path";
        private final String name;

        PathMode(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String translationKey() {
            return BUTTON_KEY + "." + name;
        }
    }

    /** Where a run goes relative to the ground. */
    public enum Route implements MenuChoice, StringRepresentable {
        /** Through free space only. */
        SURFACE("surface"),
        /** Down at the start, along at {@link Depth} below the lower end, up at the end; dug blocks drop as mined. */
        DEEP("deep"),
        /** In the top block of the ground, which stays on the conduit as its facade. */
        COVERED("covered");

        public static final Codec<Route> CODEC = StringRepresentable.fromEnum(Route::values);
        public static final String BUTTON_KEY = KEY + "route";
        private final String name;

        Route(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String translationKey() {
            return BUTTON_KEY + "." + name;
        }
    }

    /** How many blocks below the lower end a deep run goes: 1 to 8. */
    public enum Depth implements MenuChoice, StringRepresentable {
        ONE(1), TWO(2), THREE(3), FOUR(4), FIVE(5), SIX(6), SEVEN(7), EIGHT(8);

        public static final Codec<Depth> CODEC = StringRepresentable.fromEnum(Depth::values);
        public static final String BUTTON_KEY = KEY + "depth";
        private final int blocks;

        Depth(int blocks) {
            this.blocks = blocks;
        }

        public int blocks() {
            return blocks;
        }

        @Override
        public String getSerializedName() {
            return Integer.toString(blocks);
        }

        @Override
        public String translationKey() {
            return BUTTON_KEY + "." + blocks;
        }
    }
}
