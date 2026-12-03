package dev.silencebound.maxtech.lib.api.showcase;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

/**
 * The showcase's registry and entry points. Mods register their areas and stations during their own construction (the
 * registry freezes at common setup); the menu, the hall and {@code /maxtech showcase} list them in registration order,
 * grouped by mod and area. The server-side calls ({@link #visit}, {@link #reset}, {@link #openMenu}, {@link #leave})
 * let a mod keep alias commands of its own; they check nothing but the station, so callers check {@link #allowed}
 * first.
 * <p>
 * Threading: registration from any thread during construction; reads from any thread; the server calls on the server
 * thread only.
 */
@ApiStatus.Experimental
public final class Showcases {
    private static final Object LOCK = new Object();
    private static final Map<ResourceLocation, ShowcaseArea> AREAS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, ShowcaseStation> STATIONS = new LinkedHashMap<>();
    private static volatile List<ShowcaseArea> areaList = List.of();
    private static volatile List<ShowcaseStation> stationList = List.of();
    private static volatile boolean frozen;
    private static volatile Service service = new Unset();

    private Showcases() {
    }

    /**
     * Registers {@code area}. Call during the mod's construction.
     *
     * @throws IllegalStateException
     *             after common setup, or when the id is taken
     */
    public static void registerArea(ShowcaseArea area) {
        synchronized (LOCK) {
            checkOpen(area.id());
            if (AREAS.putIfAbsent(area.id(), area) != null) {
                throw new IllegalStateException("Showcase area " + area.id() + " is registered twice");
            }
            areaList = List.copyOf(AREAS.values());
        }
    }

    /**
     * Registers {@code station}, whose area must be registered already. Call during the mod's construction.
     *
     * @throws IllegalStateException
     *             after common setup, when the id is taken, the area is unknown or belongs to another mod
     */
    public static void register(ShowcaseStation station) {
        synchronized (LOCK) {
            checkOpen(station.id());
            ShowcaseArea area = AREAS.get(station.area());
            if (area == null) {
                throw new IllegalStateException(
                        "Showcase station " + station.id() + " names unknown area " + station.area());
            }
            if (!area.mod().equals(station.mod())) {
                throw new IllegalStateException(
                        "Showcase station " + station.id() + " is in another mod's area " + station.area());
            }
            if (STATIONS.putIfAbsent(station.id(), station) != null) {
                throw new IllegalStateException("Showcase station " + station.id() + " is registered twice");
            }
            stationList = List.copyOf(STATIONS.values());
        }
    }

    private static void checkOpen(ResourceLocation id) {
        if (frozen) {
            throw new IllegalStateException("Showcase entries register during construction; " + id + " came late");
        }
    }

    /** Every registered area, in registration order. */
    public static List<ShowcaseArea> areas() {
        return areaList;
    }

    /** The area {@code id}, or empty. */
    public static Optional<ShowcaseArea> area(ResourceLocation id) {
        for (ShowcaseArea area : areaList) {
            if (area.id().equals(id)) {
                return Optional.of(area);
            }
        }
        return Optional.empty();
    }

    /** Every registered station, available or not, in registration order. */
    public static List<ShowcaseStation> stations() {
        return stationList;
    }

    /** The registered stations whose required mods are all loaded, in registration order. */
    public static List<ShowcaseStation> available() {
        List<ShowcaseStation> out = new ArrayList<>();
        for (ShowcaseStation station : stationList) {
            if (available(station)) {
                out.add(station);
            }
        }
        return out;
    }

    /** The station {@code id}, or empty. */
    public static Optional<ShowcaseStation> station(ResourceLocation id) {
        for (ShowcaseStation station : stationList) {
            if (station.id().equals(id)) {
                return Optional.of(station);
            }
        }
        return Optional.empty();
    }

    /** Whether every mod {@code station} requires is loaded. */
    public static boolean available(ShowcaseStation station) {
        for (String mod : station.requiredMods()) {
            if (!service.modLoaded(mod)) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code player} may use the showcase: an op (permission level 2) or in creative. */
    public static boolean allowed(ServerPlayer player) {
        return service.allowed(player);
    }

    /**
     * Takes {@code player} to the station {@code id} in the showroom, building it first if it is not built or was built
     * at an older version, and marks that version seen. False if the station is unknown or not available.
     */
    public static boolean visit(ServerPlayer player, ResourceLocation id) {
        return service.visit(player, id);
    }

    /** Clears the station's pad and builds it anew. False if the station is unknown or not available. */
    public static boolean reset(MinecraftServer server, ResourceLocation id) {
        return service.reset(server, id);
    }

    /** Opens the showcase menu on {@code player}'s client. */
    public static void openMenu(ServerPlayer player) {
        service.openMenu(player);
    }

    /** Takes {@code player} out of the showroom, back to where they entered it. False if they are not in it. */
    public static boolean leave(ServerPlayer player) {
        return service.leave(player);
    }

    /**
     * Builds the station {@code id} anew and checks it against the pad template: everything stays inside the pad and
     * below {@link PadTemplate#HEIGHT}, the walkway around it stays free, the machinery platform has no hole, the sign
     * and checklist post stand in place, and every floor marker is on the pad with a step number the checklist has.
     * Returns the problems found, empty for none; for GameTests.
     */
    public static List<String> checkLayout(MinecraftServer server, ResourceLocation id) {
        return service.checkLayout(server, id);
    }

    /** Stops registration; Lib calls it at common setup. */
    @ApiStatus.Internal
    public static void freeze() {
        frozen = true;
    }

    /** Sets where the server calls go; Lib calls it once during init. */
    @ApiStatus.Internal
    public static void setService(Service source) {
        service = source;
    }

    /** Lib's side of {@link Showcases}. */
    @ApiStatus.Internal
    public interface Service {
        /** Whether the mod is loaded. */
        boolean modLoaded(String modId);

        /** See {@link Showcases#allowed}. */
        boolean allowed(ServerPlayer player);

        /** See {@link Showcases#visit}. */
        boolean visit(ServerPlayer player, ResourceLocation id);

        /** See {@link Showcases#reset}. */
        boolean reset(MinecraftServer server, ResourceLocation id);

        /** See {@link Showcases#openMenu}. */
        void openMenu(ServerPlayer player);

        /** See {@link Showcases#leave}. */
        boolean leave(ServerPlayer player);

        /** See {@link Showcases#checkLayout}. */
        List<String> checkLayout(MinecraftServer server, ResourceLocation id);
    }

    private static final class Unset implements Service {
        private static IllegalStateException early() {
            return new IllegalStateException("MaxTech Lib has not set up the showcase yet");
        }

        @Override
        public boolean modLoaded(String modId) {
            throw early();
        }

        @Override
        public boolean allowed(ServerPlayer player) {
            throw early();
        }

        @Override
        public boolean visit(ServerPlayer player, ResourceLocation id) {
            throw early();
        }

        @Override
        public boolean reset(MinecraftServer server, ResourceLocation id) {
            throw early();
        }

        @Override
        public void openMenu(ServerPlayer player) {
            throw early();
        }

        @Override
        public boolean leave(ServerPlayer player) {
            throw early();
        }

        @Override
        public List<String> checkLayout(MinecraftServer server, ResourceLocation id) {
            throw early();
        }
    }
}
