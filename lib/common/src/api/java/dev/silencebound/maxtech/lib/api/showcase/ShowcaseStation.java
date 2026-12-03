package dev.silencebound.maxtech.lib.api.showcase;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One station of the showcase: a pad showing one idea, with its build script, checklist, items to give and camera
 * spots. Make one with {@link #builder} and register it with {@link Showcases#register}. Its {@link #version()} rises
 * whenever the station or its checklist changes: players see it marked new until they visit that version, their ticks
 * start over, and a built pad of an older version is rebuilt on the next visit. A station that needs other mods
 * ({@link #requiredMods()}) is listed and built only while they are all loaded; its pad stays reserved meanwhile.
 * Immutable; any thread, except that {@link #items()} and the build run on the server thread.
 */
@ApiStatus.Experimental
public final class ShowcaseStation {
    private final ResourceLocation id;
    private final ResourceLocation area;
    private final int version;
    private final Component title;
    private final Component line;
    private final List<String> requiredMods;
    private final StationBuild build;
    private final List<ChecklistStep> steps;
    private final Supplier<List<ItemStack>> items;
    private final List<CameraSpot> cameras;

    private ShowcaseStation(Builder builder, StationBuild build) {
        this.id = builder.id;
        this.area = builder.area;
        this.version = builder.version;
        this.title = Objects.requireNonNull(builder.title, "title");
        this.line = builder.line;
        this.requiredMods = List.copyOf(builder.requiredMods);
        this.build = build;
        this.steps = List.copyOf(builder.steps);
        this.items = builder.items;
        this.cameras = builder.cameras.isEmpty() ? List.of(CameraSpot.front(6, 6)) : List.copyOf(builder.cameras);
    }

    /**
     * Starts a station {@code id} (namespaced by its mod) in the area {@code area}, which must be registered
     * ({@link Showcases#registerArea}) before the station.
     */
    public static Builder builder(ResourceLocation id, ResourceLocation area) {
        return new Builder(id, area);
    }

    /** The station's id, namespaced by its mod. */
    public ResourceLocation id() {
        return id;
    }

    /** The mod the station belongs to: its id's namespace. */
    public String mod() {
        return id.getNamespace();
    }

    /** The id of the station's {@link ShowcaseArea}. */
    public ResourceLocation area() {
        return area;
    }

    /** The station's version, from 1. */
    public int version() {
        return version;
    }

    /** The station's name in the menu, on the checklist and on its sign. */
    public Component title() {
        return title;
    }

    /** The one line under the title on the station's sign; empty for none. */
    public Component line() {
        return line;
    }

    /** Mod ids that must all be loaded for the station to be listed and built; empty for none. */
    public List<String> requiredMods() {
        return requiredMods;
    }

    /** The build script. */
    public StationBuild build() {
        return build;
    }

    /** The checklist, in order; step numbers count from 1. */
    public List<ChecklistStep> steps() {
        return steps;
    }

    /** New copies of the items "Give items" puts into the player's inventory; empty for none. Server thread. */
    public List<ItemStack> items() {
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack stack : items.get()) {
            copies.add(stack.copy());
        }
        return copies;
    }

    /** The station's camera spots, one or two; a station that sets none gets a front view. */
    public List<CameraSpot> cameras() {
        return cameras;
    }

    /** Builds a {@link ShowcaseStation}; not thread-safe. */
    public static final class Builder {
        private final ResourceLocation id;
        private final ResourceLocation area;
        private int version = 1;
        private @Nullable Component title;
        private Component line = Component.empty();
        private final List<String> requiredMods = new ArrayList<>();
        private final List<ChecklistStep> steps = new ArrayList<>();
        private Supplier<List<ItemStack>> items = List::of;
        private final List<CameraSpot> cameras = new ArrayList<>();

        private Builder(ResourceLocation id, ResourceLocation area) {
            this.id = Objects.requireNonNull(id, "id");
            this.area = Objects.requireNonNull(area, "area");
        }

        /** The station's version (default 1); raise it whenever the station or its checklist changes. */
        public Builder version(int version) {
            if (version < 1) {
                throw new IllegalArgumentException("Station " + id + " needs a version of at least 1");
            }
            this.version = version;
            return this;
        }

        /** The station's name; required. */
        public Builder title(Component title) {
            this.title = Objects.requireNonNull(title, "title");
            return this;
        }

        /** The one line under the title on the sign. */
        public Builder line(Component line) {
            this.line = Objects.requireNonNull(line, "line");
            return this;
        }

        /** Adds mods that must be loaded for the station to show. */
        public Builder requires(String... modIds) {
            for (String mod : modIds) {
                requiredMods.add(Objects.requireNonNull(mod, "modId"));
            }
            return this;
        }

        /** Adds the next checklist step. */
        public Builder step(ChecklistStep step) {
            steps.add(Objects.requireNonNull(step, "step"));
            return this;
        }

        /** The items "Give items" hands out, asked for each time; copies are given. */
        public Builder items(Supplier<List<ItemStack>> items) {
            this.items = Objects.requireNonNull(items, "items");
            return this;
        }

        /** Adds a camera spot; a station has one or two. */
        public Builder camera(CameraSpot spot) {
            if (cameras.size() == 2) {
                throw new IllegalStateException("Station " + id + " has two camera spots already");
            }
            cameras.add(Objects.requireNonNull(spot, "spot"));
            return this;
        }

        /** The station with {@code build} as its build script. */
        public ShowcaseStation build(StationBuild build) {
            return new ShowcaseStation(this, Objects.requireNonNull(build, "build"));
        }
    }
}
